package com.androidworkspace.ui.editor

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.androidworkspace.service.CodeSymbol
import com.androidworkspace.ui.components.LoadingMorphIndicator
import com.androidworkspace.ui.theme.AgyMotion
import com.androidworkspace.ui.theme.LocalReducedMotion
import com.androidworkspace.ui.theme.MonospaceFontFamily
import java.util.Locale

private val SHEET_SHAPE = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
private val SHEET_HEADER_BADGE_SHAPE = RoundedCornerShape(14.dp)
private val OUTLINE_SEARCH_SHAPE = RoundedCornerShape(16.dp)
private val OUTLINE_ROW_SHAPE = RoundedCornerShape(14.dp)
private val KIND_BADGE_SHAPE = RoundedCornerShape(8.dp)
private val MD_CODE_CARD_SHAPE = RoundedCornerShape(16.dp)
private val MD_QUOTE_CARD_SHAPE = RoundedCornerShape(14.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CodeOutlineBottomSheet(
    fileName: String,
    symbols: List<CodeSymbol>,
    isLoading: Boolean,
    onSelectSymbol: (CodeSymbol) -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var filterQuery by rememberSaveable(fileName) { mutableStateOf("") }

    val filteredSymbols = remember(symbols, filterQuery) {
        val trimmed = filterQuery.trim()
        if (trimmed.isEmpty()) {
            symbols
        } else {
            symbols.filter { symbol ->
                symbol.name.contains(trimmed, ignoreCase = true) ||
                    symbol.kind.contains(trimmed, ignoreCase = true)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = BottomSheetDefaults.ContainerColor,
        shape = SHEET_SHAPE,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = SHEET_HEADER_BADGE_SHAPE,
                    color = colorScheme.primaryContainer,
                    contentColor = colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.AccountTree,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Code Outline",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "$fileName • ${symbols.size} ${if (symbols.size == 1) "symbol" else "symbols"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onRefresh,
                    enabled = !isLoading,
                    modifier = Modifier
                        .size(40.dp)
                        .minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh outline",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Search filter pill
            Surface(
                shape = OUTLINE_SEARCH_SHAPE,
                color = colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 44.dp)
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    BasicTextField(
                        value = filterQuery,
                        onValueChange = { filterQuery = it },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(colorScheme.primary),
                        decorationBox = { innerTextField ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (filterQuery.isEmpty()) {
                                    Text(
                                        text = "Filter symbols…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                    )
                                }
                                innerTextField()
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 6.dp)
                    )
                    if (filterQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { filterQuery = "" },
                            modifier = Modifier
                                .size(32.dp)
                                .minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear symbol filter",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            when {
                isLoading && symbols.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 180.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            LoadingMorphIndicator(
                                size = 32.dp,
                                contentDescription = "Scanning code structure"
                            )
                            Text(
                                text = "Scanning structure…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                filteredSymbols.isEmpty() -> {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AccountTree,
                                contentDescription = null,
                                tint = colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier.size(28.dp)
                            )
                            Text(
                                text = if (filterQuery.isNotBlank()) {
                                    "No symbols matching \"$filterQuery\""
                                } else {
                                    "No outline symbols found in $fileName"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 160.dp, max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(vertical = 2.dp)
                    ) {
                        items(
                            items = filteredSymbols,
                            key = { "${it.line}:${it.kind}:${it.name}" }
                        ) { symbol ->
                            CodeOutlineSymbolRow(
                                symbol = symbol,
                                onClick = { onSelectSymbol(symbol) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeOutlineSymbolRow(
    symbol: CodeSymbol,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val reducedMotion = LocalReducedMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) 0.985f else 1f,
        animationSpec = AgyMotion.buttonSquish(),
        label = "outlineRowScale"
    )

    val normalizedKind = symbol.kind.lowercase(Locale.ROOT)
    val (badgeBg, badgeFg, isTypeOrHeading) = when {
        normalizedKind in setOf(
            "class", "interface", "object", "struct", "enum", "record", "trait", "impl", "type", "mod"
        ) -> Triple(colorScheme.primaryContainer, colorScheme.onPrimaryContainer, true)

        normalizedKind in setOf("fun", "def", "function", "fn", "method", "func") ->
            Triple(colorScheme.tertiaryContainer, colorScheme.onTertiaryContainer, false)

        normalizedKind.startsWith("h") && normalizedKind.length == 2 ->
            Triple(colorScheme.secondaryContainer, colorScheme.onSecondaryContainer, true)

        else ->
            Triple(colorScheme.surfaceContainerHigh, colorScheme.onSurfaceVariant, false)
    }

    val indentDp = (symbol.depth.coerceIn(0, 4) * 14).dp

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = OUTLINE_ROW_SHAPE,
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.3f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = indentDp)
            .defaultMinSize(minHeight = 48.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .semantics {
                role = Role.Button
                contentDescription = "${symbol.kind} ${symbol.name} on line ${symbol.line}"
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = KIND_BADGE_SHAPE,
                color = badgeBg,
                contentColor = badgeFg
            ) {
                Text(
                    text = symbol.kind,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = MonospaceFontFamily,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                )
            }

            Text(
                text = symbol.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isTypeOrHeading) FontWeight.SemiBold else FontWeight.Medium,
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            Surface(
                shape = CircleShape,
                color = colorScheme.surfaceContainerHigh,
                contentColor = colorScheme.onSurfaceVariant
            ) {
                Text(
                    text = "L${symbol.line}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = MonospaceFontFamily,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
    }
}

private sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class CodeBlock(val language: String, val code: String) : MarkdownBlock
    data class Blockquote(val text: String) : MarkdownBlock
    data class ListItem(val marker: String, val text: String, val indentLevel: Int) : MarkdownBlock
    data object HorizontalRule : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MarkdownPreviewBottomSheet(
    fileName: String,
    markdownText: String,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val blocks = remember(markdownText) { parseMarkdownBlocks(markdownText) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = BottomSheetDefaults.ContainerColor,
        shape = SHEET_SHAPE,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = SHEET_HEADER_BADGE_SHAPE,
                    color = colorScheme.tertiaryContainer,
                    contentColor = colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Preview,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Markdown Preview",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = fileName,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(40.dp)
                        .minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close markdown preview",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.4f))

            if (blocks.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Nothing to preview yet. Add some Markdown content to $fileName.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(20.dp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 200.dp, max = 520.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    items(blocks) { block ->
                        SelectionContainer {
                            MarkdownBlockView(block = block)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MarkdownBlockView(block: MarkdownBlock) {
    val colorScheme = MaterialTheme.colorScheme
    val codeBg = colorScheme.surfaceContainerHigh
    val codeFg = colorScheme.primary
    val linkColor = colorScheme.primary

    when (block) {
        is MarkdownBlock.Heading -> {
            val style = when (block.level) {
                1 -> MaterialTheme.typography.headlineSmall
                2 -> MaterialTheme.typography.titleLarge
                3 -> MaterialTheme.typography.titleMedium
                else -> MaterialTheme.typography.titleSmall
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = if (block.level <= 2) 4.dp else 2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = remember(block.text, codeBg, codeFg, linkColor) {
                        buildInlineMarkdownAnnotatedString(block.text, codeBg, codeFg, linkColor)
                    },
                    style = style,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                if (block.level <= 2) {
                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.4f))
                }
            }
        }

        is MarkdownBlock.CodeBlock -> {
            Surface(
                shape = MD_CODE_CARD_SHAPE,
                color = colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (block.language.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colorScheme.surfaceContainerHighest.copy(alpha = 0.65f))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = block.language,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonospaceFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.primary
                            )
                        }
                    }
                    Text(
                        text = block.code,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = MonospaceFontFamily,
                            lineHeight = 19.sp
                        ),
                        color = colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(12.dp)
                    )
                }
            }
        }

        is MarkdownBlock.Blockquote -> {
            Surface(
                shape = MD_QUOTE_CARD_SHAPE,
                color = colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .defaultMinSize(minHeight = 20.dp)
                            .clip(CircleShape)
                            .background(colorScheme.primary)
                            .align(Alignment.CenterVertically)
                    )
                    Text(
                        text = remember(block.text, codeBg, codeFg, linkColor) {
                            buildInlineMarkdownAnnotatedString(block.text, codeBg, codeFg, linkColor)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontStyle = FontStyle.Italic,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        is MarkdownBlock.ListItem -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = (block.indentLevel.coerceIn(0, 4) * 14).dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                if (block.marker == "•") {
                    Box(
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(colorScheme.primary)
                    )
                } else {
                    Text(
                        text = block.marker,
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = MonospaceFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.primary
                    )
                }
                Text(
                    text = remember(block.text, codeBg, codeFg, linkColor) {
                        buildInlineMarkdownAnnotatedString(block.text, codeBg, codeFg, linkColor)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        MarkdownBlock.HorizontalRule -> {
            HorizontalDivider(
                color = colorScheme.outlineVariant.copy(alpha = 0.65f),
                modifier = Modifier.padding(vertical = 4.dp)
            )
        }

        is MarkdownBlock.Paragraph -> {
            Text(
                text = remember(block.text, codeBg, codeFg, linkColor) {
                    buildInlineMarkdownAnnotatedString(block.text, codeBg, codeFg, linkColor)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = colorScheme.onSurface
            )
        }
    }
}

private val HEADING_REGEX = Regex("""^(#{1,6})\s+(.+?)\s*#*$""")
private val ORDERED_LIST_REGEX = Regex("""^(\s*)(\d+\.)\s+(.+)$""")
private val UNORDERED_LIST_REGEX = Regex("""^(\s*)[-*+]\s+(.+)$""")
private val HR_REGEX = Regex("""^\s*([-*_])(?:\s*\1){2,}\s*$""")

private fun parseMarkdownBlocks(markdown: String): List<MarkdownBlock> {
    if (markdown.isBlank()) return emptyList()
    val lines = markdown.replace("\r\n", "\n").split('\n')
    val blocks = mutableListOf<MarkdownBlock>()
    val paragraphBuffer = StringBuilder()

    fun flushParagraph() {
        if (paragraphBuffer.isNotEmpty()) {
            blocks.add(MarkdownBlock.Paragraph(paragraphBuffer.toString().trim()))
            paragraphBuffer.clear()
        }
    }

    var index = 0
    while (index < lines.size) {
        val line = lines[index]
        val trimmed = line.trim()

        if (trimmed.startsWith("```")) {
            flushParagraph()
            val language = trimmed.removePrefix("```").trim()
            val codeLines = mutableListOf<String>()
            index++
            while (index < lines.size && !lines[index].trim().startsWith("```")) {
                codeLines.add(lines[index])
                index++
            }
            blocks.add(MarkdownBlock.CodeBlock(language, codeLines.joinToString("\n")))
            index++
            continue
        }

        if (trimmed.isEmpty()) {
            flushParagraph()
            index++
            continue
        }

        if (HR_REGEX.matches(line)) {
            flushParagraph()
            blocks.add(MarkdownBlock.HorizontalRule)
            index++
            continue
        }

        val headingMatch = HEADING_REGEX.matchEntire(trimmed)
        if (headingMatch != null) {
            flushParagraph()
            blocks.add(
                MarkdownBlock.Heading(
                    level = headingMatch.groupValues[1].length,
                    text = headingMatch.groupValues[2].trim()
                )
            )
            index++
            continue
        }

        if (trimmed.startsWith(">")) {
            flushParagraph()
            val quoteLines = mutableListOf<String>()
            while (index < lines.size && lines[index].trimStart().startsWith(">")) {
                quoteLines.add(lines[index].trimStart().removePrefix(">").trimStart())
                index++
            }
            blocks.add(MarkdownBlock.Blockquote(quoteLines.joinToString("\n").trim()))
            continue
        }

        val unorderedMatch = UNORDERED_LIST_REGEX.matchEntire(line)
        if (unorderedMatch != null) {
            flushParagraph()
            val indent = (unorderedMatch.groupValues[1].length / 2).coerceIn(0, 4)
            blocks.add(
                MarkdownBlock.ListItem(
                    marker = "•",
                    text = unorderedMatch.groupValues[2].trim(),
                    indentLevel = indent
                )
            )
            index++
            continue
        }

        val orderedMatch = ORDERED_LIST_REGEX.matchEntire(line)
        if (orderedMatch != null) {
            flushParagraph()
            val indent = (orderedMatch.groupValues[1].length / 2).coerceIn(0, 4)
            blocks.add(
                MarkdownBlock.ListItem(
                    marker = orderedMatch.groupValues[2],
                    text = orderedMatch.groupValues[3].trim(),
                    indentLevel = indent
                )
            )
            index++
            continue
        }

        if (paragraphBuffer.isNotEmpty()) {
            paragraphBuffer.append(' ')
        }
        paragraphBuffer.append(trimmed)
        index++
    }

    flushParagraph()
    return blocks
}

private fun buildInlineMarkdownAnnotatedString(
    text: String,
    codeBg: Color,
    codeFg: Color,
    linkColor: Color
): AnnotatedString = buildAnnotatedString {
    var i = 0
    val len = text.length
    while (i < len) {
        when {
            text[i] == '`' -> {
                val close = text.indexOf('`', startIndex = i + 1)
                if (close > i) {
                    withStyle(
                        SpanStyle(
                            fontFamily = MonospaceFontFamily,
                            background = codeBg,
                            color = codeFg,
                            fontSize = 13.sp
                        )
                    ) {
                        append(text.substring(i + 1, close))
                    }
                    i = close + 1
                } else {
                    append(text[i])
                    i++
                }
            }

            text.startsWith("**", i) || text.startsWith("__", i) -> {
                val delim = text.substring(i, i + 2)
                val close = text.indexOf(delim, startIndex = i + 2)
                if (close > i + 1) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(text.substring(i + 2, close))
                    }
                    i = close + 2
                } else {
                    append(text[i])
                    i++
                }
            }

            text.startsWith("~~", i) -> {
                val close = text.indexOf("~~", startIndex = i + 2)
                if (close > i + 1) {
                    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                        append(text.substring(i + 2, close))
                    }
                    i = close + 2
                } else {
                    append(text[i])
                    i++
                }
            }

            text[i] == '*' || text[i] == '_' -> {
                val delim = text[i]
                val close = text.indexOf(delim, startIndex = i + 1)
                if (close > i + 1 && !text[i + 1].isWhitespace()) {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(text.substring(i + 1, close))
                    }
                    i = close + 1
                } else {
                    append(text[i])
                    i++
                }
            }

            text[i] == '[' -> {
                val closeBracket = text.indexOf(']', startIndex = i + 1)
                if (closeBracket > i && closeBracket + 1 < len && text[closeBracket + 1] == '(') {
                    val closeParen = text.indexOf(')', startIndex = closeBracket + 2)
                    if (closeParen > closeBracket + 1) {
                        withStyle(
                            SpanStyle(
                                color = linkColor,
                                textDecoration = TextDecoration.Underline,
                                fontWeight = FontWeight.Medium
                            )
                        ) {
                            append(text.substring(i + 1, closeBracket))
                        }
                        i = closeParen + 1
                    } else {
                        append(text[i])
                        i++
                    }
                } else {
                    append(text[i])
                    i++
                }
            }

            else -> {
                append(text[i])
                i++
            }
        }
    }
}
