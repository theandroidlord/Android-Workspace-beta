package com.androidworkspace.runtime

import android.content.Context
import android.os.Build
import com.androidworkspace.service.ChatLogger
import com.androidworkspace.service.LogLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Collects deep diagnostic telemetry when GitHub Copilot CLI fails or crashes
 * (e.g. PRoot signal 11 / SIGSEGV, ELF header or musl linker failures, V8 VA-space errors)
 * and writes structured reports to [ChatLogger] under tag `"COPILOT"`.
 */
object CopilotDiagnostics {

    private const val MIN_DIAGNOSTIC_INTERVAL_MS = 10_000L
    private const val PROBE_TIMEOUT_MS = 8_000L
    private val diagMutex = Mutex()

    @Volatile
    private var lastRunAtMs: Long = 0L

    suspend fun logCrashDiagnostics(
        context: Context,
        trigger: String,
        exitCode: Int? = null,
        extraContext: String? = null,
        force: Boolean = false
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!force && (now - lastRunAtMs) < MIN_DIAGNOSTIC_INTERVAL_MS) {
            return@withContext
        }
        if (!diagMutex.tryLock()) return@withContext
        try {
            val recheckNow = System.currentTimeMillis()
            if (!force && (recheckNow - lastRunAtMs) < MIN_DIAGNOSTIC_INTERVAL_MS) {
                return@withContext
            }
            lastRunAtMs = recheckNow

            val appContext = context.applicationContext
            val logger = ChatLogger.getInstance(appContext)
            val alpineManager = AlpineManager.getInstance(appContext)
            val installManager = CopilotInstallManager.getInstance(appContext)
            val authManager = CopilotAuthManager(appContext)
            val alpineDir = alpineManager.alpineDir
            val hostBin = installManager.getHostBinaryFile()
            val guestBin = installManager.getGuestBinaryPath()
            val prootBin = ProotRunner.getProotBinary(appContext)
            val prootLoader = ProotRunner.getProotLoader(appContext)

            logger.logCopilot(
                "[Diag] Collecting Copilot crash diagnostics (trigger=$trigger, exitCode=${exitCode ?: "unknown"})",
                buildString {
                    extraContext?.takeIf { it.isNotBlank() }?.let {
                        appendLine("context: $it")
                    }
                    appendLine("abi=${Build.SUPPORTED_ABIS.joinToString(",")}, android=${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
                    appendLine("prootBin=${prootBin.absolutePath} (exists=${prootBin.exists()}, len=${prootBin.length()})")
                    appendLine("prootLoader=${prootLoader.absolutePath} (exists=${prootLoader.exists()}, len=${prootLoader.length()})")
                    appendLine("installedVersion=${installManager.getInstalledVersion() ?: "(none)"}, guestBin=$guestBin")
                    appendLine("elf=${CopilotElfInspector.inspectElfSummary(hostBin)}")
                    appendLine("glibcRuntime=${CopilotInstallManager.hasGlibcRuntime(alpineDir)}")
                    appendLine("auth=${authManager.describeAuthStateForLog()}")
                }.trim(),
                LogLevel.INFO
            )

            // 1. Inspect ~/.copilot/logs/* and ~/.copilot/pkg/* on disk
            logCopilotDiskArtifacts(logger, authManager.getConfigDir())

            if (!alpineManager.isInstalled()) {
                logger.logCopilot("[Diag] Alpine rootfs is not installed; skipping guest probes.", level = LogLevel.WARN)
                return@withContext
            }

            // 2. Kernel VA bits, ASLR, page size, glibc libs, and ldd output
            val envProbeScript = """
                echo "UNAME=${'$'}(uname -a 2>&1)"
                echo "ALPINE=${'$'}(cat /etc/alpine-release 2>/dev/null || echo unknown)"
                echo "PAGESIZE=${'$'}(getconf PAGESIZE 2>/dev/null || echo unknown)"
                echo "ASLR=${'$'}(cat /proc/sys/kernel/randomize_va_space 2>/dev/null || echo unreadable)"
                echo "NODE_BIN=${'$'}(command -v node 2>/dev/null || echo none) ${'$'}(node --version 2>/dev/null || true)"
                echo "GLIBC_LIBS=${'$'}(ls -1 /lib/aarch64-linux-gnu 2>/dev/null | tr '\n' ' ')"
                echo "--- MAPS_TAIL ---"
                tail -n 6 /proc/self/maps 2>/dev/null || true
                echo "--- LDD ---"
                /lib/ld-linux-aarch64.so.1 --list "$guestBin" 2>&1 || ldd "$guestBin" 2>&1 || true
            """.trimIndent()

            val envRes = runCatching {
                ProotRunner.execute(
                    context = appContext,
                    alpineDir = alpineDir,
                    command = listOf("/bin/sh", "-c", envProbeScript),
                    timeoutMs = PROBE_TIMEOUT_MS
                )
            }.getOrElse { err ->
                logger.logCopilot("[Diag] Guest env probe threw: ${err.message}", err.stackTraceToString(), LogLevel.WARN)
                null
            }
            if (envRes != null) {
                logger.logCopilot(
                    "[Diag] Guest kernel, VA & library probe (exit=${envRes.exitCode}, ${envRes.durationMs}ms)",
                    formatCombinedOutput(envRes, maxLines = 60),
                    if (envRes.exitCode == 0) LogLevel.INFO else LogLevel.WARN
                )
            }

            // 3. Run copilot --version with PROOT_VERBOSE=9 to pinpoint the exact syscall/mmap before SIGSEGV
            if (hostBin.exists()) {
                val copilotBinds = ProotRunner.copilotExtraBinds(appContext, alpineDir)
                val traceRes = runCatching {
                    ProotRunner.execute(
                        context = appContext,
                        alpineDir = alpineDir,
                        command = listOf(guestBin, "--version"),
                        extraBinds = copilotBinds,
                        timeoutMs = PROBE_TIMEOUT_MS,
                        extraEnv = mapOf(
                            "COPILOT_HOME" to "/root/.copilot",
                            "COPILOT_AUTO_UPDATE" to "false",
                            "PROOT_VERBOSE" to "9"
                        )
                    )
                }.getOrElse { err ->
                    logger.logCopilot("[Diag] PROOT_VERBOSE=9 probe threw: ${err.message}", err.stackTraceToString(), LogLevel.WARN)
                    null
                }
                if (traceRes != null) {
                    val traceTail = formatTailLines(
                        traceRes.stdout + "\n" + traceRes.stderr,
                        maxLines = 90
                    )
                    logger.logCopilot(
                        "[Diag] PROOT_VERBOSE=9 trace for $guestBin --version (exit=${traceRes.exitCode}, ${traceRes.durationMs}ms)",
                        traceTail,
                        if (traceRes.exitCode == 0) LogLevel.INFO else LogLevel.WARN
                    )
                }

                // 4. Quick A/B runtime probes (V8 --jitless, --max-old-space-size, direct ld-linux-aarch64)
                val abProbes = listOf(
                    "jitless" to mapOf("NODE_OPTIONS" to "--jitless"),
                    "small_heap_no_uring" to mapOf("NODE_OPTIONS" to "--max-old-space-size=256", "UV_USE_IO_URING" to "0")
                )
                val abSummary = StringBuilder()
                for ((label, envOverrides) in abProbes) {
                    val probeRes = runCatching {
                        ProotRunner.execute(
                            context = appContext,
                            alpineDir = alpineDir,
                            command = listOf(guestBin, "--version"),
                            extraBinds = copilotBinds,
                            timeoutMs = PROBE_TIMEOUT_MS,
                            extraEnv = mapOf(
                                "COPILOT_HOME" to "/root/.copilot",
                                "COPILOT_AUTO_UPDATE" to "false"
                            ) + envOverrides
                        )
                    }.getOrNull()
                    abSummary.appendLine(
                        "$label: exit=${probeRes?.exitCode ?: "err"} (${probeRes?.durationMs ?: 0}ms) -> " +
                            (probeRes?.let { formatTailLines(it.stdout + "\n" + it.stderr, maxLines = 4).replace('\n', ' ') } ?: "failed")
                    )
                }
                val ldLinuxRes = runCatching {
                    ProotRunner.execute(
                        context = appContext,
                        alpineDir = alpineDir,
                        command = listOf("/lib/ld-linux-aarch64.so.1", guestBin, "--version"),
                        extraBinds = copilotBinds,
                        timeoutMs = PROBE_TIMEOUT_MS,
                        extraEnv = mapOf(
                            "COPILOT_HOME" to "/root/.copilot",
                            "COPILOT_AUTO_UPDATE" to "false"
                        )
                    )
                }.getOrNull()
                abSummary.appendLine(
                    "direct_ld_linux: exit=${ldLinuxRes?.exitCode ?: "err"} (${ldLinuxRes?.durationMs ?: 0}ms) -> " +
                        (ldLinuxRes?.let { formatTailLines(it.stdout + "\n" + it.stderr, maxLines = 4).replace('\n', ' ') } ?: "failed")
                )

                logger.logCopilot(
                    "[Diag] Copilot A/B startup probes",
                    abSummary.toString().trim(),
                    LogLevel.INFO
                )
            }
        } finally {
            diagMutex.unlock()
        }
    }

    private fun logCopilotDiskArtifacts(logger: ChatLogger, configDir: File) {
        val logsDir = File(configDir, "logs")
        val pkgDir = File(configDir, "pkg")
        val sb = StringBuilder()

        if (logsDir.exists() && logsDir.isDirectory) {
            val logFiles = logsDir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
            sb.appendLine("logsDir: ${logFiles.size} file(s): ${logFiles.take(5).joinToString(", ") { "${it.name}(size=${it.length()}, mtime=${it.lastModified()})" }}")
            val newest = logFiles.firstOrNull { it.isFile && it.length() > 0L }
            if (newest != null) {
                val tail = runCatching {
                    newest.readLines(Charsets.UTF_8).takeLast(30).joinToString("\n")
                }.getOrElse { "readError=${it.message}" }
                sb.appendLine("--- newest copilot log (${newest.name}) tail ---")
                sb.appendLine(tail)
            }
        } else {
            sb.appendLine("logsDir: missing")
        }

        if (pkgDir.exists() && pkgDir.isDirectory) {
            val subdirs = pkgDir.walkTopDown().maxDepth(3)
                .filter { it != pkgDir }
                .map { "${it.relativeTo(pkgDir).path}(${if (it.isDirectory) "dir" else "size=${it.length()}"})" }
                .take(25)
                .toList()
            sb.appendLine("pkgDir entries: ${if (subdirs.isEmpty()) "(empty)" else subdirs.joinToString(", ")}")
        } else {
            sb.appendLine("pkgDir: missing")
        }

        logger.logCopilot("[Diag] ~/.copilot disk artifacts & internal logs", sb.toString().trim(), LogLevel.INFO)
    }

    private fun formatCombinedOutput(res: CommandResult, maxLines: Int): String {
        val combined = buildString {
            if (res.stdout.isNotBlank()) appendLine(res.stdout.trim())
            if (res.stderr.isNotBlank()) {
                appendLine("--- stderr ---")
                appendLine(res.stderr.trim())
            }
        }.trim()
        return if (combined.isEmpty()) "(no output)" else formatTailLines(combined, maxLines)
    }

    private fun formatTailLines(raw: String, maxLines: Int): String {
        val lines = raw.lines().filter { it.isNotBlank() }
        if (lines.isEmpty()) return "(no output)"
        return if (lines.size <= maxLines) {
            lines.joinToString("\n")
        } else {
            "... (${lines.size - maxLines} earlier lines omitted)\n" + lines.takeLast(maxLines).joinToString("\n")
        }
    }
}
