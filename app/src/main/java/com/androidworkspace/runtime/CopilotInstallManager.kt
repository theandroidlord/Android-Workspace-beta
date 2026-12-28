package com.androidworkspace.runtime

import android.content.Context
import android.util.Log
import com.androidworkspace.service.AppSettings
import com.androidworkspace.service.ChatLogger
import com.androidworkspace.service.EngineType
import com.androidworkspace.service.LogLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Locale

sealed class CopilotInstallState {
    object NotInstalled : CopilotInstallState()
    data class Downloading(
        val progress: Float,
        val bytesDownloaded: Long,
        val totalBytes: Long,
        val phaseLabel: String
    ) : CopilotInstallState()
    data class Extracting(
        val progress: Float,
        val statusLabel: String
    ) : CopilotInstallState()
    data class Ready(
        val version: String,
        val binaryPath: String
    ) : CopilotInstallState()
    data class Error(
        val message: String
    ) : CopilotInstallState()
}

/**
 * Manages on-demand installation and lifecycle of the GitHub Copilot CLI
 * (`copilot-linuxmusl-arm64.tar.gz`) inside the Alpine Linux PRoot rootfs.
 */
class CopilotInstallManager private constructor(private val context: Context) {

    companion object {
        private const val TAG = "CopilotInstallManager"
        private const val RELEASES_LATEST_API_URL =
            "https://api.github.com/repos/github/copilot-cli/releases/latest"
        private const val ASSET_NAME = "copilot-linuxmusl-arm64.tar.gz"
        private const val FALLBACK_ASSET_NAME = "copilot-linux-arm64.tar.gz"
        private const val VERSION_FILE_NAME = ".copilot-version"
        private const val CONNECT_TIMEOUT_MS = 20_000
        private const val READ_TIMEOUT_MS = 60_000
        private const val MAX_REDIRECTS = 5
        private const val MAX_DOWNLOAD_BYTES = 512L * 1024L * 1024L
        private const val MAX_CHECKSUMS_BYTES = 1L * 1024L * 1024L

        private val ALLOWED_DOWNLOAD_HOSTS = setOf(
            "api.github.com",
            "github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com"
        )

        @Volatile
        private var INSTANCE: CopilotInstallManager? = null

        fun getInstance(context: Context): CopilotInstallManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: CopilotInstallManager(context.applicationContext).also { INSTANCE = it }
            }
        }

        internal fun isAllowedDownloadUrl(rawUrl: String): Boolean {
            val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
            if (!uri.scheme.equals("https", ignoreCase = true)) return false
            if (uri.userInfo != null) return false
            if (uri.port != -1 && uri.port != 443) return false
            val host = uri.host?.lowercase(Locale.ROOT) ?: return false
            return host in ALLOWED_DOWNLOAD_HOSTS
        }

        internal fun extractCopilotBinaryFromTarGz(
            archiveFile: File,
            destinationFile: File
        ): Boolean {
            if (!OpenCodeInstallManager.extractBinaryFromTarGz(
                    archive = archiveFile,
                    destination = destinationFile,
                    allowedBinaryNames = setOf("copilot", "copilot-linuxmusl-arm64", "copilot-linux-arm64")
                )
            ) {
                return false
            }
            return OpenCodeInstallManager.validateElfBinary(destinationFile)
        }
    }

    private data class ReleaseAssetSpec(
        val tag: String,
        val assetName: String,
        val downloadUrl: String,
        val expectedSha256: String?,
        val expectedSize: Long
    )

    private val logger = ChatLogger.getInstance(context)
    private val alpineManager = AlpineManager.getInstance(context)
    private val installMutex = Mutex()
    private val repairLock = Any()

    private val _installState = MutableStateFlow<CopilotInstallState>(CopilotInstallState.NotInstalled)
    val installState: StateFlow<CopilotInstallState> = _installState.asStateFlow()

    init {
        refreshStatusSync()
    }

    /**
     * Checks the installed standalone Copilot binary and repairs its `.gnu.hash` table
     * in-place if it matches the corrupted upstream `copilot-linuxmusl-arm64` layout.
     */
    fun ensureBinaryHealthy(): Boolean = synchronized(repairLock) {
        val bin = getHostBinaryFile()
        if (!bin.exists() || !bin.isFile || bin.length() == 0L) return false
        return runCatching {
            val repaired = CopilotGnuHashRepair.repairIfNeeded(bin)
            if (repaired) {
                Log.i(TAG, "Repaired corrupted .gnu.hash in ${bin.absolutePath}")
                logger.logProcess("COPILOT_INSTALL", "Repaired corrupted .gnu.hash symbol table in Copilot CLI")
            }
            repaired
        }.onFailure { err ->
            Log.w(TAG, "Failed checking/repairing Copilot binary: ${err.message}", err)
        }.getOrDefault(false)
    }

    fun getGuestBinaryPath(): String {
        val bin = getHostBinaryFile()
        if (bin.exists() && bin.isFile && bin.length() > 0L) {
            return "/usr/local/bin/copilot"
        }
        val npmBin = File(alpineManager.alpineDir, "usr/local/lib/node_modules/@github/copilot/bin/copilot.js")
        if (npmBin.exists() && npmBin.isFile) {
            return "/usr/local/lib/node_modules/@github/copilot/bin/copilot.js"
        }
        val npmIndex = File(alpineManager.alpineDir, "usr/local/lib/node_modules/@github/copilot/index.js")
        if (npmIndex.exists() && npmIndex.isFile) {
            return "/usr/local/lib/node_modules/@github/copilot/index.js"
        }
        return "/usr/local/bin/copilot"
    }

    fun getHostBinaryFile(): File = File(alpineManager.alpineDir, "usr/local/bin/copilot")

    private fun getVersionFile(): File = File(alpineManager.alpineDir, "usr/local/bin/$VERSION_FILE_NAME")

    fun isInstalled(): Boolean {
        val bin = getHostBinaryFile()
        if (bin.exists() && bin.isFile && bin.length() > 0L) return true
        val npmBin = File(alpineManager.alpineDir, "usr/local/lib/node_modules/@github/copilot/bin/copilot.js")
        if (npmBin.exists() && npmBin.isFile) return true
        val npmIndex = File(alpineManager.alpineDir, "usr/local/lib/node_modules/@github/copilot/index.js")
        return npmIndex.exists() && npmIndex.isFile
    }

    fun getInstalledVersion(): String? {
        val vFile = getVersionFile()
        return if (vFile.exists() && vFile.isFile) {
            runCatching { vFile.readText().trim().ifBlank { null } }.getOrNull()
        } else null
    }

    fun refreshStatusSync() {
        if (isInstalled()) {
            val ver = getInstalledVersion() ?: "installed"
            _installState.value = CopilotInstallState.Ready(ver, getGuestBinaryPath())
        } else if (_installState.value is CopilotInstallState.Ready) {
            _installState.value = CopilotInstallState.NotInstalled
        }
    }

    suspend fun refreshStatus() = withContext(Dispatchers.IO) {
        if (isInstalled()) {
            ensureBinaryHealthy()
        }
        refreshStatusSync()
    }

    suspend fun install(): Result<Unit> = withContext(Dispatchers.IO) {
        installMutex.withLock {
            var tempArchive: File? = null
            var stagedBinary: File? = null
            val hostBinary = getHostBinaryFile()
            try {
                if (!alpineManager.isInstalled()) {
                    _installState.value = CopilotInstallState.Downloading(
                        progress = 0f,
                        bytesDownloaded = 0L,
                        totalBytes = 0L,
                        phaseLabel = "Setting up Alpine Linux base..."
                    )
                    alpineManager.install().getOrThrow()
                    AppSettings.getInstance(context).setAlpineInstalled(true)
                }
                alpineManager.ensureRootfsConfigured()

                _installState.value = CopilotInstallState.Downloading(
                    progress = -1f,
                    bytesDownloaded = 0L,
                    totalBytes = 0L,
                    phaseLabel = "Checking latest GitHub Copilot CLI release..."
                )
                runCatching {
                    alpineManager.installPackages(
                        "libstdc++",
                        "ca-certificates",
                        "libgcc",
                        "libssl3",
                        "libcrypto3",
                        "gcompat",
                        "libucontext"
                    )
                }

                val spec = resolveLatestReleaseAsset()
                val archive = File(context.cacheDir, "copilot_download_${System.currentTimeMillis()}.tar.gz")
                tempArchive = archive

                val downloadedSha256 = downloadAssetWithDigest(spec, archive)
                if (spec.expectedSha256 != null &&
                    !downloadedSha256.equals(spec.expectedSha256, ignoreCase = true)
                ) {
                    throw SecurityException("GitHub Copilot CLI SHA-256 checksum mismatch")
                }

                _installState.value = CopilotInstallState.Extracting(
                    progress = 0.7f,
                    statusLabel = "Extracting GitHub Copilot CLI..."
                )
                val parentDir = hostBinary.parentFile
                    ?: throw IllegalStateException("Missing parent directory for Copilot binary")
                parentDir.mkdirs()
                val staged = File(parentDir, "copilot.staged")
                stagedBinary = staged
                if (staged.exists() || Files.isSymbolicLink(staged.toPath())) {
                    Files.deleteIfExists(staged.toPath())
                }

                val extracted = extractCopilotBinaryFromTarGz(archive, staged)
                if (!extracted || !staged.exists()) {
                    throw IllegalStateException("Failed to extract a valid ARM64 Copilot binary from archive")
                }
                staged.setExecutable(true, false)
                staged.setReadable(true, false)
                staged.setWritable(true, true)

                val repaired = runCatching { CopilotGnuHashRepair.repairIfNeeded(staged) }
                    .onFailure { err ->
                        Log.w(TAG, "Skipped .gnu.hash repair on staged Copilot binary: ${err.message}", err)
                    }
                    .getOrDefault(false)
                if (repaired) {
                    Log.i(TAG, "Repaired corrupted .gnu.hash in downloaded Copilot binary")
                    logger.logProcess("COPILOT_INSTALL", "Repaired corrupted .gnu.hash symbol table in Copilot CLI")
                }

                try {
                    Files.move(
                        staged.toPath(),
                        hostBinary.toPath(),
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING
                    )
                } catch (_: Exception) {
                    Files.move(
                        staged.toPath(),
                        hostBinary.toPath(),
                        StandardCopyOption.REPLACE_EXISTING
                    )
                }
                hostBinary.setExecutable(true, false)
                hostBinary.setReadable(true, false)
                stagedBinary = null

                _installState.value = CopilotInstallState.Extracting(
                    progress = 0.9f,
                    statusLabel = "Verifying Copilot CLI..."
                )
                val versionResult = runCatching {
                    ProotRunner.execute(
                        context = context,
                        alpineDir = alpineManager.alpineDir,
                        command = listOf("/usr/local/bin/copilot", "--version"),
                        extraEnv = mapOf(
                            "COPILOT_HOME" to "/root/.copilot",
                            "COPILOT_AUTO_UPDATE" to "false"
                        )
                    )
                }.getOrNull()
                val combinedOutput = ((versionResult?.stdout ?: "") + "\n" + (versionResult?.stderr ?: ""))
                logger.logCopilot(
                    "Install verification: copilot --version exited with code=${versionResult?.exitCode}",
                    "binarySize=${hostBinary.length()}, gnuHashRepaired=$repaired, stdout=${versionResult?.stdout?.trim().orEmpty().ifEmpty { "(empty)" }}, stderr=${versionResult?.stderr?.trim().orEmpty().ifEmpty { "(empty)" }}",
                    if (versionResult?.exitCode == 0) LogLevel.INFO else LogLevel.ERROR
                )
                if (combinedOutput.contains("Node-API symbol", ignoreCase = true) ||
                    combinedOutput.contains("has not been loaded", ignoreCase = true)
                ) {
                    throw IllegalStateException(
                        "Copilot CLI binary failed Node-API symbol verification. Try reinstalling."
                    )
                }
                if (versionResult == null || versionResult.exitCode != 0) {
                    CopilotDiagnostics.logCrashDiagnostics(
                        context = context,
                        trigger = "CopilotInstallManager.install",
                        exitCode = versionResult?.exitCode,
                        extraContext = combinedOutput.trim().take(400),
                        force = true
                    )
                    val detail = combinedOutput.trim().ifEmpty { "exit code ${versionResult?.exitCode ?: -1}" }
                    throw IllegalStateException(
                        "Copilot CLI binary crashed during verification ($detail)."
                    )
                }
                val resolvedVersion = versionResult.stdout
                    .lineSequence()
                    .map { it.trim() }
                    .firstOrNull { it.isNotEmpty() }
                    ?.take(64)
                    ?: spec.tag

                getVersionFile().writeText(resolvedVersion)
                _installState.value = CopilotInstallState.Ready(resolvedVersion, getGuestBinaryPath())
                logger.logCopilot("Installed GitHub Copilot CLI $resolvedVersion", "path=${hostBinary.absolutePath}, size=${hostBinary.length()}")
                Result.success(Unit)
            } catch (e: Exception) {
                val msg = e.message ?: "Failed to install GitHub Copilot CLI"
                Log.e(TAG, msg, e)
                logger.logError("COPILOT_INSTALL", msg, e)
                _installState.value = CopilotInstallState.Error(msg)
                Result.failure(e)
            } finally {
                tempArchive?.let { runCatching { it.delete() } }
                stagedBinary?.let { runCatching { it.delete() } }
            }
        }
    }

    suspend fun uninstall(): Result<Unit> = withContext(Dispatchers.IO) {
        installMutex.withLock {
            runCatching {
                val bin = getHostBinaryFile()
                if (bin.exists()) bin.delete()
                val versionFile = getVersionFile()
                if (versionFile.exists()) versionFile.delete()
                val settings = AppSettings.getInstance(context)
                if (settings.selectedEngine.value == EngineType.COPILOT) {
                    settings.setSelectedEngine(EngineType.AGY)
                }
                _installState.value = CopilotInstallState.NotInstalled
                logger.logProcess("COPILOT_INSTALL", "Uninstalled GitHub Copilot CLI")
                Unit
            }
        }
    }

    private fun openValidatedConnection(
        initialUrl: String,
        headers: Map<String, String> = emptyMap()
    ): HttpURLConnection {
        var currentUrl = initialUrl
        var redirects = 0
        while (true) {
            if (!isAllowedDownloadUrl(currentUrl)) {
                throw SecurityException("Untrusted or non-HTTPS URL rejected: $currentUrl")
            }
            val url = URL(currentUrl)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "Android-WorkSpace")
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            val code = try {
                conn.responseCode
            } catch (e: Exception) {
                conn.disconnect()
                throw e
            }
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IllegalStateException("HTTP $code redirect missing Location header")
                }
                if (redirects >= MAX_REDIRECTS) {
                    throw IllegalStateException("Too many redirects while downloading Copilot CLI")
                }
                val resolved = URL(url, location).toString()
                if (!isAllowedDownloadUrl(resolved)) {
                    throw SecurityException("Untrusted redirect URL rejected: $resolved")
                }
                currentUrl = resolved
                redirects++
                continue
            }
            return conn
        }
    }

    private fun resolveLatestReleaseAsset(): ReleaseAssetSpec {
        val conn = openValidatedConnection(
            initialUrl = RELEASES_LATEST_API_URL,
            headers = mapOf("Accept" to "application/vnd.github+json")
        )
        try {
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException("GitHub API returned HTTP $code checking copilot-cli releases")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val tag = json.optString("tag_name", "").trim().ifBlank { "latest" }
            val assets = json.optJSONArray("assets")
                ?: throw IllegalStateException("Copilot release response missing assets array")

            var chosenName = ASSET_NAME
            var targetUrl: String? = null
            var targetSize = 0L
            var directDigest: String? = null
            var fallbackUrl: String? = null
            var fallbackSize = 0L
            var fallbackDigest: String? = null
            var checksumsUrl: String? = null

            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "").trim()
                val dlUrl = asset.optString("browser_download_url", "").trim()
                when {
                    name == ASSET_NAME -> {
                        chosenName = name
                        targetUrl = dlUrl
                        targetSize = asset.optLong("size", 0L).coerceAtLeast(0L)
                        directDigest = OpenCodeInstallManager.parseSha256Digest(asset.optString("digest", ""))
                    }
                    name == FALLBACK_ASSET_NAME -> {
                        fallbackUrl = dlUrl
                        fallbackSize = asset.optLong("size", 0L).coerceAtLeast(0L)
                        fallbackDigest = OpenCodeInstallManager.parseSha256Digest(asset.optString("digest", ""))
                    }
                    name.equals("SHA256SUMS", ignoreCase = true) ||
                        name.equals("SHA256SUMS.txt", ignoreCase = true) ||
                        name.equals("$ASSET_NAME.sha256", ignoreCase = true) -> {
                        if (checksumsUrl == null && dlUrl.isNotBlank()) {
                            checksumsUrl = dlUrl
                        }
                    }
                }
            }

            val resolvedUrl = (targetUrl ?: fallbackUrl)?.takeIf { isAllowedDownloadUrl(it) }
                ?: throw SecurityException("Copilot release missing ARM64 Linux asset ($ASSET_NAME)")
            if (targetUrl == null) {
                chosenName = FALLBACK_ASSET_NAME
            }
            val resolvedSize = if (targetUrl != null) targetSize else fallbackSize
            val resolvedDigest = (if (targetUrl != null) directDigest else fallbackDigest)
                ?: checksumsUrl?.let { fetchChecksumsSha256(it, chosenName) }

            return ReleaseAssetSpec(
                tag = tag,
                assetName = chosenName,
                downloadUrl = resolvedUrl,
                expectedSha256 = resolvedDigest,
                expectedSize = resolvedSize
            )
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchChecksumsSha256(checksumsUrl: String, assetName: String): String? {
        val conn = openValidatedConnection(checksumsUrl)
        return try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
            if (conn.contentLengthLong > MAX_CHECKSUMS_BYTES) return null
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            OpenCodeInstallManager.parseSha256FromChecksums(text, assetName)
        } finally {
            conn.disconnect()
        }
    }

    private fun downloadAssetWithDigest(spec: ReleaseAssetSpec, destination: File): String {
        val conn = openValidatedConnection(spec.downloadUrl)
        try {
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException("Download failed with HTTP $code")
            }
            val totalBytes = conn.contentLengthLong.takeIf { it > 0L } ?: spec.expectedSize
            if (totalBytes > MAX_DOWNLOAD_BYTES) {
                throw IllegalStateException("Copilot archive exceeds 512 MB limit")
            }

            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L
            conn.inputStream.use { input: InputStream ->
                FileOutputStream(destination).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    var lastEmitMs = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        digest.update(buffer, 0, read)
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (downloaded > MAX_DOWNLOAD_BYTES) {
                            throw IllegalStateException("Copilot archive exceeds 512 MB limit")
                        }
                        val now = System.currentTimeMillis()
                        if (now - lastEmitMs > 120L) {
                            lastEmitMs = now
                            val progress = if (totalBytes > 0L) {
                                (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                            } else {
                                -1f
                            }
                            _installState.value = CopilotInstallState.Downloading(
                                progress = progress,
                                bytesDownloaded = downloaded,
                                totalBytes = totalBytes,
                                phaseLabel = "Downloading GitHub Copilot CLI (${spec.tag})..."
                            )
                        }
                    }
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        } finally {
            conn.disconnect()
        }
    }
}
