package com.androidworkspace.runtime

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Read-only ELF64 AArch64 inspection helpers for verifying Copilot CLI binaries
 * (e.g. detecting musl vs glibc `PT_INTERP`) and logging diagnostic summaries.
 */
internal object CopilotElfInspector {

    private const val ELF_CLASS_64: Byte = 2
    private const val ELF_DATA_LSB: Byte = 1
    private const val ET_EXEC = 2
    private const val ET_DYN = 3
    private const val EM_AARCH64 = 0xB7
    private const val ELF64_HEADER_SIZE = 64
    private const val ELF64_PHDR_SIZE = 56
    private const val PT_LOAD = 1
    private const val PT_INTERP = 3
    private const val PT_PHDR = 6

    /**
     * Returns the `PT_INTERP` interpreter path of a valid little-endian ELF64 AArch64
     * executable/PIE binary, or `null` if the file is missing, non-ELF, wrong architecture,
     * or lacks a valid `PT_INTERP` segment.
     */
    fun readElfInterpreter(binaryFile: File): String? {
        if (!binaryFile.exists() || !binaryFile.isFile) return null
        val fileLength = binaryFile.length()
        if (fileLength < ELF64_HEADER_SIZE) return null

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
                    return@use null
                }
                if (ehdrBytes[4] != ELF_CLASS_64 || ehdrBytes[5] != ELF_DATA_LSB) return@use null

                val ehdr = ByteBuffer.wrap(ehdrBytes).order(ByteOrder.LITTLE_ENDIAN)
                val eType = ehdr.getShort(16).toInt() and 0xFFFF
                val eMachine = ehdr.getShort(18).toInt() and 0xFFFF
                if ((eType != ET_DYN && eType != ET_EXEC) || eMachine != EM_AARCH64) return@use null

                val ePhoff = ehdr.getLong(32)
                val ePhentsize = ehdr.getShort(54).toInt() and 0xFFFF
                val ePhnum = ehdr.getShort(56).toInt() and 0xFFFF
                if (ePhoff <= 0L || ePhentsize != ELF64_PHDR_SIZE || ePhnum !in 1..128) return@use null
                val phTableSize = ePhnum.toLong() * ELF64_PHDR_SIZE.toLong()
                if (ePhoff > fileLength - phTableSize) return@use null

                val phBytes = ByteArray(phTableSize.toInt())
                raf.seek(ePhoff)
                raf.readFully(phBytes)
                val phBuf = ByteBuffer.wrap(phBytes).order(ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until ePhnum) {
                    val base = i * ELF64_PHDR_SIZE
                    if (phBuf.getInt(base) == PT_INTERP) {
                        val pOffset = phBuf.getLong(base + 8)
                        val pFileSz = phBuf.getLong(base + 32)
                        if (pOffset >= 0L && pFileSz in 1..256 && pOffset <= fileLength - pFileSz) {
                            val ib = ByteArray(pFileSz.toInt())
                            raf.seek(pOffset)
                            raf.readFully(ib)
                            return@use String(ib, Charsets.UTF_8).trimEnd('\u0000')
                        }
                    }
                }
                null
            }
        }.getOrNull()
    }

    fun isMuslBinary(binaryFile: File): Boolean {
        val interp = readElfInterpreter(binaryFile) ?: return false
        return interp.contains("ld-musl", ignoreCase = true)
    }

    fun isGlibcAarch64Binary(binaryFile: File): Boolean {
        val interp = readElfInterpreter(binaryFile) ?: return false
        return !interp.contains("ld-musl", ignoreCase = true) &&
            interp.contains("ld-linux-aarch64", ignoreCase = true)
    }

    /**
     * Produces a concise read-only ELF diagnostic summary for [binaryFile].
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
                val ePhentsize = ehdr.getShort(54).toInt() and 0xFFFF
                val ePhnum = ehdr.getShort(56).toInt() and 0xFFFF

                var interpPath = "(none)"
                var ptPhdrFileSz = -1L
                val loadSegments = mutableListOf<String>()
                if (ePhoff > 0L &&
                    ePhentsize == ELF64_PHDR_SIZE &&
                    ePhnum in 1..128 &&
                    ePhoff <= fileLength - ePhnum.toLong() * ELF64_PHDR_SIZE.toLong()
                ) {
                    val phBytes = ByteArray(ePhnum * ELF64_PHDR_SIZE)
                    raf.seek(ePhoff)
                    raf.readFully(phBytes)
                    val phBuf = ByteBuffer.wrap(phBytes).order(ByteOrder.LITTLE_ENDIAN)
                    for (i in 0 until ePhnum) {
                        val base = i * ELF64_PHDR_SIZE
                        val pType = phBuf.getInt(base)
                        val pOffset = phBuf.getLong(base + 8)
                        val pVaddr = phBuf.getLong(base + 16)
                        val pFileSz = phBuf.getLong(base + 32)
                        val pMemSz = phBuf.getLong(base + 40)
                        val pAlign = phBuf.getLong(base + 48)
                        when (pType) {
                            PT_LOAD -> loadSegments.add("0x${pVaddr.toString(16)}+0x${pMemSz.toString(16)}(align=0x${pAlign.toString(16)})")
                            PT_INTERP -> if (pOffset >= 0L && pFileSz in 1..256 && pOffset <= fileLength - pFileSz) {
                                val ib = ByteArray(pFileSz.toInt())
                                raf.seek(pOffset)
                                raf.readFully(ib)
                                interpPath = String(ib, Charsets.UTF_8).trimEnd('\u0000')
                            }
                            PT_PHDR -> ptPhdrFileSz = pFileSz
                        }
                    }
                }

                "size=$fileLength, exec=${binaryFile.canExecute()}, eType=$eType, eMachine=0x${eMachine.toString(16)}, interp=$interpPath, ptPhdrSz=$ptPhdrFileSz, loads=[${loadSegments.joinToString(", ")}]"
            }
        }.getOrElse { err ->
            "size=$fileLength, elfInspectError=${err.message}"
        }
    }
}
