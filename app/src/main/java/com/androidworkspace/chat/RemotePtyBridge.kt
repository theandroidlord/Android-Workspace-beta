package com.androidworkspace.chat

import android.util.Log
import com.androidworkspace.runtime.PtyNative
import com.androidworkspace.runtime.PtySession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

/**
 * Pure-Kotlin 2D VT100/ANSI screen buffer for resolving interactive Ink/TUI
 * cursor movements, line erasures, and carriage-return overwrites into clean lines.
 */
internal class VtScreenBuffer(
    val rows: Int = 45,
    val cols: Int = 120,
    private val maxScrollback: Int = 400
) {
    private val scrollback = ArrayDeque<String>(maxScrollback)
    private var grid = Array(rows) { CharArray(cols) { ' ' } }
    private var cursorRow = 0
    private var cursorCol = 0

    private enum class ParseState {
        NORMAL,
        ESC,
        CSI,
        OSC,
        OSC_ESC
    }

    private var state = ParseState.NORMAL
    private val seqBuf = StringBuilder()

    @Synchronized
    fun feed(chunk: String) {
        for (ch in chunk) {
            when (state) {
                ParseState.NORMAL -> handleNormalChar(ch)
                ParseState.ESC -> handleEscChar(ch)
                ParseState.CSI -> handleCsiChar(ch)
                ParseState.OSC -> {
                    when (ch) {
                        '\u0007' -> state = ParseState.NORMAL
                        '\u001B' -> state = ParseState.OSC_ESC
                    }
                }
                ParseState.OSC_ESC -> {
                    state = if (ch == '\\') ParseState.NORMAL else ParseState.OSC
                }
            }
        }
    }

    @Synchronized
    fun snapshotLines(): List<String> {
        val result = ArrayList<String>(scrollback.size + rows)
        for (line in scrollback) {
            result.add(line)
        }
        var lastNonBlank = -1
        for (r in 0 until rows) {
            val trimmed = trimRight(grid[r])
            if (trimmed.isNotEmpty()) {
                lastNonBlank = result.size
            }
            result.add(trimmed)
        }
        return if (lastNonBlank < 0) {
            emptyList()
        } else {
            result.subList(0, lastNonBlank + 1)
        }
    }

    @Synchronized
    fun snapshotText(): String = snapshotLines().joinToString("\n")

    @Synchronized
    fun clear() {
        scrollback.clear()
        for (r in 0 until rows) {
            grid[r].fill(' ')
        }
        cursorRow = 0
        cursorCol = 0
        state = ParseState.NORMAL
        seqBuf.setLength(0)
    }

    private fun handleNormalChar(ch: Char) {
        when (ch) {
            '\u001B' -> {
                state = ParseState.ESC
                seqBuf.setLength(0)
            }
            '\r' -> cursorCol = 0
            '\n' -> {
                cursorCol = 0
                lineFeed()
            }
            '\b' -> {
                if (cursorCol > 0) cursorCol--
            }
            '\t' -> {
                val nextTab = ((cursorCol / 8) + 1) * 8
                cursorCol = nextTab.coerceAtMost(cols - 1)
            }
            else -> {
                if (ch.code >= 32) {
                    if (cursorCol >= cols) {
                        cursorCol = 0
                        lineFeed()
                    }
                    grid[cursorRow][cursorCol] = ch
                    cursorCol++
                }
            }
        }
    }

    private fun handleEscChar(ch: Char) {
        when (ch) {
            '[' -> {
                state = ParseState.CSI
                seqBuf.setLength(0)
            }
            ']' -> {
                state = ParseState.OSC
                seqBuf.setLength(0)
            }
            'c' -> {
                clear()
            }
            else -> {
                state = ParseState.NORMAL
            }
        }
    }

    private fun handleCsiChar(ch: Char) {
        if (ch.code in 0x40..0x7E) {
            executeCsi(seqBuf.toString(), ch)
            state = ParseState.NORMAL
            seqBuf.setLength(0)
        } else {
            if (seqBuf.length < 64) {
                seqBuf.append(ch)
            }
        }
    }

    private fun executeCsi(params: String, finalChar: Char) {
        if (params.startsWith("?")) {
            // Private DEC modes: e.g. ?1049h / ?1049l (alt screen), ?25h/l (cursor), ?2004h/l (bracketed paste)
            if ((finalChar == 'h' || finalChar == 'l') && params.contains("1049")) {
                for (r in 0 until rows) {
                    grid[r].fill(' ')
                }
                cursorRow = 0
                cursorCol = 0
            }
            return
        }

        val parts = if (params.isEmpty()) emptyList() else params.split(';')
        fun param(index: Int, defaultVal: Int): Int {
            val raw = parts.getOrNull(index)?.trim().orEmpty()
            return raw.toIntOrNull() ?: defaultVal
        }

        when (finalChar) {
            'A' -> cursorRow = (cursorRow - param(0, 1).coerceAtLeast(1)).coerceAtLeast(0)
            'B' -> cursorRow = (cursorRow + param(0, 1).coerceAtLeast(1)).coerceAtMost(rows - 1)
            'C' -> cursorCol = (cursorCol + param(0, 1).coerceAtLeast(1)).coerceAtMost(cols - 1)
            'D' -> cursorCol = (cursorCol - param(0, 1).coerceAtLeast(1)).coerceAtLeast(0)
            'E' -> {
                cursorRow = (cursorRow + param(0, 1).coerceAtLeast(1)).coerceAtMost(rows - 1)
                cursorCol = 0
            }
            'F' -> {
                cursorRow = (cursorRow - param(0, 1).coerceAtLeast(1)).coerceAtLeast(0)
                cursorCol = 0
            }
            'G' -> cursorCol = (param(0, 1) - 1).coerceIn(0, cols - 1)
            'H', 'f' -> {
                cursorRow = (param(0, 1) - 1).coerceIn(0, rows - 1)
                cursorCol = (param(1, 1) - 1).coerceIn(0, cols - 1)
            }
            'J' -> {
                when (param(0, 0)) {
                    0 -> {
                        for (c in cursorCol until cols) grid[cursorRow][c] = ' '
                        for (r in (cursorRow + 1) until rows) grid[r].fill(' ')
                    }
                    1 -> {
                        for (r in 0 until cursorRow) grid[r].fill(' ')
                        for (c in 0..cursorCol.coerceAtMost(cols - 1)) grid[cursorRow][c] = ' '
                    }
                    2, 3 -> {
                        for (r in 0 until rows) grid[r].fill(' ')
                    }
                }
            }
            'K' -> {
                when (param(0, 0)) {
                    0 -> for (c in cursorCol until cols) grid[cursorRow][c] = ' '
                    1 -> for (c in 0..cursorCol.coerceAtMost(cols - 1)) grid[cursorRow][c] = ' '
                    2 -> grid[cursorRow].fill(' ')
                }
            }
            // 'm' (SGR), 'r', etc. are styling/scroll regions; ignore safely.
        }
    }

    private fun lineFeed() {
        if (cursorRow < rows - 1) {
            cursorRow++
        } else {
            val evicted = trimRight(grid[0])
            if (evicted.isNotEmpty() || scrollback.isNotEmpty()) {
                if (scrollback.size >= maxScrollback) {
                    scrollback.removeFirst()
                }
                scrollback.addLast(evicted)
            }
            for (r in 0 until rows - 1) {
                grid[r] = grid[r + 1]
            }
            grid[rows - 1] = CharArray(cols) { ' ' }
        }
    }

    private fun trimRight(chars: CharArray): String {
        var end = chars.size - 1
        while (end >= 0 && chars[end] == ' ') {
            end--
        }
        return if (end < 0) "" else String(chars, 0, end + 1)
    }
}

internal enum class RemoteOnboardingAction {
    NONE,
    ACCEPT_TOS,
    CONFIRM_ENTER
}

internal data class RemoteTurnSnapshot(
    val assistantText: String,
    val activeStatus: String?,
    val isPromptIdle: Boolean,
    val isReady: Boolean
)

/**
 * Pure-Kotlin parser for `agy --remote-agent` TUI screen snapshots.
 * Separates TUI chrome (borders, prompt box, shortcut hints, spinners) from
 * assistant markdown output and readiness/error signals.
 */
internal object RemotePtyTranscriptParser {

    private val BOX_CHARS = setOf('─', '│', '┌', '┐', '└', '┘', '╭', '╮', '╰', '╯', '█', '▀', '▄', '┼', '├', '┤', '┬', '┴', ' ')

    fun detectOnboarding(screenText: String): RemoteOnboardingAction {
        if (screenText.contains("Terms of Service & Data Use") && screenText.contains("[Done]")) {
            return RemoteOnboardingAction.ACCEPT_TOS
        }
        if (screenText.contains("Choose your color scheme") ||
            screenText.contains("enter Confirm") ||
            screenText.contains("Yes, I trust")
        ) {
            return RemoteOnboardingAction.CONFIRM_ENTER
        }
        return RemoteOnboardingAction.NONE
    }

    fun isSessionReady(lines: List<String>): Boolean {
        return lines.any { line ->
            val trimmed = line.trim()
            trimmed.contains("? for shortcuts") ||
                trimmed.startsWith("❯") ||
                (trimmed.startsWith(">") && !trimmed.startsWith(">>"))
        }
    }

    fun extractFatalError(lines: List<String>): String? {
        for (raw in lines) {
            val line = raw.trim()
            if (line.isBlank()) continue
            val lower = line.lowercase()
            val isHarmlessNotice = lower.contains("error: logging before google.init:") ||
                lower.contains("initialized android local timezone") ||
                lower.contains("qstandardpaths: xdg_runtime_dir not set") ||
                lower.contains("keyringauth:") ||
                lower.contains("config.json not found") ||
                lower.contains("sidecarmanager") ||
                lower.startsWith("proot info:") ||
                lower.startsWith("proot warning:") ||
                lower.startsWith("warning:") ||
                lower.startsWith("info:")
            if (isHarmlessNotice) continue

            if (lower.startsWith("error:") ||
                lower.contains("does not support --print") ||
                lower.contains("eligibility check failed") ||
                lower.contains("permission_denied") ||
                lower.contains("not signed in") ||
                lower.contains("authentication required") ||
                lower.contains("failed to start")
            ) {
                return line
            }
        }
        return null
    }

    fun parseTurn(
        lines: List<String>,
        baselineLineCount: Int,
        lastUserPromptFirstLine: String?
    ): RemoteTurnSnapshot {
        val ready = isSessionReady(lines)
        var startIdx = baselineLineCount.coerceIn(0, lines.size)

        if (!lastUserPromptFirstLine.isNullOrBlank()) {
            val marker = lastUserPromptFirstLine.trim().take(60)
            for (i in (lines.size - 1) downTo 0) {
                val trimmed = lines[i].trim()
                if (trimmed.contains(marker) &&
                    (trimmed.startsWith(">") || trimmed.startsWith("❯") || i >= baselineLineCount - 2)
                ) {
                    startIdx = (i + 1).coerceAtMost(lines.size)
                    break
                }
            }
        }

        // Trim bottom TUI chrome (status bar, shortcut footer, empty prompt input box)
        var endIdx = lines.size
        while (endIdx > startIdx) {
            val t = lines[endIdx - 1].trim()
            if (t.isEmpty() || isFooterOrChromeLine(t)) {
                endIdx--
            } else {
                break
            }
        }

        val contentLines = ArrayList<String>()
        var activeStatus: String? = null
        var hasSpinnerOnScreen = false

        for (i in startIdx until endIdx) {
            val raw = lines[i]
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) {
                if (contentLines.isNotEmpty() && contentLines.last().isNotEmpty()) {
                    contentLines.add("")
                }
                continue
            }
            if (isBorderOrNoiseLine(trimmed) || isFooterOrChromeLine(trimmed)) {
                continue
            }
            if (isSpinnerLine(trimmed)) {
                hasSpinnerOnScreen = true
                val status = trimmed.dropWhile { it in '\u2800'..'\u28FF' || it == ' ' }.trim()
                if (status.isNotEmpty()) {
                    activeStatus = status
                }
                continue
            }
            contentLines.add(raw.trimEnd())
        }

        while (contentLines.isNotEmpty() && contentLines.last().isEmpty()) {
            contentLines.removeAt(contentLines.lastIndex)
        }

        val hasInterruptHint = lines.any {
            val l = it.lowercase()
            l.contains("esc to interrupt") || l.contains("esc to cancel")
        }
        val promptIdle = ready && !hasSpinnerOnScreen && !hasInterruptHint

        return RemoteTurnSnapshot(
            assistantText = contentLines.joinToString("\n"),
            activeStatus = activeStatus,
            isPromptIdle = promptIdle,
            isReady = ready
        )
    }

    private fun isSpinnerLine(trimmed: String): Boolean {
        val first = trimmed.firstOrNull() ?: return false
        return first in '\u2800'..'\u28FF'
    }

    private fun isBorderOrNoiseLine(trimmed: String): Boolean {
        if (trimmed.all { it in BOX_CHARS }) return true
        if (trimmed.startsWith("WARNING: linker:") || trimmed.startsWith("Warning: failed to find")) return true
        if (trimmed.startsWith("[>") || trimmed.startsWith("[?")) return true
        return false
    }

    private fun isFooterOrChromeLine(trimmed: String): Boolean {
        val lower = trimmed.lowercase()
        if (trimmed == ">" || trimmed == "❯" || trimmed.startsWith("> ") || trimmed.startsWith("❯ ")) {
            return true
        }
        if (lower.contains("? for shortcuts") ||
            lower.contains("shift+tab") ||
            lower.contains("esc to interrupt") ||
            lower.contains("esc to cancel") ||
            lower.contains("ctrl+j")
        ) {
            return true
        }
        // Status line at bottom of remote-agent TUI
        if ((lower.startsWith("remote") || lower.contains(" · remote")) &&
            (lower.contains("gemini") || lower.contains("claude") || lower.contains("cli project") || lower.contains("turbo") || lower.contains("request"))
        ) {
            return true
        }
        return false
    }
}

/**
 * Runs `agy --remote-agent` inside an interactive PTY under the hood and bridges
 * its VT100 TUI output into structured chat events for [StreamJsonManager].
 */
internal class RemotePtyBridge(
    private val scope: CoroutineScope,
    private val onReady: () -> Unit,
    private val onAuthDetected: (String) -> Unit,
    private val onStatusUpdate: (String) -> Unit,
    private val onAssistantDelta: (String) -> Unit,
    private val onTurnComplete: (String) -> Unit,
    private val onError: (String) -> Unit,
    private val onProcessExit: (Int) -> Unit
) {
    companion object {
        private const val TAG = "RemotePtyBridge"
        private const val PTY_ROWS = 45
        private const val PTY_COLS = 120
        private const val TURN_IDLE_SETTLE_MS = 650L
    }

    private var ptySession: PtySession? = null
    private var outputJob: Job? = null
    private var settleJob: Job? = null
    private val screenBuffer = VtScreenBuffer(rows = PTY_ROWS, cols = PTY_COLS)

    @Volatile private var readySignaled = false
    @Volatile private var lastOnboardingActionAtMs = 0L
    @Volatile private var turnActive = false
    @Volatile private var hasSeenTurnActivity = false
    @Volatile private var turnBaselineLineCount = 0
    @Volatile private var lastUserPromptFirstLine: String? = null
    @Volatile private var lastEmittedAssistantText = ""
    @Volatile private var lastEmittedStatus = ""

    val isAlive: Boolean
        get() = ptySession?.isAlive == true

    val isReady: Boolean
        get() = readySignaled

    fun start(
        command: List<String>,
        workingDir: File,
        envMap: Map<String, String>
    ) {
        stop(gracePeriodMs = 0L)
        screenBuffer.clear()
        readySignaled = false
        turnActive = false
        hasSeenTurnActivity = false
        turnBaselineLineCount = 0
        lastUserPromptFirstLine = null
        lastEmittedAssistantText = ""
        lastEmittedStatus = ""

        val cmd = command.firstOrNull() ?: throw IllegalStateException("Empty PTY command")
        val argv = if (command.size > 1) command.drop(1).toTypedArray() else emptyArray()
        val ptyEnv = LinkedHashMap<String, String>(envMap.size + 4).apply {
            putAll(envMap)
            put("TERM", "xterm-256color")
            put("COLORTERM", "truecolor")
            put("COLUMNS", PTY_COLS.toString())
            put("LINES", PTY_ROWS.toString())
        }
        val envArray = ptyEnv.entries.map { "${it.key}=${it.value}" }.toTypedArray()

        val ptyResult = PtyNative.forkPty(
            rows = PTY_ROWS,
            cols = PTY_COLS,
            command = cmd,
            argv = argv,
            envp = envArray,
            cwd = workingDir.absolutePath
        ) ?: throw IllegalStateException("PtyNative.forkPty returned null for agy --remote-agent")

        val session = PtySession(
            sessionId = "remote-${UUID.randomUUID()}",
            masterFd = ptyResult[0],
            pid = ptyResult[1],
            scope = scope,
            onExit = { code ->
                Log.i(TAG, "Remote PTY exited with code $code")
                if (turnActive) {
                    turnActive = false
                    onTurnComplete(lastEmittedAssistantText)
                }
                onProcessExit(code)
            }
        )
        ptySession = session

        outputJob = scope.launch(Dispatchers.IO) {
            session.outputFlow.collect { chunk ->
                screenBuffer.feed(chunk)
                processScreenSnapshot(session)
            }
        }
    }

    private fun processScreenSnapshot(session: PtySession) {
        val lines = screenBuffer.snapshotLines()
        val fullText = lines.joinToString("\n")

        // Check for auth URLs in raw screen text
        for (line in lines) {
            if (line.contains("https://") && (line.contains("google") || line.contains("oauth") || line.contains("auth"))) {
                onAuthDetected(line)
            }
        }

        // Check for fatal startup/runtime errors
        if (!readySignaled) {
            RemotePtyTranscriptParser.extractFatalError(lines)?.let { err ->
                onError(err)
            }
        }

        // Handle first-run onboarding TUI screens automatically
        if (!readySignaled) {
            val now = System.currentTimeMillis()
            when (RemotePtyTranscriptParser.detectOnboarding(fullText)) {
                RemoteOnboardingAction.ACCEPT_TOS -> {
                    if (now - lastOnboardingActionAtMs > 600L) {
                        lastOnboardingActionAtMs = now
                        scope.launch(Dispatchers.IO) {
                            session.write("\u001B[B")
                            delay(80L)
                            session.write("\u001B[C")
                            delay(80L)
                            session.write("\r")
                        }
                    }
                    return
                }
                RemoteOnboardingAction.CONFIRM_ENTER -> {
                    if (now - lastOnboardingActionAtMs > 600L) {
                        lastOnboardingActionAtMs = now
                        session.write("\r")
                    }
                    return
                }
                RemoteOnboardingAction.NONE -> Unit
            }
        }

        val parsed = RemotePtyTranscriptParser.parseTurn(
            lines = lines,
            baselineLineCount = turnBaselineLineCount,
            lastUserPromptFirstLine = lastUserPromptFirstLine
        )

        if (!readySignaled && parsed.isReady) {
            readySignaled = true
            onReady()
        }

        if (!turnActive) return

        val status = parsed.activeStatus
        if (!status.isNullOrBlank()) {
            hasSeenTurnActivity = true
            if (status != lastEmittedStatus) {
                lastEmittedStatus = status
                onStatusUpdate(status)
            }
        }

        if (parsed.assistantText.isNotBlank() && parsed.assistantText != lastEmittedAssistantText) {
            hasSeenTurnActivity = true
            lastEmittedAssistantText = parsed.assistantText
            onAssistantDelta(parsed.assistantText)
        }

        if (hasSeenTurnActivity && parsed.isPromptIdle) {
            scheduleTurnSettle()
        } else {
            settleJob?.cancel()
            settleJob = null
        }
    }

    private fun scheduleTurnSettle() {
        settleJob?.cancel()
        settleJob = scope.launch(Dispatchers.IO) {
            delay(TURN_IDLE_SETTLE_MS)
            if (!isActive || !turnActive) return@launch
            val lines = screenBuffer.snapshotLines()
            val parsed = RemotePtyTranscriptParser.parseTurn(
                lines = lines,
                baselineLineCount = turnBaselineLineCount,
                lastUserPromptFirstLine = lastUserPromptFirstLine
            )
            if (parsed.isPromptIdle) {
                val finalText = parsed.assistantText.ifBlank { lastEmittedAssistantText }
                turnActive = false
                hasSeenTurnActivity = false
                onTurnComplete(finalText)
            }
        }
    }

    suspend fun sendPrompt(prompt: String) {
        val session = ptySession ?: throw IllegalStateException("Remote VM PTY session is not running")
        if (!session.isAlive) throw IllegalStateException("Remote VM PTY session exited")

        settleJob?.cancel()
        settleJob = null

        val lines = screenBuffer.snapshotLines()
        turnBaselineLineCount = lines.size
        lastUserPromptFirstLine = prompt.lineSequence().firstOrNull { it.isNotBlank() }?.trim()
        lastEmittedAssistantText = ""
        lastEmittedStatus = ""
        hasSeenTurnActivity = false
        turnActive = true

        val normalized = prompt.replace("\r\n", "\n").replace("\r", "\n")
        if (normalized.contains('\n')) {
            // Use bracketed paste so Ink inserts newlines instead of submitting on the first line
            session.write("\u001B[200~$normalized\u001B[201~")
            delay(40L)
            session.write("\r")
        } else {
            session.write("$normalized\r")
        }
    }

    fun sendInterrupt() {
        val session = ptySession ?: return
        if (session.isAlive) {
            settleJob?.cancel()
            settleJob = null
            turnActive = false
            hasSeenTurnActivity = false
            session.write("\u001B")
        }
    }

    fun stop(gracePeriodMs: Long = 500L) {
        settleJob?.cancel()
        settleJob = null
        outputJob?.cancel()
        outputJob = null
        turnActive = false
        hasSeenTurnActivity = false

        val session = ptySession
        ptySession = null
        if (session != null) {
            if (gracePeriodMs > 0L && session.isAlive) {
                runCatching { session.write("/exit\r") }
            }
            session.terminate(gracePeriodMs = gracePeriodMs)
        }
    }
}
