package com.androidworkspace.runtime

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Manages GitHub Copilot CLI credentials stored inside `$COPILOT_HOME` (`$HOME/.copilot`)
 * within the Alpine rootfs.
 *
 * Supports both:
 * 1. GitHub OAuth device sign-in performed via `copilot login` (writes CLI session files).
 * 2. Fine-grained GitHub PAT (`COPILOT_GITHUB_TOKEN`) saved securely to `token.json` (0600).
 */
class CopilotAuthManager(private val context: Context) {

    fun getConfigDir(): File {
        val alpineDir = AlpineManager.getInstance(context).alpineDir
        return File(alpineDir, RELATIVE_CONFIG_DIR)
    }

    fun getTokenFile(): File = File(getConfigDir(), TOKEN_FILE_NAME)

    fun hasCredentials(): Boolean = hasCredentials(getConfigDir())

    fun getMaskedPreview(): String? = getMaskedPreview(getConfigDir())

    fun readToken(): String? = readToken(getTokenFile())

    fun saveToken(token: String): Result<Unit> = saveToken(getTokenFile(), token)

    fun clearAuth(): Result<Unit> = clearAuth(getConfigDir())

    fun verifySavedCredentials(): Result<Unit> {
        if (!hasCredentials()) {
            return Result.failure(IllegalStateException("Copilot credentials were not found after saving."))
        }
        val copilotInstall = CopilotInstallManager.getInstance(context)
        if (!copilotInstall.isInstalled()) {
            return Result.success(Unit)
        }
        return runCatching {
            copilotInstall.ensureBinaryHealthy()
            val alpineManager = AlpineManager.getInstance(context)
            alpineManager.ensureRootfsConfigured()
            val fullCmd = ProotRunner.buildProotArgs(
                context = context,
                alpineDir = alpineManager.alpineDir,
                command = listOf(copilotInstall.getGuestBinaryPath(), "--version"),
                workingDir = "/root"
            )
            val prootEnv = ProotRunner.getProotEnvironment(context, alpineManager.alpineDir)
            val pb = ProcessBuilder(fullCmd)
            pb.directory(ProotRunner.getProotTmpDir(context))
            val env = pb.environment()
            EnvironmentBootstrapper(context).clearedVars.forEach { env.remove(it) }
            env.remove("LD_LIBRARY_PATH")
            for ((k, v) in prootEnv) env[k] = v
            env["COPILOT_HOME"] = "/root/.copilot"
            env["COPILOT_AUTO_UPDATE"] = "false"
            readToken()?.let { token ->
                env["COPILOT_GITHUB_TOKEN"] = token
                env["GH_TOKEN"] = token
            }
            pb.redirectErrorStream(true)
            val proc = pb.start()
            runCatching { proc.outputStream.close() }
            val finished = proc.waitFor(12L, java.util.concurrent.TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                error("Timed out verifying GitHub Copilot CLI")
            }
            if (proc.exitValue() != 0) {
                error("GitHub Copilot verification failed (exit ${proc.exitValue()})")
            }
            Unit
        }
    }

    /**
     * Snapshot timestamp of auth-related files in `$COPILOT_HOME` for detecting OAuth login completion.
     */
    fun getAuthSnapshotTimestamp(): Long = getAuthSnapshotTimestamp(getConfigDir())

    companion object {
        const val RELATIVE_CONFIG_DIR = "root/.copilot"
        const val TOKEN_FILE_NAME = "token.json"
        const val RELATIVE_TOKEN_PATH = "$RELATIVE_CONFIG_DIR/$TOKEN_FILE_NAME"
        private const val MIN_TOKEN_LENGTH = 10
        private const val MAX_TOKEN_LENGTH = 512
        private val lock = Any()

        private val CLI_AUTH_FILE_NAMES = setOf(
            "config.json",
            "hosts.json",
            "oauth.json",
            "credentials.json",
            "auth.json"
        )

        fun normalizeAndValidateToken(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.length < MIN_TOKEN_LENGTH || trimmed.length > MAX_TOKEN_LENGTH) return null
            if (trimmed.any { it == '\n' || it == '\r' || it == '\u0000' || it.isISOControl() || it.isWhitespace() }) {
                return null
            }
            return trimmed
        }

        fun getAuthSnapshotTimestamp(configDir: File): Long = synchronized(lock) {
            if (!configDir.exists() || !configDir.isDirectory) return 0L
            var maxMtime = 0L
            for (name in CLI_AUTH_FILE_NAMES + TOKEN_FILE_NAME) {
                val f = File(configDir, name)
                if (f.exists() && f.isFile) {
                    val m = f.lastModified()
                    if (m > maxMtime) maxMtime = m
                }
            }
            maxMtime
        }

        fun hasCredentials(configDir: File): Boolean = synchronized(lock) {
            if (readTokenLocked(File(configDir, TOKEN_FILE_NAME)) != null) return true
            if (!configDir.exists() || !configDir.isDirectory) return false
            for (name in CLI_AUTH_FILE_NAMES) {
                val file = File(configDir, name)
                if (!file.exists() || !file.isFile) continue
                val text = runCatching { file.readText(Charsets.UTF_8).trim() }.getOrNull().orEmpty()
                if (text.isEmpty()) continue
                if (looksLikeAuthenticatedJson(text)) return true
            }
            false
        }

        fun getMaskedPreview(configDir: File): String? = synchronized(lock) {
            val token = readTokenLocked(File(configDir, TOKEN_FILE_NAME))
            if (token != null) return OpenCodeAuthManager.maskSecret(token)
            if (!configDir.exists() || !configDir.isDirectory) return null
            for (name in CLI_AUTH_FILE_NAMES) {
                val file = File(configDir, name)
                if (!file.exists() || !file.isFile) continue
                val text = runCatching { file.readText(Charsets.UTF_8).trim() }.getOrNull().orEmpty()
                if (text.isNotEmpty() && looksLikeAuthenticatedJson(text)) {
                    val login = extractUsernameFromConfig(text)
                    return if (!login.isNullOrBlank()) "GitHub (@$login)" else "GitHub OAuth"
                }
            }
            null
        }

        fun readToken(tokenFile: File): String? = synchronized(lock) {
            readTokenLocked(tokenFile)
        }

        private fun readTokenLocked(tokenFile: File): String? {
            if (!tokenFile.exists() || !tokenFile.isFile) return null
            val text = runCatching { tokenFile.readText(Charsets.UTF_8).trim() }.getOrNull().orEmpty()
            if (text.isEmpty()) return null
            val json = runCatching { JSONObject(text) }.getOrNull() ?: return null
            val token = json.optString("token", "").trim()
            return if (token.isEmpty() || token.equals("null", ignoreCase = true)) null else token
        }

        fun saveToken(tokenFile: File, rawToken: String): Result<Unit> {
            val validToken = normalizeAndValidateToken(rawToken)
                ?: return Result.failure(
                    IllegalArgumentException(
                        "Enter a valid GitHub token ($MIN_TOKEN_LENGTH–$MAX_TOKEN_LENGTH chars, no spaces)."
                    )
                )
            return synchronized(lock) {
                runCatching {
                    val parent = tokenFile.parentFile
                        ?: throw IllegalStateException("Token file has no parent directory")
                    if (!parent.exists() && !parent.mkdirs()) {
                        throw IllegalStateException("Failed to create Copilot config directory")
                    }
                    applyOwnerOnlyDirPermissions(parent)
                    val root = JSONObject().apply {
                        put("token", validToken)
                        put("updated_at", System.currentTimeMillis())
                    }
                    val tmpFile = File(parent, "${tokenFile.name}.tmp.${System.nanoTime()}")
                    try {
                        tmpFile.writeText(root.toString(2) + "\n", Charsets.UTF_8)
                        applyOwnerOnlyPermissions(tmpFile)
                        try {
                            Files.move(
                                tmpFile.toPath(),
                                tokenFile.toPath(),
                                StandardCopyOption.REPLACE_EXISTING,
                                StandardCopyOption.ATOMIC_MOVE
                            )
                        } catch (_: AtomicMoveNotSupportedException) {
                            Files.move(
                                tmpFile.toPath(),
                                tokenFile.toPath(),
                                StandardCopyOption.REPLACE_EXISTING
                            )
                        }
                        applyOwnerOnlyPermissions(tokenFile)
                    } finally {
                        if (tmpFile.exists()) tmpFile.delete()
                    }
                }
            }
        }

        fun clearAuth(configDir: File): Result<Unit> = synchronized(lock) {
            runCatching {
                val tokenFile = File(configDir, TOKEN_FILE_NAME)
                if (tokenFile.exists()) tokenFile.delete()
                for (name in CLI_AUTH_FILE_NAMES) {
                    val file = File(configDir, name)
                    if (file.exists() && file.isFile) {
                        val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
                        if (name == "hosts.json" || name == "oauth.json" || name == "credentials.json" ||
                            looksLikeAuthenticatedJson(text)
                        ) {
                            file.delete()
                        }
                    }
                }
                Unit
            }
        }

        internal fun looksLikeAuthenticatedJson(jsonText: String): Boolean {
            val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return false
            val directTokenKeys = listOf("oauth_token", "access_token", "token", "copilot_token", "last_logged_in_user")
            for (k in directTokenKeys) {
                val v = root.opt(k)
                if (v is String && v.isNotBlank() && !v.equals("null", ignoreCase = true)) return true
                if (v is JSONObject && v.length() > 0) return true
            }
            val loggedInUsers = root.optJSONArray("logged_in_users")
            if (loggedInUsers != null && loggedInUsers.length() > 0) return true
            // hosts.json shape: { "github.com": { "oauth_token": "...", "user": "..." } }
            val keys = root.keys()
            while (keys.hasNext()) {
                val hostKey = keys.next()
                val obj = root.optJSONObject(hostKey) ?: continue
                if (obj.optString("oauth_token", "").isNotBlank() ||
                    obj.optString("token", "").isNotBlank() ||
                    obj.optString("access_token", "").isNotBlank()
                ) {
                    return true
                }
            }
            return false
        }

        private fun extractUsernameFromConfig(jsonText: String): String? {
            val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
            root.optJSONObject("last_logged_in_user")?.optString("login", "")?.takeIf { it.isNotBlank() }?.let { return it }
            root.optJSONArray("logged_in_users")?.optJSONObject(0)?.optString("login", "")?.takeIf { it.isNotBlank() }?.let { return it }
            val keys = root.keys()
            while (keys.hasNext()) {
                val obj = root.optJSONObject(keys.next()) ?: continue
                obj.optString("user", "").takeIf { it.isNotBlank() }?.let { return it }
                obj.optString("login", "").takeIf { it.isNotBlank() }?.let { return it }
            }
            return null
        }

        private fun applyOwnerOnlyDirPermissions(dir: File) {
            dir.setReadable(false, false)
            dir.setReadable(true, true)
            dir.setWritable(false, false)
            dir.setWritable(true, true)
            dir.setExecutable(false, false)
            dir.setExecutable(true, true)
        }

        private fun applyOwnerOnlyPermissions(file: File) {
            file.setReadable(false, false)
            file.setReadable(true, true)
            file.setWritable(false, false)
            file.setWritable(true, true)
            file.setExecutable(false, false)
        }
    }
}
