package com.androidworkspace.runtime

import android.content.Context
import android.system.Os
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
 * (`copilot-linux-arm64.tar.gz`) and its Debian bookworm arm64 glibc runtime
 * inside the Alpine Linux PRoot rootfs.
 */
class CopilotInstallManager private constructor(private val context: Context) {

    companion object {
        private const val TAG = "CopilotInstallManager"
        private const val RELEASES_LATEST_API_URL =
            "https://api.github.com/repos/github/copilot-cli/releases/latest"
        internal const val ASSET_NAME = "copilot-linux-arm64.tar.gz"
        internal const val GLIBC_BUNDLE_ASSET = "glibc-bookworm-arm64.tar.gz"
        private const val VERSION_FILE_NAME = ".copilot-version"
        private const val CONNECT_TIMEOUT_MS = 20_000
        private const val READ_TIMEOUT_MS = 60_000
        private const val MAX_REDIRECTS = 5
        private const val MAX_DOWNLOAD_BYTES = 512L * 1024L * 1024L
        private const val MAX_CHECKSUMS_BYTES = 1L * 1024L * 1024L

        internal val REQUIRED_GLIBC_LIBS = listOf(
            "ld-linux-aarch64.so.1",
            "libc.so.6",
            "libm.so.6",
            "libdl.so.2",
            "libpthread.so.0",
            "libutil.so.1",
            "librt.so.1",
            "libresolv.so.2",
            "libnss_dns.so.2",
            "libnss_files.so.2",
            "libstdc++.so.6",
            "libgcc_s.so.1"
        )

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
                    allowedBinaryNames = setOf("copilot", "copilot-linux-arm64")
                )
            ) {
                return false
            }
            return OpenCodeInstallManager.validateElfBinary(destinationFile)
        }

        internal fun hasGlibcRuntime(alpineDir: File): Boolean {
            val libDir = File(alpineDir, "lib/aarch64-linux-gnu")
            if (!libDir.exists() || !libDir.isDirectory) return false
            for (name in REQUIRED_GLIBC_LIBS) {
                val f = File(libDir, name)
                if (!f.exists() || !f.isFile || f.length() == 0L) return false
            }
            val loader = File(libDir, "ld-linux-aarch64.so.1")
            return loader.canExecute()
        }

        internal fun deployGlibcRuntimeFromArchive(archiveFile: File, alpineDir: File): Boolean {
            val targetDir = File(alpineDir, "lib/aarch64-linux-gnu")
            val stagingDir = File(alpineDir, "lib/.aarch64-linux-gnu.staged.${System.nanoTime()}")
            return try {
                if (!stagingDir.exists() && !stagingDir.mkdirs()) return false
                val res = TarExtractor.extract(archiveFile, stagingDir)
                if (!res.isSuccess) {
                    Log.w(TAG, "Errors extracting glibc runtime: ${res.errors.joinToString("; ")}")
                    return false
                }
                for (name in REQUIRED_GLIBC_LIBS) {
                    val stagedFile = File(stagingDir, name)
                    if (!stagedFile.exists() || !stagedFile.isFile || stagedFile.length() == 0L) {
                        Log.w(TAG, "Missing expected glibc library after extraction: $name")
                        return false
                    }
                }
                if (!targetDir.exists() && !targetDir.mkdirs()) return false
                runCatching { Os.chmod(targetDir.absolutePath, 0x1ED) }
                targetDir.setReadable(true, false)
                targetDir.setExecutable(true, false)
                for (name in REQUIRED_GLIBC_LIBS) {
                    val src = File(stagingDir, name)
                    val dst = File(targetDir, name)
                    try {
                        Files.move(
                            src.toPath(),
                            dst.toPath(),
                            StandardCopyOption.ATOMIC_MOVE,
                            StandardCopyOption.REPLACE_EXISTING
                        )
                    } catch (_: Exception) {
                        Files.move(
                            src.toPath(),
                            dst.toPath(),
                            StandardCopyOption.REPLACE_EXISTING
                        )
                    }
                    runCatching { Os.chmod(dst.absolutePath, 0x1ED) }
                    dst.setReadable(true, false)
                    dst.setExecutable(true, false)
                }
                ProotRunner.ensureGuestFileMountPoint(alpineDir, "lib/ld-linux-aarch64.so.1")
                true
            } finally {
                stagingDir.deleteRecursively()
            }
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
    private val glibcDeployLock = Any()

    private val _installState = MutableStateFlow<CopilotInstallState>(CopilotInstallState.NotInstalled)
    val installState: StateFlow<CopilotInstallState> = _installState.asStateFlow()

    init {
        refreshStatusSync()
    }

    /**
     * Ensures the Debian bookworm arm64 glibc runtime is deployed in `<alpineDir>/lib/aarch64-linux-gnu/`.
     * Called during [install] and before Copilot launches.
     */
    fun ensureGlibcRuntime(): Boolean = synchronized(glibcDeployLock) {
        val alpineDir = alpineManager.alpineDir
        if (hasGlibcRuntime(alpineDir)) {
            ProotRunner.ensureGuestFileMountPoint(alpineDir, "lib/ld-linux-aarch64.so.1")
            return@synchronized true
        }
        if (!alpineDir.exists()) return@synchronized false

        val tempArchive = File(context.cacheDir, "glibc_bookworm_${System.nanoTime()}.tar.gz")
        return@synchronized try {
            context.assets.open(GLIBC_BUNDLE_ASSET).use { input ->
                FileOutputStream(tempArchive).use { output ->
                    input.copyTo(output)
                }
            }
            val deployed = deployGlibcRuntimeFromArchive(tempArchive, alpineDir)
            if (deployed) {
                Log.i(TAG, "Deployed Debian bookworm arm64 glibc runtime to ${alpineDir.absolutePath}/lib/aarch64-linux-gnu")
            }
            deployed
        } catch (e: Exception) {
            Log.e(TAG, "Failed deploying Debian bookworm arm64 glibc runtime: ${e.message}", e)
            logger.logError("COPILOT_INSTALL", "Failed deploying glibc runtime: ${e.message}", e)
            false
        } finally {
            runCatching { tempArchive.delete() }
        }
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

    /**
     * Strictly read-only installation check.
     * Any binary requesting `ld-musl` (legacy broken build) is treated as not installed.
     */
    fun isInstalled(): Boolean {
        val bin = getHostBinaryFile()
        if (bin.exists() && bin.isFile && bin.length() > 0L) {
            return CopilotElfInspector.isGlibcAarch64Binary(bin)
        }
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
                    alpineManager.installPackages("ca-certificates")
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
                if (!CopilotElfInspector.isGlibcAarch64Binary(staged)) {
                    val interp = CopilotElfInspector.readElfInterpreter(staged) ?: "unknown"
                    throw IllegalStateException("Unexpected Copilot ELF interpreter ($interp); expected glibc ARM64")
                }
                staged.setExecutable(true, false)
                staged.setReadable(true, false)
                staged.setWritable(true, true)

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
                    progress = 0.85f,
                    statusLabel = "Deploying glibc runtime..."
                )
                if (!ensureGlibcRuntime()) {
                    throw IllegalStateException("Failed to deploy Debian bookworm arm64 glibc runtime")
                }

                _installState.value = CopilotInstallState.Extracting(
                    progress = 0.9f,
                    statusLabel = "Verifying Copilot CLI..."
                )
                val copilotBinds = ProotRunner.copilotExtraBinds(context, alpineManager.alpineDir)
                val versionResult = runCatching {
                    ProotRunner.execute(
                        context = context,
                        alpineDir = alpineManager.alpineDir,
                        command = listOf("/usr/local/bin/copilot", "--version"),
                        extraBinds = copilotBinds,
                        extraEnv = mapOf(
                            "COPILOT_HOME" to "/root/.copilot",
                            "COPILOT_AUTO_UPDATE" to "false"
                        )
                    )
                }.getOrNull()
                val combinedOutput = ((versionResult?.stdout ?: "") + "\n" + (versionResult?.stderr ?: ""))
                logger.logCopilot(
                    "Install verification: copilot --version exited with code=${versionResult?.exitCode}",
                    "binarySize=${hostBinary.length()}, interp=${CopilotElfInspector.readElfInterpreter(hostBinary) ?: "unknown"}, stdout=${versionResult?.stdout?.trim().orEmpty().ifEmpty { "(empty)" }}, stderr=${versionResult?.stderr?.trim().orEmpty().ifEmpty { "(empty)" }}",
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

            var targetUrl: String? = null
            var targetSize = 0L
            var directDigest: String? = null
            var checksumsUrl: String? = null

            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "").trim()
                val dlUrl = asset.optString("browser_download_url", "").trim()
                when {
                    name == ASSET_NAME -> {
                        targetUrl = dlUrl
                        targetSize = asset.optLong("size", 0L).coerceAtLeast(0L)
                        directDigest = OpenCodeInstallManager.parseSha256Digest(asset.optString("digest", ""))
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

            val resolvedUrl = targetUrl?.takeIf { isAllowedDownloadUrl(it) }
                ?: throw SecurityException("Copilot release missing ARM64 Linux asset ($ASSET_NAME)")
            val resolvedDigest = directDigest ?: checksumsUrl?.let { fetchChecksumsSha256(it, ASSET_NAME) }

            return ReleaseAssetSpec(
                tag = tag,
                assetName = ASSET_NAME,
                downloadUrl = resolvedUrl,
                expectedSha256 = resolvedDigest,
                expectedSize = targetSize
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
