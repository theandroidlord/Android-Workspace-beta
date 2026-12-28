package com.androidworkspace.runtime

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Repairs the corrupted `.gnu.hash` section shipped in upstream `copilot-linuxmusl-arm64`
 * binaries (where `bloom_size` is overwritten from e.g. 4096 to 512 and the bloom filter
 * plus leading bucket entries are zeroed out, causing `dlsym(dlopen(NULL), "napi_create_function")`
 * under musl libc to return NULL and fail with `Node-API symbol napi_create_function has not been loaded`).
 *
 * All validation is strict so healthy binaries are left completely untouched.
 */
internal object CopilotGnuHashRepair {

    private const val ELF_CLASS_64: Byte = 2
    private const val ELF_DATA_LSB: Byte = 1
    private const val ET_EXEC = 2
    private const val ET_DYN = 3
    private const val EM_AARCH64 = 0xB7
    private const val ELF64_HEADER_SIZE = 64
    private const val ELF64_SHDR_SIZE = 64
    private const val ELF64_SYM_SIZE = 24
    private const val SHT_STRTAB = 3
    private const val SHT_DYNSYM = 11
    private const val SHT_GNU_HASH = 0x6FFFFFF6
    private const val MAX_SECTION_BYTES = 16L * 1024L * 1024L
    private const val MAX_SECTIONS = 4096
    private const val MIN_MATCH_PERCENT = 95L

    /**
     * Inspects [binaryFile] and repairs its `.gnu.hash` header, bloom filter, and bucket array
     * in-place if and only if it matches the corrupted layout.
     *
     * @return `true` if the binary was repaired, `false` if it was already healthy or inapplicable.
     */
    fun repairIfNeeded(binaryFile: File): Boolean {
        if (!binaryFile.exists() || !binaryFile.isFile || binaryFile.length() < ELF64_HEADER_SIZE) {
            return false
        }
        return RandomAccessFile(binaryFile, "r").use { ro ->
            val plan = inspectAndBuildRepair(ro, binaryFile.length()) ?: return false
            RandomAccessFile(binaryFile, "rw").use { rw ->
                rw.seek(plan.gnuHashOffset)
                rw.write(plan.repairedPrefix)
            }
            true
        }
    }

    /**
     * Produces a concise read-only ELF and `.gnu.hash` diagnostic summary for [binaryFile].
     */
    fun inspectElfSummary(binaryFile: File): String {
        if (!binaryFile.exists() || !binaryFile.isFile) {
            return "file=${binaryFile.absolutePath} (missing)"
        }
        val fileLength = binaryFile.length()
        if (fileLength < ELF64_HEADER_SIZE) {
            return "file=${binaryFile.absolutePath} size=$fileLength (too small for ELF64)"
        }
        return runCatching {
            RandomAccessFile(binaryFile, "r").use { raf ->
                val ehdrBytes = ByteArray(ELF64_HEADER_SIZE)
                raf.seek(0L)
                raf.readFully(ehdrBytes)
                if (ehdrBytes[0] != 0x7F.toByte() ||
                    ehdrBytes[1] != 'E'.code.toByte() ||
                    ehdrBytes[2] != 'L'.code.toByte() ||
                    ehdrBytes[3] != 'F'.code.toByte()
                ) {
                    return@use "size=$fileLength (non-ELF)"
                }
                val ehdr = ByteBuffer.wrap(ehdrBytes).order(ByteOrder.LITTLE_ENDIAN)
                val eType = ehdr.getShort(16).toInt() and 0xFFFF
                val eMachine = ehdr.getShort(18).toInt() and 0xFFFF
                val ePhoff = ehdr.getLong(32)
                val eShoff = ehdr.getLong(40)
                val ePhentsize = ehdr.getShort(54).toInt() and 0xFFFF
                val ePhnum = ehdr.getShort(56).toInt() and 0xFFFF
                val eShentsize = ehdr.getShort(58).toInt() and 0xFFFF
                val eShnum = ehdr.getShort(60).toInt() and 0xFFFF

                var interpPath = "(none)"
                var ptPhdrFileSz = -1L
                val loadSegments = mutableListOf<String>()
                if (ePhoff > 0L && ePhentsize == 56 && ePhnum in 1..128 && ePhoff + ePhnum.toLong() * 56L <= fileLength) {
                    val phBytes = ByteArray(ePhnum * 56)
                    raf.seek(ePhoff)
                    raf.readFully(phBytes)
                    val phBuf = ByteBuffer.wrap(phBytes).order(ByteOrder.LITTLE_ENDIAN)
                    for (i in 0 until ePhnum) {
                        val base = i * 56
                        val pType = phBuf.getInt(base)
                        val pOffset = phBuf.getLong(base + 8)
                        val pVaddr = phBuf.getLong(base + 16)
                        val pFileSz = phBuf.getLong(base + 32)
                        val pMemSz = phBuf.getLong(base + 40)
                        val pAlign = phBuf.getLong(base + 48)
                        when (pType) {
                            1 -> loadSegments.add("0x${pVaddr.toString(16)}+0x${pMemSz.toString(16)}(align=0x${pAlign.toString(16)})")
                            3 -> if (pOffset >= 0 && pFileSz in 1..256 && pOffset + pFileSz <= fileLength) {
                                val ib = ByteArray(pFileSz.toInt())
                                raf.seek(pOffset)
                                raf.readFully(ib)
                                interpPath = String(ib, Charsets.UTF_8).trimEnd('\u0000')
                            }
                            6 -> ptPhdrFileSz = pFileSz
                        }
                    }
                }

                var gnuHashSummary = "gnuHash=missing"
                if (eShoff > 0L && eShentsize == ELF64_SHDR_SIZE && eShnum in 1..MAX_SECTIONS && eShoff + eShnum.toLong() * ELF64_SHDR_SIZE <= fileLength) {
                    val shBytes = ByteArray(eShnum * ELF64_SHDR_SIZE)
                    raf.seek(eShoff)
                    raf.readFully(shBytes)
                    val shBuf = ByteBuffer.wrap(shBytes).order(ByteOrder.LITTLE_ENDIAN)
                    for (i in 0 until eShnum) {
                        val base = i * ELF64_SHDR_SIZE
                        if (shBuf.getInt(base + 4) == SHT_GNU_HASH) {
                            val hOff = shBuf.getLong(base + 24)
                            val hSz = shBuf.getLong(base + 32)
                            val link = shBuf.getInt(base + 40)
                            if (hOff >= 0L && hSz >= 16L && hOff + 16L <= fileLength && link in 0 until eShnum) {
                                val hhBytes = ByteArray(16)
                                raf.seek(hOff)
                                raf.readFully(hhBytes)
                                val hh = ByteBuffer.wrap(hhBytes).order(ByteOrder.LITTLE_ENDIAN)
                                val nb = hh.getInt(0).toUInt()
                                val so = hh.getInt(4).toUInt()
                                val bs = hh.getInt(8).toUInt()
                                val bsh = hh.getInt(12).toUInt()
                                val dynsymSz = shBuf.getLong(link * ELF64_SHDR_SIZE + 32)
                                val nChains = (dynsymSz / ELF64_SYM_SIZE.toLong()) - so.toLong()
                                val implied = (hSz - 16L - nb.toLong() * 4L - nChains * 4L) / 8L
                                val checkWords = minOf(bs.toLong(), 64L).toInt().coerceAtLeast(0)
                                val bloomSample = ByteArray(checkWords * 8)
                                if (bloomSample.isNotEmpty() && hOff + 16L + bloomSample.size <= fileLength) {
                                    raf.seek(hOff + 16L)
                                    raf.readFully(bloomSample)
                                }
                                val bloomZero = bloomSample.all { it.toInt() == 0 }
                                val status = if (bloomZero && implied > bs.toLong()) "CORRUPT" else if (!bloomZero) "REPAIRED_OR_HEALTHY" else "UNKNOWN"
                                gnuHashSummary = "gnuHash=$status(nbuckets=$nb, symoff=$so, bloomHdr=$bs, impliedBloom=$implied, shift=$bsh)"
                            }
                            break
                        }
                    }
                }

                "size=$fileLength, exec=${binaryFile.canExecute()}, eType=$eType, eMachine=0x${eMachine.toString(16)}, interp=$interpPath, ptPhdrSz=$ptPhdrFileSz, loads=[${loadSegments.joinToString(", ")}], $gnuHashSummary"
            }
        }.getOrElse { err ->
            "size=$fileLength, elfInspectError=${err.message}"
        }
    }

    internal fun gnuHash(bytes: ByteArray, start: Int, end: Int): UInt {
        var h = 5381u
        var i = start
        while (i < end) {
            h = (h shl 5) + h + (bytes[i].toUInt() and 0xFFu)
            i++
        }
        return h
    }

    private class RepairPlan(
        val gnuHashOffset: Long,
        val repairedPrefix: ByteArray
    )

    private class SectionHeader(
        val type: Int,
        val offset: Long,
        val size: Long,
        val link: Int,
        val entSize: Long
    )

    private fun inspectAndBuildRepair(raf: RandomAccessFile, fileLength: Long): RepairPlan? {
        val ehdrBytes = ByteArray(ELF64_HEADER_SIZE)
        raf.seek(0L)
        raf.readFully(ehdrBytes)
        if (ehdrBytes[0] != 0x7F.toByte() ||
            ehdrBytes[1] != 'E'.code.toByte() ||
            ehdrBytes[2] != 'L'.code.toByte() ||
            ehdrBytes[3] != 'F'.code.toByte()
        ) {
            return null
        }
        if (ehdrBytes[4] != ELF_CLASS_64 || ehdrBytes[5] != ELF_DATA_LSB) return null

        val ehdr = ByteBuffer.wrap(ehdrBytes).order(ByteOrder.LITTLE_ENDIAN)
        val eType = ehdr.getShort(16).toInt() and 0xFFFF
        val eMachine = ehdr.getShort(18).toInt() and 0xFFFF
        if ((eType != ET_DYN && eType != ET_EXEC) || eMachine != EM_AARCH64) return null

        val eShoff = ehdr.getLong(40)
        val eShentsize = ehdr.getShort(58).toInt() and 0xFFFF
        val eShnum = ehdr.getShort(60).toInt() and 0xFFFF
        if (eShoff <= 0L || eShentsize != ELF64_SHDR_SIZE || eShnum !in 1..MAX_SECTIONS) return null
        val shTableSize = eShnum.toLong() * ELF64_SHDR_SIZE.toLong()
        if (eShoff > fileLength - shTableSize) return null

        val shBytes = ByteArray(shTableSize.toInt())
        raf.seek(eShoff)
        raf.readFully(shBytes)
        val shBuf = ByteBuffer.wrap(shBytes).order(ByteOrder.LITTLE_ENDIAN)

        fun readSh(index: Int): SectionHeader {
            val base = index * ELF64_SHDR_SIZE
            return SectionHeader(
                type = shBuf.getInt(base + 4),
                offset = shBuf.getLong(base + 24),
                size = shBuf.getLong(base + 32),
                link = shBuf.getInt(base + 40),
                entSize = shBuf.getLong(base + 56)
            )
        }

        var gnuHashSh: SectionHeader? = null
        for (i in 0 until eShnum) {
            val sh = readSh(i)
            if (sh.type == SHT_GNU_HASH) {
                gnuHashSh = sh
                break
            }
        }
        val hashSh = gnuHashSh ?: return null
        if (hashSh.link !in 0 until eShnum) return null
        val dynsymSh = readSh(hashSh.link)
        if (dynsymSh.type != SHT_DYNSYM || dynsymSh.entSize != ELF64_SYM_SIZE.toLong()) return null
        if (dynsymSh.link !in 0 until eShnum) return null
        val dynstrSh = readSh(dynsymSh.link)
        if (dynstrSh.type != SHT_STRTAB) return null

        if (hashSh.offset < 0L || hashSh.size < 16L || hashSh.size > MAX_SECTION_BYTES || hashSh.offset > fileLength - hashSh.size) return null
        if (dynsymSh.offset < 0L || dynsymSh.size <= 0L || dynsymSh.size > MAX_SECTION_BYTES || dynsymSh.offset > fileLength - dynsymSh.size) return null
        if (dynstrSh.offset < 0L || dynstrSh.size <= 0L || dynstrSh.size > MAX_SECTION_BYTES || dynstrSh.offset > fileLength - dynstrSh.size) return null
        if (dynsymSh.size % ELF64_SYM_SIZE.toLong() != 0L) return null

        val nSymsLong = dynsymSh.size / ELF64_SYM_SIZE.toLong()
        if (nSymsLong <= 1L || nSymsLong > Int.MAX_VALUE) return null
        val nSyms = nSymsLong.toInt()

        val hashHeaderBytes = ByteArray(16)
        raf.seek(hashSh.offset)
        raf.readFully(hashHeaderBytes)
        val hh = ByteBuffer.wrap(hashHeaderBytes).order(ByteOrder.LITTLE_ENDIAN)
        val nbucketsU = hh.getInt(0).toUInt()
        val symoffsetU = hh.getInt(4).toUInt()
        val bloomSizeHdrU = hh.getInt(8).toUInt()
        val bloomShiftU = hh.getInt(12).toUInt()

        if (nbucketsU == 0u || nbucketsU > Int.MAX_VALUE.toUInt()) return null
        if (symoffsetU == 0u || symoffsetU >= nSyms.toUInt()) return null
        if (bloomSizeHdrU == 0u || bloomSizeHdrU > Int.MAX_VALUE.toUInt()) return null
        if (bloomShiftU == 0u || bloomShiftU > 63u) return null

        val nbuckets = nbucketsU.toInt()
        val symoffset = symoffsetU.toInt()
        val bloomSizeHdr = bloomSizeHdrU.toInt()
        val bloomShift = bloomShiftU.toInt()
        val nChains = nSyms - symoffset

        val remaining = hashSh.size - 16L - nbuckets.toLong() * 4L - nChains.toLong() * 4L
        if (remaining <= 0L || remaining % 8L != 0L) return null
        val impliedBloomLong = remaining / 8L
        if (impliedBloomLong <= bloomSizeHdr.toLong() || impliedBloomLong > Int.MAX_VALUE.toLong()) return null
        val impliedBloomSize = impliedBloomLong.toInt()
        if ((impliedBloomSize and (impliedBloomSize - 1)) != 0) return null

        // Fast bail-out if the existing bloom filter already has any non-zero bit.
        val hdrBloomBytes = ByteArray((bloomSizeHdr.toLong() * 8L).toInt())
        raf.seek(hashSh.offset + 16L)
        raf.readFully(hdrBloomBytes)
        for (b in hdrBloomBytes) {
            if (b.toInt() != 0) return null
        }

        val bucketsOffset = hashSh.offset + 16L + impliedBloomSize.toLong() * 8L
        val chainsOffset = bucketsOffset + nbuckets.toLong() * 4L

        val origBucketsBytes = ByteArray(nbuckets * 4)
        raf.seek(bucketsOffset)
        raf.readFully(origBucketsBytes)
        val origBucketsBuf = ByteBuffer.wrap(origBucketsBytes).order(ByteOrder.LITTLE_ENDIAN)
        val origBuckets = IntArray(nbuckets) { origBucketsBuf.getInt(it * 4) }

        val chainsBytes = ByteArray(nChains * 4)
        raf.seek(chainsOffset)
        raf.readFully(chainsBytes)
        val chainsBuf = ByteBuffer.wrap(chainsBytes).order(ByteOrder.LITTLE_ENDIAN)
        val chains = UIntArray(nChains) { chainsBuf.getInt(it * 4).toUInt() }

        if (chains.all { it == 0u }) return null

        val dynsymBytes = ByteArray(dynsymSh.size.toInt())
        raf.seek(dynsymSh.offset)
        raf.readFully(dynsymBytes)
        val dynsymBuf = ByteBuffer.wrap(dynsymBytes).order(ByteOrder.LITTLE_ENDIAN)

        val dynstrBytes = ByteArray(dynstrSh.size.toInt())
        raf.seek(dynstrSh.offset)
        raf.readFully(dynstrBytes)

        fun symHashFromName(symIdx: Int): UInt? {
            val stNameU = dynsymBuf.getInt(symIdx * ELF64_SYM_SIZE).toUInt()
            if (stNameU >= dynstrBytes.size.toUInt()) return null
            val start = stNameU.toInt()
            var end = start
            while (end < dynstrBytes.size && dynstrBytes[end] != 0.toByte()) {
                end++
            }
            if (end >= dynstrBytes.size) return null
            return gnuHash(dynstrBytes, start, end)
        }

        val nameHashes = UIntArray(nChains)
        val hashMatched = BooleanArray(nChains)
        var matchCount = 0L
        var prevBucket = -1
        var outOfOrder = 0L

        for (i in 0 until nChains) {
            val hn = symHashFromName(symoffset + i) ?: return null
            nameHashes[i] = hn
            val hc = chains[i]
            if ((hn or 1u) == (hc or 1u)) {
                hashMatched[i] = true
                matchCount++
                val b = (hn % nbucketsU).toInt()
                if (b < prevBucket) outOfOrder++
                prevBucket = b
            }
        }

        if (matchCount * 100L < nChains.toLong() * MIN_MATCH_PERCENT) return null
        if (outOfOrder * 100L > nChains.toLong()) return null

        val bloom = LongArray(impliedBloomSize)
        val rebuiltBuckets = IntArray(nbuckets)
        val bloomSizeU = impliedBloomSize.toUInt()

        var runStart = 0
        for (i in 0 until nChains) {
            val hc = chains[i]
            val hv = if (hashMatched[i]) nameHashes[i] else hc
            val wordIdx = ((hv shr 6) % bloomSizeU).toInt()
            val bit1 = (hv and 63u).toInt()
            val bit2 = ((hv shr bloomShift) and 63u).toInt()
            bloom[wordIdx] = bloom[wordIdx] or (1L shl bit1) or (1L shl bit2)

            if ((hc and 1u) != 0u) {
                var bucket = -1
                for (j in runStart..i) {
                    if (hashMatched[j]) {
                        bucket = (nameHashes[j] % nbucketsU).toInt()
                        break
                    }
                }
                val startSym = symoffset + runStart
                if (bucket < 0) {
                    val startHash = chains[runStart]
                    val cand1 = (startHash % nbucketsU).toInt()
                    val cand2 = ((startHash and 1u.inv()) % nbucketsU).toInt()
                    bucket = when {
                        origBuckets[cand1] == startSym -> cand1
                        origBuckets[cand2] == startSym -> cand2
                        else -> cand1
                    }
                }
                rebuiltBuckets[bucket] = startSym
                runStart = i + 1
            }
        }

        // The last chain entry must have closed the final run; reject partial/truncated tables.
        if (runStart != nChains) return null

        val prefixSize = 16 + impliedBloomSize * 8 + nbuckets * 4
        val prefix = ByteArray(prefixSize)
        val out = ByteBuffer.wrap(prefix).order(ByteOrder.LITTLE_ENDIAN)
        out.putInt(nbuckets)
        out.putInt(symoffset)
        out.putInt(impliedBloomSize)
        out.putInt(bloomShift)
        for (word in bloom) {
            out.putLong(word)
        }
        for (bucketVal in rebuiltBuckets) {
            out.putInt(bucketVal)
        }

        return RepairPlan(
            gnuHashOffset = hashSh.offset,
            repairedPrefix = prefix
        )
    }
}
