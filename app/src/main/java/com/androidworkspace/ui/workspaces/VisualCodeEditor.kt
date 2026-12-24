package com.androidworkspace.ui.workspaces

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.androidworkspace.ui.components.CodeHighlightColors
import com.androidworkspace.ui.components.highlightCodeLine
import com.androidworkspace.ui.components.rememberCodeHighlightColors
import com.androidworkspace.ui.theme.AgyMotion
import com.androidworkspace.ui.theme.LocalReducedMotion
import com.androidworkspace.ui.theme.MonospaceFontFamily

private const val MAX_HIGHLIGHT_TEXT_CHARS = 200_000
private const val MAX_LINE_CACHE_ENTRIES = 2_048
private const val MAX_CACHEABLE_LINE_LENGTH = 512
private const val MAX_TOTAL_SYNTAX_SPANS = 5_000
private const val MAX_RENDERED_FIND_SPANS = 2_000

private val SYMBOL_BAR_TOKENS = listOf(
    "Tab", "{}", "()", "[]", "=", "\"", "'", ";", ":", "/", "<>"
)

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
     * Inserts paired delimiters (`{}`, `()`, `[]`, `""`, `''`, `<>`) with the caret centered inside,
     * inserts two spaces for `"Tab"`, or inserts [token] verbatim otherwise.
     */
    fun smartPairOrInsert(
        value: TextFieldValue,
        token: String
    ): TextFieldValue = when (token) {
        "Tab" -> insertTextAtCursor(value, "  ")
        in PAIR_TOKENS -> insertTextAtCursor(value, token, cursorOffsetFromEnd = 1)
        else -> insertTextAtCursor(value, token)
    }

    /**
     * Finds all case-insensitive, non-overlapping match ranges of [query] within [text].
     */
    fun findMatchRanges(text: String, query: String): List<IntRange> {
        if (text.isEmpty() || query.isEmpty()) return emptyList()
        val ranges = mutableListOf<IntRange>()
        var searchFrom = 0
        while (searchFrom <= text.length - query.length) {
            val found = text.indexOf(query, startIndex = searchFrom, ignoreCase = true)
            if (found < 0) break
            ranges.add(found until (found + query.length))
            searchFrom = found + query.length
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
}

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
    private data class Snapshot(
        val value: TextFieldValue,
        val timestampMs: Long,
        val canMergeTyping: Boolean
    )

    internal var nowProvider: () -> Long = System::currentTimeMillis

    private val snapshots = mutableListOf(
        Snapshot(
            value = clampTextFieldValue(TextFieldValue(initialText, initialSelection)),
            timestampMs = 0L,
            canMergeTyping = false
        )
    )
    private var cursorIndex = 0

    val canUndo: Boolean
        get() = cursorIndex > 0

    val canRedo: Boolean
        get() = cursorIndex < snapshots.lastIndex

    /**
     * Records [value] into history, coalescing rapid single-character non-boundary typing within ~600ms
     * unless [forceSnapshot] is true.
     */
    fun record(value: TextFieldValue, forceSnapshot: Boolean = false) {
        val safeValue = clampTextFieldValue(value.copy(composition = null))
        val now = nowProvider()
        val current = snapshots[cursorIndex]
        val prevText = current.value.text
        val newText = safeValue.text

        if (newText == prevText) {
            val selectionChanged = safeValue.selection != current.value.selection
            snapshots[cursorIndex] = current.copy(
                value = safeValue,
                canMergeTyping = if (selectionChanged) false else current.canMergeTyping
            )
            return
        }

        while (snapshots.lastIndex > cursorIndex) {
            snapshots.removeAt(snapshots.lastIndex)
        }

        val insertedChar = detectSingleCharInsert(prevText, newText, safeValue.selection)
        val isGroupableChar = insertedChar != null && !isBoundaryChar(insertedChar)
        val withinWindow = (now - current.timestampMs) <= TYPING_GROUP_WINDOW_MS

        if (!forceSnapshot &&
            current.canMergeTyping &&
            isGroupableChar &&
            withinWindow
        ) {
            snapshots[cursorIndex] = Snapshot(
                value = safeValue,
                timestampMs = now,
                canMergeTyping = true
            )
            return
        }

        snapshots.add(
            Snapshot(
                value = safeValue,
                timestampMs = now,
                canMergeTyping = !forceSnapshot && isGroupableChar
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
        snapshots[cursorIndex] = snapshots[cursorIndex].copy(canMergeTyping = false)
        cursorIndex--
        snapshots[cursorIndex] = snapshots[cursorIndex].copy(canMergeTyping = false)
        return snapshots[cursorIndex].value
    }

    /**
     * Steps forward one snapshot and returns the restored [TextFieldValue], or null if unavailable.
     */
    fun redo(current: TextFieldValue): TextFieldValue? {
        if (!canRedo) return null
        cursorIndex++
        snapshots[cursorIndex] = snapshots[cursorIndex].copy(canMergeTyping = false)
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
                canMergeTyping = false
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
    }
}

/**
 * Material 3 Expressive visual code editor with synchronized line-number gutter, syntax & find
 * highlighting, optional horizontal scroll, cursor badge, and floating symbol pill dock.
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
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val reducedMotion = LocalReducedMotion.current
    val highlightColors = rememberCodeHighlightColors()
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val textMeasurer = rememberTextMeasurer(cacheSize = 256)
    val focusRequester = remember { FocusRequester() }
    val safeValue = remember(value) { clampTextFieldValue(value) }

    val verticalScrollState = rememberScrollState()
    val horizontalScrollState = rememberScrollState()
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }

    val matchRanges = remember(safeValue.text, findQuery) {
        CodeEditorTextOps.findMatchRanges(safeValue.text, findQuery)
    }
    val latestMatchCountCallback by rememberUpdatedState(onFindMatchesCountChanged)
    LaunchedEffect(matchRanges.size) {
        latestMatchCountCallback(matchRanges.size)
    }

    val clampedActiveMatchIndex = if (matchRanges.isEmpty()) {
        -1
    } else {
        activeFindMatchIndex.coerceIn(0, matchRanges.lastIndex)
    }

    LaunchedEffect(findQuery, clampedActiveMatchIndex, matchRanges.size) {
        val layout = textLayoutResult ?: return@LaunchedEffect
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

    val lineHighlightCache = remember(extension, highlightColors) {
        object : LinkedHashMap<String, AnnotatedString>(256, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, AnnotatedString>?): Boolean =
                size > MAX_LINE_CACHE_ENTRIES
        }
    }

    val matchStyle = remember(colorScheme.tertiaryContainer) {
        SpanStyle(background = colorScheme.tertiaryContainer.copy(alpha = 0.55f))
    }
    val activeMatchStyle = remember(colorScheme.primary, colorScheme.onPrimary) {
        SpanStyle(
            background = colorScheme.primary,
            color = colorScheme.onPrimary
        )
    }

    val visualTransformation = remember(
        extension,
        highlightColors,
        lineHighlightCache,
        matchRanges,
        clampedActiveMatchIndex,
        matchStyle,
        activeMatchStyle
    ) {
        CodeEditorVisualTransformation(
            extension = extension,
            highlightColors = highlightColors,
            lineHighlightCache = lineHighlightCache,
            matchRanges = matchRanges,
            activeMatchIndex = clampedActiveMatchIndex,
            matchStyle = matchStyle,
            activeMatchStyle = activeMatchStyle
        )
    }

    val logicalLineStarts = remember(safeValue.text) {
        computeLogicalLineStarts(safeValue.text)
    }
    val (activeLine, activeColumn) = remember(safeValue.text, safeValue.selection.start) {
        CodeEditorTextOps.lineColumnForOffset(safeValue.text, safeValue.selection.start)
    }

    val editorTextStyle = MaterialTheme.typography.bodySmall.copy(
        fontFamily = MonospaceFontFamily,
        fontSize = 13.sp,
        lineHeight = 20.sp
    )
    val gutterTextStyle = editorTextStyle.copy(
        color = highlightColors.lineNumber
    )
    val activeGutterTextStyle = editorTextStyle.copy(
        color = colorScheme.primary,
        fontWeight = FontWeight.SemiBold
    )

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
            val bottomPadDp = 44.dp
            val topPadPx = with(density) { topPadDp.toPx() }
            val bottomPadPx = with(density) { bottomPadDp.toPx() }
            val contentHeightDp = with(density) {
                val measuredHeight = (textLayoutResult?.size?.height ?: 0) + topPadPx + bottomPadPx
                maxOf(0f, viewportHeightPx, measuredHeight).toDp()
            }
            val codeMinWidthDp = (viewportWidthDp - gutterWidthDp - 1.dp).coerceAtLeast(120.dp)

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(verticalScrollState)
            ) {
                // Synchronized line-number gutter
                Box(
                    modifier = Modifier
                        .width(gutterWidthDp)
                        .height(contentHeightDp)
                        .background(colorScheme.surfaceContainerLow)
                        .clipToBounds()
                        .drawBehind {
                            val layout = textLayoutResult
                            val activeZero = (activeLine - 1).coerceIn(0, logicalLineStarts.lastIndex)
                            val trailingPadPx = 10.dp.toPx()
                            val accentWidthPx = 3.dp.toPx()

                            if (layout == null || layout.lineCount <= 0) {
                                val measured = textMeasurer.measure("1", style = activeGutterTextStyle)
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

                                val isActive = lineIdx == activeZero
                                val style = if (isActive) activeGutterTextStyle else gutterTextStyle
                                val measured = textMeasurer.measure(
                                    text = (lineIdx + 1).toString(),
                                    style = style
                                )
                                val y = lineTop + ((lineBottom - lineTop - measured.size.height) / 2f)
                                val x = size.width - trailingPadPx - measured.size.width
                                drawText(
                                    textLayoutResult = measured,
                                    topLeft = Offset(x, y)
                                )
                                lineIdx++
                            }
                        }
                )

                VerticalDivider(
                    modifier = Modifier.height(contentHeightDp),
                    color = colorScheme.outlineVariant.copy(alpha = 0.45f)
                )

                val codeContainerModifier = Modifier
                    .weight(1f)
                    .let { base ->
                        if (wordWrap) base else base.horizontalScroll(horizontalScrollState)
                    }
                    .drawBehind {
                        val layout = textLayoutResult ?: return@drawBehind
                        if (layout.lineCount <= 0) return@drawBehind
                        val maxOffset = layout.layoutInput.text.length
                        val maxVisLine = layout.lineCount - 1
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
                        onValueChange = onValueChange,
                        enabled = enabled,
                        textStyle = editorTextStyle.copy(color = highlightColors.defaultText),
                        cursorBrush = SolidColor(colorScheme.primary),
                        visualTransformation = visualTransformation,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                            keyboardType = KeyboardType.Text,
                            imeAction = ImeAction.Default
                        ),
                        onTextLayout = { textLayoutResult = it },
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
                            .padding(start = 10.dp, end = 12.dp, top = topPadDp, bottom = bottomPadDp)
                    )
                }
            }

            // Ln X, Col Y pill badge
            Surface(
                shape = CircleShape,
                color = colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                tonalElevation = 2.dp,
                shadowElevation = 2.dp,
                border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 12.dp, bottom = 8.dp)
            ) {
                Text(
                    text = "Ln $activeLine, Col $activeColumn",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = MonospaceFontFamily,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))

        // Floating M3E Symbol Pill Bar docked at bottom above IME
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(colorScheme.surfaceContainerLowest)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = colorScheme.surfaceContainerHigh,
                tonalElevation = 3.dp,
                shadowElevation = 4.dp,
                border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SYMBOL_BAR_TOKENS.forEach { token ->
                        SymbolPillKey(
                            token = token,
                            enabled = enabled,
                            reducedMotion = reducedMotion,
                            onTap = {
                                try {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                } catch (_: Exception) {
                                }
                                focusRequester.requestFocus()
                                onValueChange(CodeEditorTextOps.smartPairOrInsert(safeValue, token))
                            }
                        )
                    }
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
    onTap: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled && !reducedMotion) 0.90f else 1f,
        animationSpec = AgyMotion.spatialFast(),
        label = "symbolKeyScale"
    )
    val cornerRadius by animateDpAsState(
        targetValue = if (isPressed && enabled) 8.dp else 14.dp,
        animationSpec = AgyMotion.spatialFast(),
        label = "symbolKeyCorner"
    )
    val containerColor by animateColorAsState(
        targetValue = when {
            !enabled -> colorScheme.surfaceContainerHigh
            isPressed -> colorScheme.primaryContainer
            else -> colorScheme.surfaceContainerHighest
        },
        animationSpec = AgyMotion.effectsFast(),
        label = "symbolKeyBg"
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            !enabled -> colorScheme.onSurface.copy(alpha = 0.38f)
            isPressed -> colorScheme.onPrimaryContainer
            else -> colorScheme.onSurface
        },
        animationSpec = AgyMotion.effectsFast(),
        label = "symbolKeyFg"
    )

    val shape = RoundedCornerShape(cornerRadius.coerceAtLeast(0.dp))
    val description = when (token) {
        "Tab" -> "Insert indentation"
        "{}" -> "Insert braces"
        "()" -> "Insert parentheses"
        "[]" -> "Insert brackets"
        "<>" -> "Insert angle brackets"
        "\"" -> "Insert double quote"
        "'" -> "Insert single quote"
        else -> "Insert $token"
    }

    Box(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .defaultMinSize(minWidth = if (token == "Tab") 48.dp else 40.dp, minHeight = 36.dp)
            .clip(shape)
            .background(containerColor, shape)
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

private class CodeEditorVisualTransformation(
    private val extension: String,
    private val highlightColors: CodeHighlightColors,
    private val lineHighlightCache: MutableMap<String, AnnotatedString>,
    private val matchRanges: List<IntRange>,
    private val activeMatchIndex: Int,
    private val matchStyle: SpanStyle,
    private val activeMatchStyle: SpanStyle
) : VisualTransformation {

    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        if (raw.isEmpty()) {
            return TransformedText(text, OffsetMapping.Identity)
        }

        val highlighted = buildAnnotatedString {
            if (raw.length > MAX_HIGHLIGHT_TEXT_CHARS) {
                append(raw)
            } else {
                var lineStart = 0
                val len = raw.length
                var totalSyntaxSpans = 0
                while (lineStart <= len) {
                    val nlIdx = raw.indexOf('\n', startIndex = lineStart)
                    val lineEnd = if (nlIdx >= 0) nlIdx else len
                    if (lineEnd > lineStart) {
                        if (totalSyntaxSpans >= MAX_TOTAL_SYNTAX_SPANS) {
                            append(raw.substring(lineStart))
                            break
                        }
                        val line = raw.substring(lineStart, lineEnd)
                        val styledLine = if (line.length <= MAX_CACHEABLE_LINE_LENGTH) {
                            synchronized(lineHighlightCache) {
                                lineHighlightCache[line]
                            } ?: highlightCodeLine(
                                line = line,
                                language = extension,
                                colors = highlightColors
                            ).also { computed ->
                                synchronized(lineHighlightCache) {
                                    lineHighlightCache[line] = computed
                                }
                            }
                        } else {
                            highlightCodeLine(
                                line = line,
                                language = extension,
                                colors = highlightColors
                            )
                        }
                        if (styledLine.length == line.length) {
                            append(styledLine)
                            totalSyntaxSpans += styledLine.spanStyles.size
                        } else {
                            append(line)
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

            if (matchRanges.isNotEmpty()) {
                val limit = minOf(matchRanges.size, MAX_RENDERED_FIND_SPANS)
                for (i in 0 until limit) {
                    val range = matchRanges[i]
                    if (range.first >= 0 && range.first <= range.last && range.last < raw.length) {
                        addStyle(
                            style = if (i == activeMatchIndex) activeMatchStyle else matchStyle,
                            start = range.first,
                            end = range.last + 1
                        )
                    }
                }
                if (activeMatchIndex >= limit && activeMatchIndex < matchRanges.size) {
                    val activeRange = matchRanges[activeMatchIndex]
                    if (activeRange.first >= 0 && activeRange.first <= activeRange.last && activeRange.last < raw.length) {
                        addStyle(
                            style = activeMatchStyle,
                            start = activeRange.first,
                            end = activeRange.last + 1
                        )
                    }
                }
            }
        }

        val safeHighlighted = if (highlighted.length == raw.length) {
            highlighted
        } else {
            AnnotatedString(raw)
        }
        return TransformedText(safeHighlighted, OffsetMapping.Identity)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CodeEditorVisualTransformation) return false
        return extension == other.extension &&
            highlightColors == other.highlightColors &&
            matchRanges == other.matchRanges &&
            activeMatchIndex == other.activeMatchIndex &&
            matchStyle == other.matchStyle &&
            activeMatchStyle == other.activeMatchStyle
    }

    override fun hashCode(): Int {
        var result = extension.hashCode()
        result = 31 * result + highlightColors.hashCode()
        result = 31 * result + matchRanges.hashCode()
        result = 31 * result + activeMatchIndex
        result = 31 * result + matchStyle.hashCode()
        result = 31 * result + activeMatchStyle.hashCode()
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
