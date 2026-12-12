package com.androidworkspace.runtime

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Manages GitHub Copilot CLI credentials stored in `$HOME/.copilot/token.json`
 * (or existing CLI OAuth state under `~/.copilot/` / `~/.config/gh/hosts.yml`).
 */
class CopilotAuthManager(private val context: Context) {

    fun getTokenFile(): File {
        val alpineDir = AlpineManager.getInstance(context).alpineDir
        return File(alpineDir, RELATIVE_TOKEN_PATH)
    }

    fun hasCredentials(): Boolean {
        if (readToken(getTokenFile()) != null) return true
        val alpineDir = AlpineManager.getInstance(context).alpineDir
        val copilotConfig = File(alpineDir, "root/.copilot/config.json")
        val ghHosts = File(alpineDir, "root/.config/gh/hosts.yml")
        return (copilotConfig.exists() && copilotConfig.length() > 2L) ||
            (ghHosts.exists() && ghHosts.length() > 2L)
    }

    fun getMaskedPreview(): String? {
        val token = readToken(getTokenFile())
        if (!token.isNullOrBlank()) return OpenCodeAuthManager.maskSecret(token)
        return if (hasCredentials()) "GitHub OAuth session" else null
    }

    fun saveToken(token: String): Result<Unit> = saveToken(getTokenFile(), token)

    fun readToken(): String? = readToken(getTokenFile())

    fun clearAuth(): Result<Unit> = clearAuth(getTokenFile())

    companion object {
        const val RELATIVE_TOKEN_PATH = "root/.copilot/token.json"
        private const val MIN_TOKEN_LENGTH = 8
        private const val MAX_TOKEN_LENGTH = 512
        private val lock = Any()

        fun normalizeAndValidateToken(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.length < MIN_TOKEN_LENGTH || trimmed.length > MAX_TOKEN_LENGTH) return null
            if (trimmed.any { it == '\n' || it == '\r' || it == '\u0000' || it.isISOControl() }) {
                return null
            }
            return trimmed
        }

        fun readToken(tokenFile: File): String? = synchronized(lock) {
            if (!tokenFile.exists() || !tokenFile.isFile) return null
            val text = runCatching { tokenFile.readText(Charsets.UTF_8).trim() }.getOrNull().orEmpty()
            if (text.isEmpty()) return null
            val json = runCatching { JSONObject(text) }.getOrNull() ?: return null
            json.optString("token", "").ifBlank { null }
        }

        fun saveToken(tokenFile: File, token: String): Result<Unit> {
            val validToken = normalizeAndValidateToken(token)
                ?: return Result.failure(
                    IllegalArgumentException("Invalid GitHub token. Must be $MIN_TOKEN_LENGTH–$MAX_TOKEN_LENGTH characters with no line breaks.")
                )
            return synchronized(lock) {
                runCatching {
                    val parent = tokenFile.parentFile ?: error("Token file has no parent")
                    if (!parent.exists() && !parent.mkdirs()) {
                        error("Failed to create Copilot auth directory")
                    }
                    parent.setReadable(false, false); parent.setReadable(true, true)
                    parent.setWritable(false, false); parent.setWritable(true, true)
                    parent.setExecutable(false, false); parent.setExecutable(true, true)

                    val root = JSONObject().apply { put("token", validToken) }
                    val tmp = File(parent, "${tokenFile.name}.tmp.${System.nanoTime()}")
                    try {
                        tmp.writeText(root.toString(2) + "\n", Charsets.UTF_8)
                        tmp.setReadable(false, false); tmp.setReadable(true, true)
                        tmp.setWritable(false, false); tmp.setWritable(true, true)
                        try {
                            Files.move(tmp.toPath(), tokenFile.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                        } catch (_: AtomicMoveNotSupportedException) {
                            Files.move(tmp.toPath(), tokenFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
                        }
                        tokenFile.setReadable(false, false); tokenFile.setReadable(true, true)
                        tokenFile.setWritable(false, false); tokenFile.setWritable(true, true)
                        Unit
                    } finally {
                        if (tmp.exists()) tmp.delete()
                    }
                    Unit
                }
            }
        }

        fun clearAuth(tokenFile: File): Result<Unit> = synchronized(lock) {
            runCatching {
                if (tokenFile.exists() && !tokenFile.delete()) {
                    error("Failed to remove Copilot token")
                }
            }
        }
    }
}
