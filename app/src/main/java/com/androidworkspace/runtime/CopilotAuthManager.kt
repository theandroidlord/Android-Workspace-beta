package com.androidworkspace.runtime

import android.content.Context
import com.androidworkspace.service.ChatLogger
import com.androidworkspace.service.LogLevel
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

    private val logger by lazy { ChatLogger.getInstance(context.applicationContext) }

    fun getConfigDir(): File {
        val alpineDir = AlpineManager.getInstance(context).alpineDir
        return File(alpineDir, RELATIVE_CONFIG_DIR)
    }

    fun getTokenFile(): File = File(getConfigDir(), TOKEN_FILE_NAME)

    fun hasCredentials(): Boolean = hasCredentials(getConfigDir())

    fun getMaskedPreview(): String? = getMaskedPreview(getConfigDir())

    fun readToken(): String? = readToken(getTokenFile())

    fun describeAuthStateForLog(): String = describeAuthStateForLog(getConfigDir())

    fun saveToken(token: String): Result<Unit> {
        val trimmed = token.trim()
        val prefix = trimmed.take(4).ifEmpty { "empty" }
        logger.logCopilot(
            "Saving GitHub Copilot token",
            "len=${trimmed.length}, prefix=$prefix..., target=${getTokenFile().absolutePath}"
        )
        val res = saveToken(getTokenFile(), token)
        res.onSuccess {
            logger.logCopilot(
                "Saved GitHub Copilot token to token.json",
                describeAuthStateForLog()
            )
        }.onFailure { err ->
            logger.logCopilot(
                "Failed saving GitHub Copilot token: ${err.message}",
                describeAuthStateForLog(),
                LogLevel.ERROR
            )
        }
        return res
    }

    fun clearAuth(): Result<Unit> {
        logger.logCopilot("Clearing GitHub Copilot auth", "before=${describeAuthStateForLog()}")
        val res = clearAuth(getConfigDir())
        res.onSuccess {
            logger.logCopilot("Cleared GitHub Copilot auth", "after=${describeAuthStateForLog()}")
        }.onFailure { err ->
            logger.logCopilot(
                "Failed clearing GitHub Copilot auth: ${err.message}",
                err.stackTraceToString(),
                LogLevel.ERROR
            )
        }
        return res
    }

    fun verifySavedCredentials(): Result<Unit> {
        val hasCreds = hasCredentials()
        val copilotInstall = CopilotInstallManager.getInstance(context)
        val isInstalled = copilotInstall.isInstalled()
        val hasPatToken = readToken() != null
        logger.logCopilot(
            "Verifying saved Copilot credentials",
            "hasCredentials=$hasCreds, isInstalled=$isInstalled, hasPatToken=$hasPatToken, ${describeAuthStateForLog()}"
        )
        if (!hasCreds) {
            logger.logCopilot(
                "Copilot verification aborted: no credentials found",
                describeAuthStateForLog(),
                LogLevel.ERROR
            )
            return Result.failure(IllegalStateException("Copilot credentials were not found after saving."))
        }
        if (!isInstalled) {
            logger.logCopilot(
                "Copilot CLI not installed yet; skipping binary verification",
                "Token/auth file saved successfully",
                LogLevel.WARN
            )
            return Result.success(Unit)
        }
        return runCatching {
            val startMs = System.currentTimeMillis()
            val alpineManager = AlpineManager.getInstance(context)
            alpineManager.ensureRootfsConfigured()
            val glibcReady = copilotInstall.ensureGlibcRuntime()
            val guestBin = copilotInstall.getGuestBinaryPath()
            val fullCmd = ProotRunner.buildProotArgs(
                context = context,
                alpineDir = alpineManager.alpineDir,
                command = listOf(guestBin, "--version"),
                workingDir = "/root",
                extraBinds = ProotRunner.copilotExtraBinds(context, alpineManager.alpineDir)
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
            logger.logCopilot(
                "Running Copilot CLI verification command",
                "guestBin=$guestBin, glibcReady=$glibcReady, cmd=${fullCmd.joinToString(" ")}"
            )
            pb.redirectErrorStream(true)
            val proc = pb.start()
            runCatching { proc.outputStream.close() }
            val outputBuilder = StringBuilder()
            val readerThread = Thread {
                runCatching {
                    proc.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (outputBuilder.length < 8192) {
                                outputBuilder.append(line).append('\n')
                            }
                        }
                    }
                }
            }.apply { isDaemon = true; start() }

            val finished = proc.waitFor(12L, java.util.concurrent.TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                runCatching { readerThread.join(500L) }
                val elapsed = System.currentTimeMillis() - startMs
                val captured = outputBuilder.toString().trim().ifEmpty { "(no output)" }
                logger.logCopilot(
                    "Timed out verifying GitHub Copilot CLI after ${elapsed}ms",
                    "output:\n$captured",
                    LogLevel.ERROR
                )
                runCatching {
                    kotlinx.coroutines.runBlocking {
                        kotlinx.coroutines.withTimeoutOrNull(20_000L) {
                            CopilotDiagnostics.logCrashDiagnostics(
                                context = context,
                                trigger = "CopilotAuthManager.verifySavedCredentials.timeout",
                                exitCode = -1,
                                extraContext = captured
                            )
                        }
                    }
                }
                error("Timed out verifying GitHub Copilot CLI")
            }
            runCatching { readerThread.join(1000L) }
            val exitCode = proc.exitValue()
            val elapsed = System.currentTimeMillis() - startMs
            val captured = outputBuilder.toString().trim().ifEmpty { "(no output)" }
            if (exitCode != 0) {
                logger.logCopilot(
                    "GitHub Copilot verification failed (exit=$exitCode, ${elapsed}ms)",
                    "output:\n$captured",
                    LogLevel.ERROR
                )
                runCatching {
                    kotlinx.coroutines.runBlocking {
                        kotlinx.coroutines.withTimeoutOrNull(20_000L) {
                            CopilotDiagnostics.logCrashDiagnostics(
                                context = context,
                                trigger = "CopilotAuthManager.verifySavedCredentials",
                                exitCode = exitCode,
                                extraContext = captured
                            )
                        }
                    }
                }
                error("GitHub Copilot verification failed (exit $exitCode)")
            }
            logger.logCopilot(
                "GitHub Copilot verification succeeded (${elapsed}ms)",
                "output: $captured"
            )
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

        fun describeAuthStateForLog(configDir: File): String = synchronized(lock) {
            if (!configDir.exists()) return "configDir=${configDir.absolutePath} (missing)"
            if (!configDir.isDirectory) return "configDir=${configDir.absolutePath} (not a directory)"
            val allFiles = configDir.listFiles()?.sortedBy { it.name }.orEmpty()
            if (allFiles.isEmpty()) return "configDir=${configDir.absolutePath} (empty)"
            val summary = allFiles.joinToString(", ") { f ->
                val isAuth = if (f.isFile && f.name in CLI_AUTH_FILE_NAMES) {
                    val txt = runCatching { f.readText(Charsets.UTF_8).trim() }.getOrNull().orEmpty()
                    ", authJson=${looksLikeAuthenticatedJson(txt)}"
                } else ""
                "${f.name}(size=${f.length()}, mtime=${f.lastModified()}$isAuth)"
            }
            "configDir=${configDir.absolutePath} files=[$summary]"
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
