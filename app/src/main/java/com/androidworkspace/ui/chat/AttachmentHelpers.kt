package com.androidworkspace.ui.chat

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.androidworkspace.service.ChatLogger
import com.androidworkspace.service.LogLevel
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.Locale
import java.util.UUID

object AttachmentHelpers {
    const val MAX_ATTACHED_IMAGES = 10
    const val MAX_ATTACHED_FILES = 10
    const val MAX_ATTACHMENT_FILE_BYTES = 50L * 1024L * 1024L
    private const val MAX_STEM_LENGTH = 60
    private const val COPY_BUFFER_BYTES = 32 * 1024
    private const val MAX_COPY_ATTEMPTS = 3
    private const val TAIL_SCAN_BYTES = 64 * 1024
    private const val MAX_NORMAL_TRAILING_ZEROS = 16
    private const val MAX_JPEG_TRAILING_ZEROS = 256
    private const val MAX_BMFF_BOXES = 1024
    private val RETRY_BACKOFF_MS = longArrayOf(0L, 150L, 350L)

    private val PNG_SIGNATURE = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    )
    private val PNG_IEND_CHUNK = byteArrayOf(
        0x00, 0x00, 0x00, 0x00,
        0x49, 0x45, 0x4E, 0x44,
        0xAE.toByte(), 0x42, 0x60, 0x82.toByte()
    )
    private val JPEG_TRAILER_MARKERS = listOf(
        "ftyp", "SEFT", "SEFH", "moov", "udta", "meta", "XMP", "GCamera", "MotionPhoto"
    )

    sealed class ImageValidationResult {
        data class Valid(val detectedExt: String? = null) : ImageValidationResult()
        data class Invalid(val reason: String) : ImageValidationResult()
    }

    private val INTERNAL_FILE_PREFIX_REGEX = Regex("""^attached_file_\d+_[a-f0-9]+_(.+)$""", RegexOption.IGNORE_CASE)
    private val UNSAFE_NAME_CHARS_REGEX = Regex("""[^A-Za-z0-9._-]+""")
    private val MULTI_UNDERSCORE_REGEX = Regex("""_+""")
    private val ATTACHED_IMAGE_LINE_REGEX = Regex("""!\[(?:Attached Image|Image)\]\(([^)]+)\)""")
    private val ATTACHED_FILE_LINE_REGEX = Regex("""\[Attached File(?::\s*[^\]]+)?\]\(([^)]+)\)""")
    private val CLI_NATIVE_IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp", "tiff", "tif", "svg")
    private val TRANSCODE_TO_JPEG_EXTENSIONS = setOf("heic", "heif", "avif")

    fun isCliNativeImageExtension(ext: String?): Boolean {
        val clean = ext?.trim()?.trimStart('.')?.lowercase(Locale.US).orEmpty()
        return clean in CLI_NATIVE_IMAGE_EXTENSIONS
    }

    fun shouldTranscodeImageToJpeg(ext: String?): Boolean {
        val clean = ext?.trim()?.trimStart('.')?.lowercase(Locale.US).orEmpty()
        return clean in TRANSCODE_TO_JPEG_EXTENSIONS
    }

    fun extensionFromMimeType(mimeType: String?, defaultExt: String = "jpg"): String {
        val baseMime = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.US).orEmpty()
        return when {
            baseMime.contains("png") -> "png"
            baseMime.contains("webp") -> "webp"
            baseMime.contains("gif") -> "gif"
            baseMime.contains("heic") -> "heic"
            baseMime.contains("heif") -> "heif"
            baseMime.contains("avif") -> "avif"
            baseMime.contains("bmp") -> "bmp"
            baseMime.contains("tiff") -> "tiff"
            baseMime.contains("svg") -> "svg"
            baseMime.contains("jpeg") || baseMime.contains("jpg") -> "jpg"
            baseMime == "application/pdf" -> "pdf"
            baseMime == "application/json" -> "json"
            baseMime == "text/plain" -> "txt"
            baseMime == "text/markdown" || baseMime == "text/x-markdown" -> "md"
            baseMime == "text/csv" -> "csv"
            baseMime == "text/html" -> "html"
            baseMime == "text/xml" || baseMime == "application/xml" -> "xml"
            baseMime == "application/zip" || baseMime == "application/x-zip-compressed" -> "zip"
            baseMime == "text/x-kotlin" || baseMime == "application/x-kotlin" -> "kt"
            baseMime == "text/x-python" -> "py"
            baseMime == "text/javascript" || baseMime == "application/javascript" -> "js"
            baseMime == "application/typescript" || baseMime == "text/typescript" -> "ts"
            baseMime == "text/yaml" || baseMime == "application/x-yaml" -> "yaml"
            else -> defaultExt
        }
    }

    fun sanitizeAttachmentFileName(
        rawName: String?,
        fallbackStem: String = "file",
        fallbackExt: String = ""
    ): String {
        val base = rawName
            ?.substringAfterLast('/')
            ?.substringAfterLast('\\')
            ?.trim()
            .orEmpty()
        val replaced = UNSAFE_NAME_CHARS_REGEX.replace(base, "_")
            .replace(MULTI_UNDERSCORE_REGEX, "_")
            .trim('_', '.')

        val cleanFallbackExt = fallbackExt.trim().trimStart('.').lowercase(Locale.US)
            .filter { it.isLetterOrDigit() }
            .take(12)

        if (replaced.isEmpty()) {
            return if (cleanFallbackExt.isNotEmpty()) "$fallbackStem.$cleanFallbackExt" else fallbackStem
        }

        val dotIdx = replaced.lastIndexOf('.')
        val rawStem: String
        val rawExt: String
        if (dotIdx > 0 && dotIdx < replaced.length - 1) {
            rawStem = replaced.substring(0, dotIdx).trim('_', '.')
            rawExt = replaced.substring(dotIdx + 1).lowercase(Locale.US)
                .filter { it.isLetterOrDigit() }
                .take(12)
        } else {
            rawStem = replaced.trim('_', '.')
            rawExt = cleanFallbackExt
        }

        val safeStem = rawStem.ifEmpty { fallbackStem }.take(MAX_STEM_LENGTH).trimEnd('_', '.')
            .ifEmpty { fallbackStem }
        return if (rawExt.isNotEmpty()) "$safeStem.$rawExt" else safeStem
    }

    fun resolveUniqueAttachmentFile(
        attachmentsDir: File,
        isImage: Boolean,
        displayName: String? = null,
        mimeType: String? = null,
        timestampMs: Long = System.currentTimeMillis(),
        uniqueSuffix: String = UUID.randomUUID().toString().replace("-", "").take(8)
    ): File {
        val safeSuffix = uniqueSuffix.lowercase(Locale.US).filter { it.isLetterOrDigit() }.ifEmpty { "0" }
        return if (isImage) {
            val ext = extensionFromMimeType(mimeType, defaultExt = "jpg")
            File(attachmentsDir, "attached_img_${timestampMs}_${safeSuffix}.$ext")
        } else {
            val fallbackExt = extensionFromMimeType(mimeType, defaultExt = "")
            val safeName = sanitizeAttachmentFileName(
                rawName = displayName,
                fallbackStem = "file",
                fallbackExt = fallbackExt
            )
            File(attachmentsDir, "attached_file_${timestampMs}_${safeSuffix}_$safeName")
        }
    }

    fun mergeAttachments(
        existing: List<String>,
        incoming: List<String>,
        maxCount: Int
    ): List<String> {
        if (maxCount <= 0) return emptyList()
        val result = ArrayList<String>(minOf(existing.size + incoming.size, maxCount))
        val seen = HashSet<String>()
        for (path in existing) {
            val clean = path.trim()
            if (clean.isNotEmpty() && seen.add(clean)) {
                result.add(clean)
                if (result.size >= maxCount) return result
            }
        }
        for (path in incoming) {
            val clean = path.trim()
            if (clean.isNotEmpty() && seen.add(clean)) {
                result.add(clean)
                if (result.size >= maxCount) return result
            }
        }
        return result
    }

    fun formatAttachmentDisplayName(
        rawPath: String,
        index: Int = 0,
        totalCount: Int = 1,
        isImage: Boolean = false
    ): String {
        val cleanPath = rawPath.removePrefix("file://").trim()
        val name = File(cleanPath).name
        if (isImage) {
            val isTempName = name.isBlank() ||
                name.startsWith("attached_img_", ignoreCase = true) ||
                name.startsWith("tmp_", ignoreCase = true)
            return if (isTempName) {
                if (totalCount > 1) "Image ${index + 1}" else "Image"
            } else {
                name
            }
        }
        val stripped = INTERNAL_FILE_PREFIX_REGEX.matchEntire(name)?.groupValues?.getOrNull(1)
        return stripped?.takeIf { it.isNotBlank() }
            ?: name.takeIf { it.isNotBlank() }
            ?: if (totalCount > 1) "File ${index + 1}" else "File"
    }

    fun formatAttachmentsPrompt(
        text: String,
        imagePaths: List<String> = emptyList(),
        filePaths: List<String> = emptyList(),
        audioPath: String? = null
    ): String {
        val trimmed = text.trim()
        val parts = mutableListOf<String>()
        if (trimmed.isNotEmpty()) {
            parts.add(trimmed)
        }
        for (path in imagePaths.asSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct()) {
            if (!trimmed.contains(path)) {
                parts.add("![Attached Image]($path)")
            }
        }
        for (path in filePaths.asSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct()) {
            if (!trimmed.contains(path)) {
                parts.add("[Attached File]($path)")
            }
        }
        val cleanAudio = audioPath?.trim().orEmpty()
        if (cleanAudio.isNotEmpty() && !trimmed.contains(cleanAudio)) {
            parts.add("[Attached audio: $cleanAudio]")
        }
        return parts.joinToString("\n")
    }

    fun extractAttachmentPaths(rawPrompt: String): Pair<List<String>, List<String>> {
        val imagePaths = ATTACHED_IMAGE_LINE_REGEX.findAll(rawPrompt)
            .map { it.groupValues[1].trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()
        val filePaths = ATTACHED_FILE_LINE_REGEX.findAll(rawPrompt)
            .map { it.groupValues[1].trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()
        return imagePaths to filePaths
    }

    /**
     * Expands embedded attachment markers into an explicit multi-file instruction block
     * for text-only CLI transports (`stream-json`, `opencode`, `codex`) so the agent reliably
     * inspects every attached image and file using its file-reading tool (`view_file`).
     * Keeps the original prompt text intact for UI rendering and history persistence.
     */
    fun formatLlmPromptWithAttachments(rawPrompt: String): String {
        val (imagePaths, filePaths) = extractAttachmentPaths(rawPrompt)
        if (imagePaths.isEmpty() && filePaths.isEmpty()) {
            return rawPrompt
        }

        val cleanText = rawPrompt
            .replace(ATTACHED_IMAGE_LINE_REGEX, "")
            .replace(ATTACHED_FILE_LINE_REGEX, "")
            .trim()

        val sb = StringBuilder()
        if (cleanText.isNotEmpty()) {
            sb.append(cleanText).append("\n\n")
        }
        val total = imagePaths.size + filePaths.size
        sb.append("Attached ")
        sb.append(if (total == 1) "file" else "files ($total total)")
        sb.append(" — inspect ")
        sb.append(if (total == 1) "it" else "every item below")
        sb.append(" using your file-reading tool (e.g. view_file) before answering:\n")
        var idx = 1
        for (path in imagePaths) {
            sb.append(idx++).append(". Image: \"").append(path).append("\"\n")
        }
        for (path in filePaths) {
            sb.append(idx++).append(". File: \"").append(path).append("\"\n")
        }
        return sb.toString().trimEnd()
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes < 0L) return ""
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> {
                val kb = bytes / 1024.0
                if (kb >= 100.0) String.format(Locale.US, "%.0f KB", kb)
                else String.format(Locale.US, "%.1f KB", kb)
            }
            bytes < 1024L * 1024L * 1024L -> {
                String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
            }
            else -> {
                String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
            }
        }
    }

    fun middleEllipsizeFileName(name: String, maxLength: Int = 26): String {
        val clean = name.trim()
        if (clean.length <= maxLength || maxLength < 10) return clean
        val dotIdx = clean.lastIndexOf('.')
        val hasExt = dotIdx > 0 && dotIdx < clean.length - 1 && (clean.length - dotIdx) <= 10
        val ext = if (hasExt) clean.substring(dotIdx) else ""
        val stem = if (hasExt) clean.substring(0, dotIdx) else clean
        val availableForStem = (maxLength - ext.length - 1).coerceAtLeast(4)
        val keepStart = (availableForStem * 2) / 3
        val keepEnd = (availableForStem - keepStart).coerceAtLeast(1)
        return if (stem.length <= keepStart + keepEnd) {
            clean
        } else {
            stem.take(keepStart) + "…" + stem.takeLast(keepEnd) + ext
        }
    }

    fun deleteAttachmentFilesQuietly(paths: Collection<String>) {
        for (raw in paths) {
            val clean = raw.removePrefix("file://").trim()
            if (clean.isNotEmpty()) {
                runCatching { File(clean).delete() }
            }
        }
    }

    fun detectImageExtension(header: ByteArray): String? {
        if (header.size >= 3 &&
            header[0] == 0xFF.toByte() &&
            header[1] == 0xD8.toByte() &&
            header[2] == 0xFF.toByte()
        ) {
            return "jpg"
        }
        if (header.size >= PNG_SIGNATURE.size &&
            PNG_SIGNATURE.indices.all { header[it] == PNG_SIGNATURE[it] }
        ) {
            return "png"
        }
        if (header.size >= 6 &&
            header[0] == 'G'.code.toByte() &&
            header[1] == 'I'.code.toByte() &&
            header[2] == 'F'.code.toByte() &&
            header[3] == '8'.code.toByte() &&
            (header[4] == '7'.code.toByte() || header[4] == '9'.code.toByte()) &&
            header[5] == 'a'.code.toByte()
        ) {
            return "gif"
        }
        if (header.size >= 12 &&
            header[0] == 'R'.code.toByte() &&
            header[1] == 'I'.code.toByte() &&
            header[2] == 'F'.code.toByte() &&
            header[3] == 'F'.code.toByte() &&
            header[8] == 'W'.code.toByte() &&
            header[9] == 'E'.code.toByte() &&
            header[10] == 'B'.code.toByte() &&
            header[11] == 'P'.code.toByte()
        ) {
            return "webp"
        }
        if (header.size >= 2 &&
            header[0] == 'B'.code.toByte() &&
            header[1] == 'M'.code.toByte()
        ) {
            return "bmp"
        }
        if (header.size >= 4 &&
            ((header[0] == 'I'.code.toByte() && header[1] == 'I'.code.toByte() && header[2] == 0x2A.toByte() && header[3] == 0x00.toByte()) ||
                (header[0] == 'M'.code.toByte() && header[1] == 'M'.code.toByte() && header[2] == 0x00.toByte() && header[3] == 0x2A.toByte()))
        ) {
            return "tiff"
        }
        if (header.size >= 12 &&
            header[4] == 'f'.code.toByte() &&
            header[5] == 't'.code.toByte() &&
            header[6] == 'y'.code.toByte() &&
            header[7] == 'p'.code.toByte()
        ) {
            val brand = String(header, 8, 4, Charsets.US_ASCII).lowercase(Locale.US)
            return when (brand) {
                "heic", "heix", "hevc", "hevx" -> "heic"
                "mif1", "msf1", "heif" -> "heif"
                "avif", "avis" -> "avif"
                else -> null
            }
        }
        val textPeek = String(header, 0, header.size, Charsets.UTF_8).trimStart('\uFEFF', ' ', '\t', '\r', '\n').lowercase(Locale.US)
        if (textPeek.startsWith("<svg") || (textPeek.startsWith("<?xml") && textPeek.contains("<svg"))) {
            return "svg"
        }
        return null
    }

    fun validateImageFile(file: File): ImageValidationResult {
        if (!file.exists() || !file.isFile) {
            return ImageValidationResult.Invalid("file does not exist")
        }
        val fileLen = file.length()
        if (fileLen <= 0L) {
            return ImageValidationResult.Invalid("image file is empty")
        }
        return try {
            RandomAccessFile(file, "r").use { raf ->
                val headerLen = minOf(fileLen, 32L).toInt()
                val header = ByteArray(headerLen)
                raf.readFully(header)
                var ext = detectImageExtension(header)
                if (ext == null) {
                    // Check a larger text prefix for SVG documents with XML prologs/comments
                    val peekLen = minOf(fileLen, 512L).toInt()
                    val peek = ByteArray(peekLen)
                    raf.seek(0L)
                    raf.readFully(peek)
                    ext = detectImageExtension(peek)
                }
                val resolvedExt = ext
                    ?: return ImageValidationResult.Invalid("unrecognized image format")
                when (resolvedExt) {
                    "jpg" -> validateJpegTail(raf, fileLen)
                    "png" -> validatePngTail(raf, fileLen)
                    "gif" -> validateGifTail(raf, fileLen)
                    "webp" -> validateWebpContainer(header, fileLen)
                    "bmp" -> validateBmpHeader(header, fileLen)
                    "tiff" -> if (fileLen >= 8L) ImageValidationResult.Valid("tiff") else ImageValidationResult.Invalid("truncated tiff")
                    "svg" -> ImageValidationResult.Valid("svg")
                    "heic", "heif", "avif" -> validateBmffBoxes(raf, fileLen, resolvedExt)
                    else -> ImageValidationResult.Valid(resolvedExt)
                }
            }
        } catch (e: Exception) {
            ImageValidationResult.Invalid("unable to validate image: ${e.message ?: "io error"}")
        }
    }

    private fun readTailBytes(raf: RandomAccessFile, fileLen: Long, maxBytes: Int): ByteArray {
        val tailLen = minOf(fileLen, maxBytes.toLong()).toInt()
        val tail = ByteArray(tailLen)
        raf.seek(fileLen - tailLen)
        raf.readFully(tail)
        return tail
    }

    private fun lastNonZeroIndex(bytes: ByteArray): Int {
        var i = bytes.size - 1
        while (i >= 0 && bytes[i] == 0.toByte()) {
            i--
        }
        return i
    }

    private fun containsAsciiMarker(bytes: ByteArray, markers: List<String>): Boolean {
        val text = String(bytes, Charsets.ISO_8859_1)
        return markers.any { text.contains(it) }
    }

    private class BufferedRafReader(
        private val raf: RandomAccessFile,
        private val fileLen: Long,
        bufferSize: Int = TAIL_SCAN_BYTES
    ) {
        private val buf = ByteArray(bufferSize)
        private var bufStart = 0L
        private var bufLen = 0
        var position: Long = 0L
            private set

        private fun ensureAvailable(pos: Long): Boolean {
            if (pos < 0L || pos >= fileLen) return false
            if (pos >= bufStart && pos < bufStart + bufLen) return true
            raf.seek(pos)
            val toRead = minOf(buf.size.toLong(), fileLen - pos).toInt()
            var total = 0
            while (total < toRead) {
                val r = raf.read(buf, total, toRead - total)
                if (r <= 0) break
                total += r
            }
            bufStart = pos
            bufLen = total
            return total > 0
        }

        fun seek(pos: Long) {
            position = pos
        }

        fun readByte(): Int {
            if (!ensureAvailable(position)) return -1
            val value = buf[(position - bufStart).toInt()].toInt() and 0xFF
            position++
            return value
        }

        fun skipToFf(): Boolean {
            while (position < fileLen) {
                if (!ensureAvailable(position)) return false
                var idx = (position - bufStart).toInt()
                val end = bufLen
                while (idx < end) {
                    if (buf[idx] == 0xFF.toByte()) {
                        position = bufStart + idx
                        return true
                    }
                    idx++
                }
                position = bufStart + end
            }
            return false
        }
    }

    /**
     * Walks JPEG marker segments from SOI (FF D8) per ITU-T T.81, skipping length-prefixed
     * metadata segments (including EXIF thumbnails) and entropy-coded scan data (with FF 00
     * byte-stuffing and RST0-RST7 handling), returning true iff a real EOI (FF D9) is reached
     * after at least one SOS (FF DA) scan. This safely accepts valid JPEGs with arbitrary
     * trailers after EOI (e.g. WhatsApp JFXX\0WA, Motion Photo MP4, Ultra HDR gainmaps, padding)
     * while still rejecting truncated images even if they embed an EXIF thumbnail.
     */
    internal fun hasCompleteJpegEoi(raf: RandomAccessFile, fileLen: Long): Boolean {
        if (fileLen < 4L) return false
        val reader = BufferedRafReader(raf, fileLen)
        if (reader.readByte() != 0xFF || reader.readByte() != 0xD8) return false
        var seenSos = false
        while (reader.position < fileLen) {
            if (!reader.skipToFf()) return false
            var b = reader.readByte()
            while (b == 0xFF) {
                b = reader.readByte()
            }
            if (b < 0) return false
            if (b == 0x00) continue
            if (b == 0xD9) return seenSos
            if (b == 0xD8 || b in 0xD0..0xD7 || b == 0x01) continue
            val lenHi = reader.readByte()
            val lenLo = reader.readByte()
            if (lenHi < 0 || lenLo < 0) return false
            val segLen = (lenHi shl 8) or lenLo
            if (segLen < 2) return false
            val nextPos = reader.position + (segLen - 2).toLong()
            if (nextPos > fileLen) return false
            reader.seek(nextPos)
            if (b == 0xDA) {
                seenSos = true
                while (reader.position < fileLen) {
                    if (!reader.skipToFf()) return false
                    val markerStart = reader.position
                    var nb = reader.readByte()
                    while (nb == 0xFF) {
                        nb = reader.readByte()
                    }
                    if (nb < 0) return false
                    if (nb == 0x00 || nb in 0xD0..0xD7) {
                        continue
                    }
                    reader.seek(markerStart)
                    break
                }
            }
        }
        return false
    }

    private fun validateJpegTail(raf: RandomAccessFile, fileLen: Long): ImageValidationResult {
        if (fileLen < 4L) {
            return ImageValidationResult.Invalid("JPEG is too short ($fileLen bytes)")
        }
        val tail = readTailBytes(raf, fileLen, TAIL_SCAN_BYTES)
        val lastNonZero = lastNonZeroIndex(tail)
        val trailingZeros = if (lastNonZero >= 0) (tail.size - 1) - lastNonZero else tail.size
        val endsWithEoi = lastNonZero >= 1 &&
            tail[lastNonZero - 1] == 0xFF.toByte() &&
            tail[lastNonZero] == 0xD9.toByte()
        if (trailingZeros < MAX_JPEG_TRAILING_ZEROS &&
            (endsWithEoi || containsAsciiMarker(tail, JPEG_TRAILER_MARKERS))
        ) {
            return ImageValidationResult.Valid("jpg")
        }
        // Fallback: structurally verify the JPEG marker stream for valid EOI followed by
        // vendor/app trailers (e.g. WhatsApp JFXX\0WA, large Motion Photo MP4s, Ultra HDR, padding).
        if (hasCompleteJpegEoi(raf, fileLen)) {
            return ImageValidationResult.Valid("jpg")
        }
        if (trailingZeros >= MAX_JPEG_TRAILING_ZEROS) {
            return ImageValidationResult.Invalid("JPEG appears zero-padded ($trailingZeros trailing zero bytes)")
        }
        return ImageValidationResult.Invalid("JPEG is truncated (missing FF D9 EOI marker)")
    }

    private fun validatePngTail(raf: RandomAccessFile, fileLen: Long): ImageValidationResult {
        if (fileLen < 45L) {
            return ImageValidationResult.Invalid("PNG is too short ($fileLen bytes)")
        }
        val tail = readTailBytes(raf, fileLen, minOf(fileLen, 4096L).toInt())
        val lastNonZero = lastNonZeroIndex(tail)
        val trailingZeros = if (lastNonZero >= 0) (tail.size - 1) - lastNonZero else tail.size
        if (trailingZeros > MAX_NORMAL_TRAILING_ZEROS) {
            return ImageValidationResult.Invalid("PNG appears zero-padded ($trailingZeros trailing zero bytes)")
        }
        val endExclusive = lastNonZero + 1
        if (endExclusive < PNG_IEND_CHUNK.size) {
            return ImageValidationResult.Invalid("PNG is truncated (missing IEND chunk)")
        }
        val start = endExclusive - PNG_IEND_CHUNK.size
        val hasIend = PNG_IEND_CHUNK.indices.all { tail[start + it] == PNG_IEND_CHUNK[it] }
        return if (hasIend) {
            ImageValidationResult.Valid("png")
        } else {
            ImageValidationResult.Invalid("PNG is truncated or corrupted (missing IEND chunk)")
        }
    }

    private fun validateGifTail(raf: RandomAccessFile, fileLen: Long): ImageValidationResult {
        if (fileLen < 14L) {
            return ImageValidationResult.Invalid("GIF is too short ($fileLen bytes)")
        }
        val tail = readTailBytes(raf, fileLen, minOf(fileLen, 4096L).toInt())
        val lastNonZero = lastNonZeroIndex(tail)
        val trailingZeros = if (lastNonZero >= 0) (tail.size - 1) - lastNonZero else tail.size
        if (trailingZeros > MAX_NORMAL_TRAILING_ZEROS) {
            return ImageValidationResult.Invalid("GIF appears zero-padded ($trailingZeros trailing zero bytes)")
        }
        return if (lastNonZero >= 0 && tail[lastNonZero] == 0x3B.toByte()) {
            ImageValidationResult.Valid("gif")
        } else {
            ImageValidationResult.Invalid("GIF is truncated (missing 0x3B trailer)")
        }
    }

    private fun validateWebpContainer(header: ByteArray, fileLen: Long): ImageValidationResult {
        if (header.size < 12 || fileLen < 12L) {
            return ImageValidationResult.Invalid("WebP header is truncated ($fileLen bytes)")
        }
        val riffSize = readUInt32LE(header, 4)
        val expectedMin = riffSize + 8L
        if (riffSize < 4L || fileLen < expectedMin) {
            return ImageValidationResult.Invalid("WebP is truncated (size=$fileLen, expected>=$expectedMin)")
        }
        return ImageValidationResult.Valid("webp")
    }

    private fun validateBmpHeader(header: ByteArray, fileLen: Long): ImageValidationResult {
        if (header.size < 14 || fileLen < 14L) {
            return ImageValidationResult.Invalid("BMP header is truncated ($fileLen bytes)")
        }
        val bmpSize = readUInt32LE(header, 2)
        if (bmpSize >= 14L && fileLen < bmpSize) {
            return ImageValidationResult.Invalid("BMP is truncated (size=$fileLen, expected>=$bmpSize)")
        }
        return ImageValidationResult.Valid("bmp")
    }

    private fun validateBmffBoxes(raf: RandomAccessFile, fileLen: Long, ext: String): ImageValidationResult {
        var pos = 0L
        var boxes = 0
        val sizeBuf = ByteArray(8)
        while (pos < fileLen && boxes < MAX_BMFF_BOXES) {
            if (fileLen - pos < 8L) {
                return ImageValidationResult.Invalid("${ext.uppercase(Locale.US)} box header is truncated at offset $pos")
            }
            raf.seek(pos)
            raf.readFully(sizeBuf, 0, 4)
            var boxSize = readUInt32BE(sizeBuf, 0)
            if (boxSize == 1L) {
                if (fileLen - pos < 16L) {
                    return ImageValidationResult.Invalid("${ext.uppercase(Locale.US)} extended box header is truncated at offset $pos")
                }
                raf.seek(pos + 8L)
                raf.readFully(sizeBuf, 0, 8)
                boxSize = readInt64BE(sizeBuf, 0)
                if (boxSize < 16L) {
                    return ImageValidationResult.Invalid("${ext.uppercase(Locale.US)} extended box size is invalid at offset $pos")
                }
            } else if (boxSize == 0L) {
                return ImageValidationResult.Valid(ext)
            } else if (boxSize < 8L) {
                return ImageValidationResult.Invalid("${ext.uppercase(Locale.US)} box size is invalid at offset $pos ($boxSize)")
            }
            if (pos > fileLen - boxSize) {
                return ImageValidationResult.Invalid("${ext.uppercase(Locale.US)} box at offset $pos exceeds file length ($fileLen)")
            }
            pos += boxSize
            boxes++
        }
        return ImageValidationResult.Valid(ext)
    }

    private fun readUInt32LE(buf: ByteArray, offset: Int): Long {
        return (buf[offset].toLong() and 0xFFL) or
            ((buf[offset + 1].toLong() and 0xFFL) shl 8) or
            ((buf[offset + 2].toLong() and 0xFFL) shl 16) or
            ((buf[offset + 3].toLong() and 0xFFL) shl 24)
    }

    private fun readUInt32BE(buf: ByteArray, offset: Int): Long {
        return ((buf[offset].toLong() and 0xFFL) shl 24) or
            ((buf[offset + 1].toLong() and 0xFFL) shl 16) or
            ((buf[offset + 2].toLong() and 0xFFL) shl 8) or
            (buf[offset + 3].toLong() and 0xFFL)
    }

    private fun readInt64BE(buf: ByteArray, offset: Int): Long {
        var result = 0L
        for (i in 0 until 8) {
            result = (result shl 8) or (buf[offset + i].toLong() and 0xFFL)
        }
        return result
    }

    internal fun copyStreamToTempFile(
        inputStream: InputStream,
        tempFile: File,
        isImage: Boolean,
        expectedLength: Long = -1L,
        maxBytes: Long = MAX_ATTACHMENT_FILE_BYTES
    ): Long {
        val copiedBytes = try {
            inputStream.use { input ->
                FileOutputStream(tempFile).use { fos ->
                    BufferedOutputStream(fos, COPY_BUFFER_BYTES).use { bos ->
                        val buffer = ByteArray(COPY_BUFFER_BYTES)
                        var total = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            if (read == 0) continue
                            total += read
                            if (total > maxBytes) {
                                throw IllegalStateException("File exceeds ${maxBytes / (1024 * 1024)} MB limit")
                            }
                            bos.write(buffer, 0, read)
                        }
                        bos.flush()
                        fos.flush()
                        runCatching { fos.fd.sync() }
                        total
                    }
                }
            }
        } catch (e: Exception) {
            tempFile.delete()
            throw e
        }

        val diskBytes = if (tempFile.exists()) tempFile.length() else -1L
        val invalidEmpty = isImage && diskBytes <= 0L
        val sizeMismatch = diskBytes != copiedBytes
        val incomplete = expectedLength > 0L && copiedBytes < expectedLength
        if (!tempFile.exists() || invalidEmpty || sizeMismatch || incomplete) {
            tempFile.delete()
            throw IllegalStateException(
                "Copied attachment is incomplete (copied=$copiedBytes, disk=$diskBytes, expected=$expectedLength)"
            )
        }
        return copiedBytes
    }

    internal fun commitTempFile(tempFile: File, targetFile: File, expectedBytes: Long) {
        if (!tempFile.renameTo(targetFile)) {
            try {
                tempFile.copyTo(targetFile, overwrite = true)
            } catch (e: Exception) {
                targetFile.delete()
                throw e
            } finally {
                tempFile.delete()
            }
        }
        if (!targetFile.exists() || targetFile.length() != expectedBytes) {
            val actual = if (targetFile.exists()) targetFile.length() else -1L
            targetFile.delete()
            throw IllegalStateException(
                "Committed attachment size mismatch (actual=$actual, expected=$expectedBytes)"
            )
        }
    }

    private fun readEdgeHex(file: File, edgeBytes: Int = 16): Pair<String, String> {
        return runCatching {
            val len = file.length()
            if (!file.exists() || len <= 0L) return "" to ""
            RandomAccessFile(file, "r").use { raf ->
                val headLen = minOf(len, edgeBytes.toLong()).toInt()
                val head = ByteArray(headLen)
                raf.readFully(head)
                val tailLen = minOf(len, edgeBytes.toLong()).toInt()
                val tail = ByteArray(tailLen)
                raf.seek(len - tailLen)
                raf.readFully(tail)
                val hex = { arr: ByteArray -> arr.joinToString("") { "%02x".format(it) } }
                hex(head) to hex(tail)
            }
        }.getOrDefault("" to "")
    }

    fun copyUriToAttachmentFile(
        context: Context,
        uri: Uri,
        isImage: Boolean,
        attachmentsDir: File = File(context.filesDir, "home/attachments"),
        maxBytes: Long = MAX_ATTACHMENT_FILE_BYTES
    ): String {
        val startNs = System.nanoTime()
        val logger = runCatching { ChatLogger.getInstance(context) }.getOrNull()
        val kind = if (isImage) "image" else "file"
        val dirCreated = if (!attachmentsDir.exists()) {
            attachmentsDir.mkdirs()
        } else {
            true
        }
        val resolver = context.contentResolver
        val mimeType = runCatching { resolver.getType(uri) }.getOrNull()
        val displayName = queryDisplayName(context, uri)
        val queriedSize = querySize(context, uri)
        logger?.logImageAttachment(
            action = "COPY_START ($kind)",
            details = "uri=$uri\ndisplayName=${displayName ?: "null"}\nmimeType=${mimeType ?: "null"}\nqueriedSize=$queriedSize\ndestDir=${attachmentsDir.absolutePath} (ready=$dirCreated)"
        )
        if (queriedSize > maxBytes) {
            val msg = "File exceeds ${maxBytes / (1024 * 1024)} MB limit"
            logger?.logImageAttachment("COPY_FAILED ($kind)", "uri=$uri\nreason=$msg (queriedSize=$queriedSize)", LogLevel.ERROR)
            throw IllegalStateException(msg)
        }

        var lastError: Exception? = null
        for (attempt in 0 until MAX_COPY_ATTEMPTS) {
            val backoffMs = RETRY_BACKOFF_MS.getOrElse(attempt) { 0L }
            if (backoffMs > 0L) {
                try {
                    Thread.sleep(backoffMs)
                } catch (ie: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw ie
                }
            }

            val tempFile = File(attachmentsDir, ".staging_${UUID.randomUUID().toString().replace("-", "").take(12)}.tmp")
            // Alternate between openAssetFileDescriptor and openFileDescriptor across retries to
            // bypass transient MediaProvider/PhotoPicker AssetFileDescriptor length quirks
            // (note: ContentResolver.openInputStream delegates to openAssetFileDescriptor on AOSP).
            val preferOpenFileDescriptor = attempt == 1
            var openMethod = "unknown"
            var afd: AssetFileDescriptor? = null
            var pfd: ParcelFileDescriptor? = null
            var fdOwnedByStream = false
            try {
                val inputStream: InputStream
                val fdLength: Long
                if (preferOpenFileDescriptor) {
                    pfd = runCatching { resolver.openFileDescriptor(uri, "r") }.getOrNull()
                    val statSize = pfd?.statSize ?: -1L
                    if (statSize > maxBytes) {
                        throw IllegalStateException("File exceeds ${maxBytes / (1024 * 1024)} MB limit")
                    }
                    if (pfd != null) {
                        openMethod = "ParcelFileDescriptor"
                        fdLength = statSize
                        fdOwnedByStream = true
                        inputStream = ParcelFileDescriptor.AutoCloseInputStream(pfd)
                    } else {
                        openMethod = "InputStream(fallbackFromPFD)"
                        fdLength = -1L
                        inputStream = resolver.openInputStream(uri)
                            ?: throw IllegalStateException("Unable to open selected attachment")
                    }
                } else {
                    afd = runCatching { resolver.openAssetFileDescriptor(uri, "r") }.getOrNull()
                    fdLength = afd?.length ?: -1L
                    if (fdLength > maxBytes) {
                        throw IllegalStateException("File exceeds ${maxBytes / (1024 * 1024)} MB limit")
                    }
                    val created = afd?.createInputStream()
                    if (created != null) {
                        openMethod = "AssetFileDescriptor"
                        fdOwnedByStream = true
                        inputStream = created
                    } else {
                        runCatching { afd?.close() }
                        afd = null
                        openMethod = "InputStream(fallbackFromAFD)"
                        inputStream = resolver.openInputStream(uri)
                            ?: throw IllegalStateException("Unable to open selected attachment")
                    }
                }

                // On the final attempt, if the descriptor itself did not report a concrete byte
                // length, avoid hard-failing solely on a potentially stale/pre-transcode
                // OpenableColumns.SIZE for images and let structural image validation decide.
                val expectedLength = when {
                    fdLength > 0L -> fdLength
                    isImage && attempt == MAX_COPY_ATTEMPTS - 1 -> -1L
                    queriedSize > 0L -> queriedSize
                    else -> -1L
                }
                val copiedBytes = copyStreamToTempFile(
                    inputStream = inputStream,
                    tempFile = tempFile,
                    isImage = isImage,
                    expectedLength = expectedLength,
                    maxBytes = maxBytes
                )
                logger?.logImageAttachment(
                    action = "COPY_ATTEMPT ${attempt + 1}/$MAX_COPY_ATTEMPTS ($kind)",
                    details = "method=$openMethod\nfdLength=$fdLength\nexpectedLength=$expectedLength\ncopiedBytes=$copiedBytes\ntempSize=${tempFile.length()}"
                )

                val detectedExt = if (isImage) {
                    when (val validation = validateImageFile(tempFile)) {
                        is ImageValidationResult.Valid -> {
                            logger?.logImageAttachment(
                                action = "VALIDATE_OK",
                                details = "detectedExt=${validation.detectedExt ?: "unknown"}, cliNative=${isCliNativeImageExtension(validation.detectedExt)}, transcode=${shouldTranscodeImageToJpeg(validation.detectedExt)}\nbytes=${tempFile.length()}\nname=${displayName ?: uri.lastPathSegment}"
                            )
                            validation.detectedExt
                        }
                        is ImageValidationResult.Invalid -> {
                            val (headHex, tailHex) = readEdgeHex(tempFile)
                            logger?.logImageAttachment(
                                action = "VALIDATE_FAIL",
                                details = "attempt=${attempt + 1}/$MAX_COPY_ATTEMPTS\nmethod=$openMethod\nreason=${validation.reason}\nbytes=${tempFile.length()}, expectedLength=$expectedLength, queriedSize=$queriedSize\nheadHex=$headHex\ntailHex=$tailHex\nmimeType=${mimeType ?: "null"}\nuri=$uri",
                                level = LogLevel.WARN
                            )
                            tempFile.delete()
                            throw IllegalStateException("Attached image appears incomplete or corrupted (${validation.reason})")
                        }
                    }
                } else {
                    null
                }

                val effectiveMimeType = if (isImage && !detectedExt.isNullOrBlank()) {
                    "image/$detectedExt"
                } else {
                    mimeType
                }
                val shouldTranscode = isImage && shouldTranscodeImageToJpeg(detectedExt)
                val finalMimeType = if (shouldTranscode) "image/jpeg" else effectiveMimeType
                val targetFile = resolveUniqueAttachmentFile(
                    attachmentsDir = attachmentsDir,
                    isImage = isImage,
                    displayName = displayName,
                    mimeType = finalMimeType
                )
                if (shouldTranscode) {
                    logger?.logImageAttachment(
                        action = "TRANSCODE_START",
                        details = "from=${detectedExt ?: "unknown"} (${tempFile.length()} bytes) -> ${targetFile.name}"
                    )
                    val transcoded = transcodeImageFileToJpeg(tempFile, targetFile)
                    if (transcoded) {
                        val srcBytes = tempFile.length()
                        tempFile.delete()
                        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
                        logger?.logImageAttachment(
                            action = "COPY_OK ($kind, transcoded)",
                            details = "path=${targetFile.absolutePath}\nfromExt=${detectedExt ?: "unknown"} ($srcBytes B) -> jpeg (${targetFile.length()} B)\nexists=${targetFile.exists()}, canRead=${targetFile.canRead()}\nattempts=${attempt + 1}, elapsedMs=$elapsedMs"
                        )
                        return targetFile.absolutePath
                    }
                    logger?.logImageAttachment(
                        action = "TRANSCODE_FALLBACK",
                        details = "Platform decoder failed for $detectedExt (${tempFile.length()} bytes); keeping original container",
                        level = LogLevel.WARN
                    )
                    // Fallback to keeping original validated container if platform decoder unavailable
                    val fallbackTarget = resolveUniqueAttachmentFile(
                        attachmentsDir = attachmentsDir,
                        isImage = true,
                        displayName = displayName,
                        mimeType = effectiveMimeType
                    )
                    commitTempFile(tempFile, fallbackTarget, copiedBytes)
                    val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
                    logger?.logImageAttachment(
                        action = "COPY_OK ($kind, original)",
                        details = "path=${fallbackTarget.absolutePath}\nbytes=${fallbackTarget.length()}, exists=${fallbackTarget.exists()}, canRead=${fallbackTarget.canRead()}\nattempts=${attempt + 1}, elapsedMs=$elapsedMs"
                    )
                    return fallbackTarget.absolutePath
                }
                commitTempFile(tempFile, targetFile, copiedBytes)
                val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
                logger?.logImageAttachment(
                    action = "COPY_OK ($kind)",
                    details = "path=${targetFile.absolutePath}\nbytes=${targetFile.length()}, exists=${targetFile.exists()}, canRead=${targetFile.canRead()}\next=${detectedExt ?: "n/a"}, attempts=${attempt + 1}, elapsedMs=$elapsedMs"
                )
                return targetFile.absolutePath
            } catch (e: IllegalStateException) {
                tempFile.delete()
                if (e.message?.startsWith("File exceeds ") == true) {
                    logger?.logImageAttachment("COPY_FAILED ($kind)", "uri=$uri\nreason=${e.message}", LogLevel.ERROR)
                    throw e
                }
                logger?.logImageAttachment(
                    action = "RETRY_FAIL ${attempt + 1}/$MAX_COPY_ATTEMPTS ($kind)",
                    details = "method=$openMethod\nerror=${e.javaClass.simpleName}: ${e.message}\nuri=$uri",
                    level = LogLevel.WARN
                )
                lastError = e
            } catch (e: Exception) {
                tempFile.delete()
                logger?.logImageAttachment(
                    action = "RETRY_FAIL ${attempt + 1}/$MAX_COPY_ATTEMPTS ($kind)",
                    details = "method=$openMethod\nerror=${e.javaClass.simpleName}: ${e.message}\nuri=$uri",
                    level = LogLevel.WARN
                )
                lastError = e
            } finally {
                if (!fdOwnedByStream) {
                    runCatching { afd?.close() }
                    runCatching { pfd?.close() }
                }
            }
        }
        val finalErr = lastError ?: IllegalStateException("Unable to copy selected attachment")
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        logger?.logImageAttachment(
            action = "COPY_FAILED ($kind)",
            details = "uri=$uri\ndisplayName=${displayName ?: "null"}\nattempts=$MAX_COPY_ATTEMPTS\nelapsedMs=$elapsedMs\nerror=${finalErr.javaClass.simpleName}: ${finalErr.message}",
            level = LogLevel.ERROR
        )
        throw finalErr
    }

    private fun transcodeImageFileToJpeg(sourceFile: File, targetFile: File): Boolean {
        val decoded: Bitmap = try {
            val source = ImageDecoder.createSource(sourceFile)
            ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } catch (_: Throwable) {
            try {
                BitmapFactory.decodeFile(sourceFile.absolutePath)
            } catch (_: Throwable) {
                null
            }
        } ?: return false
        return try {
            val success = FileOutputStream(targetFile).use { fos ->
                BufferedOutputStream(fos, COPY_BUFFER_BYTES).use { bos ->
                    val ok = decoded.compress(Bitmap.CompressFormat.JPEG, 92, bos)
                    bos.flush()
                    fos.flush()
                    runCatching { fos.fd.sync() }
                    ok && targetFile.exists() && targetFile.length() > 0L
                }
            }
            if (!success) {
                targetFile.delete()
            }
            success
        } catch (_: Throwable) {
            targetFile.delete()
            false
        } finally {
            decoded.recycle()
        }
    }

    private fun querySize(context: Context, uri: Uri): Long {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx) else -1L
                } else {
                    -1L
                }
            } ?: -1L
        }.getOrDefault(-1L)
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull()
    }
}
