package com.androidworkspace.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class CopilotGnuHashRepairTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun repairIfNeeded_rebuildsCorruptedBloomAndBucketsAndIsIdempotent() {
        val symNames = listOf(
            "napi_create_function",
            "napi_get_undefined",
            "napi_module_register",
            "uv_default_loop",
            "napi_define_properties",
            "napi_get_last_error_info",
            "napi_create_object",
            "napi_create_string_utf8",
            "napi_set_named_property",
            "napi_get_named_property",
            "napi_create_array",
            "napi_create_double",
            "napi_create_int32",
            "napi_create_uint32",
            "napi_create_int64",
            "napi_get_boolean",
            "napi_get_null",
            "napi_get_global",
            "napi_call_function",
            "custom_symbol_alpha",
            "custom_symbol_beta",
            "custom_symbol_gamma"
        )
        val elfFile = buildSyntheticElf64Aarch64(
            fileName = "copilot-corrupt",
            symbolNames = symNames,
            nbuckets = 8,
            trueBloomSize = 16,
            corruptedBloomSize = 2,
            bloomShift = 6,
            zeroLeadingBuckets = 5,
            tailMergeSymbolIndex = symNames.indexOf("custom_symbol_gamma"),
            tailMergeStoredName = "gamma_merged"
        )

        // Before repair, lookup fails because bloom & leading buckets are zeroed.
        assertNull(lookupGnuHash(elfFile, "napi_create_function"))

        val repaired = CopilotGnuHashRepair.repairIfNeeded(elfFile)
        assertTrue("Expected corrupted ELF to be repaired", repaired)

        // Verify bloom_size header restored and every normal symbol resolves.
        for (name in symNames) {
            if (name == "custom_symbol_gamma") continue
            val idx = lookupGnuHash(elfFile, name)
            assertNotNull("Expected $name to resolve after repair", idx)
        }

        // Running repair again must be a clean no-op.
        assertFalse(CopilotGnuHashRepair.repairIfNeeded(elfFile))
    }

    @Test
    fun repairIfNeeded_leavesHealthyElfUntouched() {
        val symNames = listOf("napi_create_function", "napi_get_undefined", "uv_default_loop")
        val elfFile = buildSyntheticElf64Aarch64(
            fileName = "copilot-healthy",
            symbolNames = symNames,
            nbuckets = 4,
            trueBloomSize = 8,
            corruptedBloomSize = 8,
            bloomShift = 6,
            zeroLeadingBuckets = 0
        )
        val before = elfFile.readBytes()

        assertFalse(CopilotGnuHashRepair.repairIfNeeded(elfFile))
        assertTrue(before.contentEquals(elfFile.readBytes()))
        assertNotNull(lookupGnuHash(elfFile, "napi_create_function"))
    }

    @Test
    fun repairIfNeeded_rejectsNonElfAndNonAarch64Files() {
        val junk = tempFolder.newFile("junk.bin")
        junk.writeText("not an elf binary")
        assertFalse(CopilotGnuHashRepair.repairIfNeeded(junk))

        val x86Elf = buildSyntheticElf64Aarch64(
            fileName = "x86-corrupt",
            symbolNames = listOf("napi_create_function"),
            nbuckets = 4,
            trueBloomSize = 8,
            corruptedBloomSize = 2,
            bloomShift = 6,
            zeroLeadingBuckets = 4,
            eMachine = 0x3E // EM_X86_64
        )
        assertFalse(CopilotGnuHashRepair.repairIfNeeded(x86Elf))
    }

    private fun gnuHash(name: String): UInt {
        val bytes = name.toByteArray(Charsets.UTF_8)
        return CopilotGnuHashRepair.gnuHash(bytes, 0, bytes.size)
    }

    private fun buildSyntheticElf64Aarch64(
        fileName: String,
        symbolNames: List<String>,
        nbuckets: Int,
        trueBloomSize: Int,
        corruptedBloomSize: Int,
        bloomShift: Int,
        zeroLeadingBuckets: Int,
        tailMergeSymbolIndex: Int = -1,
        tailMergeStoredName: String? = null,
        eMachine: Int = 0xB7
    ): File {
        val symoffset = 1 // index 0 is STN_UNDEF

        // Sort hashed symbols by (hash % nbuckets), matching ld/lld layout.
        data class Entry(val origIndex: Int, val name: String, val storedName: String, val hash: UInt, val bucket: Int)
        val entries = symbolNames.mapIndexed { idx, name ->
            val h = gnuHash(name)
            val stored = if (idx == tailMergeSymbolIndex && tailMergeStoredName != null) tailMergeStoredName else name
            Entry(idx, name, stored, h, (h % nbuckets.toUInt()).toInt())
        }.sortedBy { it.bucket }

        val dynstrOut = ByteArrayOutputStream()
        dynstrOut.write(0)
        val nameOffsets = entries.map { e ->
            val off = dynstrOut.size()
            dynstrOut.write(e.storedName.toByteArray(Charsets.UTF_8))
            dynstrOut.write(0)
            off
        }
        val dynstr = dynstrOut.toByteArray()

        val nSyms = symoffset + entries.size
        val dynsym = ByteArray(nSyms * 24)
        val dynsymBuf = ByteBuffer.wrap(dynsym).order(ByteOrder.LITTLE_ENDIAN)
        for (i in entries.indices) {
            val symBase = (symoffset + i) * 24
            dynsymBuf.putInt(symBase, nameOffsets[i])
            dynsymBuf.put(symBase + 4, 0x12.toByte()) // STB_GLOBAL | STT_FUNC
            dynsymBuf.putShort(symBase + 6, 1.toShort())
            dynsymBuf.putLong(symBase + 8, (0x1000 + i * 16).toLong())
            dynsymBuf.putLong(symBase + 16, 16L)
        }

        val bloom = LongArray(trueBloomSize)
        val buckets = IntArray(nbuckets)
        val chains = IntArray(entries.size)

        for (i in entries.indices) {
            val e = entries[i]
            val wordIdx = ((e.hash shr 6) % trueBloomSize.toUInt()).toInt()
            bloom[wordIdx] = bloom[wordIdx] or
                (1L shl (e.hash and 63u).toInt()) or
                (1L shl ((e.hash shr bloomShift) and 63u).toInt())
            if (buckets[e.bucket] == 0) {
                buckets[e.bucket] = symoffset + i
            }
            val isLastInBucket = (i == entries.lastIndex) || (entries[i + 1].bucket != e.bucket)
            val chainVal = if (isLastInBucket) (e.hash or 1u) else (e.hash and 1u.inv())
            chains[i] = chainVal.toInt()
        }

        // Apply corruption if requested.
        val headerBloomSize = corruptedBloomSize
        if (corruptedBloomSize < trueBloomSize) {
            for (i in bloom.indices) bloom[i] = 0L
        }
        for (b in 0 until minOf(zeroLeadingBuckets, nbuckets)) {
            buckets[b] = 0
        }

        val gnuHashBytes = ByteArray(16 + trueBloomSize * 8 + nbuckets * 4 + entries.size * 4)
        val hb = ByteBuffer.wrap(gnuHashBytes).order(ByteOrder.LITTLE_ENDIAN)
        hb.putInt(nbuckets)
        hb.putInt(symoffset)
        hb.putInt(headerBloomSize)
        hb.putInt(bloomShift)
        for (w in bloom) hb.putLong(w)
        for (b in buckets) hb.putInt(b)
        for (c in chains) hb.putInt(c)

        // Layout: [ehdr(64)] [gnuHash] [dynsym] [dynstr] [shdrs(4 * 64)]
        val gnuHashOff = 64L
        val dynsymOff = gnuHashOff + gnuHashBytes.size
        val dynstrOff = dynsymOff + dynsym.size
        val shOff = dynstrOff + dynstr.size

        val totalSize = (shOff + 4L * 64L).toInt()
        val fileBytes = ByteArray(totalSize)
        val out = ByteBuffer.wrap(fileBytes).order(ByteOrder.LITTLE_ENDIAN)

        // ELF64 header
        out.put(0, 0x7F.toByte())
        out.put(1, 'E'.code.toByte())
        out.put(2, 'L'.code.toByte())
        out.put(3, 'F'.code.toByte())
        out.put(4, 2.toByte()) // ELFCLASS64
        out.put(5, 1.toByte()) // ELFDATA2LSB
        out.put(6, 1.toByte()) // EV_CURRENT
        out.putShort(16, 3.toShort()) // ET_DYN
        out.putShort(18, eMachine.toShort())
        out.putInt(20, 1) // EV_CURRENT
        out.putLong(40, shOff)
        out.putShort(52, 64.toShort())
        out.putShort(58, 64.toShort())
        out.putShort(60, 4.toShort())

        System.arraycopy(gnuHashBytes, 0, fileBytes, gnuHashOff.toInt(), gnuHashBytes.size)
        System.arraycopy(dynsym, 0, fileBytes, dynsymOff.toInt(), dynsym.size)
        System.arraycopy(dynstr, 0, fileBytes, dynstrOff.toInt(), dynstr.size)

        fun writeShdr(idx: Int, type: Int, offset: Long, size: Long, link: Int, entSize: Long) {
            val base = shOff.toInt() + idx * 64
            out.putInt(base + 4, type)
            out.putLong(base + 24, offset)
            out.putLong(base + 32, size)
            out.putInt(base + 40, link)
            out.putLong(base + 56, entSize)
        }
        writeShdr(0, 0, 0, 0, 0, 0) // SHT_NULL
        writeShdr(1, 0x6FFFFFF6, gnuHashOff, gnuHashBytes.size.toLong(), 2, 0) // SHT_GNU_HASH -> dynsym(2)
        writeShdr(2, 11, dynsymOff, dynsym.size.toLong(), 3, 24) // SHT_DYNSYM -> dynstr(3)
        writeShdr(3, 3, dynstrOff, dynstr.size.toLong(), 0, 0) // SHT_STRTAB

        val file = tempFolder.newFile(fileName)
        file.writeBytes(fileBytes)
        return file
    }

    private fun lookupGnuHash(elfFile: File, targetName: String): Int? {
        val data = elfFile.readBytes()
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val shOff = buf.getLong(40).toInt()
        val gnuHashOff = buf.getLong(shOff + 1 * 64 + 24).toInt()
        val dynsymOff = buf.getLong(shOff + 2 * 64 + 24).toInt()
        val dynstrOff = buf.getLong(shOff + 3 * 64 + 24).toInt()

        val nbuckets = buf.getInt(gnuHashOff)
        val symoffset = buf.getInt(gnuHashOff + 4)
        val bloomSize = buf.getInt(gnuHashOff + 8)
        val bloomShift = buf.getInt(gnuHashOff + 12)

        val h = gnuHash(targetName)
        val bloomWord = buf.getLong(gnuHashOff + 16 + ((h shr 6) % bloomSize.toUInt()).toInt() * 8)
        val mask = (1L shl (h and 63u).toInt()) or (1L shl ((h shr bloomShift) and 63u).toInt())
        if ((bloomWord and mask) != mask) return null

        val bucketsOff = gnuHashOff + 16 + bloomSize * 8
        val chainsOff = bucketsOff + nbuckets * 4
        var idx = buf.getInt(bucketsOff + (h % nbuckets.toUInt()).toInt() * 4)
        if (idx == 0) return null

        while (true) {
            val chain = buf.getInt(chainsOff + (idx - symoffset) * 4).toUInt()
            if ((chain or 1u) == (h or 1u)) {
                val stName = buf.getInt(dynsymOff + idx * 24)
                val start = dynstrOff + stName
                var end = start
                while (data[end] != 0.toByte()) end++
                val name = String(data, start, end - start, Charsets.UTF_8)
                if (name == targetName) return idx
            }
            if ((chain and 1u) != 0u) return null
            idx++
        }
    }

    @Test
    fun gnuHash_matchesKnownValues() {
        assertEquals(0x4AE45345u, gnuHash("napi_create_function"))
        assertEquals(0x521E23DCu, gnuHash("napi_register_module_v1"))
    }
}
