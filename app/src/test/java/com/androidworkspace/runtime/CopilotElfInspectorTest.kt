package com.androidworkspace.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class CopilotElfInspectorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun detectsMuslVsGlibcAarch64Interpreters() {
        val glibcBin = buildSyntheticElfWithInterp("copilot-glibc", "/lib/ld-linux-aarch64.so.1")
        val muslBin = buildSyntheticElfWithInterp("copilot-musl", "/lib/ld-musl-aarch64.so.1")

        assertEquals("/lib/ld-linux-aarch64.so.1", CopilotElfInspector.readElfInterpreter(glibcBin))
        assertTrue(CopilotElfInspector.isGlibcAarch64Binary(glibcBin))
        assertFalse(CopilotElfInspector.isMuslBinary(glibcBin))

        assertEquals("/lib/ld-musl-aarch64.so.1", CopilotElfInspector.readElfInterpreter(muslBin))
        assertTrue(CopilotElfInspector.isMuslBinary(muslBin))
        assertFalse(CopilotElfInspector.isGlibcAarch64Binary(muslBin))

        val summary = CopilotElfInspector.inspectElfSummary(glibcBin)
        assertTrue(summary.contains("interp=/lib/ld-linux-aarch64.so.1"))
        assertTrue(summary.contains("eMachine=0xb7"))
    }

    @Test
    fun rejectsNonAarch64AndNonElfFiles() {
        val tinyJunk = tempFolder.newFile("tiny.bin")
        tinyJunk.writeText("not an elf binary")
        assertNull(CopilotElfInspector.readElfInterpreter(tinyJunk))
        assertFalse(CopilotElfInspector.isGlibcAarch64Binary(tinyJunk))
        assertFalse(CopilotElfInspector.isMuslBinary(tinyJunk))
        assertTrue(CopilotElfInspector.inspectElfSummary(tinyJunk).contains("too small for ELF64"))

        val junk = tempFolder.newFile("junk.bin")
        junk.writeBytes(ByteArray(128) { 'A'.code.toByte() })
        assertNull(CopilotElfInspector.readElfInterpreter(junk))
        assertTrue(CopilotElfInspector.inspectElfSummary(junk).contains("non-ELF"))

        val x86Bin = buildSyntheticElfWithInterp("copilot-x86", "/lib64/ld-linux-x86-64.so.2", eMachine = 0x3E)
        assertNull(CopilotElfInspector.readElfInterpreter(x86Bin))
        assertFalse(CopilotElfInspector.isGlibcAarch64Binary(x86Bin))
    }

    private fun buildSyntheticElfWithInterp(
        fileName: String,
        interpreter: String,
        eMachine: Int = 0xB7
    ): File {
        val interpBytes = (interpreter + "\u0000").toByteArray(Charsets.UTF_8)
        val phdrOffset = 64L
        val interpOffset = phdrOffset + 56L
        val totalSize = (interpOffset + interpBytes.size).toInt()
        val data = ByteArray(totalSize)
        val out = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)

        out.put(0, 0x7F.toByte())
        out.put(1, 'E'.code.toByte())
        out.put(2, 'L'.code.toByte())
        out.put(3, 'F'.code.toByte())
        out.put(4, 2.toByte()) // ELFCLASS64
        out.put(5, 1.toByte()) // ELFDATA2LSB
        out.put(6, 1.toByte()) // EV_CURRENT
        out.putShort(16, 3.toShort()) // ET_DYN
        out.putShort(18, eMachine.toShort())
        out.putInt(20, 1)
        out.putLong(32, phdrOffset)
        out.putShort(52, 64.toShort())
        out.putShort(54, 56.toShort())
        out.putShort(56, 1.toShort())

        // PT_INTERP program header
        val ph = phdrOffset.toInt()
        out.putInt(ph, 3) // PT_INTERP
        out.putInt(ph + 4, 4) // PF_R
        out.putLong(ph + 8, interpOffset)
        out.putLong(ph + 32, interpBytes.size.toLong())
        out.putLong(ph + 40, interpBytes.size.toLong())
        out.putLong(ph + 48, 1L)

        System.arraycopy(interpBytes, 0, data, interpOffset.toInt(), interpBytes.size)
        val file = tempFolder.newFile(fileName)
        file.writeBytes(data)
        return file
    }
}
