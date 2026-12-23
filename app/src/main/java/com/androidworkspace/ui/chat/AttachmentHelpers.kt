package com.androidworkspace.ui.chat

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

object AttachmentHelpers {
    const val MAX_ATTACHED_IMAGES = 10
    const val MAX_ATTACHED_FILES = 10
    const val MAX_ATTACHMENT_FILE_BYTES = 50L * 1024L * 1024L
    private const val MAX_STEM_LENGTH = 60
    private const val COPY_BUFFER_BYTES = 32 * 1024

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
        val targetFile = resolveUniqueAttachmentFile(
            attachmentsDir = attachmentsDir,
            isImage = isImage,
            displayName = displayName,
            mimeType = mimeType
        )
        val tempFile = File(attachmentsDir, "${targetFile.name}.tmp")
        val afd = runCatching { resolver.openAssetFileDescriptor(uri, "r") }.getOrNull()
        val expectedLength = afd?.length ?: -1L
        if (expectedLength > maxBytes) {
            runCatching { afd?.close() }
            throw IllegalStateException("File exceeds ${maxBytes / (1024 * 1024)} MB limit")
        }

        val copiedBytes = try {
            val inputStream = afd?.createInputStream()
                ?: resolver.openInputStream(uri)
                ?: throw IllegalStateException("Unable to open selected attachment")
            inputStream.use { input ->
                FileOutputStream(tempFile).use { fos ->
                    BufferedOutputStream(fos, COPY_BUFFER_BYTES).use { bos ->
                        val buffer = ByteArray(COPY_BUFFER_BYTES)
                        var total = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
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
        } finally {
            runCatching { afd?.close() }
        }

        val invalidEmpty = isImage && tempFile.length() == 0L
        val incomplete = expectedLength > 0L && copiedBytes < expectedLength
        if (!tempFile.exists() || invalidEmpty || incomplete) {
            tempFile.delete()
            throw IllegalStateException("Copied attachment is incomplete (copied=$copiedBytes, expected=$expectedLength)")
        }
        if (!tempFile.renameTo(targetFile)) {
            try {
                tempFile.copyTo(targetFile, overwrite = true)
            } finally {
                tempFile.delete()
            }
        }
        return targetFile.absolutePath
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
