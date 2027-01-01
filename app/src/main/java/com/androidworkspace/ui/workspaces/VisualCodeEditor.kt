package com.androidworkspace.ui.workspaces

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.androidworkspace.ui.components.CodeHighlightColors
import com.androidworkspace.ui.components.HighlightLanguageConfig
import com.androidworkspace.ui.components.highlightCodeLine
import com.androidworkspace.ui.components.rememberCodeHighlightColors
import com.androidworkspace.ui.components.resolveHighlightLanguageConfig
import com.androidworkspace.ui.editor.EditorPerfLogger
import com.androidworkspace.ui.theme.AgyMotion
import com.androidworkspace.ui.theme.LocalReducedMotion
import com.androidworkspace.ui.theme.MonospaceFontFamily
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException
import kotlin.math.abs
import kotlin.math.roundToInt

private const val MAX_HIGHLIGHT_TEXT_CHARS = 200_000
private const val MAX_LINE_CACHE_ENTRIES = 4_096
private const val MAX_CACHEABLE_LINE_LENGTH = 512
private const val MAX_TOTAL_SYNTAX_SPANS = 5_000
private const val MAX_GUTTER_LAYOUT_CACHE_ENTRIES = 2_048
private const val MAX_ACTIVE_GUTTER_CACHE_ENTRIES = 256

private val SYMBOL_BAR_TOKENS = listOf(
    "Tab", "{}", "()", "[]", "=", "\"", "'", ";", ":", "/", "<>"
)

private val SYMBOL_PILL_SHAPE = RoundedCornerShape(14.dp)
private val SYMBOL_PILL_BAR_SHAPE = RoundedCornerShape(28.dp)

/**
 * Creates an unsynchronized LRU line-highlight cache for main-thread UI rendering.
 */
fun createCodeHighlightLineCache(maxEntries: Int = MAX_LINE_CACHE_ENTRIES): MutableMap<String, AnnotatedString> {
    val limit = maxEntries.coerceAtLeast(1)
    return object : LinkedHashMap<String, AnnotatedString>(minOf(limit, 512), 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, AnnotatedString>?
        ): Boolean = size > limit
    }
}

/**
 * Pure text manipulation and search utilities for [VisualCodeEditor].
 */
object CodeEditorTextOps {

    private val PAIR_TOKENS = setOf("{}", "()", "[]", "\"\"", "''", "<>")

    /**
     * Inserts [insert] at the current cursor or replaces the active selection,
     * placing the caret [cursorOffsetFromEnd] characters before the end of the inserted text.
     */
    fun insertTextAtCursor(
        value: TextFieldValue,
        insert: String,
        cursorOffsetFromEnd: Int = 0
    ): TextFieldValue {
        val text = value.text
        val start = minOf(value.selection.start, value.selection.end).coerceIn(0, text.length)
        val end = maxOf(value.selection.start, value.selection.end).coerceIn(0, text.length)
        val updatedText = buildString(text.length - (end - start) + insert.length) {
            append(text, 0, start)
            append(insert)
            append(text, end, text.length)
        }
        val cursor = (start + insert.length - cursorOffsetFromEnd).coerceIn(0, updatedText.length)
        return TextFieldValue(
            text = updatedText,
            selection = TextRange(cursor)
        )
    }

    /**
     * Inserts paired delimiters (`{}`, `()`, `[]`, `""`, `''`, `<>`) with the caret centered inside
     * (or wrapping the active selection when non-collapsed), inserts two spaces for `"Tab"`, or
     * inserts [token] verbatim otherwise.
     */
    fun smartPairOrInsert(
        value: TextFieldValue,
        token: String
    ): TextFieldValue = when (token) {
        "Tab" -> insertTextAtCursor(value, "  ")
        in PAIR_TOKENS -> {
            val text = value.text
            val start = minOf(value.selection.start, value.selection.end).coerceIn(0, text.length)
            val end = maxOf(value.selection.start, value.selection.end).coerceIn(0, text.length)
            if (start < end) {
                val open = token.substring(0, 1)
                val close = token.substring(1, 2)
                val wrapped = buildString(text.length + 2) {
                    append(text, 0, start)
                    append(open)
                    append(text, start, end)
                    append(close)
                    append(text, end, text.length)
                }
                TextFieldValue(
                    text = wrapped,
                    selection = TextRange(start + 1, end + 1)
                )
            } else {
                insertTextAtCursor(value, token, cursorOffsetFromEnd = 1)
            }
        }
        else -> insertTextAtCursor(value, token)
    }

    private const val MAX_BRACKET_SCAN_CHARS = 4_000

    private fun isWordChar(ch: Char): Boolean = ch.isLetterOrDigit() || ch == '_'

    private fun matchingCloserForOpener(ch: Char): Char? = when (ch) {
        '(' -> ')'
        '[' -> ']'
        '{' -> '}'
        '"' -> '"'
        '\'' -> '\''
        else -> null
    }

    private fun isSkipOverCloser(ch: Char): Boolean =
        ch == ')' || ch == ']' || ch == '}' || ch == '"' || ch == '\''

    /**
     * Finds all non-overlapping match ranges of [query] within [text], supporting optional
     * [matchCase], [wholeWord], and [useRegex] modes. Invalid regex patterns safely return
     * an empty list, and zero-length regex matches never cause infinite loops.
     */
    fun findMatchRanges(
        text: String,
        query: String,
        matchCase: Boolean = false,
        wholeWord: Boolean = false,
        useRegex: Boolean = false
    ): List<IntRange> {
        if (text.isEmpty() || query.isEmpty()) return emptyList()
        if (useRegex) {
            val patternStr = if (wholeWord) "\\b(?:$query)\\b" else query
            val flags = if (matchCase) 0 else (Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE)
            val pattern = try {
                Pattern.compile(patternStr, flags)
            } catch (_: PatternSyntaxException) {
                return emptyList()
            }
            val matcher = pattern.matcher(text)
            val ranges = mutableListOf<IntRange>()
            var searchFrom = 0
            while (searchFrom <= text.length && matcher.find(searchFrom)) {
                val start = matcher.start()
                val end = matcher.end()
                if (end > start) {
                    ranges.add(start until end)
                    searchFrom = end
                } else {
                    searchFrom = start + 1
                }
            }
            return ranges
        }

        val ranges = mutableListOf<IntRange>()
        val ignoreCase = !matchCase
        val checkStartBoundary = wholeWord && isWordChar(query.first())
        val checkEndBoundary = wholeWord && isWordChar(query.last())
        var searchFrom = 0
        while (searchFrom <= text.length - query.length) {
            val found = text.indexOf(query, startIndex = searchFrom, ignoreCase = ignoreCase)
            if (found < 0) break
            val endExclusive = found + query.length
            val startOk = !checkStartBoundary || found == 0 || !isWordChar(text[found - 1])
            val endOk = !checkEndBoundary || endExclusive == text.length || !isWordChar(text[endExclusive])
            if (startOk && endOk) {
                ranges.add(found until endExclusive)
                searchFrom = endExclusive
            } else {
                searchFrom = found + 1
            }
        }
        return ranges
    }

    /**
     * Computes 1-based `(line, column)` coordinates for character [offset] in [text].
     */
    fun lineColumnForOffset(text: String, offset: Int): Pair<Int, Int> {
        val clamped = offset.coerceIn(0, text.length)
        var line = 1
        var column = 1
        for (i in 0 until clamped) {
            if (text[i] == '\n') {
                line++
                column = 1
            } else {
                column++
            }
        }
        return line to column
    }

    /**
     * Returns the 0-based character offset at the start of the 1-based [oneBasedLine],
     * clamped to the valid `1..totalLines` range of [text].
     */
    fun offsetForLine(text: String, oneBasedLine: Int): Int {
        if (oneBasedLine <= 1 || text.isEmpty()) return 0
        var currentLine = 1
        var lineStartOffset = 0
        for (i in text.indices) {
            if (text[i] == '\n') {
                currentLine++
                lineStartOffset = i + 1
                if (currentLine == oneBasedLine) {
                    return lineStartOffset
                }
            }
        }
        return lineStartOffset
    }

    /**
     * Replaces the inclusive character [range] (`range.first..range.last`) in [value] with
     * [replacement] and positions the caret immediately after the replacement.
     */
    fun replaceRange(
        value: TextFieldValue,
        range: IntRange,
        replacement: String
    ): TextFieldValue {
        val text = value.text
        val start = range.first.coerceIn(0, text.length)
        val end = if (range.last < range.first) {
            start
        } else {
            (range.last + 1).coerceIn(start, text.length)
        }
        val updatedText = buildString(text.length - (end - start) + replacement.length) {
            append(text, 0, start)
            append(replacement)
            append(text, end, text.length)
        }
        val cursor = (start + replacement.length).coerceIn(0, updatedText.length)
        return TextFieldValue(
            text = updatedText,
            selection = TextRange(cursor)
        )
    }

    /**
     * Performs a non-overlapping replace-all of [query] with [replacement], respecting
     * [matchCase], [wholeWord], and [useRegex], returning the updated [TextFieldValue]
     * and the number of replacements made.
     */
    fun replaceAllOccurrences(
        value: TextFieldValue,
        query: String,
        replacement: String,
        matchCase: Boolean = false,
        wholeWord: Boolean = false,
        useRegex: Boolean = false
    ): Pair<TextFieldValue, Int> {
        val text = value.text
        if (text.isEmpty() || query.isEmpty()) return value to 0
        val ranges = findMatchRanges(
            text = text,
            query = query,
            matchCase = matchCase,
            wholeWord = wholeWord,
            useRegex = useRegex
        )
        if (ranges.isEmpty()) return value to 0

        val sb = StringBuilder(text.length)
        var pos = 0
        var count = 0
        for (range in ranges) {
            if (range.first < pos) continue
            sb.append(text, pos, range.first)
            sb.append(replacement)
            pos = range.last + 1
            count++
        }
        sb.append(text, pos, text.length)
        val updatedText = sb.toString()
        val cursor = value.selection.start.coerceIn(0, updatedText.length)
        return TextFieldValue(text = updatedText, selection = TextRange(cursor)) to count
    }

    /**
     * Applies ergonomic IDE input transforms (auto-indent on newline, auto-pair/skip-over,
     * and smart backspace pair deletion) while skipping all transforms during IME composition.
     */
    fun applySmartInputTransform(
        previous: TextFieldValue,
        incoming: TextFieldValue,
        autoIndent: Boolean = true,
        autoPair: Boolean = true
    ): TextFieldValue {
        if (incoming.composition != null) return incoming
        val prevText = previous.text
        val newText = incoming.text
        if (prevText == newText) return incoming

        // Single-character insertion
        if (previous.selection.collapsed &&
            incoming.selection.collapsed &&
            newText.length == prevText.length + 1 &&
            incoming.selection.start in 1..newText.length
        ) {
            val insertPos = incoming.selection.start - 1
            val isSingleInsert = newText.regionMatches(0, prevText, 0, insertPos) &&
                newText.regionMatches(insertPos + 1, prevText, insertPos, prevText.length - insertPos)
            if (isSingleInsert) {
                val insertedChar = newText[insertPos]

                if (autoIndent && insertedChar == '\n') {
                    val lineStart = if (insertPos <= 0) 0 else prevText.lastIndexOf('\n', insertPos - 1) + 1
                    var wsEnd = lineStart
                    while (wsEnd < insertPos && (prevText[wsEnd] == ' ' || prevText[wsEnd] == '\t')) {
                        wsEnd++
                    }
                    val baseIndent = prevText.substring(lineStart, wsEnd)
                    var trimEnd = insertPos - 1
                    while (trimEnd >= lineStart &&
                        (prevText[trimEnd] == ' ' || prevText[trimEnd] == '\t' || prevText[trimEnd] == '\r')
                    ) {
                        trimEnd--
                    }
                    val charBeforeNewline = if (trimEnd >= lineStart) prevText[trimEnd] else null
                    val nextChar = prevText.getOrNull(insertPos)

                    if (charBeforeNewline == '{' && nextChar == '}') {
                        val expanded = "\n$baseIndent  \n$baseIndent"
                        val updatedText = buildString(prevText.length + expanded.length) {
                            append(prevText, 0, insertPos)
                            append(expanded)
                            append(prevText, insertPos, prevText.length)
                        }
                        val cursor = insertPos + 1 + baseIndent.length + 2
                        return TextFieldValue(text = updatedText, selection = TextRange(cursor))
                    }

                    val extraIndent = if (
                        charBeforeNewline == '{' ||
                        charBeforeNewline == '(' ||
                        charBeforeNewline == '[' ||
                        charBeforeNewline == ':'
                    ) {
                        "  "
                    } else {
                        ""
                    }
                    val indentToInsert = baseIndent + extraIndent
                    if (indentToInsert.isNotEmpty()) {
                        val updatedText = buildString(newText.length + indentToInsert.length) {
                            append(newText, 0, insertPos + 1)
                            append(indentToInsert)
                            append(newText, insertPos + 1, newText.length)
                        }
                        val cursor = insertPos + 1 + indentToInsert.length
                        return TextFieldValue(text = updatedText, selection = TextRange(cursor))
                    }
                    return incoming
                }

                if (autoPair) {
                    val nextChar = prevText.getOrNull(insertPos)
                    if (isSkipOverCloser(insertedChar) && nextChar == insertedChar) {
                        return TextFieldValue(
                            text = prevText,
                            selection = TextRange((insertPos + 1).coerceIn(0, prevText.length))
                        )
                    }
                    val closer = matchingCloserForOpener(insertedChar)
                    val isQuote = insertedChar == '"' || insertedChar == '\''
                    val quoteAutoPairAllowed = if (!isQuote) {
                        true
                    } else {
                        val prevChar = prevText.getOrNull(insertPos - 1)
                        val afterWord = prevChar != null && isWordChar(prevChar)
                        val lineStart = if (insertPos <= 0) 0 else prevText.lastIndexOf('\n', insertPos - 1) + 1
                        var unescapedQuoteCount = 0
                        var idx = lineStart
                        while (idx < insertPos) {
                            val ch = prevText[idx]
                            if (ch == '\\' && idx + 1 < insertPos) {
                                idx += 2
                                continue
                            }
                            if (ch == insertedChar) {
                                unescapedQuoteCount++
                            }
                            idx++
                        }
                        !afterWord && unescapedQuoteCount % 2 == 0
                    }
                    if (closer != null &&
                        quoteAutoPairAllowed &&
                        (nextChar == null || nextChar.isWhitespace() || nextChar == ')' || nextChar == ']' || nextChar == '}')
                    ) {
                        val pairedText = buildString(newText.length + 1) {
                            append(newText, 0, insertPos + 1)
                            append(closer)
                            append(newText, insertPos + 1, newText.length)
                        }
                        return TextFieldValue(
                            text = pairedText,
                            selection = TextRange(insertPos + 1)
                        )
                    }
                }
            }
        }

        // Single-character deletion (smart backspace)
        if (autoPair &&
            previous.selection.collapsed &&
            incoming.selection.collapsed &&
            newText.length == prevText.length - 1 &&
            incoming.selection.start in 0..newText.length
        ) {
            val delPos = incoming.selection.start
            val isSingleDelete = prevText.regionMatches(0, newText, 0, delPos) &&
                prevText.regionMatches(delPos + 1, newText, delPos, newText.length - delPos)
            if (isSingleDelete) {
                val deletedChar = prevText[delPos]
                val expectedCloser = matchingCloserForOpener(deletedChar)
                if (expectedCloser != null && newText.getOrNull(delPos) == expectedCloser) {
                    val stripped = buildString(newText.length - 1) {
                        append(newText, 0, delPos)
                        append(newText, delPos + 1, newText.length)
                    }
                    return TextFieldValue(
                        text = stripped,
                        selection = TextRange(delPos.coerceIn(0, stripped.length))
                    )
                }
            }
        }

        return incoming
    }

    /**
     * Finds the matching bracket index pair `(openIndex, closeIndex)` for `()`, `[]`, or `{}`
     * adjacent to [cursorOffset], bounded to [MAX_BRACKET_SCAN_CHARS] characters so large files stay O(1).
     */
    fun findMatchingBracketPair(text: String, cursorOffset: Int): Pair<Int, Int>? {
        if (text.isEmpty()) return null
        val len = text.length
        val clampedCursor = cursorOffset.coerceIn(0, len)
        val candidateIndices = intArrayOf(clampedCursor - 1, clampedCursor)
        for (idx in candidateIndices) {
            if (idx !in 0 until len) continue
            val ch = text[idx]
            val (opener, closer, isForward) = when (ch) {
                '(' -> Triple('(', ')', true)
                '[' -> Triple('[', ']', true)
                '{' -> Triple('{', '}', true)
                ')' -> Triple('(', ')', false)
                ']' -> Triple('[', ']', false)
                '}' -> Triple('{', '}', false)
                else -> continue
            }
            if (isForward) {
                var depth = 1
                val limit = minOf(len - 1, idx + MAX_BRACKET_SCAN_CHARS)
                for (i in (idx + 1)..limit) {
                    when (text[i]) {
                        opener -> depth++
                        closer -> {
                            depth--
                            if (depth == 0) return idx to i
                        }
                    }
                }
            } else {
                var depth = 1
                val limit = maxOf(0, idx - MAX_BRACKET_SCAN_CHARS)
                for (i in (idx - 1) downTo limit) {
                    when (text[i]) {
                        closer -> depth++
                        opener -> {
                            depth--
                            if (depth == 0) return i to idx
                        }
                    }
                }
            }
        }
        return null
    }

    /**
     * Toggles [commentPrefix] across the active line or all lines intersecting the current selection.
     */
    fun toggleLineComment(value: TextFieldValue, commentPrefix: String): TextFieldValue {
        val prefix = commentPrefix.trim()
        if (prefix.isEmpty()) return value
        val text = value.text
        val selStart = minOf(value.selection.start, value.selection.end).coerceIn(0, text.length)
        val selEnd = maxOf(value.selection.start, value.selection.end).coerceIn(0, text.length)

        val blockStart = if (selStart == 0) 0 else text.lastIndexOf('\n', selStart - 1) + 1
        val effectiveEnd = if (selEnd > selStart && text.getOrNull(selEnd - 1) == '\n') {
            selEnd - 1
        } else {
            selEnd
        }
        val nextNl = text.indexOf('\n', startIndex = effectiveEnd)
        val blockEnd = if (nextNl >= 0) nextNl else text.length

        data class LineSlice(val start: Int, val contentEnd: Int, val hasCr: Boolean)

        val lineSlices = mutableListOf<LineSlice>()
        var pos = blockStart
        while (pos <= blockEnd) {
            val nl = text.indexOf('\n', startIndex = pos)
            val rawEnd = if (nl in pos..blockEnd) nl else blockEnd
            val hasCr = rawEnd > pos && text[rawEnd - 1] == '\r'
            val contentEnd = if (hasCr) rawEnd - 1 else rawEnd
            lineSlices.add(LineSlice(pos, contentEnd, hasCr))
            if (nl < 0 || nl >= blockEnd) break
            pos = nl + 1
        }

        val nonBlankSlices = lineSlices.filter { slice ->
            (slice.start until slice.contentEnd).any { !text[it].isWhitespace() }
        }
        val targetSlices = if (nonBlankSlices.isNotEmpty()) nonBlankSlices else lineSlices
        val shouldUncomment = targetSlices.all { slice ->
            var ws = slice.start
            while (ws < slice.contentEnd && (text[ws] == ' ' || text[ws] == '\t')) ws++
            slice.contentEnd - ws >= prefix.length &&
                text.regionMatches(ws, prefix, 0, prefix.length)
        }

        val minIndent = if (nonBlankSlices.isEmpty()) {
            0
        } else {
            nonBlankSlices.minOf { slice ->
                var ws = 0
                while (slice.start + ws < slice.contentEnd &&
                    (text[slice.start + ws] == ' ' || text[slice.start + ws] == '\t')
                ) {
                    ws++
                }
                ws
            }
        }

        val sb = StringBuilder(text.length + lineSlices.size * (prefix.length + 1))
        sb.append(text, 0, blockStart)

        var firstLineDelta = 0
        var totalDelta = 0
        val singleBlankLine = nonBlankSlices.isEmpty() && lineSlices.size == 1

        lineSlices.forEachIndexed { index, slice ->
            val lineLen = slice.contentEnd - slice.start
            var lineDelta = 0
            if (shouldUncomment) {
                var ws = slice.start
                while (ws < slice.contentEnd && (text[ws] == ' ' || text[ws] == '\t')) ws++
                if (slice.contentEnd - ws >= prefix.length &&
                    text.regionMatches(ws, prefix, 0, prefix.length)
                ) {
                    val afterPrefix = ws + prefix.length
                    val removeSpace = afterPrefix < slice.contentEnd && text[afterPrefix] == ' '
                    val removeCount = prefix.length + if (removeSpace) 1 else 0
                    sb.append(text, slice.start, ws)
                    sb.append(text, ws + removeCount, slice.contentEnd)
                    lineDelta = -removeCount
                } else {
                    sb.append(text, slice.start, slice.contentEnd)
                }
            } else {
                val isBlank = (slice.start until slice.contentEnd).all { text[it].isWhitespace() }
                if (!isBlank || singleBlankLine) {
                    val insertOffset = if (isBlank) 0 else minIndent.coerceAtMost(lineLen)
                    sb.append(text, slice.start, slice.start + insertOffset)
                    sb.append(prefix)
                    sb.append(' ')
                    sb.append(text, slice.start + insertOffset, slice.contentEnd)
                    lineDelta = prefix.length + 1
                } else {
                    sb.append(text, slice.start, slice.contentEnd)
                }
            }
            if (slice.hasCr) sb.append('\r')
            if (index < lineSlices.lastIndex) sb.append('\n')
            if (index == 0) firstLineDelta = lineDelta
            totalDelta += lineDelta
        }

        sb.append(text, blockEnd, text.length)
        val updatedText = sb.toString()
        val newSelection = if (value.selection.collapsed) {
            val moved = (selStart + firstLineDelta).coerceIn(blockStart, updatedText.length)
            TextRange(moved)
        } else {
            val newStart = (selStart + firstLineDelta).coerceIn(blockStart, updatedText.length)
            val newEnd = (selEnd + totalDelta).coerceIn(newStart, updatedText.length)
            TextRange(newStart, newEnd)
        }
        return TextFieldValue(text = updatedText, selection = newSelection)
    }

    /**
     * Nudges the cursor horizontally by [delta] characters, clamping within bounds.
     */
    fun moveCursorHorizontal(value: TextFieldValue, delta: Int): TextFieldValue {
        if (delta == 0) return value
        val text = value.text
        val nextOffset = if (value.selection.collapsed) {
            (value.selection.start + delta).coerceIn(0, text.length)
        } else if (delta < 0) {
            minOf(value.selection.start, value.selection.end).coerceIn(0, text.length)
        } else {
            maxOf(value.selection.start, value.selection.end).coerceIn(0, text.length)
        }
        return value.copy(selection = TextRange(nextOffset), composition = null)
    }

    /**
     * Detects the dominant line ending format in [text] (`"CRLF"` or `"LF"`).
     */
    fun detectLineEnding(text: String): String =
        if (text.contains("\r\n")) "CRLF" else "LF"

    /**
     * Converts all line endings in [text] to CRLF when [targetCrlf] is true, or LF otherwise.
     */
    fun convertLineEnding(text: String, targetCrlf: Boolean): String {
        if (!targetCrlf) {
            return if (text.contains("\r\n")) text.replace("\r\n", "\n") else text
        }
        val normalized = if (text.contains("\r\n")) text.replace("\r\n", "\n") else text
        return normalized.replace("\n", "\r\n")
    }

    /**
     * Returns true when [text] exceeds character, line-length, or line-count budgets
     * where Compose monolithic BasicTextField layout causes main-thread GC/shaping stalls.
     */
    fun shouldUseVirtualizedRenderer(
        text: String,
        charThreshold: Int = 8_000,
        maxLineThreshold: Int = 300,
        maxLinesThreshold: Int = 250
    ): Boolean {
        if (text.length > charThreshold) return true
        var lineCount = 1
        var currentLineLen = 0
        for (i in text.indices) {
            val ch = text[i]
            if (ch == '\n') {
                lineCount++
                if (lineCount > maxLinesThreshold) return true
                currentLineLen = 0
            } else if (ch != '\r') {
                currentLineLen++
                if (currentLineLen > maxLineThreshold) return true
            }
        }
        return false
    }

    /**
     * Splits [text] into bounded display chunks of at most [maxSegmentChars] characters
     * per logical line so each LazyColumn row lays out in sub-millisecond time.
     */
    fun buildDisplaySegments(text: String, maxSegmentChars: Int): List<CodeDisplaySegment> {
        val safeMax = maxSegmentChars.coerceAtLeast(32)
        if (text.isEmpty()) {
            return listOf(
                CodeDisplaySegment(
                    segmentIndex = 0,
                    oneBasedLine = 1,
                    isContinuation = false,
                    startOffset = 0,
                    endOffset = 0
                )
            )
        }

        val estimated = (text.length / safeMax) + 16
        val segments = ArrayList<CodeDisplaySegment>(estimated)
        var segIdx = 0
        var oneBasedLine = 1
        var lineStart = 0
        val len = text.length

        while (lineStart <= len) {
            val nlIdx = text.indexOf('\n', startIndex = lineStart)
            val rawEnd = if (nlIdx >= 0) nlIdx else len
            val effectiveEnd = if (rawEnd > lineStart && text[rawEnd - 1] == '\r') {
                rawEnd - 1
            } else {
                rawEnd
            }

            if (effectiveEnd == lineStart) {
                segments.add(
                    CodeDisplaySegment(
                        segmentIndex = segIdx++,
                        oneBasedLine = oneBasedLine,
                        isContinuation = false,
                        startOffset = lineStart,
                        endOffset = lineStart
                    )
                )
            } else {
                var pos = lineStart
                while (pos < effectiveEnd) {
                    val segEnd = (pos + safeMax).coerceAtMost(effectiveEnd)
                    segments.add(
                        CodeDisplaySegment(
                            segmentIndex = segIdx++,
                            oneBasedLine = oneBasedLine,
                            isContinuation = pos > lineStart,
                            startOffset = pos,
                            endOffset = segEnd
                        )
                    )
                    pos = segEnd
                }
            }

            if (nlIdx < 0) break
            lineStart = nlIdx + 1
            oneBasedLine++
            if (lineStart == len) {
                segments.add(
                    CodeDisplaySegment(
                        segmentIndex = segIdx,
                        oneBasedLine = oneBasedLine,
                        isContinuation = false,
                        startOffset = len,
                        endOffset = len
                    )
                )
                break
            }
        }
        return segments
    }

    /**
     * Binary-searches [segments] to find the display segment containing character [offset].
     */
    fun findSegmentIndexForOffset(segments: List<CodeDisplaySegment>, offset: Int): Int {
        if (segments.isEmpty()) return 0
        if (offset <= segments.first().startOffset) return 0
        if (offset >= segments.last().endOffset) return segments.lastIndex

        var low = 0
        var high = segments.lastIndex
        while (low <= high) {
            val mid = (low + high) ushr 1
            val seg = segments[mid]
            when {
                offset < seg.startOffset -> high = mid - 1
                offset > seg.endOffset -> low = mid + 1
                offset == seg.endOffset &&
                    mid + 1 < segments.size &&
                    segments[mid + 1].isContinuation &&
                    segments[mid + 1].startOffset == offset -> return mid + 1
                else -> return mid
            }
        }
        return low.coerceIn(0, segments.lastIndex)
    }
}

/**
 * Bounded visual slice of a logical code line for viewport-virtualized rendering.
 */
data class CodeDisplaySegment(
    val segmentIndex: Int,
    val oneBasedLine: Int,
    val isContinuation: Boolean,
    val startOffset: Int,
    val endOffset: Int
)

private fun clampTextFieldValue(value: TextFieldValue): TextFieldValue {
    val len = value.text.length
    val start = value.selection.start.coerceIn(0, len)
    val end = value.selection.end.coerceIn(0, len)
    val comp = value.composition?.let { c ->
        val cs = c.start.coerceIn(0, len)
        val ce = c.end.coerceIn(0, len)
        if (cs == ce) null else TextRange(cs, ce)
    }
    return if (start == value.selection.start &&
        end == value.selection.end &&
        comp == value.composition
    ) {
        value
    } else {
        value.copy(selection = TextRange(start, end), composition = comp)
    }
}

/**
 * Bounded undo/redo snapshot manager with 600ms rapid-typing grouping across word/punctuation boundaries.
 */
class CodeEditorHistory(
    initialText: String,
    private val maxSnapshots: Int = 80,
    initialSelection: TextRange = TextRange(initialText.length)
) {
    private enum class MergeKind {
        NONE,
        INSERT,
        DELETE
    }

    private data class Snapshot(
        val value: TextFieldValue,
        val timestampMs: Long,
        val mergeKind: MergeKind
    )

    internal var nowProvider: () -> Long = System::currentTimeMillis

    private val snapshots = mutableListOf(
        Snapshot(
            value = clampTextFieldValue(TextFieldValue(initialText, initialSelection)),
            timestampMs = 0L,
            mergeKind = MergeKind.NONE
        )
    )
    private var cursorIndex = 0

    val canUndo: Boolean
        get() = cursorIndex > 0

    val canRedo: Boolean
        get() = cursorIndex < snapshots.lastIndex

    /**
     * Records [value] into history, coalescing rapid single-character non-boundary insertions or
     * deletions within ~600ms unless [forceSnapshot] is true.
     */
    fun record(value: TextFieldValue, forceSnapshot: Boolean = false) {
        val current = snapshots[cursorIndex]
        val prevText = current.value.text
        if (value.composition == null &&
            (value.text === prevText || value.text == prevText) &&
            value.selection == current.value.selection
        ) {
            return
        }

        val noComp = if (value.composition == null) value else value.copy(composition = null)
        val safeValue = clampTextFieldValue(noComp)
        val newText = safeValue.text

        if (newText == prevText) {
            val selectionChanged = safeValue.selection != current.value.selection
            if (selectionChanged) {
                snapshots[cursorIndex] = current.copy(
                    value = safeValue,
                    mergeKind = MergeKind.NONE
                )
            }
            return
        }

        val now = nowProvider()

        while (snapshots.lastIndex > cursorIndex) {
            snapshots.removeAt(snapshots.lastIndex)
        }

        val insertedChar = detectSingleCharInsert(prevText, newText, safeValue.selection)
        val deletedChar = if (insertedChar == null) {
            detectSingleCharDelete(prevText, newText, safeValue.selection)
        } else {
            null
        }
        val newMergeKind = when {
            forceSnapshot -> MergeKind.NONE
            insertedChar != null && !isBoundaryChar(insertedChar) -> MergeKind.INSERT
            deletedChar != null && !isBoundaryChar(deletedChar) -> MergeKind.DELETE
            else -> MergeKind.NONE
        }
        val withinWindow = (now - current.timestampMs) <= TYPING_GROUP_WINDOW_MS

        if (newMergeKind != MergeKind.NONE &&
            current.mergeKind == newMergeKind &&
            withinWindow
        ) {
            snapshots[cursorIndex] = Snapshot(
                value = safeValue,
                timestampMs = now,
                mergeKind = newMergeKind
            )
            return
        }

        snapshots.add(
            Snapshot(
                value = safeValue,
                timestampMs = now,
                mergeKind = newMergeKind
            )
        )
        cursorIndex = snapshots.lastIndex

        val limit = maxSnapshots.coerceAtLeast(2)
        while (snapshots.size > limit) {
            snapshots.removeAt(0)
            cursorIndex = (cursorIndex - 1).coerceAtLeast(0)
        }
    }

    /**
     * Steps backward one snapshot and returns the restored [TextFieldValue], or null if unavailable.
     */
    fun undo(current: TextFieldValue): TextFieldValue? {
        if (!canUndo) return null
        snapshots[cursorIndex] = snapshots[cursorIndex].copy(mergeKind = MergeKind.NONE)
        cursorIndex--
        snapshots[cursorIndex] = snapshots[cursorIndex].copy(mergeKind = MergeKind.NONE)
        return snapshots[cursorIndex].value
    }

    /**
     * Steps forward one snapshot and returns the restored [TextFieldValue], or null if unavailable.
     */
    fun redo(current: TextFieldValue): TextFieldValue? {
        if (!canRedo) return null
        cursorIndex++
        snapshots[cursorIndex] = snapshots[cursorIndex].copy(mergeKind = MergeKind.NONE)
        return snapshots[cursorIndex].value
    }

    /**
     * Clears all undo/redo history and resets the baseline to [newText].
     */
    fun reset(newText: String) {
        snapshots.clear()
        snapshots.add(
            Snapshot(
                value = TextFieldValue(newText, TextRange(newText.length)),
                timestampMs = 0L,
                mergeKind = MergeKind.NONE
            )
        )
        cursorIndex = 0
    }

    private companion object {
        const val TYPING_GROUP_WINDOW_MS = 600L

        fun isBoundaryChar(ch: Char): Boolean =
            ch.isWhitespace() || (!ch.isLetterOrDigit() && ch != '_')

        fun detectSingleCharInsert(
            prevText: String,
            newText: String,
            selection: TextRange
        ): Char? {
            if (newText.length != prevText.length + 1) return null
            if (selection.collapsed && selection.start in 1..newText.length) {
                val idx = selection.start - 1
                if (newText.regionMatches(0, prevText, 0, idx) &&
                    newText.regionMatches(idx + 1, prevText, idx, prevText.length - idx)
                ) {
                    return newText[idx]
                }
            }
            var diffIdx = 0
            while (diffIdx < prevText.length && prevText[diffIdx] == newText[diffIdx]) {
                diffIdx++
            }
            return if (newText.regionMatches(diffIdx + 1, prevText, diffIdx, prevText.length - diffIdx)) {
                newText[diffIdx]
            } else {
                null
            }
        }

        fun detectSingleCharDelete(
            prevText: String,
            newText: String,
            selection: TextRange
        ): Char? {
            if (newText.length != prevText.length - 1) return null
            if (selection.collapsed && selection.start in 0..newText.length) {
                val idx = selection.start
                if (prevText.regionMatches(0, newText, 0, idx) &&
                    prevText.regionMatches(idx + 1, newText, idx, newText.length - idx)
                ) {
                    return prevText[idx]
                }
            }
            var diffIdx = 0
            while (diffIdx < newText.length && prevText[diffIdx] == newText[diffIdx]) {
                diffIdx++
            }
            return if (prevText.regionMatches(diffIdx + 1, newText, diffIdx, newText.length - diffIdx)) {
                prevText[diffIdx]
            } else {
                null
            }
        }
    }
}

/**
 * Material 3 Expressive visual code editor with synchronized line-number gutter, syntax & find
 * highlighting, optional horizontal scroll, IDE status strip, and floating symbol pill dock.
 */
@Composable
fun VisualCodeEditor(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    extension: String,
    wordWrap: Boolean = true,
    enabled: Boolean = true,
    findQuery: String = "",
    activeFindMatchIndex: Int = 0,
    onFindMatchesCountChanged: (Int) -> Unit = {},
    modifier: Modifier = Modifier,
    fontSizeSp: Float = 13f,
    showStatusBar: Boolean = true,
    onGoToLineClick: (() -> Unit)? = null,
    sharedLineCache: MutableMap<String, AnnotatedString>? = null,
    verticalScrollState: ScrollState = rememberScrollState(),
    horizontalScrollState: ScrollState = rememberScrollState(),
    perfLogger: EditorPerfLogger? = null,
    debugFileLabel: String = "",
    lazyListState: LazyListState = rememberLazyListState(),
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    onUndo: (() -> Unit)? = null,
    onRedo: (() -> Unit)? = null,
    onToggleWordWrap: (() -> Unit)? = null,
    onOpenFind: (() -> Unit)? = null,
    findMatchCase: Boolean = false,
    findWholeWord: Boolean = false,
    findUseRegex: Boolean = false,
    autoIndent: Boolean = true,
    autoPair: Boolean = true,
    onOpenOutline: (() -> Unit)? = null,
    onToggleLineEnding: (() -> Unit)? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val reducedMotion = LocalReducedMotion.current
    val highlightColors = rememberCodeHighlightColors()
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val textMeasurer = rememberTextMeasurer(cacheSize = 1024)
    val focusRequester = remember { FocusRequester() }
    val safeValue = remember(value) { clampTextFieldValue(value) }
    val useVirtualizedRenderer = remember(safeValue.text) {
        CodeEditorTextOps.shouldUseVirtualizedRenderer(safeValue.text)
    }
    var inlineEditingSegmentIndex by remember(debugFileLabel) { mutableIntStateOf(-1) }
    var pendingFollowCursor by remember(debugFileLabel) { mutableStateOf(false) }

    // Stored in a MutableState read only in Draw phase and LaunchedEffect — never during composition.
    val textLayoutResultState = remember { mutableStateOf<TextLayoutResult?>(null) }
    // Tracked via onSizeChanged and read only in Modifier.layout to avoid recomposition double-pass.
    var codeHeightPx by remember { mutableIntStateOf(0) }

    var lastFindScanMs = 0.0
    val matchRanges = remember(safeValue.text, findQuery, findMatchCase, findWholeWord, findUseRegex) {
        val startNs = if (perfLogger != null && findQuery.isNotEmpty()) System.nanoTime() else 0L
        val found = CodeEditorTextOps.findMatchRanges(
            text = safeValue.text,
            query = findQuery,
            matchCase = findMatchCase,
            wholeWord = findWholeWord,
            useRegex = findUseRegex
        )
        if (startNs != 0L) {
            lastFindScanMs = (System.nanoTime() - startNs) / 1_000_000.0
        }
        found
    }
    val latestMatchCountCallback by rememberUpdatedState(onFindMatchesCountChanged)
    LaunchedEffect(matchRanges.size, findQuery) {
        latestMatchCountCallback(matchRanges.size)
    }

    val clampedActiveMatchIndex = if (matchRanges.isEmpty()) {
        -1
    } else {
        activeFindMatchIndex.coerceIn(0, matchRanges.lastIndex)
    }

    LaunchedEffect(findQuery, clampedActiveMatchIndex, matchRanges.size) {
        val layout = textLayoutResultState.value ?: return@LaunchedEffect
        if (layout.lineCount <= 0) return@LaunchedEffect
        if (clampedActiveMatchIndex !in matchRanges.indices) return@LaunchedEffect
        val targetOffset = matchRanges[clampedActiveMatchIndex].first
            .coerceIn(0, layout.layoutInput.text.length)
        val visualLine = layout.getLineForOffset(targetOffset).coerceIn(0, layout.lineCount - 1)
        val targetTopPx = (layout.getLineTop(visualLine) - with(density) { 24.dp.toPx() })
            .toInt()
            .coerceAtLeast(0)
        if (reducedMotion) {
            verticalScrollState.scrollTo(targetTopPx)
        } else {
            verticalScrollState.animateScrollTo(targetTopPx)
        }
    }

    val languageConfig = remember(extension) { resolveHighlightLanguageConfig(extension) }
    val localLineHighlightCache = remember(sharedLineCache == null, extension, highlightColors) {
        if (sharedLineCache == null) createCodeHighlightLineCache(MAX_LINE_CACHE_ENTRIES) else null
    }
    val activeLineHighlightCache = sharedLineCache ?: localLineHighlightCache!!

    val visualTransformation = remember(
        languageConfig,
        highlightColors,
        activeLineHighlightCache,
        perfLogger,
        debugFileLabel
    ) {
        CodeEditorVisualTransformation(
            languageConfig = languageConfig,
            highlightColors = highlightColors,
            lineHighlightCache = activeLineHighlightCache,
            perfLogger = perfLogger,
            fileLabel = debugFileLabel
        )
    }

    var lastLineStartsMs = 0.0
    val logicalLineStarts = remember(safeValue.text) {
        val startNs = if (perfLogger != null) System.nanoTime() else 0L
        val starts = computeLogicalLineStarts(safeValue.text)
        if (startNs != 0L) {
            lastLineStartsMs = (System.nanoTime() - startNs) / 1_000_000.0
        }
        starts
    }
    SideEffect {
        if (perfLogger != null) {
            perfLogger.recordRenderCycle(
                fileLabel = debugFileLabel,
                recomposeDelta = 1,
                layoutCountDelta = 0,
                gutterDrawMs = -1.0,
                lineStartsMs = lastLineStartsMs,
                findScanMs = lastFindScanMs,
                chars = safeValue.text.length,
                lines = logicalLineStarts.size,
                wordWrap = wordWrap
            )
        }
    }
    val (activeLine, activeColumn) = remember(logicalLineStarts, safeValue.selection.start) {
        val lineIdx = findLogicalLineForOffset(logicalLineStarts, safeValue.selection.start)
        val lineStart = logicalLineStarts[lineIdx]
        val clampedOffset = safeValue.selection.start.coerceIn(lineStart, safeValue.text.length)
        (lineIdx + 1) to (clampedOffset - lineStart + 1)
    }
    val selectedChars = abs(safeValue.selection.end - safeValue.selection.start)

    val clampedFontSizeSp = fontSizeSp.coerceIn(9f, 28f)
    val lineHeightSp = clampedFontSizeSp * (20f / 13f)
    val bodySmall = MaterialTheme.typography.bodySmall
    val editorTextStyle = remember(clampedFontSizeSp, bodySmall) {
        bodySmall.copy(
            fontFamily = MonospaceFontFamily,
            fontSize = clampedFontSizeSp.sp,
            lineHeight = lineHeightSp.sp
        )
    }
    val gutterTextStyle = remember(editorTextStyle, highlightColors.lineNumber) {
        editorTextStyle.copy(color = highlightColors.lineNumber)
    }
    val codeFieldTextStyle = remember(editorTextStyle, highlightColors.defaultText) {
        editorTextStyle.copy(color = highlightColors.defaultText)
    }
    val activeGutterTextStyle = remember(editorTextStyle, colorScheme.primary) {
        editorTextStyle.copy(
            color = colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
    }

    val gutterLineLayouts = remember(gutterTextStyle, activeGutterTextStyle, textMeasurer) {
        HashMap<Int, TextLayoutResult>(256)
    }
    val activeGutterLineLayouts = remember(gutterTextStyle, activeGutterTextStyle, textMeasurer) {
        HashMap<Int, TextLayoutResult>(32)
    }

    val gutterDigits = logicalLineStarts.size.coerceAtLeast(1).toString().length.coerceAtLeast(2)
    val gutterWidthDp = remember(gutterDigits, activeGutterTextStyle, textMeasurer, density) {
        val sampleWidthPx = textMeasurer.measure(
            text = "8".repeat(gutterDigits),
            style = activeGutterTextStyle
        ).size.width
        with(density) { sampleWidthPx.toDp() } + 20.dp
    }

    val activeGutterBg = colorScheme.primaryContainer.copy(alpha = 0.45f)
    val activeLineBg = colorScheme.primaryContainer.copy(alpha = 0.16f)
    val activeAccentBar = colorScheme.primary
    val matchHighlightBg = colorScheme.tertiaryContainer.copy(alpha = 0.55f)
    val activeMatchHighlightBg = colorScheme.primary.copy(alpha = 0.35f)
    val activeMatchBorderColor = colorScheme.primary
    val bracketHighlightBg = colorScheme.tertiaryContainer.copy(alpha = 0.5f)
    val bracketHighlightBorder = colorScheme.tertiary.copy(alpha = 0.8f)

    val latestSafeValue by rememberUpdatedState(safeValue)
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestAutoIndent by rememberUpdatedState(autoIndent)
    val latestAutoPair by rememberUpdatedState(autoPair)
    val handleEditorValueChange: (TextFieldValue) -> Unit = remember {
        { incoming ->
            val transformed = if (latestAutoIndent || latestAutoPair) {
                CodeEditorTextOps.applySmartInputTransform(
                    previous = latestSafeValue,
                    incoming = incoming,
                    autoIndent = latestAutoIndent,
                    autoPair = latestAutoPair
                )
            } else {
                incoming
            }
            latestOnValueChange(transformed)
        }
    }

    val matchingBracketPair = remember(useVirtualizedRenderer, safeValue.text, safeValue.selection) {
        if (!useVirtualizedRenderer && safeValue.selection.collapsed) {
            CodeEditorTextOps.findMatchingBracketPair(safeValue.text, safeValue.selection.start)
        } else {
            null
        }
    }

    val lineEndingLabel = remember(safeValue.text) {
        CodeEditorTextOps.detectLineEnding(safeValue.text)
    }

    val virtualMaxSegmentChars = if (wordWrap) 200 else 360
    val displaySegments = remember(useVirtualizedRenderer, safeValue.text, virtualMaxSegmentChars) {
        if (useVirtualizedRenderer) {
            CodeEditorTextOps.buildDisplaySegments(safeValue.text, virtualMaxSegmentChars)
        } else {
            emptyList()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.surfaceContainerLowest)
            .imePadding()
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            val viewportHeightDp = maxHeight
            val viewportWidthDp = maxWidth
            val viewportHeightPx = with(density) { viewportHeightDp.toPx() }.coerceAtLeast(0f)
            val topPadDp = 10.dp
            val bottomPadDp = 28.dp
            val codeStartPadDp = 10.dp
            val topPadPx = with(density) { topPadDp.toPx() }
            val codeStartPadPx = with(density) { codeStartPadDp.toPx() }
            val codeMinWidthDp = (viewportWidthDp - gutterWidthDp - 1.dp).coerceAtLeast(120.dp)

            if (useVirtualizedRenderer) {
                VirtualizedCodeCanvas(
                    safeValue = safeValue,
                    latestOnValueChange = handleEditorValueChange,
                    displaySegments = displaySegments,
                    logicalLineStarts = logicalLineStarts,
                    activeLine = activeLine,
                    wordWrap = wordWrap,
                    enabled = enabled,
                    findQuery = findQuery,
                    matchRanges = matchRanges,
                    clampedActiveMatchIndex = clampedActiveMatchIndex,
                    languageConfig = languageConfig,
                    highlightColors = highlightColors,
                    activeLineHighlightCache = activeLineHighlightCache,
                    visualTransformation = visualTransformation,
                    lazyListState = lazyListState,
                    focusRequester = focusRequester,
                    textMeasurer = textMeasurer,
                    gutterWidthDp = gutterWidthDp,
                    codeStartPadDp = codeStartPadDp,
                    viewportCodeMinWidthDp = codeMinWidthDp,
                    editorTextStyle = editorTextStyle,
                    codeFieldTextStyle = codeFieldTextStyle,
                    gutterTextStyle = gutterTextStyle,
                    activeGutterTextStyle = activeGutterTextStyle,
                    gutterLineLayouts = gutterLineLayouts,
                    activeGutterLineLayouts = activeGutterLineLayouts,
                    gutterSurfaceColor = colorScheme.surfaceContainerLow,
                    dividerColor = colorScheme.outlineVariant.copy(alpha = 0.45f),
                    activeGutterBg = activeGutterBg,
                    activeLineBg = activeLineBg,
                    activeAccentBar = activeAccentBar,
                    matchHighlightBg = matchHighlightBg,
                    activeMatchHighlightBg = activeMatchHighlightBg,
                    cursorColor = colorScheme.primary,
                    reducedMotion = reducedMotion,
                    perfLogger = perfLogger,
                    debugFileLabel = debugFileLabel,
                    inlineEditingSegmentIndex = inlineEditingSegmentIndex,
                    onInlineEditingSegmentChange = { inlineEditingSegmentIndex = it },
                    pendingFollowCursor = pendingFollowCursor,
                    onRequestFollowCursor = { pendingFollowCursor = true },
                    onClearPendingFollowCursor = { pendingFollowCursor = false },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
            val syncHeightModifier = Modifier.layout { measurable, constraints ->
                val targetHeight = maxOf(
                    constraints.minHeight,
                    codeHeightPx,
                    viewportHeightPx.roundToInt()
                ).coerceIn(constraints.minHeight, constraints.maxHeight)
                val placeable = measurable.measure(
                    constraints.copy(minHeight = targetHeight, maxHeight = targetHeight)
                )
                layout(placeable.width, placeable.height) {
                    placeable.placeRelative(0, 0)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(verticalScrollState)
            ) {
                // Synchronized line-number gutter (height synced in layout phase only)
                Box(
                    modifier = Modifier
                        .width(gutterWidthDp)
                        .then(syncHeightModifier)
                        .background(colorScheme.surfaceContainerLow)
                        .clipToBounds()
                        .drawBehind {
                            val gutterStartNs = if (perfLogger != null) System.nanoTime() else 0L
                            val layout = textLayoutResultState.value
                            val activeZero = (activeLine - 1).coerceIn(0, logicalLineStarts.lastIndex)
                            val trailingPadPx = 10.dp.toPx()
                            val accentWidthPx = 3.dp.toPx()

                            if (layout == null || layout.lineCount <= 0) {
                                val measured = getOrMeasureGutterLine(
                                    lineNumber = 1,
                                    isActive = true,
                                    textMeasurer = textMeasurer,
                                    activeGutterTextStyle = activeGutterTextStyle,
                                    gutterTextStyle = gutterTextStyle,
                                    activeGutterLineLayouts = activeGutterLineLayouts,
                                    gutterLineLayouts = gutterLineLayouts
                                )
                                drawRect(
                                    color = activeGutterBg,
                                    topLeft = Offset(0f, topPadPx),
                                    size = Size(size.width, measured.size.height.toFloat())
                                )
                                drawRect(
                                    color = activeAccentBar,
                                    topLeft = Offset(0f, topPadPx),
                                    size = Size(accentWidthPx, measured.size.height.toFloat())
                                )
                                drawText(
                                    textLayoutResult = measured,
                                    topLeft = Offset(size.width - trailingPadPx - measured.size.width, topPadPx)
                                )
                                return@drawBehind
                            }

                            val maxOffset = layout.layoutInput.text.length
                            val maxVisLine = layout.lineCount - 1
                            val activeStartOff = logicalLineStarts[activeZero].coerceIn(0, maxOffset)
                            val activeEndOff = if (activeZero + 1 < logicalLineStarts.size) {
                                (logicalLineStarts[activeZero + 1] - 1).coerceIn(activeStartOff, maxOffset)
                            } else {
                                maxOffset
                            }
                            val activeVisStart = layout.getLineForOffset(activeStartOff).coerceIn(0, maxVisLine)
                            val activeVisEnd = layout.getLineForOffset(activeEndOff).coerceIn(0, maxVisLine)
                            val bandTop = topPadPx + layout.getLineTop(activeVisStart)
                            val bandBottom = topPadPx + layout.getLineBottom(activeVisEnd)
                            val bandHeight = (bandBottom - bandTop).coerceAtLeast(1f)

                            drawRect(
                                color = activeGutterBg,
                                topLeft = Offset(0f, bandTop),
                                size = Size(size.width, bandHeight)
                            )
                            drawRect(
                                color = activeAccentBar,
                                topLeft = Offset(0f, bandTop),
                                size = Size(accentWidthPx, bandHeight)
                            )

                            val scrollTop = verticalScrollState.value.toFloat()
                            val scrollBottom = scrollTop + viewportHeightPx
                            val firstVisLine = layout.getLineForVerticalPosition(
                                (scrollTop - topPadPx).coerceAtLeast(0f)
                            ).coerceIn(0, maxVisLine)
                            val firstCharOffset = layout.getLineStart(firstVisLine).coerceIn(0, maxOffset)
                            var lineIdx = findLogicalLineForOffset(logicalLineStarts, firstCharOffset)
                            var prevStartOff = -1

                            while (lineIdx < logicalLineStarts.size) {
                                val startOff = logicalLineStarts[lineIdx].coerceIn(0, maxOffset)
                                if (startOff <= prevStartOff) break
                                prevStartOff = startOff
                                val visLine = layout.getLineForOffset(startOff).coerceIn(0, maxVisLine)
                                val lineTop = topPadPx + layout.getLineTop(visLine)
                                if (lineTop > scrollBottom) break
                                val lineBottom = topPadPx + layout.getLineBottom(visLine)

                                val lineNumber = lineIdx + 1
                                val isActive = lineIdx == activeZero
                                val measured = getOrMeasureGutterLine(
                                    lineNumber = lineNumber,
                                    isActive = isActive,
                                    textMeasurer = textMeasurer,
                                    activeGutterTextStyle = activeGutterTextStyle,
                                    gutterTextStyle = gutterTextStyle,
                                    activeGutterLineLayouts = activeGutterLineLayouts,
                                    gutterLineLayouts = gutterLineLayouts
                                )

                                val y = lineTop + ((lineBottom - lineTop - measured.size.height) / 2f)
                                val x = size.width - trailingPadPx - measured.size.width
                                drawText(
                                    textLayoutResult = measured,
                                    topLeft = Offset(x, y)
                                )
                                lineIdx++
                            }
                            if (gutterStartNs != 0L) {
                                val gutterMs = (System.nanoTime() - gutterStartNs) / 1_000_000.0
                                perfLogger?.recordRenderCycle(
                                    fileLabel = debugFileLabel,
                                    recomposeDelta = 0,
                                    layoutCountDelta = 0,
                                    gutterDrawMs = gutterMs,
                                    lineStartsMs = 0.0,
                                    findScanMs = 0.0,
                                    chars = safeValue.text.length,
                                    lines = logicalLineStarts.size,
                                    wordWrap = wordWrap
                                )
                            }
                        }
                )

                VerticalDivider(
                    modifier = syncHeightModifier,
                    color = colorScheme.outlineVariant.copy(alpha = 0.45f)
                )

                val codeContainerModifier = Modifier
                    .weight(1f)
                    .let { base ->
                        if (wordWrap) base else base.horizontalScroll(horizontalScrollState)
                    }
                    .clipToBounds()
                    .onSizeChanged { codeHeightPx = it.height }
                    .drawBehind {
                        val layout = textLayoutResultState.value ?: return@drawBehind
                        if (layout.lineCount <= 0) return@drawBehind
                        val maxOffset = layout.layoutInput.text.length
                        val maxVisLine = layout.lineCount - 1

                        // Active line band highlight
                        val activeZero = (activeLine - 1).coerceIn(0, logicalLineStarts.lastIndex)
                        val activeStartOff = logicalLineStarts[activeZero].coerceIn(0, maxOffset)
                        val activeEndOff = if (activeZero + 1 < logicalLineStarts.size) {
                            (logicalLineStarts[activeZero + 1] - 1).coerceIn(activeStartOff, maxOffset)
                        } else {
                            maxOffset
                        }
                        val startVisLine = layout.getLineForOffset(activeStartOff).coerceIn(0, maxVisLine)
                        val endVisLine = layout.getLineForOffset(activeEndOff).coerceIn(0, maxVisLine)
                        val bandTop = topPadPx + layout.getLineTop(startVisLine)
                        val bandBottom = topPadPx + layout.getLineBottom(endVisLine)
                        drawRect(
                            color = activeLineBg,
                            topLeft = Offset(0f, bandTop),
                            size = Size(size.width, (bandBottom - bandTop).coerceAtLeast(1f))
                        )

                        // Decoupled Find match highlights (clipped to visible scroll window)
                        if (matchRanges.isNotEmpty() && maxOffset > 0) {
                            val scrollTop = verticalScrollState.value.toFloat()
                            val scrollBottom = scrollTop + viewportHeightPx
                            val firstVisLine = layout.getLineForVerticalPosition(
                                (scrollTop - topPadPx).coerceAtLeast(0f)
                            ).coerceIn(0, maxVisLine)
                            val lastVisLine = layout.getLineForVerticalPosition(
                                (scrollBottom - topPadPx).coerceAtLeast(0f)
                            ).coerceIn(firstVisLine, maxVisLine)
                            val visStartOffset = layout.getLineStart(firstVisLine).coerceIn(0, maxOffset)
                            val visEndOffset = layout.getLineEnd(lastVisLine).coerceIn(visStartOffset, maxOffset)

                            var matchIdx = findFirstMatchAtOrAfter(matchRanges, visStartOffset)
                            val cornerPx = 3.dp.toPx()
                            val matchCorner = CornerRadius(cornerPx, cornerPx)
                            val activeStroke = Stroke(width = 1.25.dp.toPx())

                            while (matchIdx < matchRanges.size) {
                                val range = matchRanges[matchIdx]
                                if (range.first > visEndOffset) break
                                val start = range.first.coerceIn(0, maxOffset)
                                val endExclusive = (range.last + 1).coerceIn(start, maxOffset)
                                if (start < endExclusive) {
                                    val isActive = matchIdx == clampedActiveMatchIndex
                                    val matchStartLine = layout.getLineForOffset(start)
                                    val matchEndLine = layout.getLineForOffset(endExclusive - 1)
                                    val fillColor = if (isActive) activeMatchHighlightBg else matchHighlightBg

                                    if (matchStartLine == matchEndLine) {
                                        val startBox = layout.getBoundingBox(start)
                                        val endBox = if (endExclusive - 1 == start) {
                                            startBox
                                        } else {
                                            layout.getBoundingBox(endExclusive - 1)
                                        }
                                        val rectLeft = codeStartPadPx + minOf(startBox.left, endBox.left)
                                        val rectRight = codeStartPadPx + maxOf(startBox.right, endBox.right)
                                        val rectTop = topPadPx + minOf(startBox.top, endBox.top)
                                        val rectBottom = topPadPx + maxOf(startBox.bottom, endBox.bottom)
                                        val rectWidth = (rectRight - rectLeft).coerceAtLeast(2f)
                                        val rectHeight = (rectBottom - rectTop).coerceAtLeast(1f)
                                        drawRoundRect(
                                            color = fillColor,
                                            topLeft = Offset(rectLeft, rectTop),
                                            size = Size(rectWidth, rectHeight),
                                            cornerRadius = matchCorner
                                        )
                                        if (isActive) {
                                            drawRoundRect(
                                                color = activeMatchBorderColor,
                                                topLeft = Offset(rectLeft, rectTop),
                                                size = Size(rectWidth, rectHeight),
                                                cornerRadius = matchCorner,
                                                style = activeStroke
                                            )
                                        }
                                    } else {
                                        val path = layout.getPathForRange(start, endExclusive)
                                        translate(left = codeStartPadPx, top = topPadPx) {
                                            drawPath(path = path, color = fillColor)
                                            if (isActive) {
                                                drawPath(
                                                    path = path,
                                                    color = activeMatchBorderColor,
                                                    style = activeStroke
                                                )
                                            }
                                        }
                                    }
                                }
                                matchIdx++
                            }
                        }

                        // Matching bracket pair highlights
                        if (matchingBracketPair != null && maxOffset > 0) {
                            val bracketCorner = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx())
                            val bracketStroke = Stroke(width = 1.dp.toPx())
                            val indices = intArrayOf(matchingBracketPair.first, matchingBracketPair.second)
                            for (idx in indices) {
                                if (idx in 0 until maxOffset) {
                                    val box = layout.getBoundingBox(idx)
                                    val rectLeft = codeStartPadPx + box.left
                                    val rectTop = topPadPx + box.top
                                    val rectWidth = (box.right - box.left).coerceAtLeast(4f)
                                    val rectHeight = (box.bottom - box.top).coerceAtLeast(1f)
                                    drawRoundRect(
                                        color = bracketHighlightBg,
                                        topLeft = Offset(rectLeft, rectTop),
                                        size = Size(rectWidth, rectHeight),
                                        cornerRadius = bracketCorner
                                    )
                                    drawRoundRect(
                                        color = bracketHighlightBorder,
                                        topLeft = Offset(rectLeft, rectTop),
                                        size = Size(rectWidth, rectHeight),
                                        cornerRadius = bracketCorner,
                                        style = bracketStroke
                                    )
                                }
                            }
                        }
                    }

                Box(modifier = codeContainerModifier) {
                    val fieldModifier = if (wordWrap) {
                        Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = viewportHeightDp)
                    } else {
                        Modifier
                            .widthIn(min = codeMinWidthDp)
                            .defaultMinSize(minHeight = viewportHeightDp)
                    }

                    BasicTextField(
                        value = safeValue,
                        onValueChange = handleEditorValueChange,
                        enabled = enabled,
                        textStyle = codeFieldTextStyle,
                        cursorBrush = SolidColor(colorScheme.primary),
                        visualTransformation = visualTransformation,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                            keyboardType = KeyboardType.Text,
                            imeAction = ImeAction.Default
                        ),
                        onTextLayout = { layout ->
                            textLayoutResultState.value = layout
                            if (perfLogger != null) {
                                perfLogger.markFirstLayoutAfterSwitch(
                                    fileName = debugFileLabel,
                                    chars = safeValue.text.length,
                                    lines = logicalLineStarts.size
                                )
                                perfLogger.recordRenderCycle(
                                    fileLabel = debugFileLabel,
                                    recomposeDelta = 0,
                                    layoutCountDelta = 1,
                                    gutterDrawMs = -1.0,
                                    lineStartsMs = 0.0,
                                    findScanMs = 0.0,
                                    chars = safeValue.text.length,
                                    lines = logicalLineStarts.size,
                                    wordWrap = wordWrap
                                )
                            }
                        },
                        decorationBox = { innerTextField ->
                            Box {
                                if (safeValue.text.isEmpty()) {
                                    Text(
                                        text = "Start typing code…",
                                        style = editorTextStyle,
                                        color = colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                    )
                                }
                                innerTextField()
                            }
                        },
                        modifier = fieldModifier
                            .focusRequester(focusRequester)
                            .padding(start = codeStartPadDp, end = 12.dp, top = topPadDp, bottom = bottomPadDp)
                    )
                }
            }
            }
        }

        if (showStatusBar) {
            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))
            EditorStatusStrip(
                activeLine = activeLine,
                activeColumn = activeColumn,
                selectedChars = selectedChars,
                lineEnding = lineEndingLabel,
                extension = extension,
                wordWrap = wordWrap,
                onGoToLineClick = onGoToLineClick,
                onToggleLineEnding = if (enabled) onToggleLineEnding else null,
                onOpenOutline = onOpenOutline,
                onToggleWordWrap = onToggleWordWrap,
                onOpenFind = onOpenFind
            )
        }

        // Floating M3E Action & Symbol Pill Dock above IME
        val symbolBarScrollState = rememberScrollState()
        val lineCommentPrefix = languageConfig.lineCommentPrefix
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(colorScheme.surfaceContainerLowest)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = SYMBOL_PILL_BAR_SHAPE,
                color = colorScheme.surfaceContainerHigh,
                tonalElevation = 3.dp,
                shadowElevation = 2.dp,
                border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.38f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (onUndo != null) {
                            DockIconPill(
                                icon = Icons.AutoMirrored.Rounded.Undo,
                                contentDescription = "Undo",
                                enabled = enabled && canUndo,
                                reducedMotion = reducedMotion,
                                onClick = {
                                    try {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    } catch (_: Exception) {
                                    }
                                    onUndo()
                                }
                            )
                        }
                        if (onRedo != null) {
                            DockIconPill(
                                icon = Icons.AutoMirrored.Rounded.Redo,
                                contentDescription = "Redo",
                                enabled = enabled && canRedo,
                                reducedMotion = reducedMotion,
                                onClick = {
                                    try {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    } catch (_: Exception) {
                                    }
                                    onRedo()
                                }
                            )
                        }
                        DockIconPill(
                            icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                            contentDescription = "Move cursor left",
                            enabled = enabled && safeValue.text.isNotEmpty(),
                            reducedMotion = reducedMotion,
                            onClick = {
                                try {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                } catch (_: Exception) {
                                }
                                latestOnValueChange(CodeEditorTextOps.moveCursorHorizontal(latestSafeValue, -1))
                                if (useVirtualizedRenderer) {
                                    pendingFollowCursor = true
                                } else {
                                    focusRequester.requestFocus()
                                }
                            }
                        )
                        DockIconPill(
                            icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "Move cursor right",
                            enabled = enabled && safeValue.text.isNotEmpty(),
                            reducedMotion = reducedMotion,
                            onClick = {
                                try {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                } catch (_: Exception) {
                                }
                                latestOnValueChange(CodeEditorTextOps.moveCursorHorizontal(latestSafeValue, 1))
                                if (useVirtualizedRenderer) {
                                    pendingFollowCursor = true
                                } else {
                                    focusRequester.requestFocus()
                                }
                            }
                        )
                    }
                    VerticalDivider(
                        modifier = Modifier.height(24.dp),
                        color = colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(symbolBarScrollState),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (lineCommentPrefix != null) {
                            SymbolPillKey(
                                token = lineCommentPrefix,
                                contentDescriptionOverride = "Toggle line comment",
                                enabled = enabled,
                                reducedMotion = reducedMotion,
                                onTap = {
                                    try {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    } catch (_: Exception) {
                                    }
                                    val toggled = CodeEditorTextOps.toggleLineComment(
                                        latestSafeValue,
                                        lineCommentPrefix
                                    )
                                    latestOnValueChange(toggled)
                                    if (useVirtualizedRenderer) {
                                        pendingFollowCursor = true
                                    } else {
                                        focusRequester.requestFocus()
                                    }
                                }
                            )
                        }
                        SYMBOL_BAR_TOKENS.forEach { token ->
                            val onTap = remember(token, focusRequester, haptics, useVirtualizedRenderer) {
                                {
                                    try {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    } catch (_: Exception) {
                                    }
                                    val inserted = CodeEditorTextOps.smartPairOrInsert(latestSafeValue, token)
                                    latestOnValueChange(inserted)
                                    if (useVirtualizedRenderer) {
                                        pendingFollowCursor = true
                                    } else {
                                        focusRequester.requestFocus()
                                    }
                                }
                            }
                            SymbolPillKey(
                                token = token,
                                enabled = enabled,
                                reducedMotion = reducedMotion,
                                onTap = onTap
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DockIconPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    enabled: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled && !reducedMotion) 0.88f else 1f,
        animationSpec = AgyMotion.spatialFast(),
        label = "dockIconScale"
    )
    val bg = when {
        !enabled -> colorScheme.surfaceContainerHigh
        isPressed -> colorScheme.primaryContainer
        else -> colorScheme.surfaceContainerHighest
    }
    val fg = when {
        !enabled -> colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
        isPressed -> colorScheme.onPrimaryContainer
        else -> colorScheme.onSurface
    }
    Box(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .defaultMinSize(minWidth = 36.dp, minHeight = 40.dp)
            .clip(CircleShape)
            .background(bg, CircleShape)
            .semantics { this.contentDescription = contentDescription }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun EditorStatusStrip(
    activeLine: Int,
    activeColumn: Int,
    selectedChars: Int,
    lineEnding: String,
    extension: String,
    wordWrap: Boolean,
    onGoToLineClick: (() -> Unit)?,
    onToggleLineEnding: (() -> Unit)? = null,
    onOpenOutline: (() -> Unit)? = null,
    onToggleWordWrap: (() -> Unit)? = null,
    onOpenFind: (() -> Unit)? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val normalizedExt = remember(extension) {
        extension.trim().trimStart('.').uppercase()
    }
    val rightScrollState = rememberScrollState()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 34.dp)
            .background(colorScheme.surfaceContainerLow)
            .padding(horizontal = 10.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = 28.dp)
                    .clip(CircleShape)
                    .background(colorScheme.surfaceContainerHigh, CircleShape)
                    .let { base ->
                        if (onGoToLineClick != null) {
                            base.clickable(role = Role.Button, onClick = onGoToLineClick)
                        } else {
                            base
                        }
                    }
                    .padding(horizontal = 9.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Ln $activeLine, Col $activeColumn",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = MonospaceFontFamily,
                    color = if (onGoToLineClick != null) colorScheme.primary else colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }

            if (selectedChars > 0) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 28.dp)
                        .background(colorScheme.primaryContainer.copy(alpha = 0.7f), CircleShape)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "$selectedChars sel",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonospaceFontFamily,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onPrimaryContainer,
                        maxLines = 1
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .padding(start = 6.dp)
                .horizontalScroll(rightScrollState),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onOpenOutline != null) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 28.dp, minHeight = 28.dp)
                        .clip(CircleShape)
                        .background(colorScheme.surfaceContainerHigh, CircleShape)
                        .clickable(role = Role.Button, onClick = onOpenOutline)
                        .semantics { contentDescription = "Code outline" }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AccountTree,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            if (onOpenFind != null) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 28.dp, minHeight = 28.dp)
                        .clip(CircleShape)
                        .background(colorScheme.surfaceContainerHigh, CircleShape)
                        .clickable(role = Role.Button, onClick = onOpenFind)
                        .semantics { contentDescription = "Find in file" }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = 28.dp)
                    .clip(CircleShape)
                    .background(colorScheme.surfaceContainerHigh, CircleShape)
                    .let { base ->
                        if (onToggleLineEnding != null) {
                            base
                                .clickable(role = Role.Button, onClick = onToggleLineEnding)
                                .semantics { contentDescription = "Line ending $lineEnding, tap to convert" }
                        } else {
                            base
                        }
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = lineEnding,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = MonospaceFontFamily,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }

            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = 28.dp)
                    .clip(CircleShape)
                    .background(
                        if (wordWrap) colorScheme.secondaryContainer.copy(alpha = 0.75f)
                        else colorScheme.surfaceContainerHigh,
                        CircleShape
                    )
                    .let { base ->
                        if (onToggleWordWrap != null) {
                            base.clickable(role = Role.Button, onClick = onToggleWordWrap)
                        } else {
                            base
                        }
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (wordWrap) "Wrap" else "Scroll",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = if (wordWrap) colorScheme.onSecondaryContainer else colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }

            if (normalizedExt.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 28.dp)
                        .background(colorScheme.primaryContainer.copy(alpha = 0.75f), CircleShape)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = normalizedExt,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onPrimaryContainer,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun SymbolPillKey(
    token: String,
    enabled: Boolean,
    reducedMotion: Boolean,
    onTap: () -> Unit,
    contentDescriptionOverride: String? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled && !reducedMotion) 0.90f else 1f,
        animationSpec = AgyMotion.spatialFast(),
        label = "symbolKeyScale"
    )

    val containerColor = when {
        !enabled -> colorScheme.surfaceContainerHigh
        isPressed -> colorScheme.primaryContainer
        else -> colorScheme.surfaceContainerHighest
    }
    val contentColor = when {
        !enabled -> colorScheme.onSurface.copy(alpha = 0.38f)
        isPressed -> colorScheme.onPrimaryContainer
        else -> colorScheme.onSurface
    }

    val description = remember(token, contentDescriptionOverride) {
        contentDescriptionOverride ?: when (token) {
            "Tab" -> "Insert indentation"
            "{}" -> "Insert braces"
            "()" -> "Insert parentheses"
            "[]" -> "Insert brackets"
            "<>" -> "Insert angle brackets"
            "\"" -> "Insert double quote"
            "'" -> "Insert single quote"
            else -> "Insert $token"
        }
    }

    Box(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .defaultMinSize(minWidth = if (token == "Tab") 48.dp else 40.dp, minHeight = 40.dp)
            .clip(SYMBOL_PILL_SHAPE)
            .background(containerColor, SYMBOL_PILL_SHAPE)
            .semantics { contentDescription = description }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onTap
            )
            .padding(horizontal = 11.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = token,
            style = MaterialTheme.typography.labelMedium,
            fontFamily = if (token == "Tab") MaterialTheme.typography.labelMedium.fontFamily else MonospaceFontFamily,
            fontWeight = FontWeight.SemiBold,
            color = contentColor
        )
    }
}

private class RawCharSlice(
    private val source: String,
    private val start: Int,
    private val end: Int
) : CharSequence {
    override val length: Int = end - start

    override fun get(index: Int): Char {
        if (index < 0 || index >= length) {
            throw IndexOutOfBoundsException("index=$index, length=$length")
        }
        return source[start + index]
    }

    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence {
        if (startIndex < 0 || endIndex > length || startIndex > endIndex) {
            throw IndexOutOfBoundsException("startIndex=$startIndex, endIndex=$endIndex, length=$length")
        }
        return RawCharSlice(source, start + startIndex, start + endIndex)
    }

    override fun toString(): String = source.substring(start, end)
}

private class CodeEditorVisualTransformation(
    private val languageConfig: HighlightLanguageConfig,
    private val highlightColors: CodeHighlightColors,
    private val lineHighlightCache: MutableMap<String, AnnotatedString>,
    private val perfLogger: EditorPerfLogger? = null,
    private val fileLabel: String = ""
) : VisualTransformation {

    private var lastRawText: String? = null
    private var lastAnnotatedString: AnnotatedString? = null

    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        if (raw.isEmpty()) {
            return TransformedText(text, OffsetMapping.Identity)
        }

        val startNs = if (perfLogger != null) System.nanoTime() else 0L
        val cachedRaw = lastRawText
        val cachedStyled = lastAnnotatedString
        if (cachedRaw != null && cachedStyled != null && (cachedRaw === raw || cachedRaw == raw)) {
            if (startNs != 0L) {
                perfLogger?.logHighlightPass(
                    ext = languageConfig.normalizedLanguage,
                    fileLabel = fileLabel,
                    chars = raw.length,
                    lineCount = 0,
                    filterMs = (System.nanoTime() - startNs) / 1_000_000.0,
                    docCacheHit = true,
                    lineHits = 0,
                    lineMisses = 0,
                    cacheSize = lineHighlightCache.size,
                    totalSpans = cachedStyled.spanStyles.size
                )
            }
            return TransformedText(cachedStyled, OffsetMapping.Identity)
        }

        if (!languageConfig.shouldHighlight || raw.length > MAX_HIGHLIGHT_TEXT_CHARS) {
            val plain = AnnotatedString(raw)
            lastRawText = raw
            lastAnnotatedString = plain
            if (startNs != 0L) {
                perfLogger?.logHighlightPass(
                    ext = languageConfig.normalizedLanguage,
                    fileLabel = fileLabel,
                    chars = raw.length,
                    lineCount = 0,
                    filterMs = (System.nanoTime() - startNs) / 1_000_000.0,
                    docCacheHit = false,
                    lineHits = 0,
                    lineMisses = 0,
                    cacheSize = lineHighlightCache.size,
                    totalSpans = 0
                )
            }
            return TransformedText(plain, OffsetMapping.Identity)
        }

        var lineCount = 0
        var lineHits = 0
        var lineMisses = 0
        var totalSyntaxSpans = 0
        val highlighted = buildAnnotatedString {
            var lineStart = 0
            val len = raw.length
            while (lineStart <= len) {
                val nlIdx = raw.indexOf('\n', startIndex = lineStart)
                val lineEnd = if (nlIdx >= 0) nlIdx else len
                val lineLen = lineEnd - lineStart
                lineCount++
                if (lineLen > 0) {
                    if (totalSyntaxSpans >= MAX_TOTAL_SYNTAX_SPANS) {
                        append(raw, lineStart, len)
                        break
                    }
                    if (lineLen <= MAX_CACHEABLE_LINE_LENGTH) {
                        val line = raw.substring(lineStart, lineEnd)
                        val cachedLine = lineHighlightCache[line]
                        val styledLine = if (cachedLine != null) {
                            lineHits++
                            cachedLine
                        } else {
                            lineMisses++
                            highlightCodeLine(
                                line = line,
                                config = languageConfig,
                                colors = highlightColors
                            ).also { computed ->
                                lineHighlightCache[line] = computed
                            }
                        }
                        if (styledLine.length == lineLen) {
                            append(styledLine)
                            totalSyntaxSpans += styledLine.spanStyles.size
                        } else {
                            append(raw, lineStart, lineEnd)
                        }
                    } else {
                        lineMisses++
                        val styledLine = highlightCodeLine(
                            line = RawCharSlice(raw, lineStart, lineEnd),
                            config = languageConfig,
                            colors = highlightColors
                        )
                        if (styledLine.length == lineLen) {
                            append(styledLine)
                            totalSyntaxSpans += styledLine.spanStyles.size
                        } else {
                            append(raw, lineStart, lineEnd)
                        }
                    }
                }
                if (nlIdx >= 0) {
                    append('\n')
                    lineStart = nlIdx + 1
                    if (lineStart == len) break
                } else {
                    break
                }
            }
        }

        val safeHighlighted = if (highlighted.length == raw.length) {
            highlighted
        } else {
            AnnotatedString(raw)
        }
        lastRawText = raw
        lastAnnotatedString = safeHighlighted
        if (startNs != 0L) {
            perfLogger?.logHighlightPass(
                ext = languageConfig.normalizedLanguage,
                fileLabel = fileLabel,
                chars = raw.length,
                lineCount = lineCount,
                filterMs = (System.nanoTime() - startNs) / 1_000_000.0,
                docCacheHit = false,
                lineHits = lineHits,
                lineMisses = lineMisses,
                cacheSize = lineHighlightCache.size,
                totalSpans = totalSyntaxSpans
            )
        }
        return TransformedText(safeHighlighted, OffsetMapping.Identity)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CodeEditorVisualTransformation) return false
        return languageConfig == other.languageConfig &&
            highlightColors == other.highlightColors &&
            lineHighlightCache === other.lineHighlightCache &&
            perfLogger === other.perfLogger &&
            fileLabel == other.fileLabel
    }

    override fun hashCode(): Int {
        var result = languageConfig.hashCode()
        result = 31 * result + highlightColors.hashCode()
        result = 31 * result + System.identityHashCode(lineHighlightCache)
        result = 31 * result + System.identityHashCode(perfLogger)
        result = 31 * result + fileLabel.hashCode()
        return result
    }
}

private fun computeLogicalLineStarts(text: String): IntArray {
    var count = 1
    for (i in text.indices) {
        if (text[i] == '\n') count++
    }
    val starts = IntArray(count)
    starts[0] = 0
    var idx = 1
    for (i in text.indices) {
        if (text[i] == '\n') {
            starts[idx++] = i + 1
        }
    }
    return starts
}

private fun findLogicalLineForOffset(lineStarts: IntArray, offset: Int): Int {
    var low = 0
    var high = lineStarts.lastIndex
    while (low <= high) {
        val mid = (low + high) ushr 1
        val start = lineStarts[mid]
        when {
            start == offset -> return mid
            start < offset -> low = mid + 1
            else -> high = mid - 1
        }
    }
    return (low - 1).coerceIn(0, lineStarts.lastIndex)
}

private fun findFirstMatchAtOrAfter(ranges: List<IntRange>, minOffset: Int): Int {
    var low = 0
    var high = ranges.lastIndex
    var result = ranges.size
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (ranges[mid].last >= minOffset) {
            result = mid
            high = mid - 1
        } else {
            low = mid + 1
        }
    }
    return result
}

private fun shiftSegmentRange(
    range: TextRange,
    segmentStart: Int,
    docLength: Int
): TextRange = TextRange(
    start = (segmentStart + range.start).coerceIn(0, docLength),
    end = (segmentStart + range.end).coerceIn(0, docLength)
)

private fun getOrMeasureGutterLine(
    lineNumber: Int,
    isActive: Boolean,
    textMeasurer: TextMeasurer,
    activeGutterTextStyle: TextStyle,
    gutterTextStyle: TextStyle,
    activeGutterLineLayouts: HashMap<Int, TextLayoutResult>,
    gutterLineLayouts: HashMap<Int, TextLayoutResult>
): TextLayoutResult {
    return if (isActive) {
        activeGutterLineLayouts[lineNumber] ?: run {
            if (activeGutterLineLayouts.size >= MAX_ACTIVE_GUTTER_CACHE_ENTRIES) {
                activeGutterLineLayouts.clear()
            }
            textMeasurer.measure(
                text = lineNumber.toString(),
                style = activeGutterTextStyle
            ).also { activeGutterLineLayouts[lineNumber] = it }
        }
    } else {
        gutterLineLayouts[lineNumber] ?: run {
            if (gutterLineLayouts.size >= MAX_GUTTER_LAYOUT_CACHE_ENTRIES) {
                gutterLineLayouts.clear()
            }
            textMeasurer.measure(
                text = lineNumber.toString(),
                style = gutterTextStyle
            ).also { gutterLineLayouts[lineNumber] = it }
        }
    }
}

private fun highlightSegmentForVirtualRow(
    source: String,
    segment: CodeDisplaySegment,
    languageConfig: HighlightLanguageConfig,
    highlightColors: CodeHighlightColors,
    lineHighlightCache: MutableMap<String, AnnotatedString>,
    matchRanges: List<IntRange>,
    clampedActiveMatchIndex: Int,
    matchHighlightBg: Color,
    activeMatchHighlightBg: Color
): AnnotatedString {
    if (segment.startOffset >= segment.endOffset) {
        return AnnotatedString("")
    }
    val segLen = segment.endOffset - segment.startOffset
    val rawKey = source.substring(segment.startOffset, segment.endOffset)
    val base = if (!languageConfig.shouldHighlight) {
        AnnotatedString(rawKey)
    } else {
        lineHighlightCache[rawKey] ?: highlightCodeLine(
            line = RawCharSlice(source, segment.startOffset, segment.endOffset),
            config = languageConfig,
            colors = highlightColors
        ).let { styled ->
            if (styled.length == segLen) styled else AnnotatedString(rawKey)
        }.also { cached ->
            lineHighlightCache[rawKey] = cached
        }
    }

    if (matchRanges.isEmpty()) return base
    val firstIdx = findFirstMatchAtOrAfter(matchRanges, segment.startOffset)
    if (firstIdx >= matchRanges.size || matchRanges[firstIdx].first >= segment.endOffset) {
        return base
    }

    return buildAnnotatedString {
        append(base)
        var idx = firstIdx
        while (idx < matchRanges.size) {
            val range = matchRanges[idx]
            if (range.first >= segment.endOffset) break
            val localStart = (range.first - segment.startOffset).coerceIn(0, segLen)
            val localEnd = (range.last + 1 - segment.startOffset).coerceIn(localStart, segLen)
            if (localEnd > localStart) {
                addStyle(
                    style = SpanStyle(
                        background = if (idx == clampedActiveMatchIndex) {
                            activeMatchHighlightBg
                        } else {
                            matchHighlightBg
                        }
                    ),
                    start = localStart,
                    end = localEnd
                )
            }
            idx++
        }
    }
}

@Composable
private fun VirtualizedCodeCanvas(
    safeValue: TextFieldValue,
    latestOnValueChange: (TextFieldValue) -> Unit,
    displaySegments: List<CodeDisplaySegment>,
    logicalLineStarts: IntArray,
    activeLine: Int,
    wordWrap: Boolean,
    enabled: Boolean,
    findQuery: String,
    matchRanges: List<IntRange>,
    clampedActiveMatchIndex: Int,
    languageConfig: HighlightLanguageConfig,
    highlightColors: CodeHighlightColors,
    activeLineHighlightCache: MutableMap<String, AnnotatedString>,
    visualTransformation: CodeEditorVisualTransformation,
    lazyListState: LazyListState,
    focusRequester: FocusRequester,
    textMeasurer: TextMeasurer,
    gutterWidthDp: Dp,
    codeStartPadDp: Dp,
    viewportCodeMinWidthDp: Dp,
    editorTextStyle: TextStyle,
    codeFieldTextStyle: TextStyle,
    gutterTextStyle: TextStyle,
    activeGutterTextStyle: TextStyle,
    gutterLineLayouts: HashMap<Int, TextLayoutResult>,
    activeGutterLineLayouts: HashMap<Int, TextLayoutResult>,
    gutterSurfaceColor: Color,
    dividerColor: Color,
    activeGutterBg: Color,
    activeLineBg: Color,
    activeAccentBar: Color,
    matchHighlightBg: Color,
    activeMatchHighlightBg: Color,
    cursorColor: Color,
    reducedMotion: Boolean,
    perfLogger: EditorPerfLogger?,
    debugFileLabel: String,
    inlineEditingSegmentIndex: Int,
    onInlineEditingSegmentChange: (Int) -> Unit,
    pendingFollowCursor: Boolean,
    onRequestFollowCursor: () -> Unit,
    onClearPendingFollowCursor: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val currentSafeValue by rememberUpdatedState(safeValue)
    val gutterWidthPx = with(density) { gutterWidthDp.toPx() }
    val trailingPadPx = with(density) { 10.dp.toPx() }
    val accentWidthPx = with(density) { 3.dp.toPx() }
    val dividerWidthPx = with(density) { 1.dp.toPx() }.coerceAtLeast(1f)
    val rowTopPadPx = with(density) { 1.dp.toPx() }

    val charAdvancePx = remember(editorTextStyle, textMeasurer) {
        textMeasurer.measure("M", style = editorTextStyle).size.width.toFloat().coerceAtLeast(1f)
    }
    val maxSegChars = remember(displaySegments) {
        displaySegments.maxOfOrNull { it.endOffset - it.startOffset } ?: 0
    }
    val viewportCodePx = with(density) { (viewportCodeMinWidthDp - codeStartPadDp).coerceAtLeast(60.dp).toPx() }
    val endPadPx = with(density) { 24.dp.toPx() }
    val unwrappedContentWidthPx = (maxSegChars * charAdvancePx + endPadPx).coerceAtLeast(viewportCodePx)
    val maxHorizScrollPx = if (wordWrap) 0f else (unwrappedContentWidthPx - viewportCodePx).coerceAtLeast(0f)
    var horizScrollPx by remember(debugFileLabel, wordWrap) { mutableFloatStateOf(0f) }
    val clampedHorizPx = horizScrollPx.coerceIn(0f, maxHorizScrollPx)
    val horizScrollableState = rememberScrollableState { delta ->
        val prev = horizScrollPx.coerceIn(0f, maxHorizScrollPx)
        val next = (prev - delta).coerceIn(0f, maxHorizScrollPx)
        horizScrollPx = next
        prev - next
    }

    LaunchedEffect(findQuery, clampedActiveMatchIndex, matchRanges.size) {
        if (clampedActiveMatchIndex !in matchRanges.indices || displaySegments.isEmpty()) {
            return@LaunchedEffect
        }
        val targetSeg = CodeEditorTextOps.findSegmentIndexForOffset(
            displaySegments,
            matchRanges[clampedActiveMatchIndex].first
        )
        if (reducedMotion) {
            lazyListState.scrollToItem(targetSeg)
        } else {
            lazyListState.animateScrollToItem(targetSeg)
        }
    }

    LaunchedEffect(pendingFollowCursor, safeValue.selection.start, displaySegments.size) {
        if (pendingFollowCursor && displaySegments.isNotEmpty()) {
            val targetSeg = CodeEditorTextOps.findSegmentIndexForOffset(
                displaySegments,
                safeValue.selection.start
            )
            onInlineEditingSegmentChange(targetSeg)
            val isVisible = lazyListState.layoutInfo.visibleItemsInfo.any { it.index == targetSeg }
            if (!isVisible) {
                if (reducedMotion) {
                    lazyListState.scrollToItem(targetSeg)
                } else {
                    lazyListState.animateScrollToItem(targetSeg)
                }
            }
            onClearPendingFollowCursor()
        }
    }

    var previousTrackedCursor by remember(debugFileLabel) { mutableIntStateOf(safeValue.selection.start) }
    LaunchedEffect(safeValue.selection.start, displaySegments.size) {
        val newCursor = safeValue.selection.start
        val changed = newCursor != previousTrackedCursor
        val jumped = abs(newCursor - previousTrackedCursor) > 1
        previousTrackedCursor = newCursor
        if (changed && displaySegments.isNotEmpty()) {
            val targetSeg = CodeEditorTextOps.findSegmentIndexForOffset(displaySegments, newCursor)
            if (jumped && inlineEditingSegmentIndex >= 0 && inlineEditingSegmentIndex != targetSeg) {
                onInlineEditingSegmentChange(targetSeg)
            }
            val isVisible = lazyListState.layoutInfo.visibleItemsInfo.any { it.index == targetSeg }
            if (!isVisible) {
                if (reducedMotion) {
                    lazyListState.scrollToItem(targetSeg)
                } else {
                    lazyListState.animateScrollToItem(targetSeg)
                }
            }
        }
    }

    LaunchedEffect(inlineEditingSegmentIndex, enabled) {
        if (enabled && inlineEditingSegmentIndex >= 0) {
            try {
                focusRequester.requestFocus()
            } catch (_: Exception) {
            }
        }
    }

    var firstLayoutReported by remember(debugFileLabel) { mutableStateOf(false) }

    val listModifier = modifier
        .onPlaced {
            if (perfLogger != null && !firstLayoutReported) {
                firstLayoutReported = true
                perfLogger.markFirstLayoutAfterSwitch(
                    fileName = debugFileLabel,
                    chars = currentSafeValue.text.length,
                    lines = logicalLineStarts.size
                )
                perfLogger.recordRenderCycle(
                    fileLabel = debugFileLabel,
                    recomposeDelta = 0,
                    layoutCountDelta = 1,
                    gutterDrawMs = -1.0,
                    lineStartsMs = 0.0,
                    findScanMs = 0.0,
                    chars = currentSafeValue.text.length,
                    lines = logicalLineStarts.size,
                    wordWrap = wordWrap
                )
            }
        }
        .let { baseMod ->
            if (!wordWrap && maxHorizScrollPx > 0f) {
                baseMod.scrollable(
                    state = horizScrollableState,
                    orientation = Orientation.Horizontal
                )
            } else {
                baseMod
            }
        }

    LazyColumn(
        state = lazyListState,
        contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp),
        modifier = listModifier
    ) {
        items(
            items = displaySegments,
            key = { it.segmentIndex }
        ) { seg ->
            val isActiveLine = seg.oneBasedLine == activeLine
            val isEditingRow = enabled && inlineEditingSegmentIndex == seg.segmentIndex
            val segLength = seg.endOffset - seg.startOffset

            val styledSegment = remember(
                safeValue.text,
                seg,
                languageConfig,
                highlightColors,
                matchRanges,
                clampedActiveMatchIndex
            ) {
                highlightSegmentForVirtualRow(
                    source = safeValue.text,
                    segment = seg,
                    languageConfig = languageConfig,
                    highlightColors = highlightColors,
                    lineHighlightCache = activeLineHighlightCache,
                    matchRanges = matchRanges,
                    clampedActiveMatchIndex = clampedActiveMatchIndex,
                    matchHighlightBg = matchHighlightBg,
                    activeMatchHighlightBg = activeMatchHighlightBg
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        if (isActiveLine) {
                            drawRect(color = activeLineBg)
                        }
                        drawRect(
                            color = if (isActiveLine) activeGutterBg else gutterSurfaceColor,
                            topLeft = Offset.Zero,
                            size = Size(gutterWidthPx, size.height)
                        )
                        if (isActiveLine) {
                            drawRect(
                                color = activeAccentBar,
                                topLeft = Offset.Zero,
                                size = Size(accentWidthPx, size.height)
                            )
                        }
                        drawRect(
                            color = dividerColor,
                            topLeft = Offset(gutterWidthPx, 0f),
                            size = Size(dividerWidthPx, size.height)
                        )
                        if (!seg.isContinuation) {
                            val measured = getOrMeasureGutterLine(
                                lineNumber = seg.oneBasedLine,
                                isActive = isActiveLine,
                                textMeasurer = textMeasurer,
                                activeGutterTextStyle = activeGutterTextStyle,
                                gutterTextStyle = gutterTextStyle,
                                activeGutterLineLayouts = activeGutterLineLayouts,
                                gutterLineLayouts = gutterLineLayouts
                            )
                            val x = gutterWidthPx - trailingPadPx - measured.size.width
                            drawText(
                                textLayoutResult = measured,
                                topLeft = Offset(x, rowTopPadPx)
                            )
                        }
                    }
                    .padding(start = gutterWidthDp + 1.dp)
            ) {
                val cellModifier = Modifier
                    .fillMaxWidth()
                    .clipToBounds()
                    .padding(start = codeStartPadDp, end = 12.dp, top = 1.dp, bottom = 1.dp)
                    .let { baseCell ->
                        if (wordWrap) {
                            baseCell
                        } else {
                            val targetPx = unwrappedContentWidthPx.roundToInt()
                            val scrollOffset = clampedHorizPx.roundToInt()
                            baseCell.layout { measurable, constraints ->
                                val w = maxOf(constraints.maxWidth, targetPx)
                                val placeable = measurable.measure(
                                    constraints.copy(minWidth = w, maxWidth = w)
                                )
                                val clampedX = scrollOffset.coerceIn(0, (w - constraints.maxWidth).coerceAtLeast(0))
                                layout(constraints.maxWidth, placeable.height) {
                                    placeable.placeRelative(-clampedX, 0)
                                }
                            }
                        }
                    }

                Box(modifier = cellModifier) {
                    if (isEditingRow) {
                        val docText = safeValue.text
                        val clampedStart = seg.startOffset.coerceIn(0, docText.length)
                        val clampedEnd = seg.endOffset.coerceIn(clampedStart, docText.length)
                        val segText = docText.substring(clampedStart, clampedEnd)
                        val localSelStart = (safeValue.selection.start - clampedStart).coerceIn(0, segText.length)
                        val localSelEnd = (safeValue.selection.end - clampedStart).coerceIn(0, segText.length)
                        val localComp = safeValue.composition?.let { comp ->
                            if (comp.start >= clampedStart && comp.end <= clampedEnd) {
                                val cs = comp.start - clampedStart
                                val ce = comp.end - clampedStart
                                if (cs < ce) TextRange(cs, ce) else null
                            } else null
                        }
                        val segFieldValue = TextFieldValue(
                            text = segText,
                            selection = TextRange(localSelStart, localSelEnd),
                            composition = localComp
                        )

                        BasicTextField(
                            value = segFieldValue,
                            onValueChange = { updated ->
                                val full = currentSafeValue
                                val curText = full.text
                                val sStart = seg.startOffset.coerceIn(0, curText.length)
                                val sEnd = seg.endOffset.coerceIn(sStart, curText.length)
                                val currentSegText = curText.substring(sStart, sEnd)
                                if (updated.text == currentSegText) {
                                    val newSel = shiftSegmentRange(updated.selection, sStart, curText.length)
                                    val newComp = updated.composition?.let { c ->
                                        shiftSegmentRange(c, sStart, curText.length).takeIf { !it.collapsed }
                                    }
                                    latestOnValueChange(full.copy(selection = newSel, composition = newComp))
                                } else {
                                    val newFullText = buildString(curText.length - currentSegText.length + updated.text.length) {
                                        append(curText, 0, sStart)
                                        append(updated.text)
                                        append(curText, sEnd, curText.length)
                                    }
                                    val newSel = shiftSegmentRange(updated.selection, sStart, newFullText.length)
                                    val newComp = updated.composition?.let { c ->
                                        shiftSegmentRange(c, sStart, newFullText.length).takeIf { !it.collapsed }
                                    }
                                    latestOnValueChange(
                                        TextFieldValue(
                                            text = newFullText,
                                            selection = newSel,
                                            composition = newComp
                                        )
                                    )
                                    if (updated.text.indexOf('\n') >= 0 || updated.text.length != currentSegText.length) {
                                        onRequestFollowCursor()
                                    }
                                }
                            },
                            enabled = enabled,
                            textStyle = codeFieldTextStyle,
                            cursorBrush = SolidColor(cursorColor),
                            visualTransformation = visualTransformation,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.None,
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Text,
                                imeAction = ImeAction.Default
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester)
                        )
                    } else {
                        val tapModifier = if (enabled) {
                            Modifier
                                .fillMaxWidth()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    val cur = currentSafeValue
                                    val targetOffset = seg.startOffset.coerceIn(0, cur.text.length)
                                    latestOnValueChange(
                                        cur.copy(
                                            selection = TextRange(targetOffset),
                                            composition = null
                                        )
                                    )
                                    onInlineEditingSegmentChange(seg.segmentIndex)
                                }
                        } else {
                            Modifier.fillMaxWidth()
                        }
                        Text(
                            text = if (segLength == 0) AnnotatedString(" ") else styledSegment,
                            style = editorTextStyle,
                            softWrap = wordWrap,
                            maxLines = if (wordWrap) Int.MAX_VALUE else 1,
                            modifier = tapModifier
                        )
                    }
                }
            }
        }
    }
}
