package com.androidworkspace.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream

class AttachmentHelpersTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun testExtensionFromMimeType() {
        assertEquals("png", AttachmentHelpers.extensionFromMimeType("image/png"))
        assertEquals("webp", AttachmentHelpers.extensionFromMimeType("image/webp"))
        assertEquals("gif", AttachmentHelpers.extensionFromMimeType("image/gif"))
        assertEquals("heic", AttachmentHelpers.extensionFromMimeType("image/heic"))
        assertEquals("heif", AttachmentHelpers.extensionFromMimeType("image/heif"))
        assertEquals("avif", AttachmentHelpers.extensionFromMimeType("image/avif"))
        assertEquals("jpg", AttachmentHelpers.extensionFromMimeType("image/jpeg"))
        assertEquals("jpg", AttachmentHelpers.extensionFromMimeType(null))
        assertEquals("pdf", AttachmentHelpers.extensionFromMimeType("application/pdf", defaultExt = ""))
        assertEquals("json", AttachmentHelpers.extensionFromMimeType("application/json", defaultExt = ""))
        assertEquals("txt", AttachmentHelpers.extensionFromMimeType("text/plain", defaultExt = ""))
        assertEquals("txt", AttachmentHelpers.extensionFromMimeType("text/plain; charset=utf-8", defaultExt = ""))
        assertEquals("json", AttachmentHelpers.extensionFromMimeType("application/json; charset=UTF-8", defaultExt = ""))
        assertEquals("md", AttachmentHelpers.extensionFromMimeType("text/markdown; charset=utf-8", defaultExt = ""))
        assertEquals("kt", AttachmentHelpers.extensionFromMimeType("text/x-kotlin", defaultExt = ""))
        assertEquals("", AttachmentHelpers.extensionFromMimeType("application/octet-stream", defaultExt = ""))
    }

    @Test
    fun testSanitizeAttachmentFileName_stripsUnsafeCharsAndTraversal() {
        assertEquals(
            "report_final.pdf",
            AttachmentHelpers.sanitizeAttachmentFileName("../../report (final).pdf")
        )
        assertEquals(
            "notes_v2.txt",
            AttachmentHelpers.sanitizeAttachmentFileName("notes [v2]!.txt")
        )
        assertEquals(
            "file.pdf",
            AttachmentHelpers.sanitizeAttachmentFileName("   ", fallbackStem = "file", fallbackExt = "pdf")
        )
        assertEquals(
            "file.bin",
            AttachmentHelpers.sanitizeAttachmentFileName("...", fallbackStem = "file", fallbackExt = "bin")
        )
    }

    @Test
    fun testSanitizeAttachmentFileName_truncatesLongStemPreservingExtension() {
        val longName = "a".repeat(120) + ".kt"
        val sanitized = AttachmentHelpers.sanitizeAttachmentFileName(longName)
        assertTrue(sanitized.endsWith(".kt"))
        assertTrue(sanitized.length <= 63)
    }

    @Test
    fun testResolveUniqueAttachmentFile_noSameMillisecondCollision() {
        val dir = File("/tmp/test_attachments")
        val f1 = AttachmentHelpers.resolveUniqueAttachmentFile(
            attachmentsDir = dir,
            isImage = true,
            mimeType = "image/png",
            timestampMs = 1700000000000L,
            uniqueSuffix = "aaaa1111"
        )
        val f2 = AttachmentHelpers.resolveUniqueAttachmentFile(
            attachmentsDir = dir,
            isImage = true,
            mimeType = "image/png",
            timestampMs = 1700000000000L,
            uniqueSuffix = "bbbb2222"
        )
        assertNotEquals(f1.name, f2.name)
        assertTrue(f1.name.startsWith("attached_img_"))
        assertTrue(f1.name.endsWith(".png"))

        val doc = AttachmentHelpers.resolveUniqueAttachmentFile(
            attachmentsDir = dir,
            isImage = false,
            displayName = "my spec (v1).pdf",
            mimeType = "application/pdf",
            timestampMs = 1700000000000L,
            uniqueSuffix = "cccc3333"
        )
        assertTrue(doc.name.startsWith("attached_file_"))
        assertTrue(doc.name.endsWith("_my_spec_v1.pdf"))
        assertFalse(doc.name.contains("("))
        assertFalse(doc.name.contains(")"))
        assertFalse(doc.name.contains(" "))
    }

    @Test
    fun testMergeAttachments_deduplicatesAndCapsAtMax() {
        val merged = AttachmentHelpers.mergeAttachments(
            existing = listOf("/a/1.png", "/a/2.png"),
            incoming = listOf("/a/2.png", "/a/3.png", "/a/4.png", "/a/5.png"),
            maxCount = 4
        )
        assertEquals(listOf("/a/1.png", "/a/2.png", "/a/3.png", "/a/4.png"), merged)
    }

    @Test
    fun testFormatAttachmentDisplayName() {
        assertEquals(
            "Image",
            AttachmentHelpers.formatAttachmentDisplayName("/data/home/attachments/attached_img_123_abc.jpg", 0, 1, isImage = true)
        )
        assertEquals(
            "Image 2",
            AttachmentHelpers.formatAttachmentDisplayName("/data/home/attachments/attached_img_124_def.png", 1, 3, isImage = true)
        )
        assertEquals(
            "architecture.md",
            AttachmentHelpers.formatAttachmentDisplayName("/data/home/attachments/attached_file_1700000_abcd1234_architecture.md", 0, 1, isImage = false)
        )
        assertEquals(
            "notes.txt",
            AttachmentHelpers.formatAttachmentDisplayName("/storage/emulated/0/notes.txt", 0, 1, isImage = false)
        )
    }

    @Test
    fun testFormatAttachmentsPrompt_multipleImagesFilesAndText() {
        val prompt = AttachmentHelpers.formatAttachmentsPrompt(
            text = "Compare these screenshots with the spec",
            imagePaths = listOf("/p/img1.png", "/p/img2.jpg", "/p/img1.png"),
            filePaths = listOf("/p/spec.pdf", "/p/data.json", "/p/spec.pdf")
        )
        assertEquals(
            listOf(
                "Compare these screenshots with the spec",
                "![Attached Image](/p/img1.png)",
                "![Attached Image](/p/img2.jpg)",
                "[Attached File](/p/spec.pdf)",
                "[Attached File](/p/data.json)"
            ).joinToString("\n"),
            prompt
        )
    }

    @Test
    fun testFormatAttachmentsPrompt_attachmentsOnlyWithoutDuplicates() {
        val prompt = AttachmentHelpers.formatAttachmentsPrompt(
            text = "Already mentions /p/a.txt",
            imagePaths = listOf("/p/img.png"),
            filePaths = listOf("/p/a.txt", "/p/b.txt"),
            audioPath = "/p/voice.m4a"
        )
        assertEquals(
            listOf(
                "Already mentions /p/a.txt",
                "![Attached Image](/p/img.png)",
                "[Attached File](/p/b.txt)",
                "[Attached audio: /p/voice.m4a]"
            ).joinToString("\n"),
            prompt
        )
    }

    private fun writeTempBytes(name: String, bytes: ByteArray): File {
        val f = tempFolder.newFile(name)
        f.writeBytes(bytes)
        return f
    }

    private fun makeMinimalPng(): ByteArray {
        val sig = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val ihdr = byteArrayOf(
            0x00, 0x00, 0x00, 0x0D, 'I'.code.toByte(), 'H'.code.toByte(), 'D'.code.toByte(), 'R'.code.toByte(),
            0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01, 0x08, 0x02, 0x00, 0x00, 0x00,
            0x90.toByte(), 0x77, 0x53, 0xDE.toByte()
        )
        val iend = byteArrayOf(
            0x00, 0x00, 0x00, 0x00, 'I'.code.toByte(), 'E'.code.toByte(), 'N'.code.toByte(), 'D'.code.toByte(),
            0xAE.toByte(), 0x42, 0x60, 0x82.toByte()
        )
        return sig + ihdr + iend
    }

    private fun makeBmffBox(type: String, payloadSize: Int): ByteArray {
        val total = 8 + payloadSize
        val box = ByteArray(total)
        box[0] = ((total ushr 24) and 0xFF).toByte()
        box[1] = ((total ushr 16) and 0xFF).toByte()
        box[2] = ((total ushr 8) and 0xFF).toByte()
        box[3] = (total and 0xFF).toByte()
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        System.arraycopy(typeBytes, 0, box, 4, 4)
        return box
    }

    @Test
    fun testDetectImageExtension_fromMagicBytes() {
        assertEquals("jpg", AttachmentHelpers.detectImageExtension(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())))
        assertEquals("png", AttachmentHelpers.detectImageExtension(makeMinimalPng()))
        assertEquals("gif", AttachmentHelpers.detectImageExtension("GIF89a......".toByteArray(Charsets.US_ASCII)))
        assertEquals("webp", AttachmentHelpers.detectImageExtension("RIFF\u0010\u0000\u0000\u0000WEBP".toByteArray(Charsets.ISO_8859_1)))
        assertEquals("bmp", AttachmentHelpers.detectImageExtension("BM\u0036\u0000\u0000\u0000".toByteArray(Charsets.ISO_8859_1)))
        val heic = ByteArray(16)
        "ftypheic".toByteArray(Charsets.US_ASCII).copyInto(heic, 4)
        assertEquals("heic", AttachmentHelpers.detectImageExtension(heic))
        val avif = ByteArray(16)
        "ftypavif".toByteArray(Charsets.US_ASCII).copyInto(avif, 4)
        assertEquals("avif", AttachmentHelpers.detectImageExtension(avif))
        assertNull(AttachmentHelpers.detectImageExtension("plain text file".toByteArray(Charsets.US_ASCII)))
    }

    @Test
    fun testValidateImageFile_jpegValidTruncatedZeroPaddedAndTrailer() {
        val validJpg = writeTempBytes(
            "ok.jpg",
            byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x01, 0x02, 0xFF.toByte(), 0xD9.toByte())
        )
        assertEquals(AttachmentHelpers.ImageValidationResult.Valid("jpg"), AttachmentHelpers.validateImageFile(validJpg))

        val truncatedJpg = writeTempBytes(
            "trunc.jpg",
            byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x12, 0x34, 0x56, 0x78)
        )
        assertTrue(AttachmentHelpers.validateImageFile(truncatedJpg) is AttachmentHelpers.ImageValidationResult.Invalid)

        val zeroPaddedJpg = writeTempBytes(
            "zero.jpg",
            byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) + ByteArray(512)
        )
        assertTrue(AttachmentHelpers.validateImageFile(zeroPaddedJpg) is AttachmentHelpers.ImageValidationResult.Invalid)

        val motionPhotoJpg = writeTempBytes(
            "motion.jpg",
            byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0xFF.toByte(), 0xD9.toByte()) +
                "SEFTdata".toByteArray(Charsets.US_ASCII)
        )
        assertEquals(AttachmentHelpers.ImageValidationResult.Valid("jpg"), AttachmentHelpers.validateImageFile(motionPhotoJpg))

        // Valid JPEG with WhatsApp JFXX\0WA trailer after EOI (missing from the 64KB marker allowlist)
        val whatsAppTrailer = byteArrayOf(
            0xFF.toByte(), 0xE0.toByte(), 0x00, 0x12,
            'J'.code.toByte(), 'F'.code.toByte(), 'X'.code.toByte(), 'X'.code.toByte(), 0x00,
            'W'.code.toByte(), 'A'.code.toByte(),
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00
        )
        val minimalMainScan = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(),
            0xFF.toByte(), 0xE0.toByte(), 0x00, 0x04, 0x00, 0x00,
            0xFF.toByte(), 0xDA.toByte(), 0x00, 0x03, 0x01,
            0x12, 0xFF.toByte(), 0x00, 0xD9.toByte(), // stuffed FF 00 D9 must NOT be treated as EOI
            0xFF.toByte(), 0xD0.toByte(),             // RST0 restart marker must NOT stop scan
            0x34, 0x56,
            0xFF.toByte(), 0xD9.toByte()              // real EOI
        )
        val whatsAppJpg = writeTempBytes("whatsapp.jpg", minimalMainScan + whatsAppTrailer)
        assertEquals(AttachmentHelpers.ImageValidationResult.Valid("jpg"), AttachmentHelpers.validateImageFile(whatsAppJpg))

        // Valid JPEG with >64KB opaque trailer after EOI (e.g. fast-start Motion Photo MP4 mdat tail)
        val largeOpaqueTrailer = ByteArray(70 * 1024) { 0x42 }
        val largeTrailerJpg = writeTempBytes("large_trailer.jpg", minimalMainScan + largeOpaqueTrailer)
        assertEquals(AttachmentHelpers.ImageValidationResult.Valid("jpg"), AttachmentHelpers.validateImageFile(largeTrailerJpg))

        // Valid JPEG with >256 trailing zero bytes after a genuine EOI
        val zeroTailAfterEoiJpg = writeTempBytes("zero_after_eoi.jpg", minimalMainScan + ByteArray(512))
        assertEquals(AttachmentHelpers.ImageValidationResult.Valid("jpg"), AttachmentHelpers.validateImageFile(zeroTailAfterEoiJpg))

        // Progressive JPEG with two SOS scans and WhatsApp trailer
        val progressiveJpg = writeTempBytes(
            "progressive.jpg",
            byteArrayOf(
                0xFF.toByte(), 0xD8.toByte(),
                0xFF.toByte(), 0xDA.toByte(), 0x00, 0x03, 0x01, 0x11, 0x22,
                0xFF.toByte(), 0xDA.toByte(), 0x00, 0x03, 0x02, 0x33, 0x44,
                0xFF.toByte(), 0xD9.toByte()
            ) + whatsAppTrailer
        )
        assertEquals(AttachmentHelpers.ImageValidationResult.Valid("jpg"), AttachmentHelpers.validateImageFile(progressiveJpg))

        // Truncated JPEG containing an embedded EXIF APP1 thumbnail (with thumbnail's own FF D9)
        // must still be rejected because the main scan never reaches EOI.
        val exifWithThumb = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01, 0x02, 0xFF.toByte(), 0xD9.toByte())
        val app1Len = exifWithThumb.size + 2
        val truncWithThumb = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(),
            0xFF.toByte(), 0xE1.toByte(), ((app1Len ushr 8) and 0xFF).toByte(), (app1Len and 0xFF).toByte()
        ) + exifWithThumb + byteArrayOf(
            0xFF.toByte(), 0xDA.toByte(), 0x00, 0x03, 0x01,
            0x12, 0xFF.toByte(), 0x00, 0xD9.toByte(), 0x34, 0x56
        )
        assertTrue(AttachmentHelpers.validateImageFile(writeTempBytes("trunc_thumb.jpg", truncWithThumb)) is AttachmentHelpers.ImageValidationResult.Invalid)
    }

    @Test
    fun testValidateImageFile_pngGifWebpBmpAndHeic() {
        val okPng = writeTempBytes("ok.png", makeMinimalPng())
        assertEquals(AttachmentHelpers.ImageValidationResult.Valid("png"), AttachmentHelpers.validateImageFile(okPng))

        val truncPng = writeTempBytes("trunc.png", makeMinimalPng().copyOfRange(0, 30))
        assertTrue(AttachmentHelpers.validateImageFile(truncPng) is AttachmentHelpers.ImageValidationResult.Invalid)

        val zeroPng = writeTempBytes("zero.png", makeMinimalPng() + ByteArray(128))
        assertTrue(AttachmentHelpers.validateImageFile(zeroPng) is AttachmentHelpers.ImageValidationResult.Invalid)

        val okGif = writeTempBytes("ok.gif", "GIF89a1234567;".toByteArray(Charsets.ISO_8859_1))
        assertEquals(AttachmentHelpers.ImageValidationResult.Valid("gif"), AttachmentHelpers.validateImageFile(okGif))

        val truncGif = writeTempBytes("trunc.gif", "GIF89a12345678".toByteArray(Charsets.ISO_8859_1))
        assertTrue(AttachmentHelpers.validateImageFile(truncGif) is AttachmentHelpers.ImageValidationResult.Invalid)

        val okWebpBytes = byteArrayOf(
            'R'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 'F'.code.toByte(),
            12, 0, 0, 0,
            'W'.code.toByte(), 'E'.code.toByte(), 'B'.code.toByte(), 'P'.code.toByte()
        ) + ByteArray(8)
        assertEquals(
            AttachmentHelpers.ImageValidationResult.Valid("webp"),
            AttachmentHelpers.validateImageFile(writeTempBytes("ok.webp", okWebpBytes))
        )
        val truncWebpBytes = okWebpBytes.copyOfRange(0, 14)
        assertTrue(
            AttachmentHelpers.validateImageFile(writeTempBytes("trunc.webp", truncWebpBytes))
                is AttachmentHelpers.ImageValidationResult.Invalid
        )

        val okBmpBytes = ByteArray(24).apply {
            this[0] = 'B'.code.toByte()
            this[1] = 'M'.code.toByte()
            this[2] = 24
        }
        assertEquals(
            AttachmentHelpers.ImageValidationResult.Valid("bmp"),
            AttachmentHelpers.validateImageFile(writeTempBytes("ok.bmp", okBmpBytes))
        )
        val truncBmpBytes = okBmpBytes.copyOfRange(0, 16)
        assertTrue(
            AttachmentHelpers.validateImageFile(writeTempBytes("trunc.bmp", truncBmpBytes))
                is AttachmentHelpers.ImageValidationResult.Invalid
        )

        val ftyp = makeBmffBox("ftyp", 8).apply {
            "heic".toByteArray(Charsets.US_ASCII).copyInto(this, 8)
        }
        val mdat = makeBmffBox("mdat", 16)
        assertEquals(
            AttachmentHelpers.ImageValidationResult.Valid("heic"),
            AttachmentHelpers.validateImageFile(writeTempBytes("ok.heic", ftyp + mdat))
        )
        val truncHeic = (ftyp + mdat).copyOfRange(0, ftyp.size + 10)
        assertTrue(
            AttachmentHelpers.validateImageFile(writeTempBytes("trunc.heic", truncHeic))
                is AttachmentHelpers.ImageValidationResult.Invalid
        )
    }

    @Test
    fun testCopyStreamToTempFile_handlesZeroReadsAndRejectsTruncationOrOversize() {
        val payload = "hello world".toByteArray(Charsets.UTF_8)
        var step = 0
        val flakyStream = object : InputStream() {
            override fun read(): Int = throw UnsupportedOperationException()
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                return when (step++) {
                    0 -> 0
                    1 -> {
                        payload.copyInto(b, off, 0, 5)
                        5
                    }
                    2 -> 0
                    3 -> {
                        payload.copyInto(b, off, 5, payload.size)
                        payload.size - 5
                    }
                    else -> -1
                }
            }
        }
        val okTemp = File(tempFolder.root, "ok.tmp")
        val copied = AttachmentHelpers.copyStreamToTempFile(
            inputStream = flakyStream,
            tempFile = okTemp,
            isImage = false,
            expectedLength = payload.size.toLong()
        )
        assertEquals(payload.size.toLong(), copied)
        assertEquals("hello world", okTemp.readText(Charsets.UTF_8))

        val shortTemp = File(tempFolder.root, "short.tmp")
        try {
            AttachmentHelpers.copyStreamToTempFile(
                inputStream = ByteArrayInputStream(payload),
                tempFile = shortTemp,
                isImage = true,
                expectedLength = (payload.size + 100).toLong()
            )
            fail("Expected incomplete stream failure")
        } catch (_: IllegalStateException) {
            assertFalse(shortTemp.exists())
        }

        val emptyImgTemp = File(tempFolder.root, "empty_img.tmp")
        try {
            AttachmentHelpers.copyStreamToTempFile(
                inputStream = ByteArrayInputStream(ByteArray(0)),
                tempFile = emptyImgTemp,
                isImage = true
            )
            fail("Expected empty image failure")
        } catch (_: IllegalStateException) {
            assertFalse(emptyImgTemp.exists())
        }

        val emptyFileTemp = File(tempFolder.root, "empty_file.tmp")
        assertEquals(
            0L,
            AttachmentHelpers.copyStreamToTempFile(
                inputStream = ByteArrayInputStream(ByteArray(0)),
                tempFile = emptyFileTemp,
                isImage = false
            )
        )
        assertTrue(emptyFileTemp.exists())

        val oversizeTemp = File(tempFolder.root, "oversize.tmp")
        try {
            AttachmentHelpers.copyStreamToTempFile(
                inputStream = ByteArrayInputStream(ByteArray(64)),
                tempFile = oversizeTemp,
                isImage = false,
                maxBytes = 16L
            )
            fail("Expected oversize failure")
        } catch (_: IllegalStateException) {
            assertFalse(oversizeTemp.exists())
        }
    }

    @Test
    fun testCommitTempFile_movesAndVerifiesSize() {
        val temp = File(tempFolder.root, "staging.tmp")
        val target = File(tempFolder.root, "final.png")
        val content = makeMinimalPng()
        temp.writeBytes(content)
        AttachmentHelpers.commitTempFile(temp, target, content.size.toLong())
        assertFalse(temp.exists())
        assertTrue(target.exists())
        assertEquals(content.size.toLong(), target.length())
    }

    @Test
    fun testValidateImageFile_rejectsUnrecognizedHeader() {
        val fake = writeTempBytes("fake.jpg", "not actually an image payload".toByteArray(Charsets.UTF_8))
        assertTrue(AttachmentHelpers.validateImageFile(fake) is AttachmentHelpers.ImageValidationResult.Invalid)
    }

    @Test
    fun testDetectAndValidate_tiffAndSvg() {
        val tiffLe = writeTempBytes("ok.tif", byteArrayOf('I'.code.toByte(), 'I'.code.toByte(), 0x2A, 0x00, 0x08, 0x00, 0x00, 0x00))
        assertEquals("tiff", AttachmentHelpers.detectImageExtension(tiffLe.readBytes()))
        assertEquals(AttachmentHelpers.ImageValidationResult.Valid("tiff"), AttachmentHelpers.validateImageFile(tiffLe))

        val svgXml = writeTempBytes(
            "icon.svg",
            "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<!-- comment -->\n<svg xmlns=\"http://www.w3.org/2000/svg\"></svg>".toByteArray(Charsets.UTF_8)
        )
        assertEquals(AttachmentHelpers.ImageValidationResult.Valid("svg"), AttachmentHelpers.validateImageFile(svgXml))
    }

    @Test
    fun testFormatLlmPromptWithAttachments_expandsMultipleItemsExplicitly() {
        val raw = AttachmentHelpers.formatAttachmentsPrompt(
            text = "Compare all of these",
            imagePaths = listOf("/home/attachments/a.png", "/home/attachments/b.jpg"),
            filePaths = listOf("/home/attachments/spec.pdf")
        )
        val expanded = AttachmentHelpers.formatLlmPromptWithAttachments(raw)
        assertTrue(expanded.startsWith("Compare all of these\n\nAttached files (3 total)"))
        assertTrue(expanded.contains("1. Image: \"/home/attachments/a.png\""))
        assertTrue(expanded.contains("2. Image: \"/home/attachments/b.jpg\""))
        assertTrue(expanded.contains("3. File: \"/home/attachments/spec.pdf\""))
        assertTrue(expanded.contains("view_file"))

        // Plain prompts without markers stay untouched
        assertEquals("Hello world", AttachmentHelpers.formatLlmPromptWithAttachments("Hello world"))
    }

    @Test
    fun testCliImageFormatHelpers() {
        assertTrue(AttachmentHelpers.isCliNativeImageExtension("png"))
        assertTrue(AttachmentHelpers.isCliNativeImageExtension("JPG"))
        assertTrue(AttachmentHelpers.isCliNativeImageExtension(".webp"))
        assertFalse(AttachmentHelpers.isCliNativeImageExtension("heic"))
        assertFalse(AttachmentHelpers.isCliNativeImageExtension("avif"))
        assertTrue(AttachmentHelpers.shouldTranscodeImageToJpeg("heic"))
        assertTrue(AttachmentHelpers.shouldTranscodeImageToJpeg("heif"))
        assertTrue(AttachmentHelpers.shouldTranscodeImageToJpeg("avif"))
        assertFalse(AttachmentHelpers.shouldTranscodeImageToJpeg("png"))
    }

    @Test
    fun testFormatFileSizeAndMiddleEllipsize() {
        assertEquals("0 B", AttachmentHelpers.formatFileSize(0L))
        assertEquals("512 B", AttachmentHelpers.formatFileSize(512L))
        assertEquals("1.5 KB", AttachmentHelpers.formatFileSize(1536L))
        assertEquals("200 KB", AttachmentHelpers.formatFileSize(200L * 1024L))
        assertEquals("2.5 MB", AttachmentHelpers.formatFileSize((2.5 * 1024 * 1024).toLong()))
        assertEquals("", AttachmentHelpers.formatFileSize(-1L))

        assertEquals("short.kt", AttachmentHelpers.middleEllipsizeFileName("short.kt", maxLength = 24))
        val ellipsized = AttachmentHelpers.middleEllipsizeFileName("very_long_architecture_document_v2.pdf", maxLength = 22)
        assertTrue(ellipsized.endsWith(".pdf"))
        assertTrue(ellipsized.contains("…"))
        assertTrue(ellipsized.length <= 22)
    }

    @Test
    fun testValidateImageFile_pngWithVendorTrailerAfterIend() {
        val trailer = byteArrayOf(
            0x00, 0xC2.toByte(), 0xA4.toByte(), 0x0E,
            0x00, 0x00, 0x20, 0x4C,
            0xEA.toByte(), 0x00, 0x00, 0x00,
            0xC2.toByte(), 0xA4.toByte(), 0x0E, 0x00
        )
        val pngWithTrailer = writeTempBytes("vendor_trailer.png", makeMinimalPng() + trailer)
        assertEquals(
            AttachmentHelpers.ImageValidationResult.Valid("png"),
            AttachmentHelpers.validateImageFile(pngWithTrailer)
        )

        val pngWithTrailerAndZeros = writeTempBytes("vendor_trailer_zeros.png", makeMinimalPng() + trailer + ByteArray(64))
        assertEquals(
            AttachmentHelpers.ImageValidationResult.Valid("png"),
            AttachmentHelpers.validateImageFile(pngWithTrailerAndZeros)
        )

        // Bad IEND CRC must still be rejected
        val badCrcPngBytes = makeMinimalPng().copyOf().apply {
            this[lastIndex] = 0x00
        }
        val badCrcRes = AttachmentHelpers.validateImageFile(writeTempBytes("bad_crc.png", badCrcPngBytes))
        assertTrue(badCrcRes is AttachmentHelpers.ImageValidationResult.Invalid)
        assertEquals("png", (badCrcRes as AttachmentHelpers.ImageValidationResult.Invalid).detectedExt)
        assertTrue(badCrcRes.reason.contains("bad-IEND-crc"))

        // Truncated PNG (>=45 bytes) reports detectedExt and structural reason
        val partialIdat = byteArrayOf(
            0x00, 0x00, 0x00, 0x20,
            'I'.code.toByte(), 'D'.code.toByte(), 'A'.code.toByte(), 'T'.code.toByte(),
            0x01, 0x02, 0x03, 0x04
        )
        val truncPng = makeMinimalPng().copyOfRange(0, 33) + partialIdat
        val truncRes = AttachmentHelpers.validateImageFile(writeTempBytes("trunc_diag.png", truncPng))
        assertTrue(truncRes is AttachmentHelpers.ImageValidationResult.Invalid)
        assertEquals("png", (truncRes as AttachmentHelpers.ImageValidationResult.Invalid).detectedExt)
        assertTrue("Expected trunc-chunk diagnostic, got: ${truncRes.reason}", truncRes.reason.contains("trunc-chunk"))
    }

    @Test
    fun testValidateImageFile_jpegDiagnosticsIncludeScanStopReason() {
        val truncJpg = writeTempBytes(
            "trunc_sos.jpg",
            byteArrayOf(
                0xFF.toByte(), 0xD8.toByte(),
                0xFF.toByte(), 0xE1.toByte(), 0x00, 0x04, 0x00, 0x00,
                0xFF.toByte(), 0xDA.toByte(), 0x00, 0x03, 0x01,
                0x12, 0x34, 0x56
            ) + ByteArray(20)
        )
        val res = AttachmentHelpers.validateImageFile(truncJpg)
        assertTrue(res is AttachmentHelpers.ImageValidationResult.Invalid)
        val invalid = res as AttachmentHelpers.ImageValidationResult.Invalid
        assertEquals("jpg", invalid.detectedExt)
        assertTrue("Expected eof-in-sos diagnostic, got: ${invalid.reason}", invalid.reason.contains("eof-in-sos"))
    }

    @Test
    fun testExtractPickerMediaId_andRecoverablePartialError() {
        assertEquals(
            "26103",
            AttachmentHelpers.extractPickerMediaId("content://media/picker/0/com.android.providers.media.photopicker/media/26103")
        )
        assertEquals(
            "4137",
            AttachmentHelpers.extractPickerMediaId("content://media/picker/0/com.android.providers.media.photopicker/media/4137?param=1")
        )
        assertNull(AttachmentHelpers.extractPickerMediaId("content://media/external/images/media/26103"))
        assertNull(AttachmentHelpers.extractPickerMediaId("content://media/picker/0/com.android.providers.media.photopicker/media/abc"))
        assertNull(AttachmentHelpers.extractPickerMediaId("content://com.android.providers.media.documents/document/image%3A26103"))

        assertTrue(AttachmentHelpers.isRecoverablePartialError(android.graphics.ImageDecoder.DecodeException.SOURCE_INCOMPLETE))
        assertFalse(AttachmentHelpers.isRecoverablePartialError(android.graphics.ImageDecoder.DecodeException.SOURCE_MALFORMED_DATA))
        assertFalse(AttachmentHelpers.isRecoverablePartialError(android.graphics.ImageDecoder.DecodeException.SOURCE_EXCEPTION))
    }
}
