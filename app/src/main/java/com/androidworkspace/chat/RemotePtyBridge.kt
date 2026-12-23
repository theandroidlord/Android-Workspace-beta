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
 * Pure-Kotlin 2D VT100/xterm/ECMA-48 headless terminal emulator for resolving
 * interactive Bubble Tea v2 / Ultraviolet / Glamour TUI cursor movements,
 * scroll regions (DECSTBM), alternate screen switches, synchronized output (?2026),
 * wide Unicode graphemes, and soft-wrapped lines into clean logical lines.
 */
internal class VtScreenBuffer(
    val rows: Int = 45,
    val cols: Int = 140,
    private val maxScrollback: Int = 10000,
    private val onReply: ((String) -> Unit)? = null
) {
    private class ScreenRow(cols: Int) {
        val cells = Array(cols) { " " }
        var wrapped: Boolean = false

        fun clear() {
            cells.fill(" ")
            wrapped = false
        }

        fun copyFrom(other: ScreenRow) {
            System.arraycopy(other.cells, 0, cells, 0, cells.size)
            wrapped = other.wrapped
        }
    }

    private data class ScrollbackEntry(
        val text: String,
        val wrapped: Boolean
    )

    private data class ScreenSnapshotState(
        val grid: Array<ScreenRow>,
        val cursorRow: Int,
        val cursorCol: Int,
        val savedCursorRow: Int,
        val savedCursorCol: Int,
        val scrollTop: Int,
        val scrollBottom: Int,
        val pendingWrap: Boolean
    )

    companion object {
        private const val WIDE_CONT = ""
        private const val MAX_CSI_SEQ_LEN = 256
        private const val MAX_OSC_SEQ_LEN = 512
        private const val MAX_STRING_SEQ_LEN = 8192

        private val SUPPORTED_DEC_MODES = setOf(25, 1049, 2004, 2026, 2027)

        internal fun charDisplayWidth(cp: Int): Int {
            if (cp < 0x20 || cp == 0x7F || cp in 0x80..0x9F) return 0
            if (cp == 0x200D || cp == 0x200C || cp == 0x200B || cp == 0xFEFF) return 0
            if (cp in 0xFE00..0xFE0F || cp in 0xE0100..0xE01EF) return 0
            if (cp in 0x1F3FB..0x1F3FF) return 0
            if (cp in 0x1160..0x11FF) return 0
            val type = Character.getType(cp)
            if (type == Character.NON_SPACING_MARK.toInt() ||
                type == Character.ENCLOSING_MARK.toInt() ||
                type == Character.FORMAT.toInt()
            ) {
                return 0
            }
            if (isWideCodePoint(cp)) return 2
            return 1
        }

        private fun isWideCodePoint(cp: Int): Boolean {
            return (cp in 0x1100..0x115F) ||
                (cp == 0x2329 || cp == 0x232A) ||
                (cp in 0x231A..0x231B) ||
                (cp in 0x23E9..0x23F3) ||
                (cp in 0x23F8..0x23FA) ||
                (cp in 0x25FD..0x25FE) ||
                (cp in 0x2614..0x2615) ||
                (cp in 0x2648..0x2653) ||
                cp == 0x267F || cp == 0x2693 || cp == 0x26A1 ||
                (cp in 0x26AA..0x26AB) ||
                (cp in 0x26BD..0x26BE) ||
                (cp in 0x26C4..0x26C5) ||
                cp == 0x26CE || cp == 0x26D4 || cp == 0x26EA ||
                (cp in 0x26F2..0x26F3) ||
                cp == 0x26F5 || cp == 0x26FA || cp == 0x26FD ||
                cp == 0x2705 ||
                (cp in 0x270A..0x270B) ||
                cp == 0x2728 || cp == 0x274C || cp == 0x274E ||
                (cp in 0x2753..0x2755) || cp == 0x2757 ||
                (cp in 0x2795..0x2797) || cp == 0x27B0 || cp == 0x27BF ||
                (cp in 0x2B1B..0x2B1C) || cp == 0x2B50 || cp == 0x2B55 ||
                (cp in 0x2E80..0x303E) ||
                (cp in 0x3040..0x33FF) ||
                (cp in 0x3400..0x4DBF) ||
                (cp in 0x4E00..0x9FFF) ||
                (cp in 0xA960..0xA97F) ||
                (cp in 0xAC00..0xD7AF) ||
                (cp in 0xF900..0xFAFF) ||
                (cp in 0xFE10..0xFE19) ||
                (cp in 0xFE30..0xFE6F) ||
                (cp in 0xFF01..0xFF60) ||
                (cp in 0xFFE0..0xFFE6) ||
                (cp in 0x1F000..0x1F2FF) ||
                (cp in 0x1F300..0x1FAFF) ||
                (cp in 0x20000..0x2FA1F) ||
                (cp in 0x30000..0x3FFFD)
        }
    }

    private val scrollback = ArrayDeque<ScrollbackEntry>(maxScrollback.coerceAtLeast(1))
    private var grid = Array(rows) { ScreenRow(cols) }
    private var cursorRow = 0
    private var cursorCol = 0
    private var savedCursorRow = 0
    private var savedCursorCol = 0
    private var scrollTop = 0
    private var scrollBottom = rows - 1
    private var pendingWrap = false
    private var inAltScreen = false
    private var savedPrimaryScreen: ScreenSnapshotState? = null
    private var syncOutputActive = false
    private var evictedScrollbackLines = 0L
    private var lastPrintableGlyph = " "
    private var lastPrintableWidth = 1
    private var pendingHighSurrogate: Char? = null

    private enum class ParseState {
        NORMAL,
        ESC,
        ESC_INTERMEDIATE,
        CSI,
        OSC,
        OSC_ESC,
        STRING_IGNORE,
        STRING_IGNORE_ESC
    }

    private var state = ParseState.NORMAL
    private val seqBuf = StringBuilder()
    private val oscBuf = StringBuilder()
    private var stringSeqLen = 0

    @Synchronized
    fun isSyncOutputActive(): Boolean = syncOutputActive

    @Synchronized
    fun feed(chunk: String) {
        for (ch in chunk) {
            if (state == ParseState.NORMAL) {
                val hi = pendingHighSurrogate
                if (hi != null) {
                    pendingHighSurrogate = null
                    if (ch.isLowSurrogate()) {
                        val cp = Character.toCodePoint(hi, ch)
                        writeCodePoint(cp, String(charArrayOf(hi, ch)))
                        continue
                    } else {
                        // Unpaired high surrogate; ignore safely and process current char
                    }
                }
                if (ch.isHighSurrogate()) {
                    pendingHighSurrogate = ch
                    continue
                }
            } else {
                pendingHighSurrogate = null
            }

            // ECMA-48 CAN (0x18) and SUB (0x1A) abort any escape/control sequence in progress
            if (ch == '\u0018' || ch == '\u001A') {
                state = ParseState.NORMAL
                seqBuf.setLength(0)
                oscBuf.setLength(0)
                stringSeqLen = 0
                continue
            }

            when (state) {
                ParseState.NORMAL -> handleNormalChar(ch)
                ParseState.ESC -> handleEscChar(ch)
                ParseState.ESC_INTERMEDIATE -> {
                    if (ch.code !in 0x20..0x2F) {
                        state = ParseState.NORMAL
                    }
                }
                ParseState.CSI -> handleCsiChar(ch)
                ParseState.OSC -> handleOscChar(ch)
                ParseState.OSC_ESC -> {
                    if (ch == '\\') {
                        handleOscComplete()
                        state = ParseState.NORMAL
                    } else {
                        state = ParseState.OSC
                        if (oscBuf.length < MAX_OSC_SEQ_LEN) {
                            oscBuf.append('\u001B').append(ch)
                        }
                    }
                }
                ParseState.STRING_IGNORE -> {
                    stringSeqLen++
                    if (ch == '\u001B') {
                        state = ParseState.STRING_IGNORE_ESC
                    } else if (ch == '\u009C' || stringSeqLen >= MAX_STRING_SEQ_LEN) {
                        state = ParseState.NORMAL
                        stringSeqLen = 0
                    }
                }
                ParseState.STRING_IGNORE_ESC -> {
                    if (ch == '\\') {
                        state = ParseState.NORMAL
                        stringSeqLen = 0
                    } else {
                        state = ParseState.STRING_IGNORE
                    }
                }
            }
        }
    }

    @Synchronized
    fun evictedCount(): Long = evictedScrollbackLines

    @Synchronized
    fun snapshotLines(): List<String> {
        val logical = ArrayList<String>(scrollback.size + rows)
        val lineBuilder = StringBuilder()
        var buildingSoftLine = false

        fun flushLogical(rawText: String, wrapped: Boolean) {
            if (!buildingSoftLine) {
                lineBuilder.setLength(0)
            }
            lineBuilder.append(rawText)
            if (wrapped) {
                buildingSoftLine = true
            } else {
                logical.add(trimRightString(lineBuilder.toString()))
                lineBuilder.setLength(0)
                buildingSoftLine = false
            }
        }

        if (!inAltScreen) {
            for (entry in scrollback) {
                flushLogical(entry.text, entry.wrapped)
            }
        }

        // Find last non-blank grid row so trailing empty screen rows don't pollute output
        var lastNonBlankGrid = -1
        for (r in 0 until rows) {
            if (rowHasContent(grid[r]) || grid[r].wrapped) {
                lastNonBlankGrid = r
            }
        }

        for (r in 0..lastNonBlankGrid) {
            val row = grid[r]
            val raw = rowToRawString(row, trimTrailing = !row.wrapped)
            flushLogical(raw, row.wrapped)
        }

        if (buildingSoftLine) {
            logical.add(trimRightString(lineBuilder.toString()))
        }

        var lastNonBlankLogical = -1
        for (i in logical.indices) {
            if (logical[i].isNotEmpty()) {
                lastNonBlankLogical = i
            }
        }
        return if (lastNonBlankLogical < 0) {
            emptyList()
        } else {
            logical.subList(0, lastNonBlankLogical + 1)
        }
    }

    @Synchronized
    fun snapshotText(): String = snapshotLines().joinToString("\n")

    @Synchronized
    fun clear() {
        scrollback.clear()
        evictedScrollbackLines = 0L
        for (r in 0 until rows) {
            grid[r].clear()
        }
        cursorRow = 0
        cursorCol = 0
        savedCursorRow = 0
        savedCursorCol = 0
        scrollTop = 0
        scrollBottom = rows - 1
        pendingWrap = false
        inAltScreen = false
        savedPrimaryScreen = null
        syncOutputActive = false
        lastPrintableGlyph = " "
        lastPrintableWidth = 1
        pendingHighSurrogate = null
        state = ParseState.NORMAL
        seqBuf.setLength(0)
        oscBuf.setLength(0)
        stringSeqLen = 0
    }

    private fun handleNormalChar(ch: Char) {
        when (ch) {
            '\u001B' -> {
                state = ParseState.ESC
                seqBuf.setLength(0)
            }
            '\u009B' -> {
                state = ParseState.CSI
                seqBuf.setLength(0)
            }
            '\u009D' -> {
                state = ParseState.OSC
                oscBuf.setLength(0)
            }
            '\u0090', '\u0098', '\u009E', '\u009F' -> {
                state = ParseState.STRING_IGNORE
                stringSeqLen = 0
            }
            '\u009C' -> Unit
            '\r' -> {
                cursorCol = 0
                pendingWrap = false
            }
            '\n', '\u000B', '\u000C' -> {
                // Bare LF keeps the column: the TUI runs in raw mode and uses LF to move straight down.
                pendingWrap = false
                lineFeed()
            }
            '\b' -> {
                pendingWrap = false
                if (cursorCol > 0) cursorCol--
            }
            '\t' -> {
                pendingWrap = false
                val nextTab = ((cursorCol / 8) + 1) * 8
                cursorCol = nextTab.coerceAtMost(cols - 1)
            }
            '\u007F' -> Unit
            else -> {
                val code = ch.code
                if (code < 0x20 || code in 0x80..0x9F) return
                writeCodePoint(code, ch.toString())
            }
        }
    }

    private fun writeCodePoint(cp: Int, glyph: String) {
        val width = charDisplayWidth(cp)
        if (width == 0) {
            appendCombiningToPreviousCell(glyph)
            return
        }

        if (width == 2 && cols >= 2) {
            if (pendingWrap || cursorCol >= cols - 1) {
                grid[cursorRow].wrapped = true
                cursorCol = 0
                pendingWrap = false
                lineFeed()
            }
            clearWideOverlap(cursorRow, cursorCol)
            clearWideOverlap(cursorRow, cursorCol + 1)
            grid[cursorRow].cells[cursorCol] = glyph
            grid[cursorRow].cells[cursorCol + 1] = WIDE_CONT
            lastPrintableGlyph = glyph
            lastPrintableWidth = 2
            if (cursorCol + 2 < cols) {
                cursorCol += 2
            } else {
                cursorCol = cols - 1
                pendingWrap = true
            }
            return
        }

        // Width 1 (or terminal is 1-col wide)
        if (pendingWrap) {
            grid[cursorRow].wrapped = true
            cursorCol = 0
            pendingWrap = false
            lineFeed()
        }
        clearWideOverlap(cursorRow, cursorCol)
        grid[cursorRow].cells[cursorCol] = glyph
        lastPrintableGlyph = glyph
        lastPrintableWidth = 1
        if (cursorCol + 1 < cols) {
            cursorCol++
        } else {
            pendingWrap = true
        }
    }

    private fun appendCombiningToPreviousCell(glyph: String) {
        var col = if (pendingWrap) cursorCol else cursorCol - 1
        if (col < 0) return
        val cells = grid[cursorRow].cells
        if (cells[col] == WIDE_CONT && col > 0) {
            col--
        }
        val current = cells[col]
        if (current != WIDE_CONT && current.length < 32) {
            cells[col] = current + glyph
        }
    }

    private fun clearWideOverlap(r: Int, c: Int) {
        val cells = grid[r].cells
        if (cells[c] == WIDE_CONT && c > 0) {
            cells[c - 1] = " "
            cells[c] = " "
        } else if (c + 1 < cols && cells[c + 1] == WIDE_CONT) {
            cells[c] = " "
            cells[c + 1] = " "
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
                oscBuf.setLength(0)
            }
            'P', '_', '^', 'X' -> {
                state = ParseState.STRING_IGNORE
                stringSeqLen = 0
            }
            '(', ')', '*', '+', '#', '%', ' ' -> {
                state = ParseState.ESC_INTERMEDIATE
            }
            '7' -> {
                savedCursorRow = cursorRow
                savedCursorCol = cursorCol
                state = ParseState.NORMAL
            }
            '8' -> {
                cursorRow = savedCursorRow.coerceIn(0, rows - 1)
                cursorCol = savedCursorCol.coerceIn(0, cols - 1)
                pendingWrap = false
                state = ParseState.NORMAL
            }
            'D' -> {
                pendingWrap = false
                lineFeed()
                state = ParseState.NORMAL
            }
            'E' -> {
                pendingWrap = false
                cursorCol = 0
                lineFeed()
                state = ParseState.NORMAL
            }
            'M' -> {
                pendingWrap = false
                reverseIndex()
                state = ParseState.NORMAL
            }
            'c' -> {
                clear()
            }
            else -> {
                state = ParseState.NORMAL
            }
        }
    }

    private fun handleOscChar(ch: Char) {
        when (ch) {
            '\u0007', '\u009C' -> {
                handleOscComplete()
                state = ParseState.NORMAL
            }
            '\u001B' -> state = ParseState.OSC_ESC
            else -> {
                if (oscBuf.length < MAX_OSC_SEQ_LEN) {
                    oscBuf.append(ch)
                }
            }
        }
    }

    private fun handleOscComplete() {
        val osc = oscBuf.toString()
        oscBuf.setLength(0)
        when {
            osc == "10;?" -> onReply?.invoke("\u001B]10;rgb:ffff/ffff/ffff\u0007")
            osc == "11;?" -> onReply?.invoke("\u001B]11;rgb:0000/0000/0000\u0007")
            osc == "12;?" -> onReply?.invoke("\u001B]12;rgb:ffff/ffff/ffff\u0007")
        }
    }

    private fun handleCsiChar(ch: Char) {
        if (ch.code in 0x40..0x7E) {
            executeCsi(seqBuf.toString(), ch)
            state = ParseState.NORMAL
            seqBuf.setLength(0)
        } else if (ch == '\u001B') {
            state = ParseState.ESC
            seqBuf.setLength(0)
        } else {
            if (seqBuf.length < MAX_CSI_SEQ_LEN) {
                seqBuf.append(ch)
            }
        }
    }

    private fun executeCsi(params: String, finalChar: Char) {
        if (params.startsWith("?")) {
            handlePrivateDecCsi(params.substring(1), finalChar)
            return
        }
        if (params.startsWith(">")) {
            if (finalChar == 'c') {
                onReply?.invoke("\u001B[>0;0;0c")
            }
            return
        }
        if (params.startsWith("=") || params.startsWith("<")) {
            return
        }

        val cleanParams = params.trimEnd(' ', '$', '"', '\'', '!')
        val parts = if (cleanParams.isEmpty()) emptyList() else cleanParams.split(';')
        fun param(index: Int, defaultVal: Int): Int {
            val raw = parts.getOrNull(index)?.trim().orEmpty()
            return raw.toIntOrNull() ?: defaultVal
        }

        when (finalChar) {
            'A' -> {
                pendingWrap = false
                val n = param(0, 1).coerceAtLeast(1)
                val minRow = if (cursorRow >= scrollTop) scrollTop else 0
                cursorRow = (cursorRow - n).coerceAtLeast(minRow)
            }
            'B' -> {
                pendingWrap = false
                val n = param(0, 1).coerceAtLeast(1)
                val maxRow = if (cursorRow <= scrollBottom) scrollBottom else rows - 1
                cursorRow = (cursorRow + n).coerceAtMost(maxRow)
            }
            'C' -> {
                pendingWrap = false
                val n = param(0, 1).coerceAtLeast(1)
                cursorCol = (cursorCol + n).coerceAtMost(cols - 1)
            }
            'D' -> {
                pendingWrap = false
                val n = param(0, 1).coerceAtLeast(1)
                cursorCol = (cursorCol - n).coerceAtLeast(0)
            }
            'E' -> {
                pendingWrap = false
                val n = param(0, 1).coerceAtLeast(1)
                cursorRow = (cursorRow + n).coerceAtMost(rows - 1)
                cursorCol = 0
            }
            'F' -> {
                pendingWrap = false
                val n = param(0, 1).coerceAtLeast(1)
                cursorRow = (cursorRow - n).coerceAtLeast(0)
                cursorCol = 0
            }
            'a' -> {
                pendingWrap = false
                cursorCol = (cursorCol + param(0, 1).coerceAtLeast(1)).coerceAtMost(cols - 1)
            }
            'e' -> {
                pendingWrap = false
                cursorRow = (cursorRow + param(0, 1).coerceAtLeast(1)).coerceAtMost(rows - 1)
            }
            'I' -> {
                pendingWrap = false
                repeat(param(0, 1).coerceIn(1, cols)) {
                    cursorCol = (((cursorCol / 8) + 1) * 8).coerceAtMost(cols - 1)
                }
            }
            'Z' -> {
                pendingWrap = false
                repeat(param(0, 1).coerceIn(1, cols)) {
                    cursorCol = (((cursorCol - 1) / 8) * 8).coerceAtLeast(0)
                }
            }
            'G', '`' -> {
                pendingWrap = false
                cursorCol = (param(0, 1) - 1).coerceIn(0, cols - 1)
            }
            'd' -> {
                pendingWrap = false
                cursorRow = (param(0, 1) - 1).coerceIn(0, rows - 1)
            }
            'H', 'f' -> {
                pendingWrap = false
                cursorRow = (param(0, 1) - 1).coerceIn(0, rows - 1)
                cursorCol = (param(1, 1) - 1).coerceIn(0, cols - 1)
            }
            'J' -> {
                pendingWrap = false
                when (param(0, 0)) {
                    0 -> {
                        clearRowRange(cursorRow, cursorCol, cols)
                        grid[cursorRow].wrapped = false
                        for (r in (cursorRow + 1) until rows) grid[r].clear()
                    }
                    1 -> {
                        for (r in 0 until cursorRow) grid[r].clear()
                        clearRowRange(cursorRow, 0, (cursorCol + 1).coerceAtMost(cols))
                    }
                    2 -> {
                        for (r in 0 until rows) grid[r].clear()
                    }
                    3 -> {
                        scrollback.clear()
                        evictedScrollbackLines = 0L
                        for (r in 0 until rows) grid[r].clear()
                    }
                }
            }
            'K' -> {
                pendingWrap = false
                when (param(0, 0)) {
                    0 -> {
                        clearRowRange(cursorRow, cursorCol, cols)
                        grid[cursorRow].wrapped = false
                    }
                    1 -> clearRowRange(cursorRow, 0, (cursorCol + 1).coerceAtMost(cols))
                    2 -> grid[cursorRow].clear()
                }
            }
            'P' -> {
                pendingWrap = false
                val count = param(0, 1).coerceAtLeast(1)
                val row = grid[cursorRow]
                clearWideOverlap(cursorRow, cursorCol)
                for (c in cursorCol until cols) {
                    row.cells[c] = if (c + count < cols) row.cells[c + count] else " "
                }
                row.wrapped = false
            }
            '@' -> {
                pendingWrap = false
                val count = param(0, 1).coerceAtLeast(1).coerceAtMost(cols - cursorCol)
                val row = grid[cursorRow]
                clearWideOverlap(cursorRow, cursorCol)
                for (c in (cols - 1) downTo (cursorCol + count)) {
                    row.cells[c] = row.cells[c - count]
                }
                for (c in cursorCol until (cursorCol + count).coerceAtMost(cols)) {
                    row.cells[c] = " "
                }
            }
            'X' -> {
                pendingWrap = false
                val count = param(0, 1).coerceAtLeast(1)
                val end = (cursorCol + count).coerceAtMost(cols)
                clearRowRange(cursorRow, cursorCol, end)
            }
            'L' -> {
                pendingWrap = false
                if (cursorRow in scrollTop..scrollBottom) {
                    val count = param(0, 1).coerceAtLeast(1).coerceAtMost(scrollBottom - cursorRow + 1)
                    scrollRegionDown(cursorRow, scrollBottom, count)
                }
            }
            'M' -> {
                pendingWrap = false
                if (cursorRow in scrollTop..scrollBottom) {
                    val count = param(0, 1).coerceAtLeast(1).coerceAtMost(scrollBottom - cursorRow + 1)
                    scrollRegionUp(cursorRow, scrollBottom, count, recordScrollback = false)
                }
            }
            'S' -> {
                pendingWrap = false
                val count = param(0, 1).coerceAtLeast(1).coerceAtMost(scrollBottom - scrollTop + 1)
                scrollRegionUp(scrollTop, scrollBottom, count, recordScrollback = !inAltScreen && scrollTop == 0)
            }
            'T' -> {
                pendingWrap = false
                val count = param(0, 1).coerceAtLeast(1).coerceAtMost(scrollBottom - scrollTop + 1)
                scrollRegionDown(scrollTop, scrollBottom, count)
            }
            'b' -> {
                val count = param(0, 1).coerceIn(1, cols * rows)
                val cp = lastPrintableGlyph.codePointAt(0)
                repeat(count) {
                    writeCodePoint(cp, lastPrintableGlyph)
                }
            }
            'r' -> {
                pendingWrap = false
                val top = (param(0, 1) - 1).coerceIn(0, rows - 1)
                val bottom = (param(1, rows) - 1).coerceIn(0, rows - 1)
                if (top < bottom) {
                    scrollTop = top
                    scrollBottom = bottom
                } else {
                    scrollTop = 0
                    scrollBottom = rows - 1
                }
                cursorRow = 0
                cursorCol = 0
            }
            's' -> {
                savedCursorRow = cursorRow
                savedCursorCol = cursorCol
            }
            'u' -> {
                pendingWrap = false
                cursorRow = savedCursorRow.coerceIn(0, rows - 1)
                cursorCol = savedCursorCol.coerceIn(0, cols - 1)
            }
            'c' -> {
                if (param(0, 0) == 0) {
                    onReply?.invoke("\u001B[?62;22c")
                }
            }
            'n' -> {
                when (param(0, 0)) {
                    5 -> onReply?.invoke("\u001B[0n")
                    6 -> onReply?.invoke("\u001B[${cursorRow + 1};${cursorCol + 1}R")
                }
            }
        }
    }

    private fun handlePrivateDecCsi(body: String, finalChar: Char) {
        if (finalChar == 'p' && body.endsWith("$")) {
            val mode = body.removeSuffix("$").trim().toIntOrNull() ?: return
            val status = when {
                mode == 2026 -> if (syncOutputActive) 1 else 2
                mode == 1049 -> if (inAltScreen) 1 else 2
                mode in SUPPORTED_DEC_MODES -> 1
                else -> 0
            }
            onReply?.invoke("\u001B[?$mode;$status\$y")
            return
        }
        if (finalChar == 'u') {
            onReply?.invoke("\u001B[?0u")
            return
        }
        if (finalChar == 'n' && body == "6") {
            onReply?.invoke("\u001B[?${cursorRow + 1};${cursorCol + 1}R")
            return
        }
        if (finalChar != 'h' && finalChar != 'l') return

        val enable = finalChar == 'h'
        for (part in body.split(';')) {
            val mode = part.trim().toIntOrNull() ?: continue
            when (mode) {
                2026 -> syncOutputActive = enable
                1049, 1047, 47 -> switchAltScreen(enable, saveCursor = mode == 1049)
            }
        }
    }

    private fun switchAltScreen(enable: Boolean, saveCursor: Boolean) {
        pendingWrap = false
        if (enable) {
            if (!inAltScreen) {
                val copyGrid = Array(rows) { r ->
                    ScreenRow(cols).also { it.copyFrom(grid[r]) }
                }
                savedPrimaryScreen = ScreenSnapshotState(
                    grid = copyGrid,
                    cursorRow = if (saveCursor) cursorRow else savedCursorRow,
                    cursorCol = if (saveCursor) cursorCol else savedCursorCol,
                    savedCursorRow = savedCursorRow,
                    savedCursorCol = savedCursorCol,
                    scrollTop = scrollTop,
                    scrollBottom = scrollBottom,
                    pendingWrap = false
                )
                inAltScreen = true
            }
            for (r in 0 until rows) grid[r].clear()
            cursorRow = 0
            cursorCol = 0
            scrollTop = 0
            scrollBottom = rows - 1
        } else {
            if (inAltScreen) {
                val saved = savedPrimaryScreen
                savedPrimaryScreen = null
                inAltScreen = false
                if (saved != null) {
                    grid = saved.grid
                    cursorRow = saved.cursorRow.coerceIn(0, rows - 1)
                    cursorCol = saved.cursorCol.coerceIn(0, cols - 1)
                    savedCursorRow = saved.savedCursorRow
                    savedCursorCol = saved.savedCursorCol
                    scrollTop = saved.scrollTop.coerceIn(0, rows - 1)
                    scrollBottom = saved.scrollBottom.coerceIn(scrollTop, rows - 1)
                    pendingWrap = saved.pendingWrap
                } else {
                    for (r in 0 until rows) grid[r].clear()
                    cursorRow = 0
                    cursorCol = 0
                }
            }
        }
    }

    private fun clearRowRange(r: Int, startCol: Int, endColExclusive: Int) {
        val s = startCol.coerceIn(0, cols)
        val e = endColExclusive.coerceIn(s, cols)
        if (s >= e) return
        val cells = grid[r].cells
        if (s > 0 && cells[s] == WIDE_CONT) {
            cells[s - 1] = " "
        }
        if (e < cols && cells[e] == WIDE_CONT) {
            cells[e] = " "
        }
        for (c in s until e) {
            cells[c] = " "
        }
    }

    private fun lineFeed() {
        if (cursorRow < scrollBottom) {
            if (cursorRow < rows - 1) {
                cursorRow++
            }
        } else if (cursorRow == scrollBottom) {
            scrollRegionUp(
                top = scrollTop,
                bottom = scrollBottom,
                count = 1,
                recordScrollback = !inAltScreen && scrollTop == 0
            )
        } else if (cursorRow < rows - 1) {
            cursorRow++
        }
    }

    private fun reverseIndex() {
        if (cursorRow > scrollTop) {
            cursorRow--
        } else if (cursorRow == scrollTop) {
            scrollRegionDown(scrollTop, scrollBottom, 1)
        }
    }

    private fun scrollRegionUp(top: Int, bottom: Int, count: Int, recordScrollback: Boolean) {
        val safeTop = top.coerceIn(0, rows - 1)
        val safeBottom = bottom.coerceIn(safeTop, rows - 1)
        val n = count.coerceIn(1, safeBottom - safeTop + 1)

        if (recordScrollback) {
            for (i in 0 until n) {
                val evictedRow = grid[safeTop + i]
                val evictedText = rowToRawString(evictedRow, trimTrailing = !evictedRow.wrapped)
                if (evictedText.isNotEmpty() || evictedRow.wrapped || scrollback.isNotEmpty()) {
                    if (scrollback.size >= maxScrollback) {
                        val dropped = scrollback.removeFirst()
                        if (!dropped.wrapped) {
                            evictedScrollbackLines++
                        }
                    }
                    scrollback.addLast(ScrollbackEntry(evictedText, evictedRow.wrapped))
                }
            }
        }

        val recycled = Array(n) { i -> grid[safeTop + i] }
        for (r in safeTop..(safeBottom - n)) {
            grid[r] = grid[r + n]
        }
        for (i in 0 until n) {
            recycled[i].clear()
            grid[safeBottom - n + 1 + i] = recycled[i]
        }
    }

    private fun scrollRegionDown(top: Int, bottom: Int, count: Int) {
        val safeTop = top.coerceIn(0, rows - 1)
        val safeBottom = bottom.coerceIn(safeTop, rows - 1)
        val n = count.coerceIn(1, safeBottom - safeTop + 1)

        val recycled = Array(n) { i -> grid[safeBottom - n + 1 + i] }
        for (r in safeBottom downTo (safeTop + n)) {
            grid[r] = grid[r - n]
        }
        for (i in 0 until n) {
            recycled[i].clear()
            grid[safeTop + i] = recycled[i]
        }
    }

    private fun rowHasContent(row: ScreenRow): Boolean {
        val cells = row.cells
        for (c in cells.indices) {
            val cell = cells[c]
            if (cell != " " && cell != WIDE_CONT) return true
        }
        return false
    }

    private fun rowToRawString(row: ScreenRow, trimTrailing: Boolean): String {
        val cells = row.cells
        var end = cells.size - 1
        if (trimTrailing) {
            while (end >= 0 && (cells[end] == " " || cells[end] == WIDE_CONT)) {
                end--
            }
        }
        if (end < 0) return ""
        val sb = StringBuilder(end + 1)
        for (c in 0..end) {
            val cell = cells[c]
            if (cell != WIDE_CONT) {
                sb.append(cell)
            }
        }
        return sb.toString()
    }

    private fun trimRightString(s: String): String {
        var end = s.length - 1
        while (end >= 0 && s[end] == ' ') {
            end--
        }
        return if (end < 0) "" else s.substring(0, end + 1)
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
 * Separates bottom-anchored TUI chrome (borders, prompt box, shortcut hints, spinners),
 * tool execution summaries, and Glamour formatting from assistant markdown output.
 */
internal object RemotePtyTranscriptParser {

    private val BOX_CHARS = setOf(
        '─', '━', '═', '╌', '╍', '┄', '┅', '┈', '┉',
        '│', '┃', '┌', '┐', '└', '┘', '╭', '╮', '╰', '╯',
        '█', '▀', '▄', '┼', '├', '┤', '┬', '┴', ' '
    )

    private val TOOL_CALL_SHAPE_REGEX = Regex("""^[●⏺✓✔✗✘⚙◆◇]\s*[A-Za-z]+\s?\(.*""")
    private val FOOTER_HINT_REGEX = Regex(
        """(?:^|\s{2,}|[·•|(]\s*)(?:esc\s+to\s+(?:interrupt|cancel)|\?\s+for\s+shortcuts|shift\+tab\b|ctrl\+j\b)""",
        RegexOption.IGNORE_CASE
    )
    private val HORIZONTAL_RULE_REGEX = Regex("""^[─━═╌╍┄┅┈┉\s]+$""")
    private val BOX_DRAWING_REGEX = Regex("""[\u2500-\u257F]""")
    private val LIST_MARKER_REGEX = Regex("""^\s*(?:[-*+•]|\d+[.)])\s+.*""")
    private val CODE_LINE_REGEX = Regex(
        """(?:[{};]\s*$|\)\s*:?\s*$|^\s*(?:def|class|fun|val|var|const|let|import|from|return|public|private|#include|#!|\$|sudo|cd|git|npm|pip|apt|docker)\s)"""
    )
    private const val WRAP_JOIN_WIDTH = 134
    private val TOOL_CALL_WITH_BULLET_REGEX = Regex(
        """^[●⏺✓✔✗✘⚙◆◇]\s*(?:Ran|Running|Read|Reading|Edit|Edited|Editing|Write|Wrote|Writing|Search|Searched|Searching|List|Listed|Listing|Grep|Glob|Fetch|Fetched|WebSearch|Bash|Shell|Task|Tool)\b.*$""",
        RegexOption.IGNORE_CASE
    )
    private val THOUGHT_SUMMARY_REGEX = Regex(
        """^(?:[●⏺◆◇]\s*)?Thought\s+for\s+\d+.*$""",
        RegexOption.IGNORE_CASE
    )
    private val EXPANDED_LINES_HINT_REGEX = Regex(
        """^(?:…|\.\.\.)\s*\+\d+\s+lines\b.*$""",
        RegexOption.IGNORE_CASE
    )
    private val INLINE_STATUS_CHROME_REGEX = Regex(
        """^(?:esc\s+to\s+(?:interrupt|cancel)|(?:\?\s+for\s+shortcuts)|remote\s+·\s+).*$""",
        RegexOption.IGNORE_CASE
    )
    private val TABLE_BORDER_DIVIDER_REGEX = Regex(
        """^[├│┃]?[\s─━═]*┼[\s─━═┼┤│┃]*$"""
    )
    private val GENERATED_TABLE_DIVIDER_REGEX = Regex(
        """^\|(?:\s*---\s*\|)+$"""
    )
    private val BRAILLE_REGEX = Regex("""[\u2800-\u28FF]""")
    private val FENCE_OPEN_REGEX = Regex("""^\s*(```+|~~~+)""")

    fun detectOnboarding(screenText: String): RemoteOnboardingAction {
        if (screenText.contains("Terms of Service & Data Use") && screenText.contains("[Done]")) {
            return RemoteOnboardingAction.ACCEPT_TOS
        }
        if (screenText.contains("Choose your color scheme") ||
            screenText.contains("enter Confirm") ||
            screenText.contains("Yes, I trust") ||
            screenText.contains("Yes, proceed") ||
            screenText.contains("Press Enter to continue")
        ) {
            return RemoteOnboardingAction.CONFIRM_ENTER
        }
        return RemoteOnboardingAction.NONE
    }

    fun isSessionReady(lines: List<String>): Boolean {
        val nonBlankTail = lines.asReversed().filter { it.isNotBlank() }.take(12)
        return nonBlankTail.any { line ->
            val trimmed = line.trim()
            val unboxed = trimmed.trim('│', '┃', ' ')
            trimmed.contains("? for shortcuts") ||
                (trimmed.lowercase().startsWith("remote ·") || trimmed.lowercase().contains(" · remote")) ||
                unboxed == ">" ||
                unboxed == "❯" ||
                (trimmed.startsWith("❯") && !isMenuSelectionLine(trimmed)) ||
                (trimmed.startsWith(">") && !trimmed.startsWith(">>") && !isMenuSelectionLine(trimmed))
        }
    }

    private fun isMenuSelectionLine(trimmed: String): Boolean {
        val after = trimmed.drop(1).trimStart()
        return after.startsWith("[") || (after.firstOrNull()?.isDigit() == true && after.contains(". "))
    }

    fun extractFatalError(lines: List<String>): String? {
        for (raw in lines) {
            val line = raw.trim()
            if (line.isBlank()) continue
            val lower = line.lowercase()
            val isGlogNotice = line.length > 5 &&
                (line[0] == 'I' || line[0] == 'W') &&
                line.substring(1, 5).all { it.isDigit() }
            val isHarmlessNotice = isGlogNotice ||
                lower.contains("error: logging before google.init:") ||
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
                lower.contains("authentication required") ||
                lower.contains("failed to start")
            ) {
                return line
            }
        }
        return null
    }

    /**
     * Returns the line count up to (and excluding) the bottom-anchored TUI chrome
     * (empty prompt box, shortcut hints, status bar) so turn baselines point right
     * where the next prompt and response will be drawn on inline redraws.
     */
    fun computeBaselineLineCount(lines: List<String>): Int {
        return bottomChromeStart(lines)
    }

    private val BOX_TOP_BORDER_REGEX = Regex("""^╭[─━═┬╌╍┄┅┈┉\s]*╮?$""")
    private val BOX_BOTTOM_BORDER_REGEX = Regex("""^╰[─━═┴╌╍┄┅┈┉\s]*╯?$""")

    /** Index where the footer, rules and empty prompt box begin. */
    private fun bottomChromeStart(lines: List<String>): Int {
        var end = lines.size
        var strippedPrompt = false
        while (end > 0) {
            val t = lines[end - 1].trim()
            if (BOX_BOTTOM_BORDER_REGEX.matches(t)) {
                val boxStart = findPromptBoxStart(lines, end - 1)
                if (boxStart >= 0) {
                    end = boxStart
                    strippedPrompt = true
                    continue
                }
            }
            val above = lines.getOrNull(end - 2)?.trim().orEmpty()
            val isPromptBoxEdge = (t.startsWith("╰") && isPromptBoxLine(above)) ||
                (t.startsWith("╭") && strippedPrompt)
            val isChrome = t.isEmpty() || isPromptBoxEdge || isPromptBoxLine(t) ||
                HORIZONTAL_RULE_REGEX.matches(t) ||
                isInterruptHintLine(t) || isBottomFooterOrEmptyPromptLine(t)
            if (!isChrome) break
            if (isPromptBoxLine(t)) strippedPrompt = true
            end--
        }
        return end
    }

    private fun findPromptBoxStart(lines: List<String>, bottomIdx: Int): Int {
        var idx = bottomIdx - 1
        var sawPromptPrefix = false
        while (idx >= 0) {
            val t = lines[idx].trim()
            if (BOX_TOP_BORDER_REGEX.matches(t)) {
                return if (sawPromptPrefix) idx else -1
            }
            if (!(t.startsWith("│") || t.startsWith("┃"))) {
                return -1
            }
            if (isPromptBoxLine(t)) {
                sawPromptPrefix = true
            }
            idx--
        }
        return -1
    }

    private fun isPromptBoxLine(t: String): Boolean {
        val unboxed = t.trim('│', '┃', ' ')
        if (unboxed == ">" || unboxed == "❯") return true
        return (t.startsWith("│") || t.startsWith("┃")) && (unboxed.startsWith(">") || unboxed.startsWith("❯"))
    }

    private fun isPromptEchoCandidate(trimmed: String, promptFirstLine: String, marker: String): Boolean {
        val isBoxed = trimmed.startsWith("│") || trimmed.startsWith("┃")
        val unboxed = trimmed.trim('│', '┃', ' ')
        val hasSpacedPrefix = unboxed.startsWith("> ") || unboxed.startsWith("❯ ")
        val afterPrompt = when {
            hasSpacedPrefix -> unboxed.drop(2)
            unboxed.startsWith(">") && !unboxed.startsWith(">>") -> unboxed.drop(1)
            unboxed.startsWith("❯") -> unboxed.drop(1)
            else -> return false
        }.trimEnd('█', '▌', '▏', ' ').trimStart()
        if (afterPrompt.isEmpty()) return false
        if (!isBoxed && !hasSpacedPrefix && !promptFirstLine.startsWith(afterPrompt)) return false
        return promptFirstLine.startsWith(afterPrompt) ||
            marker.startsWith(afterPrompt) ||
            afterPrompt.contains(marker)
    }

    private fun skipPromptBlock(lines: List<String>, promptIdx: Int, endIdx: Int, trimmed: String): Int {
        var nextIdx = (promptIdx + 1).coerceAtMost(endIdx)
        if (trimmed.startsWith("│") || trimmed.startsWith("┃")) {
            while (nextIdx < endIdx) {
                val nextTrimmed = lines[nextIdx].trim()
                if (nextTrimmed.startsWith("│") || nextTrimmed.startsWith("┃")) {
                    nextIdx++
                } else if (nextTrimmed.startsWith("╰") ||
                    nextTrimmed.startsWith("└") ||
                    isPureBorderOrNoiseLine(nextTrimmed)
                ) {
                    nextIdx++
                    break
                } else {
                    break
                }
            }
        }
        return nextIdx.coerceAtMost(endIdx)
    }

    fun parseTurn(
        lines: List<String>,
        baselineLineCount: Int,
        lastUserPromptFirstLine: String?,
        hasSeenTurnActivity: Boolean = true,
        lastUserPromptLines: List<String> = emptyList()
    ): RemoteTurnSnapshot {
        val ready = isSessionReady(lines)

        // 1. Locate and trim the bottom-anchored TUI chrome region
        val endIdx = bottomChromeStart(lines)
        val footerHasInterruptHint = (endIdx until lines.size).any { isInterruptHintLine(lines[it].trim()) }

        // 2. Locate the start of the active turn (search FORWARD from baseline so we never
        // match an older turn's identical prompt OR a Markdown blockquote in the assistant's reply).
        val searchFloor = baselineLineCount.coerceIn(0, endIdx)
        var startIdx = searchFloor
        var foundPromptMarker = false

        val promptFirstLine = lastUserPromptFirstLine?.trim()?.takeIf { it.isNotBlank() }
        if (promptFirstLine != null) {
            val marker = promptFirstLine.take(60)
            for (i in searchFloor until endIdx) {
                val trimmed = lines[i].trim()
                val unboxed = trimmed.trim('│', '┃', ' ')
                val isPromptPrefix = unboxed.startsWith("> ") ||
                    unboxed.startsWith("❯ ") ||
                    unboxed == ">$marker" ||
                    unboxed == "❯$marker"
                val matchesMarker = unboxed.contains(marker) &&
                    (isPromptPrefix || (!trimmed.startsWith("●") && !trimmed.startsWith("⏺")))
                if (matchesMarker) {
                    foundPromptMarker = true
                    var nextIdx = skipPromptBlock(lines, i, endIdx, trimmed)
                    if (!(trimmed.startsWith("│") || trimmed.startsWith("┃")) && lastUserPromptLines.size > 1) {
                        var extraIdx = 1
                        while (nextIdx < endIdx && extraIdx < lastUserPromptLines.size) {
                            val nextTrimmed = lines[nextIdx].trim()
                            val expected = lastUserPromptLines[extraIdx].trim().take(60)
                            if (expected.isNotEmpty() && nextTrimmed.contains(expected)) {
                                nextIdx++
                                extraIdx++
                            } else {
                                break
                            }
                        }
                    }
                    startIdx = nextIdx.coerceAtMost(endIdx)
                    break
                }
            }

            if (!foundPromptMarker) {
                for (i in searchFloor until endIdx) {
                    val trimmed = lines[i].trim()
                    if (isPromptEchoCandidate(trimmed, promptFirstLine, marker)) {
                        startIdx = skipPromptBlock(lines, i, endIdx, trimmed)
                        break
                    }
                }
            }
        }

        val scanStart = startIdx.coerceIn(0, endIdx)
        val hasAnySpinner = (scanStart until lines.size).any { isSpinnerLine(lines[it].trim()) }
        val hasInterruptHint = footerHasInterruptHint ||
            (scanStart until lines.size).any { isInterruptHintLine(lines[it].trim()) }

        // Avoid emitting stale pre-turn content or partial prompt echoes before the prompt or spinner has appeared
        if (promptFirstLine != null &&
            !foundPromptMarker &&
            !hasSeenTurnActivity &&
            !hasAnySpinner &&
            !hasInterruptHint
        ) {
            return RemoteTurnSnapshot(
                assistantText = "",
                activeStatus = null,
                isPromptIdle = ready && !hasInterruptHint && !hasAnySpinner,
                isReady = ready
            )
        }

        // 3. Extract body lines while preserving fenced code blocks, tables, and blockquotes
        val rawBodyLines = ArrayList<String>()
        var activeStatus: String? = null
        var hasSpinnerOnScreen = hasAnySpinner
        var inFence = false
        var inToolBlock = false
        var toolHeaderExpectingClose = false

        for (i in scanStart until endIdx) {
            val raw = lines[i]
            val trimmed = raw.trim()

            val fenceMatch = FENCE_OPEN_REGEX.find(trimmed)
            if (fenceMatch != null) {
                inToolBlock = false
                toolHeaderExpectingClose = false
                inFence = !inFence
                rawBodyLines.add(raw.trimEnd())
                continue
            }

            if (inFence) {
                rawBodyLines.add(raw.trimEnd())
                continue
            }

            if (trimmed.isEmpty()) {
                inToolBlock = false
                toolHeaderExpectingClose = false
                if (rawBodyLines.isNotEmpty() && rawBodyLines.last().isNotEmpty()) {
                    rawBodyLines.add("")
                }
                continue
            }

            if (isSpinnerLine(trimmed)) {
                hasSpinnerOnScreen = true
                inToolBlock = false
                toolHeaderExpectingClose = false
                val status = trimmed.dropWhile { it in '\u2800'..'\u28FF' || it == ' ' }.trim()
                if (status.isNotEmpty()) {
                    activeStatus = status
                }
                continue
            }

            if (INLINE_STATUS_CHROME_REGEX.matches(trimmed)) {
                continue
            }

            if (isInterruptHintLine(trimmed)) {
                continue
            }

            if (isTableDividerLine(trimmed)) {
                inToolBlock = false
                toolHeaderExpectingClose = false
                rawBodyLines.add(convertBoxDividerToMarkdown(trimmed))
                continue
            }

            if (isBodyNoiseLine(trimmed)) {
                inToolBlock = false
                toolHeaderExpectingClose = false
                continue
            }

            val nextLine = lines.getOrNull(i + 1)?.trim().orEmpty()
            if (isToolOrExpandChromeLine(trimmed, nextLine)) {
                inToolBlock = true
                toolHeaderExpectingClose = TOOL_CALL_WITH_BULLET_REGEX.matches(trimmed) &&
                    !trimmed.lowercase().contains("(ctrl+o to expand)") &&
                    !trimmed.lowercase().contains("(ctrl+r to expand)") &&
                    !trimmed.endsWith(")")
                continue
            }

            if (inToolBlock) {
                val isNewAssistantBlock = trimmed.startsWith("● ") || trimmed.startsWith("⏺ ")
                val isIndentedContinuation = raw.startsWith("  ") || raw.startsWith("\t")
                val lower = trimmed.lowercase()
                val closesExpand = lower.contains("(ctrl+o to expand)") || lower.contains("(ctrl+r to expand)")
                if (!isNewAssistantBlock && (isIndentedContinuation || toolHeaderExpectingClose || closesExpand)) {
                    if (closesExpand || trimmed.endsWith(")")) {
                        toolHeaderExpectingClose = false
                    }
                    continue
                }
                inToolBlock = false
                toolHeaderExpectingClose = false
            }

            rawBodyLines.add(raw.trimEnd())
        }

        while (rawBodyLines.isNotEmpty() && rawBodyLines.last().isEmpty()) {
            rawBodyLines.removeAt(rawBodyLines.lastIndex)
        }

        // 4. Normalize Glamour's 2-space margin, `● ` / `⏺ ` bullets, and table vertical bars
        val normalizedLines = normalizeAssistantBodyLines(rawBodyLines)
        val promptIdle = ready && !hasSpinnerOnScreen && !hasInterruptHint

        return RemoteTurnSnapshot(
            assistantText = normalizedLines.joinToString("\n"),
            activeStatus = activeStatus,
            isPromptIdle = promptIdle,
            isReady = ready
        )
    }

    private fun normalizeAssistantBodyLines(lines: List<String>): List<String> {
        if (lines.isEmpty()) return emptyList()

        // Detect uniform Glamour/Ink left padding outside fenced code blocks
        var inFenceCheck = false
        var hasBullet = false
        var minBulletIndent = Int.MAX_VALUE
        var minNonBulletIndent = Int.MAX_VALUE

        for (line in lines) {
            if (line.isBlank()) continue
            val t = line.trimStart()
            if (FENCE_OPEN_REGEX.containsMatchIn(t)) {
                inFenceCheck = !inFenceCheck
            }
            if (!inFenceCheck && GENERATED_TABLE_DIVIDER_REGEX.matches(t)) {
                continue
            }
            val leading = line.length - t.length
            if (!inFenceCheck && (t.startsWith("● ") || t.startsWith("⏺ "))) {
                hasBullet = true
                if (leading < minBulletIndent) minBulletIndent = leading
            } else {
                if (leading < minNonBulletIndent) minNonBulletIndent = leading
            }
        }

        val commonMargin = when {
            hasBullet && minNonBulletIndent >= (minBulletIndent + 2) -> minBulletIndent + 2
            hasBullet && minBulletIndent > 0 && minNonBulletIndent >= minBulletIndent -> minBulletIndent
            !hasBullet && minNonBulletIndent in 2..3 -> minNonBulletIndent
            else -> 0
        }

        val out = ArrayList<String>(lines.size)
        var inFence = false
        for (line in lines) {
            if (line.isEmpty()) {
                out.add("")
                continue
            }
            val trimmedStart = line.trimStart()
            val isFenceLine = FENCE_OPEN_REGEX.containsMatchIn(trimmedStart)
            var current = if (inFence) {
                if (commonMargin > 0 && line.startsWith(" ".repeat(commonMargin))) {
                    line.drop(commonMargin)
                } else {
                    line
                }
            } else if (trimmedStart.startsWith("● ") || trimmedStart.startsWith("⏺ ")) {
                trimmedStart.drop(2)
            } else if (commonMargin > 0 && line.startsWith(" ".repeat(commonMargin))) {
                line.drop(commonMargin)
            } else {
                line
            }

            if (!inFence && !isFenceLine) {
                if (BRAILLE_REGEX.containsMatchIn(current)) {
                    current = BRAILLE_REGEX.replace(current, "")
                }
            }

            out.add(current.trimEnd())
            if (isFenceLine) {
                inFence = !inFence
            }
        }

        while (out.isNotEmpty() && out.last().isEmpty()) {
            out.removeAt(out.lastIndex)
        }
        return restoreMarkdown(out)
    }

    /** Glamour has already rendered the Markdown, so rebuild tables, code blocks and paragraphs. */
    private fun restoreMarkdown(lines: List<String>): List<String> {
        // Split into blank-separated blocks, keeping existing fences untouched
        val out = ArrayList<String>(lines.size)
        var i = 0
        var previousWasList = false
        var openCodeAt = -1 // index of the closing fence of the code block just emitted
        var openCodeIndent = 0
        while (i < lines.size) {
            if (lines[i].isEmpty()) {
                out.add("")
                i++
                continue
            }
            if (FENCE_OPEN_REGEX.containsMatchIn(lines[i])) {
                out.add(lines[i++])
                while (i < lines.size) {
                    val line = lines[i++]
                    out.add(line)
                    if (FENCE_OPEN_REGEX.containsMatchIn(line)) break
                }
                openCodeAt = -1
                continue
            }
            var j = i
            while (j < lines.size && lines[j].isNotEmpty() && !FENCE_OPEN_REGEX.containsMatchIn(lines[j])) j++
            val block = lines.subList(i, j)
            i = j

            val isTable = block.any { GENERATED_TABLE_DIVIDER_REGEX.matches(it.trim()) }
            val isDiagram = !isTable && block.any { BOX_DRAWING_REGEX.containsMatchIn(it) }
            val indent = block.minOf { it.length - it.trimStart().length }
            val isCode = !isTable && !isDiagram && indent >= 2 && !previousWasList &&
                !LIST_MARKER_REGEX.matches(block.first()) &&
                block.any { CODE_LINE_REGEX.containsMatchIn(it) }

            when {
                isTable -> block.forEach { out.add(it.replace('│', '|')) }
                isDiagram || isCode -> {
                    val continues = openCodeAt >= 0 &&
                        out.subList(openCodeAt + 1, out.size).all { it.isEmpty() }
                    if (!continues || indent < openCodeIndent) openCodeIndent = indent
                    val body = block.map { it.drop(openCodeIndent) }
                    if (continues) {
                        // Same code block continuing after a blank line
                        out.removeAt(openCodeAt)
                        out.addAll(body)
                    } else {
                        out.add("```")
                        out.addAll(body)
                    }
                    out.add("```")
                    openCodeAt = out.lastIndex
                }
                else -> out.addAll(joinWrapped(block))
            }
            previousWasList = block.any { LIST_MARKER_REGEX.matches(it) }
        }
        return out
    }

    private fun joinWrapped(block: List<String>): List<String> {
        val out = ArrayList<String>(block.size)
        var lastRawLength = 0
        for (line in block) {
            val text = line.trimStart()
            val firstWord = text.substringBefore(' ')
            val wrapped = out.isNotEmpty() &&
                lastRawLength + 1 + firstWord.length > WRAP_JOIN_WIDTH &&
                !LIST_MARKER_REGEX.matches(line) && !text.startsWith(">") &&
                !text.startsWith("#") && !text.startsWith("|")
            if (wrapped) out[out.lastIndex] = out.last() + " " + text else out.add(line)
            lastRawLength = line.length
        }
        return out
    }

    private fun isTableDividerLine(trimmed: String): Boolean {
        if (!trimmed.contains('┼')) return false
        return TABLE_BORDER_DIVIDER_REGEX.matches(trimmed)
    }

    private fun convertBoxDividerToMarkdown(trimmed: String): String {
        val colCount = trimmed.count { it == '┼' } + 1
        return (1..colCount).joinToString(prefix = "| ", separator = " | ", postfix = " |") { "---" }
    }

    private fun isToolOrExpandChromeLine(trimmed: String, nextLine: String): Boolean {
        val lower = trimmed.lowercase()
        if (lower.contains("(ctrl+o to expand)") || lower.contains("(ctrl+r to expand)")) {
            return true
        }
        if (trimmed.startsWith("⎿") || trimmed.startsWith("└ ") || trimmed == "└") {
            return true
        }
        if (EXPANDED_LINES_HINT_REGEX.matches(trimmed)) {
            return true
        }
        if (THOUGHT_SUMMARY_REGEX.matches(trimmed)) {
            return true
        }
        // "● Read the file first" is prose; "● Read(a.kt)" or a header with a ⎿ result is a tool call
        if (TOOL_CALL_WITH_BULLET_REGEX.matches(trimmed) &&
            (TOOL_CALL_SHAPE_REGEX.matches(trimmed) || nextLine.startsWith("⎿"))
        ) {
            return true
        }
        return false
    }

    private fun isSpinnerLine(trimmed: String): Boolean {
        val first = trimmed.firstOrNull() ?: return false
        return first in '\u2800'..'\u28FF'
    }

    private fun isBodyNoiseLine(trimmed: String): Boolean {
        if (trimmed.length >= 40 && HORIZONTAL_RULE_REGEX.matches(trimmed)) return true
        return trimmed.startsWith("WARNING: linker:") || trimmed.startsWith("Warning: failed to find") ||
            trimmed.startsWith("[>") || trimmed.startsWith("[?")
    }

    private fun isPureBorderOrNoiseLine(trimmed: String): Boolean {
        if (trimmed.all { it in BOX_CHARS }) return true
        if (trimmed.startsWith("WARNING: linker:") || trimmed.startsWith("Warning: failed to find")) return true
        if (trimmed.startsWith("[>") || trimmed.startsWith("[?")) return true
        return false
    }

    private fun isInterruptHintLine(trimmed: String): Boolean {
        val lower = trimmed.lowercase()
        if (!lower.contains("esc to interrupt") && !lower.contains("esc to cancel")) return false
        return FOOTER_HINT_REGEX.containsMatchIn(trimmed)
    }

    private fun isBottomFooterOrEmptyPromptLine(trimmed: String): Boolean {
        if (trimmed.startsWith("WARNING: linker:") || trimmed.startsWith("Warning: failed to find") ||
            trimmed.startsWith("[>") || trimmed.startsWith("[?")
        ) return true
        val lower = trimmed.lowercase()
        val unboxed = trimmed.trim('│', '┃', ' ')
        // Only match empty/chrome prompt boxes here (used when trimming bottom chrome from the end)
        if (unboxed == ">" || unboxed == "❯") {
            return true
        }
        if (FOOTER_HINT_REGEX.containsMatchIn(trimmed)) {
            return true
        }
        if ((lower.startsWith("remote ·") || lower.contains(" · remote")) &&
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
    private val onProcessExit: (Int) -> Unit,
    private val exactText: (screenText: String, turnStartedAtMs: Long) -> String? = { _, _ -> null },
    private val captureFile: File? = null
) {
    companion object {
        private const val TAG = "RemotePtyBridge"
        private const val PTY_ROWS = 45
        private const val PTY_COLS = 140
        private const val TURN_IDLE_SETTLE_MS = 1800L
        private const val MAX_CAPTURE_CHARS = 2_000_000
        private const val SYNC_OUTPUT_FALLBACK_MS = 220L
        private const val PROMPT_ECHO_WAIT_MS = 240L
    }

    private var ptySession: PtySession? = null
    private var outputJob: Job? = null
    private var settleJob: Job? = null
    private var syncFallbackJob: Job? = null
    private val snapshotLock = Any()

    private val screenBuffer = VtScreenBuffer(
        rows = PTY_ROWS,
        cols = PTY_COLS,
        onReply = { reply ->
            ptySession?.write(reply)
        }
    )

    @Volatile private var readySignaled = false
    @Volatile private var lastOnboardingActionAtMs = 0L
    @Volatile private var turnActive = false
    private var turnSequence = 0L
    @Volatile private var hasSeenTurnActivity = false
    @Volatile private var turnActivityStartedAtMs = 0L
    @Volatile private var turnSentAtMs = 0L
    private var capturedChars = 0
    @Volatile private var turnBaselineAbsoluteLine = 0L
    @Volatile private var lastUserPromptFirstLine: String? = null
    @Volatile private var lastUserPromptLines: List<String> = emptyList()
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
        synchronized(snapshotLock) {
            screenBuffer.clear()
            readySignaled = false
            turnActive = false
            turnSequence++
            hasSeenTurnActivity = false
            turnActivityStartedAtMs = 0L
            turnBaselineAbsoluteLine = 0L
            lastUserPromptFirstLine = null
            lastUserPromptLines = emptyList()
            lastEmittedAssistantText = ""
            lastEmittedStatus = ""
        }

        capturedChars = 0
        runCatching { captureFile?.delete() }

        val cmd = command.firstOrNull() ?: throw IllegalStateException("Empty PTY command")
        val argv = if (command.size > 1) command.drop(1).toTypedArray() else emptyArray()
        val ptyEnv = LinkedHashMap<String, String>(envMap.size + 8).apply {
            putAll(envMap)
            remove("COLORTERM")
            put("TERM", "xterm-256color")
            put("NO_COLOR", "1")
            put("FORCE_COLOR", "0")
            put("PAGER", "cat")
            put("GIT_PAGER", "cat")
            put("MANPAGER", "cat")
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
                var completeText: String? = null
                synchronized(snapshotLock) {
                    if (turnActive) {
                        turnActive = false
                        hasSeenTurnActivity = false
                        completeText = lastEmittedAssistantText
                    }
                }
                completeText?.let { onTurnComplete(it) }
                onProcessExit(code)
            }
        )
        ptySession = session

        outputJob = scope.launch(Dispatchers.IO) {
            session.outputFlow.collect { chunk ->
                capture(chunk)
                screenBuffer.feed(chunk)
                if (screenBuffer.isSyncOutputActive()) {
                    scheduleSyncFallback(session)
                } else {
                    syncFallbackJob?.cancel()
                    syncFallbackJob = null
                    processScreenSnapshot(session)
                }
            }
        }
    }

    /** Raw TUI bytes after login, so a broken reply can be replayed in a test. */
    private fun capture(chunk: String) {
        val file = captureFile ?: return
        if (!readySignaled || capturedChars + chunk.length > MAX_CAPTURE_CHARS) return
        capturedChars += chunk.length
        runCatching { file.appendText(chunk) }
    }

    private fun scheduleSyncFallback(session: PtySession) {
        if (syncFallbackJob?.isActive == true) return
        syncFallbackJob = scope.launch(Dispatchers.IO) {
            delay(SYNC_OUTPUT_FALLBACK_MS)
            if (isActive && ptySession === session) {
                processScreenSnapshot(session)
            }
        }
    }

    private fun currentBaselineIndex(lineCount: Int): Int {
        return (turnBaselineAbsoluteLine - screenBuffer.evictedCount()).toInt().coerceIn(0, lineCount)
    }

    private fun processScreenSnapshot(session: PtySession) {
        var emitReady = false
        var emitError: String? = null
        val authLines = mutableListOf<String>()
        var emitStatus: String? = null
        var emitDelta: String? = null
        var shouldScheduleSettle = false
        var shouldCancelSettle = false
        var onboardingAction = RemoteOnboardingAction.NONE

        synchronized(snapshotLock) {
            val lines = screenBuffer.snapshotLines()
            val fullText = lines.joinToString("\n")
            val lowerFull = fullText.lowercase()

            // Only treat URLs as OAuth login prompts before ready or when explicit auth wording is on screen
            val looksLikeAuthPrompt = !readySignaled ||
                lowerFull.contains("sign in") ||
                lowerFull.contains("not signed in") ||
                lowerFull.contains("authenticate") ||
                lowerFull.contains("authorization code") ||
                lowerFull.contains("oauth")
            if (looksLikeAuthPrompt) {
                for (line in lines) {
                    if (line.contains("https://") &&
                        (line.contains("google") || line.contains("oauth") || line.contains("auth"))
                    ) {
                        authLines.add(line)
                    }
                }
            }

            if (!readySignaled) {
                emitError = RemotePtyTranscriptParser.extractFatalError(lines)
                val detected = RemotePtyTranscriptParser.detectOnboarding(fullText)
                if (detected != RemoteOnboardingAction.NONE) {
                    onboardingAction = detected
                    return@synchronized
                }
            }

            val parsed = RemotePtyTranscriptParser.parseTurn(
                lines = lines,
                baselineLineCount = currentBaselineIndex(lines.size),
                lastUserPromptFirstLine = lastUserPromptFirstLine,
                hasSeenTurnActivity = hasSeenTurnActivity,
                lastUserPromptLines = lastUserPromptLines
            )

            if (!readySignaled && parsed.isReady) {
                readySignaled = true
                emitReady = true
            }

            if (!turnActive) return@synchronized

            val status = parsed.activeStatus
            if (!status.isNullOrBlank()) {
                markTurnActivityLocked()
                if (status != lastEmittedStatus) {
                    lastEmittedStatus = status
                    emitStatus = status
                }
            }

            if (parsed.assistantText.isNotBlank()) {
                markTurnActivityLocked()
                if (parsed.assistantText != lastEmittedAssistantText) {
                    lastEmittedAssistantText = parsed.assistantText
                    emitDelta = parsed.assistantText
                }
            }

            val canComplete = parsed.isPromptIdle && (
                lastEmittedAssistantText.isNotBlank() ||
                    parsed.assistantText.isNotBlank() ||
                    (hasSeenTurnActivity && (System.currentTimeMillis() - turnActivityStartedAtMs) >= 800L)
                )

            if (canComplete) {
                shouldScheduleSettle = true
            } else {
                shouldCancelSettle = true
            }
        }

        for (authLine in authLines) {
            onAuthDetected(authLine)
        }
        emitError?.let { onError(it) }

        if (onboardingAction != RemoteOnboardingAction.NONE) {
            val now = System.currentTimeMillis()
            if (now - lastOnboardingActionAtMs > 600L) {
                lastOnboardingActionAtMs = now
                when (onboardingAction) {
                    RemoteOnboardingAction.ACCEPT_TOS -> {
                        scope.launch(Dispatchers.IO) {
                            session.write("\u001B[B")
                            delay(80L)
                            session.write("\u001B[C")
                            delay(80L)
                            session.write("\r")
                        }
                    }
                    RemoteOnboardingAction.CONFIRM_ENTER -> {
                        session.write("\r")
                    }
                    RemoteOnboardingAction.NONE -> Unit
                }
            }
            return
        }

        if (emitReady) onReady()
        emitStatus?.let { onStatusUpdate(it) }
        emitDelta?.let { onAssistantDelta(it) }

        if (shouldScheduleSettle) {
            scheduleTurnSettle()
        } else if (shouldCancelSettle) {
            settleJob?.cancel()
            settleJob = null
        }
    }

    private fun markTurnActivityLocked() {
        if (!hasSeenTurnActivity) {
            hasSeenTurnActivity = true
            turnActivityStartedAtMs = System.currentTimeMillis()
        }
    }

    private fun scheduleTurnSettle() {
        settleJob?.cancel()
        settleJob = scope.launch(Dispatchers.IO) {
            delay(TURN_IDLE_SETTLE_MS)
            if (!isActive) return@launch
            var completedText: String? = null
            synchronized(snapshotLock) {
                if (!turnActive || screenBuffer.isSyncOutputActive()) return@synchronized
                val lines = screenBuffer.snapshotLines()
                val parsed = RemotePtyTranscriptParser.parseTurn(
                    lines = lines,
                    baselineLineCount = currentBaselineIndex(lines.size),
                    lastUserPromptFirstLine = lastUserPromptFirstLine,
                    hasSeenTurnActivity = hasSeenTurnActivity,
                    lastUserPromptLines = lastUserPromptLines
                )
                if (parsed.isPromptIdle) {
                    val finalText = parsed.assistantText.ifBlank { lastEmittedAssistantText }
                    turnActive = false
                    hasSeenTurnActivity = false
                    turnActivityStartedAtMs = 0L
                    completedText = finalText
                }
            }
            completedText?.let { screen ->
                val exact = runCatching { exactText(screen, turnSentAtMs) }.getOrNull()
                onTurnComplete(exact ?: screen)
            }
        }
    }

    suspend fun sendPrompt(prompt: String) {
        val session = ptySession ?: throw IllegalStateException("Remote VM PTY session is not running")
        if (!session.isAlive) throw IllegalStateException("Remote VM PTY session exited")

        settleJob?.cancel()
        settleJob = null

        val normalized = prompt.replace("\r\n", "\n").replace("\r", "\n")
        val promptLines = normalized.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()
        val firstLine = promptLines.firstOrNull()

        val myTurnSeq: Long
        synchronized(snapshotLock) {
            val lines = screenBuffer.snapshotLines()
            val baselineCount = RemotePtyTranscriptParser.computeBaselineLineCount(lines)
            turnBaselineAbsoluteLine = screenBuffer.evictedCount() + baselineCount
            lastUserPromptFirstLine = firstLine
            lastUserPromptLines = promptLines
            lastEmittedAssistantText = ""
            lastEmittedStatus = ""
            hasSeenTurnActivity = false
            turnActivityStartedAtMs = 0L
            turnActive = false
            myTurnSeq = ++turnSequence
            turnSentAtMs = System.currentTimeMillis()
        }

        // Write prompt text first, wait briefly for TUI echo, then send '\r' in a separate write
        // so modern Ink/Bubble Tea TUIs do not treat combined text+'\r' as an unsubmitted paste.
        val payload = if (normalized.contains('\n')) {
            "\u001B[200~$normalized\u001B[201~"
        } else {
            normalized
        }
        session.write(payload)

        val echoToken = firstLine?.take(24)
        val echoStart = System.currentTimeMillis()
        delay(45L)
        if (!echoToken.isNullOrEmpty()) {
            while (session.isAlive && (System.currentTimeMillis() - echoStart) < PROMPT_ECHO_WAIT_MS) {
                val tail = screenBuffer.snapshotLines().takeLast(10)
                if (tail.any { it.contains(echoToken) }) {
                    break
                }
                delay(20L)
            }
        }
        var shouldSubmit = false
        synchronized(snapshotLock) {
            if (turnSequence == myTurnSeq && ptySession === session && session.isAlive) {
                turnActive = true
                turnSentAtMs = System.currentTimeMillis()
                shouldSubmit = true
            }
        }
        if (shouldSubmit) {
            session.write("\r")
        }
    }

    fun sendInterrupt() {
        val session = ptySession ?: return
        if (session.isAlive) {
            settleJob?.cancel()
            settleJob = null
            synchronized(snapshotLock) {
                turnSequence++
                turnActive = false
                hasSeenTurnActivity = false
                turnActivityStartedAtMs = 0L
            }
            session.write("\u001B")
        }
    }

    fun stop(gracePeriodMs: Long = 500L) {
        settleJob?.cancel()
        settleJob = null
        syncFallbackJob?.cancel()
        syncFallbackJob = null
        outputJob?.cancel()
        outputJob = null
        synchronized(snapshotLock) {
            turnSequence++
            turnActive = false
            hasSeenTurnActivity = false
            turnActivityStartedAtMs = 0L
        }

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
