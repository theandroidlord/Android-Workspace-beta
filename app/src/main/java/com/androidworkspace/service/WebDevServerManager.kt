package com.androidworkspace.service

import android.content.Context
import android.util.Log
import com.androidworkspace.runtime.AlpineManager
import com.androidworkspace.runtime.EnvironmentBootstrapper
import com.androidworkspace.runtime.ProotRunner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.BindException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

enum class WebProjectKind(val label: String, val isDynamic: Boolean) {
    STATIC("Static HTML", false),
    VITE("Vite", true),
    NEXTJS("Next.js", true),
    NODE("Node.js", true),
    PYTHON_FLASK("Flask", true),
    PYTHON_FASTAPI("FastAPI", true),
    PYTHON_DJANGO("Django", true),
    PYTHON_HTTP("Python HTTP", true),
    CUSTOM("Custom", true)
}

enum class WebServerStatus {
    IDLE,
    STARTING,
    RUNNING,
    ERROR
}

data class DetectedWebProject(
    val kind: WebProjectKind,
    val command: String,
    val defaultPort: Int,
    val entryHint: String,
    val projectRootPath: String = "",
    val relativeLabel: String = ".",
    val entryFile: String? = null
)

data class WebDevServerState(
    val status: WebServerStatus = WebServerStatus.IDLE,
    val workspacePath: String? = null,
    val workspaceName: String? = null,
    val projectKind: WebProjectKind? = null,
    val command: String = "",
    val port: Int = 0,
    val url: String? = null,
    val errorMessage: String? = null,
    val logs: List<String> = emptyList(),
    val reloadNonce: Long = 0L
)

class WebDevServerManager private constructor(private val context: Context) {

    companion object {
        private const val TAG = "WebDevServerManager"
        private const val MAX_LOG_LINES = 200
        private const val MAX_INSPECT_BYTES = 64 * 1024
        private const val MAX_HTTP_HEADER_BYTES = 32 * 1024
        private const val MAX_HTTP_HEADER_LINES = 128
        private const val SOCKET_TIMEOUT_MS = 10_000
        private const val DEFAULT_STATIC_PORT = 8080
        private const val MAX_SCANNED_PROJECTS = 25

        private val SCAN_SKIP_DIRS = setOf(
            ".git",
            "node_modules",
            "build",
            ".gradle",
            "dist",
            ".next",
            "out",
            "__pycache__",
            ".venv",
            "venv"
        )

        private val PROJECT_ASSET_SUBDIRS = setOf(
            "assets",
            "static",
            "public",
            "media",
            "images",
            "img",
            "fonts",
            "icons",
            "styles",
            "css",
            "js",
            "src",
            "templates",
            "migrations",
            "tests",
            "test",
            "__tests__",
            "coverage",
            "vendor"
        )

        private val ANSI_ESCAPE_REGEX = Regex("""\u001B\[[0-9;?]*[ -/]*[@-~]|\u001B\][^\u0007\u001B]*(?:\u0007|\u001B\\)""")
        private val FASTAPI_APP_VAR_REGEX = Regex("""(?m)^\s*([A-Za-z_][A-Za-z0-9_]*)\s*(?::[^=]+)?=\s*FastAPI\s*\(""")
        private val HOST_PORT_REGEX = Regex(
            """(?:https?://)?(?:localhost|127\.0\.0\.1|0\.0\.0\.0|\[::1?\]):(\d{2,5})\b""",
            RegexOption.IGNORE_CASE
        )
        private val COLON_PORT_REGEX = Regex("""(?<![0-9A-Za-z_:]):([1-9]\d{1,4})\b""")
        private val TEXT_PORT_REGEX = Regex("""\blistening\s+on\s+port\s+([1-9]\d{1,4})\b""", RegexOption.IGNORE_CASE)

        private val BLOCKED_PATH_SEGMENTS = setOf(
            ".gemini",
            ".config",
            ".agents",
            ".agy_token",
            ".antigravity_token",
            "shared_prefs",
            "databases",
            "glibc-rt",
            "updates",
            "alpine",
            ".ssh",
            ".netrc",
            ".git-credentials",
            ".git"
        )

        private val MIME_TYPES = mapOf(
            "html" to "text/html; charset=utf-8",
            "htm" to "text/html; charset=utf-8",
            "css" to "text/css; charset=utf-8",
            "js" to "application/javascript; charset=utf-8",
            "mjs" to "application/javascript; charset=utf-8",
            "cjs" to "application/javascript; charset=utf-8",
            "json" to "application/json; charset=utf-8",
            "map" to "application/json; charset=utf-8",
            "webmanifest" to "application/manifest+json; charset=utf-8",
            "svg" to "image/svg+xml",
            "png" to "image/png",
            "jpg" to "image/jpeg",
            "jpeg" to "image/jpeg",
            "webp" to "image/webp",
            "avif" to "image/avif",
            "gif" to "image/gif",
            "ico" to "image/x-icon",
            "woff2" to "font/woff2",
            "wasm" to "application/wasm",
            "txt" to "text/plain; charset=utf-8",
            "xml" to "application/xml; charset=utf-8",
            "woff" to "font/woff",
            "ttf" to "font/ttf",
            "pdf" to "application/pdf",
            "mp4" to "video/mp4",
            "webm" to "video/webm"
        )

        @Volatile
        private var instance: WebDevServerManager? = null

        fun getInstance(context: Context): WebDevServerManager {
            val appContext = context.applicationContext ?: context
            return instance ?: synchronized(this) {
                instance ?: WebDevServerManager(appContext).also { instance = it }
            }
        }
    }

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val serverLock = Any()
    private val logLock = Any()
    private val logBuffer = ArrayDeque<String>(MAX_LOG_LINES)
    private val sessionGeneration = AtomicLong(0L)

    @Volatile
    private var activeServerSocket: ServerSocket? = null

    @Volatile
    private var activeAcceptJob: Job? = null

    @Volatile
    private var activeProcess: Process? = null

    @Volatile
    private var activeProcessJob: Job? = null

    private val _state = MutableStateFlow(WebDevServerState())
    val state: StateFlow<WebDevServerState> = _state.asStateFlow()

    fun detectRunnableProjectOrNull(projectDirPath: String): DetectedWebProject? {
        val root = File(projectDirPath)
        if (!root.exists() || !root.isDirectory) return null
        val canonicalRoot = runCatching { root.canonicalFile }.getOrNull() ?: root.absoluteFile
        val rootAbs = canonicalRoot.absolutePath

        // 1. Node.js ecosystem (package.json)
        val packageJson = File(canonicalRoot, "package.json")
        if (packageJson.isFile) {
            detectFromPackageJson(canonicalRoot, packageJson)?.let { detected ->
                return detected.copy(
                    projectRootPath = rootAbs,
                    relativeLabel = "."
                )
            }
        }

        // 2. Python Django (manage.py)
        val managePy = File(canonicalRoot, "manage.py")
        if (managePy.isFile) {
            return DetectedWebProject(
                kind = WebProjectKind.PYTHON_DJANGO,
                command = "python3 manage.py runserver 127.0.0.1:\${PORT:-8000}",
                defaultPort = 8000,
                entryHint = "manage.py",
                projectRootPath = rootAbs,
                relativeLabel = "."
            )
        }

        // 3. Python FastAPI / Flask / HTTP
        detectPythonProject(canonicalRoot)?.let { detected ->
            return detected.copy(
                projectRootPath = rootAbs,
                relativeLabel = "."
            )
        }

        // 4. Static HTML (index.html or any top-level .html/.htm)
        val indexHtml = File(canonicalRoot, "index.html")
        if (indexHtml.isFile) {
            return DetectedWebProject(
                kind = WebProjectKind.STATIC,
                command = "",
                defaultPort = DEFAULT_STATIC_PORT,
                entryHint = "index.html",
                projectRootPath = rootAbs,
                relativeLabel = ".",
                entryFile = "index.html"
            )
        }

        val firstHtml = canonicalRoot.listFiles()
            ?.filter {
                it.isFile &&
                    !it.name.startsWith(".") &&
                    it.extension.lowercase(Locale.ROOT) in setOf("html", "htm")
            }
            ?.minByOrNull { it.name.lowercase(Locale.ROOT) }
        if (firstHtml != null) {
            return DetectedWebProject(
                kind = WebProjectKind.STATIC,
                command = "",
                defaultPort = DEFAULT_STATIC_PORT,
                entryHint = firstHtml.name,
                projectRootPath = rootAbs,
                relativeLabel = ".",
                entryFile = firstHtml.name
            )
        }

        return null
    }

    fun detectProject(workspacePath: String): DetectedWebProject {
        val root = File(workspacePath)
        val resolvedRoot = if (root.exists() && root.isDirectory) {
            runCatching { root.canonicalFile }.getOrNull()?.absolutePath ?: root.absolutePath
        } else {
            workspacePath
        }
        return detectRunnableProjectOrNull(workspacePath) ?: DetectedWebProject(
            kind = WebProjectKind.STATIC,
            command = "Built-in static server",
            defaultPort = DEFAULT_STATIC_PORT,
            entryHint = "No index.html found",
            projectRootPath = resolvedRoot,
            relativeLabel = ".",
            entryFile = null
        )
    }

    fun scanRunnableProjects(rootPath: String, maxDepth: Int = 3): List<DetectedWebProject> {
        if (maxDepth < 0) return emptyList()
        val root = File(rootPath)
        if (!root.exists() || !root.isDirectory) return emptyList()
        val canonicalRoot = runCatching { root.canonicalFile }.getOrNull() ?: return emptyList()
        val rootNioPath = canonicalRoot.toPath()

        val results = mutableListOf<DetectedWebProject>()
        val visited = HashSet<String>()
        val queue = ArrayDeque<Pair<File, Int>>()

        visited.add(canonicalRoot.absolutePath)
        queue.addLast(canonicalRoot to 0)

        while (queue.isNotEmpty() && results.size < MAX_SCANNED_PROJECTS) {
            val (dir, depth) = queue.removeFirst()
            val detected = detectRunnableProjectOrNull(dir.absolutePath)
            if (detected != null) {
                val relativeLabel = if (dir == canonicalRoot) {
                    "."
                } else {
                    rootNioPath.relativize(dir.toPath())
                        .toString()
                        .replace(File.separatorChar, '/')
                        .ifEmpty { "." }
                }
                results.add(
                    detected.copy(
                        projectRootPath = dir.absolutePath,
                        relativeLabel = relativeLabel
                    )
                )
                if (results.size >= MAX_SCANNED_PROJECTS) break
            }

            if (depth >= maxDepth) continue

            val children = dir.listFiles()
                ?.filter { child ->
                    if (!child.isDirectory) return@filter false
                    val name = child.name
                    if (name.startsWith(".") || name in SCAN_SKIP_DIRS || name in BLOCKED_PATH_SEGMENTS) {
                        return@filter false
                    }
                    if (detected != null && name.lowercase(Locale.ROOT) in PROJECT_ASSET_SUBDIRS) {
                        return@filter false
                    }
                    true
                }
                ?.sortedBy { it.name.lowercase(Locale.ROOT) }
                ?: continue

            for (child in children) {
                val canonicalChild = runCatching { child.canonicalFile }.getOrNull() ?: continue
                if (!canonicalChild.isDirectory) continue
                if (!canonicalChild.toPath().startsWith(rootNioPath)) continue
                if (visited.add(canonicalChild.absolutePath)) {
                    queue.addLast(canonicalChild to (depth + 1))
                }
            }
        }

        return results
    }

    fun startServer(
        workspacePath: String,
        workspaceName: String,
        customCommand: String? = null,
        preferredPort: Int? = null,
        entryRelativePath: String? = null
    ) {
        val trimmedCustom = customCommand?.trim()?.takeIf { it.isNotEmpty() }
        val workspaceDir = File(workspacePath)
        val canonicalRoot = runCatching { workspaceDir.canonicalFile }.getOrNull()

        val detected = detectProject(workspacePath)
        val effectiveKind: WebProjectKind
        val effectiveCommand: String
        if (trimmedCustom != null) {
            if (detected.command.isNotBlank() && trimmedCustom == detected.command.trim()) {
                effectiveKind = detected.kind
            } else {
                effectiveKind = WebProjectKind.CUSTOM
            }
            effectiveCommand = trimmedCustom
        } else {
            effectiveKind = detected.kind
            effectiveCommand = detected.command
        }

        val entryValidation = sanitizeEntryRelativePath(entryRelativePath)
        if (entryValidation is EntryPathResult.Invalid) {
            synchronized(serverLock) {
                stopActiveLocked(resetState = false)
                val gen = sessionGeneration.incrementAndGet()
                resetLogBuffer("[server] Invalid entry path: ${entryValidation.reason}")
                _state.value = WebDevServerState(
                    status = WebServerStatus.ERROR,
                    workspacePath = workspacePath,
                    workspaceName = workspaceName,
                    projectKind = effectiveKind,
                    command = effectiveCommand,
                    port = 0,
                    url = null,
                    errorMessage = entryValidation.reason,
                    logs = snapshotLogs(),
                    reloadNonce = 0L
                )
                Log.w(TAG, "Rejected invalid entry path '$entryRelativePath' (gen=$gen)")
            }
            return
        }
        val cleanEntryPath = (entryValidation as EntryPathResult.Valid).cleanPath

        if (preferredPort != null && preferredPort !in 0..65535) {
            synchronized(serverLock) {
                stopActiveLocked(resetState = false)
                val gen = sessionGeneration.incrementAndGet()
                resetLogBuffer("[server] Invalid port: $preferredPort")
                _state.value = WebDevServerState(
                    status = WebServerStatus.ERROR,
                    workspacePath = workspacePath,
                    workspaceName = workspaceName,
                    projectKind = effectiveKind,
                    command = effectiveCommand,
                    port = 0,
                    url = null,
                    errorMessage = "Invalid port $preferredPort. Please choose a port between 1 and 65535.",
                    logs = snapshotLogs(),
                    reloadNonce = 0L
                )
                Log.w(TAG, "Rejected invalid port $preferredPort (gen=$gen)")
            }
            return
        }

        if (canonicalRoot == null || !canonicalRoot.exists() || !canonicalRoot.isDirectory) {
            synchronized(serverLock) {
                stopActiveLocked(resetState = false)
                sessionGeneration.incrementAndGet()
                resetLogBuffer("[server] Workspace folder not found: $workspacePath")
                _state.value = WebDevServerState(
                    status = WebServerStatus.ERROR,
                    workspacePath = workspacePath,
                    workspaceName = workspaceName,
                    projectKind = effectiveKind,
                    command = effectiveCommand,
                    port = 0,
                    url = null,
                    errorMessage = "Workspace directory does not exist: $workspacePath",
                    logs = snapshotLogs(),
                    reloadNonce = 0L
                )
            }
            return
        }

        val myGen: Long
        synchronized(serverLock) {
            stopActiveLocked(resetState = false)
            myGen = sessionGeneration.incrementAndGet()
            val initialPort = preferredPort?.takeIf { it > 0 }
                ?: if (effectiveKind.isDynamic) detected.defaultPort else 0
            resetLogBuffer("[server] Starting ${effectiveKind.label} server for $workspaceName...")
            _state.value = WebDevServerState(
                status = WebServerStatus.STARTING,
                workspacePath = canonicalRoot.absolutePath,
                workspaceName = workspaceName,
                projectKind = effectiveKind,
                command = effectiveCommand,
                port = initialPort,
                url = null,
                errorMessage = null,
                logs = snapshotLogs(),
                reloadNonce = 0L
            )
        }

        if (!effectiveKind.isDynamic) {
            startStaticServer(
                gen = myGen,
                canonicalRoot = canonicalRoot,
                preferredPort = preferredPort,
                cleanEntryPath = cleanEntryPath
            )
        } else {
            val targetPort = preferredPort?.takeIf { it > 0 } ?: detected.defaultPort
            startDynamicServer(
                gen = myGen,
                canonicalRoot = canonicalRoot,
                projectKind = effectiveKind,
                command = effectiveCommand,
                targetPort = targetPort,
                isExplicitPort = preferredPort != null && preferredPort > 0,
                cleanEntryPath = cleanEntryPath
            )
        }
    }

    fun stopServer() {
        synchronized(serverLock) {
            sessionGeneration.incrementAndGet()
            stopActiveLocked(resetState = true)
        }
    }

    fun notifyFileSaved(workspacePath: String) {
        val current = _state.value
        if (current.status != WebServerStatus.RUNNING) return
        val runningPath = current.workspacePath ?: return
        if (canonicalizePath(runningPath) == canonicalizePath(workspacePath)) {
            _state.update { state ->
                if (state.status == WebServerStatus.RUNNING &&
                    state.workspacePath != null &&
                    canonicalizePath(state.workspacePath) == canonicalizePath(workspacePath)
                ) {
                    state.copy(reloadNonce = state.reloadNonce + 1L)
                } else {
                    state
                }
            }
        }
    }

    fun clearLogs() {
        synchronized(logLock) {
            logBuffer.clear()
        }
        _state.update { it.copy(logs = emptyList()) }
    }

    private fun stopActiveLocked(resetState: Boolean) {
        val socket = activeServerSocket
        activeServerSocket = null
        runCatching { socket?.close() }

        val acceptJob = activeAcceptJob
        activeAcceptJob = null
        acceptJob?.cancel()

        val proc = activeProcess
        activeProcess = null
        if (proc != null) {
            destroyProcessForcibly(proc)
        }

        val procJob = activeProcessJob
        activeProcessJob = null
        procJob?.cancel()

        if (resetState) {
            appendLogLine("[server] Server stopped.")
            _state.value = WebDevServerState(
                status = WebServerStatus.IDLE,
                logs = snapshotLogs()
            )
        }
    }

    private fun startStaticServer(
        gen: Long,
        canonicalRoot: File,
        preferredPort: Int?,
        cleanEntryPath: String?
    ) {
        val job = ioScope.launch {
            var serverSocket: ServerSocket? = null
            try {
                val bindPort = preferredPort?.takeIf { it in 1..65535 } ?: 0
                val loopback = InetAddress.getByName("127.0.0.1")
                serverSocket = ServerSocket(bindPort, 16, loopback)
                if (sessionGeneration.get() != gen) {
                    runCatching { serverSocket.close() }
                    return@launch
                }

                synchronized(serverLock) {
                    if (sessionGeneration.get() != gen) {
                        runCatching { serverSocket.close() }
                        return@launch
                    }
                    activeServerSocket = serverSocket
                }

                val actualPort = serverSocket.localPort
                val url = buildServerUrl(actualPort, cleanEntryPath)
                appendLog(gen, "[static] Serving ${canonicalRoot.absolutePath} on $url")
                updateStateIfGeneration(gen) { current ->
                    current.copy(
                        status = WebServerStatus.RUNNING,
                        port = actualPort,
                        url = url,
                        errorMessage = null
                    )
                }

                while (isActive && sessionGeneration.get() == gen && !serverSocket.isClosed) {
                    val client = try {
                        serverSocket.accept()
                    } catch (_: SocketException) {
                        break
                    }
                    ioScope.launch {
                        handleStaticClient(client, canonicalRoot, gen)
                    }
                }
            } catch (e: BindException) {
                if (sessionGeneration.get() == gen) {
                    val requestedPort = preferredPort?.takeIf { it in 1..65535 }
                    val msg = if (requestedPort != null) {
                        "Port $requestedPort is already in use. Leave port empty for Auto or pick another port."
                    } else {
                        "Failed to bind static server port: ${e.message ?: e.javaClass.simpleName}"
                    }
                    Log.e(TAG, msg, e)
                    appendLog(gen, "[static] $msg")
                    updateStateIfGeneration(gen) { current ->
                        current.copy(
                            status = WebServerStatus.ERROR,
                            url = null,
                            errorMessage = msg
                        )
                    }
                }
            } catch (e: Exception) {
                if (sessionGeneration.get() == gen) {
                    val msg = "Failed to start static server: ${e.message ?: e.javaClass.simpleName}"
                    Log.e(TAG, msg, e)
                    appendLog(gen, "[static] $msg")
                    updateStateIfGeneration(gen) { current ->
                        current.copy(
                            status = WebServerStatus.ERROR,
                            url = null,
                            errorMessage = msg
                        )
                    }
                }
            } finally {
                runCatching { serverSocket?.close() }
                synchronized(serverLock) {
                    if (activeServerSocket === serverSocket) {
                        activeServerSocket = null
                    }
                }
            }
        }

        synchronized(serverLock) {
            if (sessionGeneration.get() == gen) {
                activeAcceptJob = job
            } else {
                job.cancel()
            }
        }
    }

    private fun startDynamicServer(
        gen: Long,
        canonicalRoot: File,
        projectKind: WebProjectKind,
        command: String,
        targetPort: Int,
        isExplicitPort: Boolean,
        cleanEntryPath: String?
    ) {
        val job = ioScope.launch {
            var process: Process? = null
            try {
                if (command.isBlank()) {
                    failDynamicServer(gen, "No command provided to start ${projectKind.label} server.")
                    return@launch
                }

                val alpineManager = AlpineManager.getInstance(context)
                if (!alpineManager.isInstalled()) {
                    failDynamicServer(
                        gen,
                        "Alpine Linux is not installed. Install Alpine in Settings to run ${projectKind.label} dev servers."
                    )
                    return@launch
                }

                val prootBinary = ProotRunner.getProotBinary(context)
                if (!prootBinary.exists() || !prootBinary.canExecute()) {
                    failDynamicServer(
                        gen,
                        "PRoot runtime binary is unavailable at ${prootBinary.absolutePath}."
                    )
                    return@launch
                }

                // Wait briefly for any just-stopped process to release targetPort; if auto-port is
                // still occupied, fall back to a clean ephemeral loopback port to avoid EADDRINUSE.
                val resolvedPort = resolveAvailableDynamicPort(
                    preferred = targetPort,
                    isExplicitPort = isExplicitPort,
                    gen = gen
                )
                if (sessionGeneration.get() != gen) return@launch
                if (resolvedPort != targetPort) {
                    appendLog(gen, "[server] Port $targetPort is busy; using available port $resolvedPort.")
                    updateStateIfGeneration(gen) { it.copy(port = resolvedPort) }
                }

                runCatching { alpineManager.ensureRootfsConfigured() }
                    .onFailure { Log.w(TAG, "Rootfs configuration warning: ${it.message}") }

                val bootstrapper = EnvironmentBootstrapper(context)
                val fullArgs = ProotRunner.buildProotArgs(
                    context = context,
                    alpineDir = alpineManager.alpineDir,
                    command = listOf("/bin/sh", "-l", "-c", command),
                    workingDir = canonicalRoot.absolutePath
                )
                val prootEnv = ProotRunner.getProotEnvironment(context, alpineManager.alpineDir)

                val pb = ProcessBuilder(fullArgs)
                pb.directory(ProotRunner.getProotTmpDir(context))
                pb.redirectErrorStream(true)
                runCatching {
                    val devNull = File("/dev/null")
                    if (devNull.exists()) {
                        pb.redirectInput(devNull)
                    }
                }

                val env = pb.environment()
                bootstrapper.clearedVars.forEach { env.remove(it) }
                env.remove("LD_LIBRARY_PATH")
                for ((k, v) in prootEnv) {
                    env[k] = v
                }
                env["PORT"] = resolvedPort.toString()
                env["HOST"] = "127.0.0.1"
                env["BROWSER"] = "none"
                env["PYTHONUNBUFFERED"] = "1"
                env["FORCE_COLOR"] = "0"
                env["NO_COLOR"] = "1"
                env["AGYA_START_DIR"] = canonicalRoot.absolutePath

                appendLog(gen, "[${projectKind.label.lowercase(Locale.ROOT)}] $ $command (PORT=$resolvedPort)")
                process = pb.start()
                if (sessionGeneration.get() != gen) {
                    destroyProcessForcibly(process)
                    return@launch
                }

                synchronized(serverLock) {
                    if (sessionGeneration.get() != gen) {
                        destroyProcessForcibly(process)
                        return@launch
                    }
                    activeProcess = process
                }

                process.inputStream.bufferedReader(StandardCharsets.UTF_8).use { reader ->
                    while (isActive && sessionGeneration.get() == gen) {
                        val rawLine = reader.readLine() ?: break
                        val cleanLine = stripAnsi(rawLine).trimEnd()
                        if (cleanLine.isNotEmpty()) {
                            appendLog(gen, cleanLine)
                            if (_state.value.status == WebServerStatus.STARTING) {
                                parseListeningPort(cleanLine)?.let { detectedPort ->
                                    val url = buildServerUrl(detectedPort, cleanEntryPath)
                                    updateStateIfGeneration(gen) { current ->
                                        if (current.status == WebServerStatus.STARTING) {
                                            current.copy(
                                                status = WebServerStatus.RUNNING,
                                                port = detectedPort,
                                                url = url,
                                                errorMessage = null
                                            )
                                        } else {
                                            current
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                val exitCode = runCatching { process.waitFor() }.getOrDefault(-1)
                if (sessionGeneration.get() == gen) {
                    val wasRunning = _state.value.status == WebServerStatus.RUNNING
                    appendLog(gen, "[server] Process exited with code $exitCode")
                    if (wasRunning && exitCode == 0) {
                        updateStateIfGeneration(gen) { current ->
                            current.copy(
                                status = WebServerStatus.IDLE,
                                url = null,
                                port = 0,
                                errorMessage = null
                            )
                        }
                    } else {
                        val errorMsg = buildDynamicExitErrorMessage(
                            wasRunning = wasRunning,
                            exitCode = exitCode,
                            port = resolvedPort,
                            logs = snapshotLogs()
                        )
                        updateStateIfGeneration(gen) { current ->
                            current.copy(
                                status = WebServerStatus.ERROR,
                                url = null,
                                errorMessage = errorMsg
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                if (sessionGeneration.get() == gen) {
                    val msg = "Failed to launch ${projectKind.label} server: ${e.message ?: e.javaClass.simpleName}"
                    Log.e(TAG, msg, e)
                    failDynamicServer(gen, msg)
                }
            } finally {
                process?.let { proc ->
                    if (sessionGeneration.get() != gen || proc.isAlive) {
                        destroyProcessForcibly(proc)
                    }
                    synchronized(serverLock) {
                        if (activeProcess === proc) {
                            activeProcess = null
                        }
                    }
                }
            }
        }

        synchronized(serverLock) {
            if (sessionGeneration.get() == gen) {
                activeProcessJob = job
            } else {
                job.cancel()
            }
        }
    }

    private fun resolveAvailableDynamicPort(
        preferred: Int,
        isExplicitPort: Boolean,
        gen: Long
    ): Int {
        if (preferred !in 1..65535) return preferred
        // Give a just-stopped process up to 350ms to release its loopback socket.
        val attempts = 7
        for (i in 0 until attempts) {
            if (sessionGeneration.get() != gen) return preferred
            if (isLoopbackPortAvailable(preferred)) return preferred
            if (i < attempts - 1) {
                runCatching { Thread.sleep(50L) }
            }
        }
        if (isExplicitPort) return preferred
        return findAvailableLoopbackPort() ?: preferred
    }

    private fun isLoopbackPortAvailable(port: Int): Boolean {
        return runCatching {
            ServerSocket().use { sock ->
                sock.reuseAddress = false
                sock.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 1)
                true
            }
        }.getOrDefault(false)
    }

    private fun findAvailableLoopbackPort(): Int? {
        return runCatching {
            ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        }.getOrNull()
    }

    private fun buildDynamicExitErrorMessage(
        wasRunning: Boolean,
        exitCode: Int,
        port: Int,
        logs: List<String>
    ): String {
        if (wasRunning) {
            return "Dev server stopped unexpectedly (exit code $exitCode)."
        }
        val joined = logs.takeLast(20).joinToString("\n").lowercase(Locale.ROOT)
        return when {
            joined.contains("eaddrinuse") || joined.contains("address already in use") -> {
                "Port $port is already in use. Stop the conflicting process or pick another port in Advanced options."
            }
            joined.contains("command not found") ||
                joined.contains(": not found") ||
                joined.contains("cannot find module") ||
                joined.contains("err_module_not_found") -> {
                "Required command or dependencies are missing (exit code $exitCode). Run npm install or check your runtime in Terminal."
            }
            else -> {
                "Dev server exited with code $exitCode before listening on a port. Check logs for details."
            }
        }
    }

    private fun failDynamicServer(gen: Long, message: String) {
        appendLog(gen, "[error] $message")
        updateStateIfGeneration(gen) { current ->
            current.copy(
                status = WebServerStatus.ERROR,
                url = null,
                errorMessage = message
            )
        }
    }

    private fun destroyProcessForcibly(proc: Process) {
        runCatching { proc.outputStream.close() }
        runCatching { proc.inputStream.close() }
        runCatching { proc.errorStream.close() }
        runCatching { proc.destroy() }
        if (runCatching { proc.isAlive }.getOrDefault(false)) {
            ioScope.launch {
                runCatching {
                    proc.waitFor(300L, TimeUnit.MILLISECONDS)
                    if (proc.isAlive) {
                        proc.destroyForcibly()
                    }
                }
            }
        }
    }

    private fun handleStaticClient(socket: Socket, canonicalRoot: File, gen: Long) {
        socket.use { client ->
            runCatching {
                client.soTimeout = SOCKET_TIMEOUT_MS
                val input = BufferedInputStream(client.getInputStream())
                val output = BufferedOutputStream(client.getOutputStream())

                val requestLine = readHttpLine(input, MAX_HTTP_HEADER_BYTES) ?: return
                if (requestLine.isBlank()) return

                // Drain remaining request headers safely within bounds
                var headerBytes = 0
                var headerLines = 0
                while (headerLines < MAX_HTTP_HEADER_LINES && headerBytes < MAX_HTTP_HEADER_BYTES) {
                    val line = readHttpLine(input, MAX_HTTP_HEADER_BYTES - headerBytes) ?: break
                    headerBytes += line.length + 2
                    headerLines++
                    if (line.isEmpty()) break
                }

                val parts = requestLine.split(' ')
                if (parts.size < 2) {
                    writeTextResponse(output, 400, "Bad Request", "Malformed HTTP request", headOnly = false)
                    return
                }

                val method = parts[0].uppercase(Locale.ROOT)
                val rawTarget = parts[1]
                if (method != "GET" && method != "HEAD") {
                    writeTextResponse(
                        output = output,
                        statusCode = 405,
                        statusText = "Method Not Allowed",
                        body = "Only GET and HEAD are supported.",
                        headOnly = false,
                        extraHeaders = mapOf("Allow" to "GET, HEAD")
                    )
                    return
                }
                val headOnly = method == "HEAD"

                when (val resolved = resolveStaticTarget(canonicalRoot, rawTarget)) {
                    is StaticTargetResult.BadRequest -> {
                        appendLog(gen, "[static] $method $rawTarget -> 400")
                        writeTextResponse(output, 400, "Bad Request", resolved.reason, headOnly)
                    }
                    is StaticTargetResult.Forbidden -> {
                        appendLog(gen, "[static] $method $rawTarget -> 403 (${resolved.reason})")
                        writeTextResponse(output, 403, "Forbidden", resolved.reason, headOnly)
                    }
                    is StaticTargetResult.NotFound -> {
                        appendLog(gen, "[static] $method $rawTarget -> 404")
                        writeTextResponse(output, 404, "Not Found", "404 Not Found: ${resolved.displayPath}", headOnly)
                    }
                    is StaticTargetResult.ServeFile -> {
                        appendLog(gen, "[static] $method ${resolved.requestPath} -> 200")
                        serveStaticFile(output, resolved.file, headOnly)
                    }
                    is StaticTargetResult.DirectoryListing -> {
                        appendLog(gen, "[static] $method ${resolved.requestPath} -> 200 (index)")
                        val html = buildDirectoryListingHtml(
                            canonicalRoot = canonicalRoot,
                            directory = resolved.directory,
                            segments = resolved.segments
                        )
                        val bytes = html.toByteArray(StandardCharsets.UTF_8)
                        writeHeaders(
                            output = output,
                            statusCode = 200,
                            statusText = "OK",
                            contentType = "text/html; charset=utf-8",
                            contentLength = bytes.size.toLong()
                        )
                        if (!headOnly) {
                            output.write(bytes)
                        }
                        output.flush()
                    }
                }
            }.onFailure { e ->
                if (sessionGeneration.get() == gen) {
                    Log.d(TAG, "Static client connection ended: ${e.message}")
                }
            }
        }
    }

    private sealed class StaticTargetResult {
        data class BadRequest(val reason: String) : StaticTargetResult()
        data class Forbidden(val reason: String) : StaticTargetResult()
        data class NotFound(val displayPath: String) : StaticTargetResult()
        data class ServeFile(val file: File, val requestPath: String) : StaticTargetResult()
        data class DirectoryListing(
            val directory: File,
            val segments: List<String>,
            val requestPath: String
        ) : StaticTargetResult()
    }

    private fun resolveStaticTarget(canonicalRoot: File, rawTarget: String): StaticTargetResult {
        val withoutQuery = rawTarget.substringBefore('?').substringBefore('#')
        val decoded = decodeUrlPath(withoutQuery)
            ?: return StaticTargetResult.BadRequest("Invalid URL encoding")

        if (decoded.contains('\u0000') || decoded.contains('\\')) {
            return StaticTargetResult.Forbidden("Invalid path character")
        }

        val rawSegments = decoded.split('/')
        val cleanSegments = mutableListOf<String>()
        for (segment in rawSegments) {
            when {
                segment.isEmpty() || segment == "." -> continue
                segment == ".." -> return StaticTargetResult.Forbidden("Path traversal is blocked")
                segment in BLOCKED_PATH_SEGMENTS -> return StaticTargetResult.Forbidden("Access to restricted path '$segment' is blocked")
                else -> cleanSegments.add(segment)
            }
        }

        val rootPath: Path = canonicalRoot.toPath()
        val candidate = if (cleanSegments.isEmpty()) {
            canonicalRoot
        } else {
            File(canonicalRoot, cleanSegments.joinToString(File.separator))
        }

        val canonicalTarget = runCatching { candidate.canonicalFile }.getOrNull()
            ?: return StaticTargetResult.BadRequest("Could not canonicalize path")
        val targetPath = canonicalTarget.toPath()

        if (!targetPath.startsWith(rootPath)) {
            return StaticTargetResult.Forbidden("Path escapes workspace boundary")
        }

        // Also block symlinks whose resolved relative path touches a restricted segment
        if (targetPath != rootPath) {
            val relative = rootPath.relativize(targetPath)
            for (i in 0 until relative.nameCount) {
                if (relative.getName(i).toString() in BLOCKED_PATH_SEGMENTS) {
                    return StaticTargetResult.Forbidden("Access to restricted path is blocked")
                }
            }
        }

        if (Files.isSymbolicLink(candidate.toPath()) && !canonicalTarget.exists()) {
            return StaticTargetResult.Forbidden("Broken symlink cannot be served")
        }

        val normalizedPath = "/" + cleanSegments.joinToString("/")
        if (!canonicalTarget.exists()) {
            return StaticTargetResult.NotFound(normalizedPath)
        }

        if (canonicalTarget.isDirectory) {
            val indexCandidate = File(canonicalTarget, "index.html")
            val indexCanonical = runCatching { indexCandidate.canonicalFile }.getOrNull()
            if (indexCanonical != null &&
                indexCanonical.exists() &&
                indexCanonical.isFile &&
                indexCanonical.toPath().startsWith(rootPath)
            ) {
                return StaticTargetResult.ServeFile(indexCanonical, normalizedPath)
            }
            return StaticTargetResult.DirectoryListing(
                directory = canonicalTarget,
                segments = cleanSegments,
                requestPath = normalizedPath
            )
        }

        if (!canonicalTarget.isFile) {
            return StaticTargetResult.NotFound(normalizedPath)
        }

        return StaticTargetResult.ServeFile(canonicalTarget, normalizedPath)
    }

    private fun serveStaticFile(output: OutputStream, file: File, headOnly: Boolean) {
        val mimeType = mimeTypeForExtension(file.extension)
        val length = file.length()
        writeHeaders(
            output = output,
            statusCode = 200,
            statusText = "OK",
            contentType = mimeType,
            contentLength = length
        )
        if (!headOnly) {
            file.inputStream().use { input ->
                val buffer = ByteArray(8192)
                var read: Int
                while (input.read(buffer).also { read = it } != -1) {
                    output.write(buffer, 0, read)
                }
            }
        }
        output.flush()
    }

    private fun writeTextResponse(
        output: OutputStream,
        statusCode: Int,
        statusText: String,
        body: String,
        headOnly: Boolean,
        extraHeaders: Map<String, String> = emptyMap()
    ) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        writeHeaders(
            output = output,
            statusCode = statusCode,
            statusText = statusText,
            contentType = "text/plain; charset=utf-8",
            contentLength = bytes.size.toLong(),
            extraHeaders = extraHeaders
        )
        if (!headOnly) {
            output.write(bytes)
        }
        output.flush()
    }

    private fun writeHeaders(
        output: OutputStream,
        statusCode: Int,
        statusText: String,
        contentType: String,
        contentLength: Long,
        extraHeaders: Map<String, String> = emptyMap()
    ) {
        val sb = StringBuilder()
        sb.append("HTTP/1.1 ").append(statusCode).append(' ').append(statusText).append("\r\n")
        sb.append("Content-Type: ").append(contentType).append("\r\n")
        sb.append("Content-Length: ").append(contentLength).append("\r\n")
        sb.append("Cache-Control: no-store\r\n")
        sb.append("X-Content-Type-Options: nosniff\r\n")
        sb.append("Connection: close\r\n")
        for ((k, v) in extraHeaders) {
            sb.append(k).append(": ").append(v).append("\r\n")
        }
        sb.append("\r\n")
        output.write(sb.toString().toByteArray(StandardCharsets.US_ASCII))
    }

    private fun buildDirectoryListingHtml(
        canonicalRoot: File,
        directory: File,
        segments: List<String>
    ): String {
        val rootPath = canonicalRoot.toPath()
        val displayPath = if (segments.isEmpty()) "/" else "/${segments.joinToString("/")}/"
        val baseHrefPrefix = if (segments.isEmpty()) "/" else "/${segments.joinToString("/") { encodeUrlSegment(it) }}/"

        val entries = directory.listFiles()
            ?.filter { child ->
                if (child.name in BLOCKED_PATH_SEGMENTS) return@filter false
                val childCanonical = runCatching { child.canonicalFile }.getOrNull() ?: return@filter false
                childCanonical.toPath().startsWith(rootPath)
            }
            ?.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
            ?: emptyList()

        val rows = StringBuilder()
        if (segments.isNotEmpty()) {
            val parentSegments = segments.dropLast(1)
            val parentHref = if (parentSegments.isEmpty()) {
                "/"
            } else {
                "/" + parentSegments.joinToString("/") { encodeUrlSegment(it) } + "/"
            }
            rows.append("<li><a class=\"dir\" href=\"").append(parentHref).append("\">.. (Parent Directory)</a><span></span></li>\n")
        }

        for (entry in entries) {
            val encodedName = encodeUrlSegment(entry.name)
            val href = if (entry.isDirectory) "$baseHrefPrefix$encodedName/" else "$baseHrefPrefix$encodedName"
            val escapedLabel = escapeHtml(if (entry.isDirectory) "${entry.name}/" else entry.name)
            val sizeText = if (entry.isDirectory) "Folder" else FileOpener.formatFileSize(entry.length())
            val cssClass = if (entry.isDirectory) "dir" else "file"
            rows.append("<li><a class=\"").append(cssClass).append("\" href=\"").append(href).append("\">")
                .append(escapedLabel).append("</a><span class=\"meta\">").append(escapeHtml(sizeText))
                .append("</span></li>\n")
        }

        if (entries.isEmpty() && segments.isEmpty()) {
            rows.append("<li class=\"empty\">Workspace is empty.</li>\n")
        }

        val escapedTitle = escapeHtml(displayPath)
        return """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1" />
              <title>Index of $escapedTitle</title>
              <style>
                :root { color-scheme: light dark; font-family: system-ui, -apple-system, sans-serif; }
                body { margin: 0; padding: 20px; background: #0f1115; color: #e8eaed; }
                .card { max-width: 720px; margin: 0 auto; background: #181b22; border-radius: 16px; padding: 18px 20px; border: 1px solid #2b303b; }
                h1 { font-size: 1.05rem; margin: 0 0 14px; font-weight: 600; word-break: break-all; color: #c5d1ff; }
                ul { list-style: none; margin: 0; padding: 0; }
                li { display: flex; justify-content: space-between; align-items: center; gap: 12px; padding: 10px 8px; border-top: 1px solid #242934; }
                li:first-child { border-top: none; }
                a { color: #8ab4f8; text-decoration: none; word-break: break-all; }
                a.dir { color: #81c995; font-weight: 600; }
                a:hover { text-decoration: underline; }
                .meta { color: #9aa0a6; font-size: 0.85rem; white-space: nowrap; }
                .empty { color: #9aa0a6; }
              </style>
            </head>
            <body>
              <div class="card">
                <h1>Index of $escapedTitle</h1>
                <ul>
                  $rows
                </ul>
              </div>
            </body>
            </html>
        """.trimIndent()
    }

    private fun detectFromPackageJson(root: File, packageJson: File): DetectedWebProject? {
        val raw = readBoundedText(packageJson) ?: return null
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val scripts = json.optJSONObject("scripts")
        val deps = json.optJSONObject("dependencies")
        val devDeps = json.optJSONObject("devDependencies")

        val devScript = scripts?.optString("dev")?.takeIf { it.isNotBlank() }
        val startScript = scripts?.optString("start")?.takeIf { it.isNotBlank() }
        val mainEntry = json.optString("main").takeIf { it.isNotBlank() }

        fun hasDep(name: String): Boolean =
            (deps?.has(name) == true) || (devDeps?.has(name) == true)

        val isVite = hasDep("vite") ||
            (devScript?.contains("vite", ignoreCase = true) == true) ||
            (startScript?.contains("vite", ignoreCase = true) == true)
        if (isVite) {
            val cmd = when {
                devScript != null -> "npm run dev -- --host 127.0.0.1 --port \${PORT:-5173}"
                startScript != null -> "npm start"
                else -> "npx vite --host 127.0.0.1 --port \${PORT:-5173}"
            }
            return DetectedWebProject(
                kind = WebProjectKind.VITE,
                command = cmd,
                defaultPort = 5173,
                entryHint = "package.json"
            )
        }

        val isNext = hasDep("next") ||
            (devScript?.contains("next", ignoreCase = true) == true) ||
            (startScript?.contains("next", ignoreCase = true) == true)
        if (isNext) {
            val cmd = when {
                devScript != null -> "npm run dev -- -H 127.0.0.1 -p \${PORT:-3000}"
                startScript != null -> "npm start"
                else -> "npx next dev -H 127.0.0.1 -p \${PORT:-3000}"
            }
            return DetectedWebProject(
                kind = WebProjectKind.NEXTJS,
                command = cmd,
                defaultPort = 3000,
                entryHint = "package.json"
            )
        }

        if (devScript != null) {
            return DetectedWebProject(
                kind = WebProjectKind.NODE,
                command = "npm run dev",
                defaultPort = 3000,
                entryHint = "package.json (dev)"
            )
        }

        if (startScript != null) {
            return DetectedWebProject(
                kind = WebProjectKind.NODE,
                command = "npm start",
                defaultPort = 3000,
                entryHint = "package.json (start)"
            )
        }

        val nodeEntry = listOfNotNull(mainEntry, "server.js", "index.js", "app.js")
            .firstOrNull { File(root, it).isFile }
        if (nodeEntry != null) {
            return DetectedWebProject(
                kind = WebProjectKind.NODE,
                command = "node $nodeEntry",
                defaultPort = 3000,
                entryHint = nodeEntry
            )
        }

        return null
    }

    private fun detectPythonProject(root: File): DetectedWebProject? {
        val candidateFiles = listOf("app.py", "main.py", "server.py", "wsgi.py")
            .map { File(root, it) }
            .filter { it.isFile }

        if (candidateFiles.isEmpty()) return null

        val requirementsText = listOf("requirements.txt", "pyproject.toml")
            .map { File(root, it) }
            .filter { it.isFile }
            .mapNotNull { readBoundedText(it) }
            .joinToString("\n")
            .lowercase(Locale.ROOT)

        for (file in candidateFiles) {
            val content = readBoundedText(file) ?: continue
            val lower = content.lowercase(Locale.ROOT)
            val moduleName = file.nameWithoutExtension

            if (lower.contains("fastapi") || lower.contains("uvicorn")) {
                val appVar = FASTAPI_APP_VAR_REGEX.find(content)?.groupValues?.getOrNull(1) ?: "app"
                return DetectedWebProject(
                    kind = WebProjectKind.PYTHON_FASTAPI,
                    command = "python3 -m uvicorn $moduleName:$appVar --host 127.0.0.1 --port \${PORT:-8000} --reload",
                    defaultPort = 8000,
                    entryHint = file.name
                )
            }

            if (lower.contains("from flask") || lower.contains("import flask") || lower.contains("flask(")) {
                return DetectedWebProject(
                    kind = WebProjectKind.PYTHON_FLASK,
                    command = "python3 -m flask --app ${file.name} run --host 127.0.0.1 --port \${PORT:-5000}",
                    defaultPort = 5000,
                    entryHint = file.name
                )
            }

            if (lower.contains("http.server") || lower.contains("simplehttprequesthandler") || lower.contains("threadinghttpserver")) {
                return DetectedWebProject(
                    kind = WebProjectKind.PYTHON_HTTP,
                    command = "python3 ${file.name}",
                    defaultPort = 8000,
                    entryHint = file.name
                )
            }
        }

        val primary = candidateFiles.first()
        if (requirementsText.contains("fastapi") || requirementsText.contains("uvicorn")) {
            return DetectedWebProject(
                kind = WebProjectKind.PYTHON_FASTAPI,
                command = "python3 -m uvicorn ${primary.nameWithoutExtension}:app --host 127.0.0.1 --port \${PORT:-8000} --reload",
                defaultPort = 8000,
                entryHint = primary.name
            )
        }
        if (requirementsText.contains("flask")) {
            return DetectedWebProject(
                kind = WebProjectKind.PYTHON_FLASK,
                command = "python3 -m flask --app ${primary.name} run --host 127.0.0.1 --port \${PORT:-5000}",
                defaultPort = 5000,
                entryHint = primary.name
            )
        }

        return null
    }

    internal fun parseListeningPort(line: String): Int? {
        val clean = stripAnsi(line)
        val lower = clean.lowercase(Locale.ROOT)
        if (lower.contains("eaddrinuse") || lower.contains("address already in use")) {
            return null
        }
        HOST_PORT_REGEX.find(clean)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { port ->
            if (port in 80..65535) return port
        }
        COLON_PORT_REGEX.find(clean)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { port ->
            if (port in 80..65535) return port
        }
        TEXT_PORT_REGEX.find(clean)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { port ->
            if (port in 80..65535) return port
        }
        return null
    }

    internal fun mimeTypeForExtension(extension: String): String {
        val key = extension.lowercase(Locale.ROOT).trimStart('.')
        return MIME_TYPES[key] ?: "application/octet-stream"
    }

    private fun readBoundedText(file: File): String? {
        return runCatching {
            file.inputStream().use { input ->
                val buf = ByteArray(MAX_INSPECT_BYTES)
                val out = ByteArrayOutputStream()
                var total = 0
                while (total < MAX_INSPECT_BYTES) {
                    val n = input.read(buf, 0, MAX_INSPECT_BYTES - total)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    total += n
                }
                out.toString(StandardCharsets.UTF_8.name())
            }
        }.getOrNull()
    }

    private fun readHttpLine(input: InputStream, maxBytes: Int): String? {
        val out = ByteArrayOutputStream()
        var count = 0
        while (count < maxBytes) {
            val b = input.read()
            if (b == -1) {
                return if (out.size() == 0) null else out.toString(StandardCharsets.ISO_8859_1.name())
            }
            count++
            if (b == '\n'.code) break
            if (b != '\r'.code) {
                out.write(b)
            }
        }
        return out.toString(StandardCharsets.ISO_8859_1.name())
    }

    private fun decodeUrlPath(raw: String): String? {
        val bytes = ByteArrayOutputStream(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '%') {
                if (i + 2 >= raw.length) return null
                val hi = Character.digit(raw[i + 1], 16)
                val lo = Character.digit(raw[i + 2], 16)
                if (hi == -1 || lo == -1) return null
                bytes.write((hi shl 4) or lo)
                i += 3
            } else {
                val encoded = ch.toString().toByteArray(StandardCharsets.UTF_8)
                bytes.write(encoded)
                i++
            }
        }
        return bytes.toString(StandardCharsets.UTF_8.name())
    }

    private fun encodeUrlSegment(segment: String): String {
        return URLEncoder.encode(segment, StandardCharsets.UTF_8.name()).replace("+", "%20")
    }

    private fun escapeHtml(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&#39;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private sealed class EntryPathResult {
        data class Valid(val cleanPath: String?) : EntryPathResult()
        data class Invalid(val reason: String) : EntryPathResult()
    }

    private fun sanitizeEntryRelativePath(raw: String?): EntryPathResult {
        if (raw.isNullOrBlank()) return EntryPathResult.Valid(null)
        val trimmed = raw.trim()
        if (trimmed == "." || trimmed == "/") return EntryPathResult.Valid(null)
        if (trimmed.startsWith("/")) {
            return EntryPathResult.Invalid("Entry path must be relative to the project root.")
        }
        if (trimmed.contains('\u0000') || trimmed.contains('\\') || trimmed.contains("://")) {
            return EntryPathResult.Invalid("Entry path contains invalid characters.")
        }
        val rawSegments = trimmed.split('/')
        val cleanSegments = mutableListOf<String>()
        for (segment in rawSegments) {
            when {
                segment.isEmpty() || segment == "." -> continue
                segment == ".." -> return EntryPathResult.Invalid("Path traversal ('..') is not allowed in entry path.")
                segment in BLOCKED_PATH_SEGMENTS -> return EntryPathResult.Invalid("Access to restricted path '$segment' is blocked.")
                else -> cleanSegments.add(segment)
            }
        }
        if (cleanSegments.isEmpty()) return EntryPathResult.Valid(null)
        return EntryPathResult.Valid(cleanSegments.joinToString("/") { encodeUrlSegment(it) })
    }

    private fun buildServerUrl(port: Int, cleanEntryPath: String?): String {
        return if (cleanEntryPath.isNullOrEmpty()) {
            "http://127.0.0.1:$port"
        } else {
            "http://127.0.0.1:$port/$cleanEntryPath"
        }
    }

    private fun stripAnsi(text: String): String = ANSI_ESCAPE_REGEX.replace(text, "")

    private fun canonicalizePath(path: String): String {
        return runCatching { File(path).canonicalPath }.getOrElse { File(path).absolutePath }
    }

    private fun resetLogBuffer(initialLine: String) {
        synchronized(logLock) {
            logBuffer.clear()
            logBuffer.addLast(initialLine)
        }
    }

    private fun appendLogLine(line: String) {
        synchronized(logLock) {
            if (logBuffer.size >= MAX_LOG_LINES) {
                logBuffer.removeFirst()
            }
            logBuffer.addLast(line)
        }
    }

    private fun snapshotLogs(): List<String> {
        synchronized(logLock) {
            return logBuffer.toList()
        }
    }

    private fun appendLog(gen: Long, line: String) {
        if (sessionGeneration.get() != gen) return
        appendLogLine(line)
        val snapshot = snapshotLogs()
        updateStateIfGeneration(gen) { it.copy(logs = snapshot) }
    }

    private inline fun updateStateIfGeneration(
        gen: Long,
        crossinline transform: (WebDevServerState) -> WebDevServerState
    ) {
        if (sessionGeneration.get() != gen) return
        _state.update { current ->
            if (sessionGeneration.get() == gen) transform(current) else current
        }
    }
}
