package com.androidworkspace.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AttachmentHelpersTest {

    @Test
    fun testExtensionFromMimeType() {
        assertEquals("png", AttachmentHelpers.extensionFromMimeType("image/png"))
        assertEquals("webp", AttachmentHelpers.extensionFromMimeType("image/webp"))
        assertEquals("gif", AttachmentHelpers.extensionFromMimeType("image/gif"))
        assertEquals("heic", AttachmentHelpers.extensionFromMimeType("image/heic"))
        assertEquals("jpg", AttachmentHelpers.extensionFromMimeType("image/jpeg"))
        assertEquals("jpg", AttachmentHelpers.extensionFromMimeType(null))
        assertEquals("pdf", AttachmentHelpers.extensionFromMimeType("application/pdf", defaultExt = ""))
        assertEquals("json", AttachmentHelpers.extensionFromMimeType("application/json", defaultExt = ""))
        assertEquals("txt", AttachmentHelpers.extensionFromMimeType("text/plain", defaultExt = ""))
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
}
