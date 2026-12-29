package com.androidworkspace.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPOutputStream

class CopilotInstallManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun assetNameTargetsGlibcLinuxArm64AndIncludesLibutil() {
        assertEquals("copilot-linux-arm64.tar.gz", CopilotInstallManager.ASSET_NAME)
        assertTrue(CopilotInstallManager.REQUIRED_GLIBC_LIBS.contains("libutil.so.1"))
        assertTrue(CopilotInstallManager.REQUIRED_GLIBC_LIBS.contains("ld-linux-aarch64.so.1"))
        assertTrue(CopilotInstallManager.REQUIRED_GLIBC_LIBS.contains("libstdc++.so.6"))
        assertTrue(CopilotInstallManager.REQUIRED_GLIBC_LIBS.contains("libgcc_s.so.1"))
    }

    @Test
    fun deployGlibcRuntimeFromArchiveExtractsRequiredLibsAndMountTarget() {
        val alpineDir = tempFolder.newFolder("alpine")
        File(alpineDir, "lib").mkdirs()
        assertFalse(CopilotInstallManager.hasGlibcRuntime(alpineDir))

        val archiveFile = tempFolder.newFile("glibc-test.tar.gz")
        val tarBytes = buildTarGz(
            CopilotInstallManager.REQUIRED_GLIBC_LIBS.associateWith { name ->
                "ELF-$name".toByteArray(Charsets.UTF_8)
            }
        )
        archiveFile.writeBytes(tarBytes)

        val checkDir = tempFolder.newFolder("check")
        val checkExtract = TarExtractor.extract(archiveFile, checkDir)
        assertTrue("TarExtractor errors: ${checkExtract.errors}", checkExtract.isSuccess)

        assertTrue(CopilotInstallManager.deployGlibcRuntimeFromArchive(archiveFile, alpineDir))
        assertTrue(CopilotInstallManager.hasGlibcRuntime(alpineDir))
        assertTrue(File(alpineDir, "lib/ld-linux-aarch64.so.1").exists())
        for (name in CopilotInstallManager.REQUIRED_GLIBC_LIBS) {
            val f = File(alpineDir, "lib/aarch64-linux-gnu/$name")
            assertTrue("Expected $name to exist", f.exists() && f.length() > 0L)
        }
    }

    private fun buildTarGz(entries: Map<String, ByteArray>): ByteArray {
        val baos = ByteArrayOutputStream()
        GZIPOutputStream(baos).use { gz ->
            for ((name, content) in entries) {
                val header = ByteArray(512)
                val nameBytes = name.toByteArray(Charsets.UTF_8)
                System.arraycopy(nameBytes, 0, header, 0, nameBytes.size)
                writeOctal(header, 100, 8, 0b111_101_101L) // 0755
                writeOctal(header, 108, 8, 0L)
                writeOctal(header, 116, 8, 0L)
                writeOctal(header, 124, 12, content.size.toLong())
                writeOctal(header, 136, 12, 0L)
                for (i in 148 until 156) header[i] = ' '.code.toByte()
                header[156] = '0'.code.toByte()
                System.arraycopy("ustar".toByteArray(Charsets.US_ASCII), 0, header, 257, 5)
                header[263] = '0'.code.toByte()
                header[264] = '0'.code.toByte()

                var sum = 0
                for (b in header) sum += (b.toInt() and 0xFF)
                writeOctal(header, 148, 7, sum.toLong())
                header[155] = 0

                gz.write(header)
                gz.write(content)
                val rem = content.size % 512
                if (rem != 0) {
                    gz.write(ByteArray(512 - rem))
                }
            }
            gz.write(ByteArray(1024))
        }
        return baos.toByteArray()
    }

    private fun writeOctal(buf: ByteArray, offset: Int, len: Int, value: Long) {
        val str = value.toString(8).padStart(len - 1, '0')
        val bytes = str.toByteArray(Charsets.US_ASCII)
        System.arraycopy(bytes, 0, buf, offset, bytes.size)
        buf[offset + len - 1] = 0
    }
}
