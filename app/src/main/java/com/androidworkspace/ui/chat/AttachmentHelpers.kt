package com.androidworkspace.ui.chat

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.net.Uri
import android.provider.OpenableColumns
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

    fun extensionFromMimeType(mimeType: String?, defaultExt: String = "jpg"): String {
        val clean = mimeType?.trim()?.lowercase(Locale.US).orEmpty()
        return when {
            clean.contains("png") -> "png"
            clean.contains("webp") -> "webp"
            clean.contains("gif") -> "gif"
            clean.contains("heic") -> "heic"
            clean.contains("heif") -> "heif"
            clean.contains("avif") -> "avif"
            clean.contains("bmp") -> "bmp"
            clean.contains("jpeg") || clean.contains("jpg") -> "jpg"
            clean == "application/pdf" -> "pdf"
            clean == "application/json" -> "json"
            clean == "text/plain" -> "txt"
            clean == "text/markdown" -> "md"
            clean == "text/csv" -> "csv"
            clean == "text/html" -> "html"
            clean == "text/xml" || clean == "application/xml" -> "xml"
            clean == "application/zip" -> "zip"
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
                val ext = detectImageExtension(header) ?: return ImageValidationResult.Valid(null)
                when (ext) {
                    "jpg" -> validateJpegTail(raf, fileLen)
                    "png" -> validatePngTail(raf, fileLen)
                    "gif" -> validateGifTail(raf, fileLen)
                    "webp" -> validateWebpContainer(header, fileLen)
                    "bmp" -> validateBmpHeader(header, fileLen)
                    "heic", "heif", "avif" -> validateBmffBoxes(raf, fileLen, ext)
                    else -> ImageValidationResult.Valid(ext)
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

    private fun validateJpegTail(raf: RandomAccessFile, fileLen: Long): ImageValidationResult {
        if (fileLen < 4L) {
            return ImageValidationResult.Invalid("JPEG is too short ($fileLen bytes)")
        }
        val tail = readTailBytes(raf, fileLen, TAIL_SCAN_BYTES)
        val lastNonZero = lastNonZeroIndex(tail)
        val trailingZeros = if (lastNonZero >= 0) (tail.size - 1) - lastNonZero else tail.size
        if (trailingZeros >= MAX_JPEG_TRAILING_ZEROS) {
            return ImageValidationResult.Invalid("JPEG appears zero-padded ($trailingZeros trailing zero bytes)")
        }
        val endsWithEoi = lastNonZero >= 1 &&
            tail[lastNonZero - 1] == 0xFF.toByte() &&
            tail[lastNonZero] == 0xD9.toByte()
        if (endsWithEoi || containsAsciiMarker(tail, JPEG_TRAILER_MARKERS)) {
            return ImageValidationResult.Valid("jpg")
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

    fun copyUriToAttachmentFile(
        context: Context,
        uri: Uri,
        isImage: Boolean,
        attachmentsDir: File = File(context.filesDir, "home/attachments"),
        maxBytes: Long = MAX_ATTACHMENT_FILE_BYTES
    ): String {
        if (!attachmentsDir.exists()) {
            attachmentsDir.mkdirs()
        }
        val resolver = context.contentResolver
        val mimeType = runCatching { resolver.getType(uri) }.getOrNull()
        val displayName = queryDisplayName(context, uri)
        val queriedSize = querySize(context, uri)
        if (queriedSize > maxBytes) {
            throw IllegalStateException("File exceeds ${maxBytes / (1024 * 1024)} MB limit")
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
            // Alternate between openAssetFileDescriptor and openInputStream across retries to
            // bypass transient MediaProvider/PhotoPicker descriptor quirks.
            val preferOpenInputStream = attempt == 1
            var afd: AssetFileDescriptor? = null
            var afdOwnedByStream = false
            try {
                val inputStream: InputStream
                val afdLength: Long
                if (preferOpenInputStream) {
                    afdLength = -1L
                    inputStream = resolver.openInputStream(uri)
                        ?: throw IllegalStateException("Unable to open selected attachment")
                } else {
                    afd = runCatching { resolver.openAssetFileDescriptor(uri, "r") }.getOrNull()
                    afdLength = afd?.length ?: -1L
                    if (afdLength > maxBytes) {
                        throw IllegalStateException("File exceeds ${maxBytes / (1024 * 1024)} MB limit")
                    }
                    val created = afd?.createInputStream()
                    if (created != null) {
                        afdOwnedByStream = true
                        inputStream = created
                    } else {
                        runCatching { afd?.close() }
                        afd = null
                        inputStream = resolver.openInputStream(uri)
                            ?: throw IllegalStateException("Unable to open selected attachment")
                    }
                }

                val expectedLength = when {
                    afdLength > 0L -> afdLength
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

                val detectedExt = if (isImage) {
                    when (val validation = validateImageFile(tempFile)) {
                        is ImageValidationResult.Valid -> validation.detectedExt
                        is ImageValidationResult.Invalid -> {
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
                val targetFile = resolveUniqueAttachmentFile(
                    attachmentsDir = attachmentsDir,
                    isImage = isImage,
                    displayName = displayName,
                    mimeType = effectiveMimeType
                )
                commitTempFile(tempFile, targetFile, copiedBytes)
                return targetFile.absolutePath
            } catch (e: IllegalStateException) {
                tempFile.delete()
                if (e.message?.startsWith("File exceeds ") == true) {
                    throw e
                }
                lastError = e
            } catch (e: Exception) {
                tempFile.delete()
                lastError = e
            } finally {
                if (!afdOwnedByStream) {
                    runCatching { afd?.close() }
                }
            }
        }
        throw lastError ?: IllegalStateException("Unable to copy selected attachment")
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
