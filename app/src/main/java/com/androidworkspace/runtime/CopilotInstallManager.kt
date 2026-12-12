package com.androidworkspace.runtime

import android.content.Context
import android.util.Log
import com.androidworkspace.service.AppSettings
import com.androidworkspace.service.ChatLogger
import com.androidworkspace.service.EngineType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader

sealed class CopilotInstallState {
    object NotInstalled : CopilotInstallState()
    data class Installing(
        val progress: Float,
        val phaseLabel: String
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
 * Manages on-demand installation and lifecycle of the standalone GitHub Copilot CLI
 * (`@github/copilot`) inside the Alpine Linux PRoot rootfs.
 */
class CopilotInstallManager private constructor(private val context: Context) {

    companion object {
        private const val TAG = "CopilotInstallManager"
        private const val VERSION_FILE_NAME = ".copilot-version"

        @Volatile
        private var INSTANCE: CopilotInstallManager? = null

        fun getInstance(context: Context): CopilotInstallManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: CopilotInstallManager(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    private val logger = ChatLogger.getInstance(context)
    private val alpineManager = AlpineManager.getInstance(context)
    private val installMutex = Mutex()

    private val _installState = MutableStateFlow<CopilotInstallState>(CopilotInstallState.NotInstalled)
    val installState: StateFlow<CopilotInstallState> = _installState.asStateFlow()

    init {
        refreshStatusSync()
    }

    fun getGuestBinaryPath(): String = "/usr/local/bin/copilot"

    fun getHostBinaryFile(): File = File(alpineManager.alpineDir, "usr/local/bin/copilot")

    private fun getVersionFile(): File = File(alpineManager.alpineDir, "usr/local/bin/$VERSION_FILE_NAME")

    fun isInstalled(): Boolean {
        val bin = getHostBinaryFile()
        if (bin.exists() && bin.length() > 0L) return true
        val altBin = File(alpineManager.alpineDir, "usr/bin/copilot")
        if (altBin.exists() && altBin.length() > 0L) return true
        val pkgDir = File(alpineManager.alpineDir, "usr/local/lib/node_modules/@github/copilot")
        return pkgDir.exists() && pkgDir.isDirectory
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
            if (isInstalled()) {
                refreshStatusSync()
                return@withLock Result.success(Unit)
            }
            if (!alpineManager.isInstalled()) {
                _installState.value = CopilotInstallState.Installing(0.1f, "Installing Alpine Linux environment...")
                val alpineRes = alpineManager.install()
                if (alpineRes.isFailure) {
                    val msg = alpineRes.exceptionOrNull()?.message ?: "Failed to install Alpine Linux"
                    _installState.value = CopilotInstallState.Error(msg)
                    return@withLock Result.failure(IllegalStateException(msg))
                }
                AppSettings.getInstance(context).setAlpineInstalled(true)
            }

            try {
                alpineManager.ensureRootfsConfigured()
                _installState.value = CopilotInstallState.Installing(0.35f, "Ensuring Node.js & npm in Alpine...")
                val installCmd = listOf(
                    "/bin/sh",
                    "-c",
                    "if ! command -v npm >/dev/null 2>&1; then apk add --no-cache nodejs npm; fi && " +
                        "npm install -g @github/copilot --prefix /usr/local"
                )
                val fullCmd = ProotRunner.buildProotArgs(
                    context = context,
                    alpineDir = alpineManager.alpineDir,
                    command = installCmd,
                    workingDir = "/root"
                )
                val prootEnv = ProotRunner.getProotEnvironment(context, alpineManager.alpineDir)
                val pb = ProcessBuilder(fullCmd)
                pb.directory(ProotRunner.getProotTmpDir(context))
                val env = pb.environment()
                EnvironmentBootstrapper(context).clearedVars.forEach { env.remove(it) }
                env.remove("LD_LIBRARY_PATH")
                for ((k, v) in prootEnv) env[k] = v
                pb.redirectErrorStream(true)

                _installState.value = CopilotInstallState.Installing(0.6f, "Installing @github/copilot CLI...")
                val proc = pb.start()
                val tailLines = ArrayDeque<String>(20)
                BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        if (tailLines.size >= 20) tailLines.removeFirst()
                        tailLines.addLast(line!!)
                    }
                }
                val code = proc.waitFor()
                if (code != 0 || !isInstalled()) {
                    val detail = tailLines.lastOrNull()?.take(140) ?: "exit code $code"
                    error("Failed to install @github/copilot ($detail)")
                }
                getVersionFile().parentFile?.mkdirs()
                getVersionFile().writeText("@github/copilot")
                _installState.value = CopilotInstallState.Ready("@github/copilot", getGuestBinaryPath())
                logger.logSettings("COPILOT_INSTALLED", "Installed @github/copilot")
                Result.success(Unit)
            } catch (e: Exception) {
                Log.e(TAG, "Copilot install failed", e)
                val msg = e.message ?: "Copilot installation failed"
                _installState.value = CopilotInstallState.Error(msg)
                Result.failure(e)
            }
        }
    }

    suspend fun uninstall(): Unit = withContext(Dispatchers.IO) {
        installMutex.withLock {
            runCatching { getHostBinaryFile().delete() }
            runCatching { getVersionFile().delete() }
            runCatching {
                File(alpineManager.alpineDir, "usr/local/lib/node_modules/@github/copilot").deleteRecursively()
            }
            val appSettings = AppSettings.getInstance(context)
            if (appSettings.selectedEngine.value == EngineType.COPILOT) {
                appSettings.setSelectedEngine(EngineType.AGY)
            }
            _installState.value = CopilotInstallState.NotInstalled
            logger.logSettings("COPILOT_UNINSTALLED", "Removed Copilot CLI")
        }
    }
}
