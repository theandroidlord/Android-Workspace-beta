package com.androidworkspace.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

private const val MAX_HIGHLIGHT_LINE_LENGTH = 2_000
private const val MAX_SPANS_PER_LINE = 256

private val PLAIN_TEXT_LANGUAGES = setOf(
    "txt", "text", "plaintext", "plain", "log", "md", "markdown", "csv", "tsv", "diff", "patch"
)

private val CODE_LANGUAGES = setOf(
    "kt", "kts", "kotlin", "java", "py", "python", "js", "jsx", "javascript",
    "ts", "tsx", "typescript", "c", "cpp", "cc", "cxx", "h", "hpp", "cs", "csharp",
    "rs", "rust", "go", "golang", "sh", "bash", "zsh", "shell", "fish", "ps1", "powershell",
    "json", "json5", "xml", "html", "htm", "css", "scss", "sass", "less",
    "yaml", "yml", "toml", "sql", "gradle", "groovy", "rb", "ruby",
    "swift", "dart", "lua", "php", "pl", "perl", "r", "scala",
    "ini", "conf", "cfg", "properties", "dockerfile", "makefile", "cmake", "proto"
)

private val HASH_COMMENT_LANGUAGES = setOf(
    "py", "python", "sh", "bash", "zsh", "shell", "fish",
    "yaml", "yml", "toml", "rb", "ruby", "pl", "perl", "r",
    "ini", "conf", "cfg", "properties", "dockerfile", "makefile", "cmake"
)

private val DASH_COMMENT_LANGUAGES = setOf(
    "sql", "lua"
)

private val SLASH_COMMENT_LANGUAGES = setOf(
    "kt", "kts", "kotlin", "java", "js", "jsx", "javascript",
    "ts", "tsx", "typescript", "c", "cpp", "cc", "cxx", "h", "hpp", "cs", "csharp",
    "rs", "rust", "go", "golang", "swift", "dart", "gradle", "groovy",
    "scss", "sass", "less", "json5", "php", "scala", "proto"
)

private val XML_COMMENT_LANGUAGES = setOf(
    "xml", "html", "htm"
)

private val TEMPLATE_LITERAL_LANGUAGES = setOf(
    "js", "jsx", "javascript", "ts", "tsx", "typescript"
)

private val ANNOTATION_LANGUAGES = setOf(
    "kt", "kts", "kotlin", "java", "py", "python",
    "ts", "tsx", "typescript", "js", "jsx", "javascript",
    "scala", "groovy", "gradle", "dart", "swift",
    "cs", "csharp", "css", "scss", "sass", "less", "php"
)

private val CODE_KEYWORDS = setOf(
    // Kotlin / Java / Scala / Groovy
    "fun", "val", "var", "class", "interface", "object", "enum", "data", "sealed",
    "if", "else", "when", "for", "while", "do", "return", "break", "continue",
    "import", "package", "private", "public", "internal", "protected", "override",
    "suspend", "inline", "open", "abstract", "companion", "init", "try", "catch",
    "finally", "throw", "throws", "is", "as", "in", "by", "typealias", "lateinit",
    "operator", "infix", "tailrec", "reified", "crossinline", "noinline", "actual",
    "expect", "constructor", "static", "final", "void", "extends", "implements", "new",
    // Python / Ruby
    "def", "async", "await", "from", "with", "yield", "lambda", "pass", "raise",
    "except", "assert", "global", "nonlocal", "del", "elif", "elsif", "end",
    "module", "require", "include", "unless", "until",
    // JS / TS / Dart / Swift
    "function", "const", "let", "export", "default", "type", "typeof", "instanceof",
    "switch", "case", "undefined", "extends", "implements", "guard", "protocol",
    "extension", "fileprivate", "mutating", "throws", "rethrows", "final", "dynamic",
    "required", "factory", "mixin", "late",
    // Rust / Go / C / C++
    "struct", "impl", "trait", "fn", "mod", "pub", "use", "match", "mut", "ref",
    "where", "loop", "move", "unsafe", "crate", "extern", "func", "go", "defer",
    "chan", "select", "range", "fallthrough", "typedef", "union", "sizeof", "namespace",
    "template", "typename", "virtual", "constexpr", "auto", "register", "volatile",
    // Shell
    "echo", "then", "fi", "done", "esac", "local", "readonly",
    // SQL
    "select", "where", "insert", "into", "update", "delete", "create", "table",
    "drop", "alter", "join", "inner", "left", "right", "order", "group", "having",
    "limit", "and", "or", "not",
    "SELECT", "FROM", "WHERE", "INSERT", "INTO", "UPDATE", "DELETE", "CREATE",
    "TABLE", "DROP", "ALTER", "JOIN", "INNER", "LEFT", "RIGHT", "ORDER", "BY",
    "GROUP", "HAVING", "LIMIT", "AS", "AND", "OR", "NOT", "NULL", "TRUE", "FALSE",
    // Literals & receiver keywords
    "true", "false", "null", "nil", "None", "True", "False", "this", "super", "self"
)

private fun isDecimalNumberSuffix(ch: Char): Boolean =
    ch == 'L' || ch == 'l' || ch == 'F' || ch == 'f' || ch == 'D' || ch == 'd' || ch == 'U' || ch == 'u'

private fun isIntegerNumberSuffix(ch: Char): Boolean =
    ch == 'L' || ch == 'l' || ch == 'U' || ch == 'u' || ch == 'n'

/**
 * Semantic color palette for syntax-highlighted code lines and line-number gutters.
 * Pre-builds reusable [SpanStyle] instances once to avoid per-line style allocations.
 */
@Immutable
data class CodeHighlightColors(
    val keyword: Color,
    val string: Color,
    val number: Color,
    val comment: Color,
    val defaultText: Color,
    val lineNumber: Color
) {
    internal val commentSpanStyle: SpanStyle = SpanStyle(color = comment, fontStyle = FontStyle.Italic)
    internal val stringSpanStyle: SpanStyle = SpanStyle(color = string)
    internal val numberSpanStyle: SpanStyle = SpanStyle(color = number)
    internal val keywordSpanStyle: SpanStyle = SpanStyle(color = keyword, fontWeight = FontWeight.SemiBold)
    internal val annotationSpanStyle: SpanStyle = SpanStyle(color = number, fontWeight = FontWeight.Medium)
}

/**
 * Pre-resolved lexical configuration for a normalized language/file extension.
 */
@Immutable
data class HighlightLanguageConfig(
    val normalizedLanguage: String,
    val shouldHighlight: Boolean,
    val isHashComment: Boolean,
    val isDashComment: Boolean,
    val isLineSlashComment: Boolean,
    val isBlockSlashComment: Boolean,
    val isXmlComment: Boolean,
    val isTemplateLiteral: Boolean,
    val lineCommentPrefix: String? = null,
    val isAnnotationSupported: Boolean = false
)

private val MIN_KEYWORD_LENGTH: Int = CODE_KEYWORDS.minOf { it.length }
private val MAX_KEYWORD_LENGTH: Int = CODE_KEYWORDS.maxOf { it.length }

private val KEYWORD_BUCKETS: Array<Array<Array<String>?>?> = run {
    val grouped = Array<Array<MutableList<String>?>?>(MAX_KEYWORD_LENGTH + 1) { null }
    for (kw in CODE_KEYWORDS) {
        val len = kw.length
        val code = kw[0].code
        if (code < 128) {
            val byChar = grouped[len] ?: arrayOfNulls<MutableList<String>>(128).also { grouped[len] = it }
            val list = byChar[code] ?: mutableListOf<String>().also { byChar[code] = it }
            list.add(kw)
        }
    }
    Array(MAX_KEYWORD_LENGTH + 1) { len ->
        val byChar = grouped[len] ?: return@Array null
        Array(128) { code ->
            byChar[code]?.toTypedArray()
        }
    }
}

/**
 * Resolves [HighlightLanguageConfig] once for [language] so per-line highlighting skips
 * repeated string normalization and language-set lookups.
 */
fun resolveHighlightLanguageConfig(language: String): HighlightLanguageConfig {
    val normalizedLang = language.trim().trimStart('.').lowercase()
    val shouldHighlight = normalizedLang.isEmpty() ||
        (normalizedLang !in PLAIN_TEXT_LANGUAGES && normalizedLang in CODE_LANGUAGES)
    if (!shouldHighlight) {
        return HighlightLanguageConfig(
            normalizedLanguage = normalizedLang,
            shouldHighlight = false,
            isHashComment = false,
            isDashComment = false,
            isLineSlashComment = false,
            isBlockSlashComment = false,
            isXmlComment = false,
            isTemplateLiteral = false,
            lineCommentPrefix = null,
            isAnnotationSupported = false
        )
    }
    val isHashComment = normalizedLang in HASH_COMMENT_LANGUAGES
    val isDashComment = normalizedLang in DASH_COMMENT_LANGUAGES
    val isLineSlashComment = normalizedLang.isEmpty() || normalizedLang in SLASH_COMMENT_LANGUAGES
    val isBlockSlashComment = isLineSlashComment || normalizedLang == "css" || normalizedLang == "sql"
    val isXmlComment = normalizedLang in XML_COMMENT_LANGUAGES
    val isTemplateLiteral = normalizedLang in TEMPLATE_LITERAL_LANGUAGES
    val lineCommentPrefix = when {
        isLineSlashComment -> "//"
        isHashComment -> "#"
        isDashComment -> "--"
        else -> null
    }
    val isAnnotationSupported = normalizedLang in ANNOTATION_LANGUAGES
    return HighlightLanguageConfig(
        normalizedLanguage = normalizedLang,
        shouldHighlight = true,
        isHashComment = isHashComment,
        isDashComment = isDashComment,
        isLineSlashComment = isLineSlashComment,
        isBlockSlashComment = isBlockSlashComment,
        isXmlComment = isXmlComment,
        isTemplateLiteral = isTemplateLiteral,
        lineCommentPrefix = lineCommentPrefix,
        isAnnotationSupported = isAnnotationSupported
    )
}

/**
 * Remembers Material 3 theme-aware [CodeHighlightColors] with WCAG AA contrast on surface containers.
 */
@Composable
fun rememberCodeHighlightColors(): CodeHighlightColors {
    val colorScheme = MaterialTheme.colorScheme
    return remember(
        colorScheme.primary,
        colorScheme.tertiary,
        colorScheme.secondary,
        colorScheme.onSurfaceVariant,
        colorScheme.onSurface,
        colorScheme.outline
    ) {
        CodeHighlightColors(
            keyword = colorScheme.primary,
            string = colorScheme.tertiary,
            number = colorScheme.secondary,
            comment = colorScheme.onSurfaceVariant,
            defaultText = colorScheme.onSurface,
            lineNumber = colorScheme.outline
        )
    }
}

/**
 * Highlights a single line of source code using a single-pass lexical scanner.
 *
 * Returns plain [AnnotatedString] for lines exceeding 2,000 characters or non-code plain-text languages.
 */
fun highlightCodeLine(
    line: String,
    language: String,
    colors: CodeHighlightColors
): AnnotatedString {
    if (line.isEmpty() || line.length > MAX_HIGHLIGHT_LINE_LENGTH) {
        return AnnotatedString(line)
    }
    val config = resolveHighlightLanguageConfig(language)
    if (!config.shouldHighlight) {
        return AnnotatedString(line)
    }
    return highlightCodeLine(line as CharSequence, config, colors)
}

/**
 * Zero-allocation single-pass lexical highlighter for a [CharSequence] line using a pre-resolved
 * [HighlightLanguageConfig] and pre-built [SpanStyle] instances from [colors].
 */
fun highlightCodeLine(
    line: CharSequence,
    config: HighlightLanguageConfig,
    colors: CodeHighlightColors
): AnnotatedString {
    if (line.isEmpty() || line.length > MAX_HIGHLIGHT_LINE_LENGTH || !config.shouldHighlight) {
        return AnnotatedString(if (line.isEmpty()) "" else line.toString())
    }

    val isHashComment = config.isHashComment
    val isDashComment = config.isDashComment
    val isLineSlashComment = config.isLineSlashComment
    val isBlockSlashComment = config.isBlockSlashComment
    val isXmlComment = config.isXmlComment
    val isTemplateLiteral = config.isTemplateLiteral
    val isAnnotationSupported = config.isAnnotationSupported

    val commentStyle = colors.commentSpanStyle
    val stringStyle = colors.stringSpanStyle
    val numberStyle = colors.numberSpanStyle
    val keywordStyle = colors.keywordSpanStyle
    val annotationStyle = colors.annotationSpanStyle

    return buildAnnotatedString {
        val len = line.length
        var i = 0
        var spanCount = 0
        while (i < len) {
            if (spanCount >= MAX_SPANS_PER_LINE) {
                append(line, i, len)
                break
            }
            val ch = line[i]

            // Single-line comments: //, #, --
            if ((isLineSlashComment && ch == '/' && i + 1 < len && line[i + 1] == '/') ||
                (isHashComment && ch == '#') ||
                (isDashComment && ch == '-' && i + 1 < len && line[i + 1] == '-')
            ) {
                withStyle(commentStyle) {
                    append(line, i, len)
                }
                break
            }

            // Inline block comment: /* ... */
            if (isBlockSlashComment && ch == '/' && i + 1 < len && line[i + 1] == '*') {
                val closeIndex = indexOfCloseBlockComment(line, i + 2)
                val end = if (closeIndex >= 0) closeIndex + 2 else len
                withStyle(commentStyle) {
                    append(line, i, end)
                }
                spanCount++
                i = end
                continue
            }

            // XML/HTML comment: <!-- ... -->
            if (isXmlComment && ch == '<' && startsWithXmlCommentOpen(line, i)) {
                val closeIndex = indexOfCloseXmlComment(line, i + 4)
                val end = if (closeIndex >= 0) closeIndex + 3 else len
                withStyle(commentStyle) {
                    append(line, i, end)
                }
                spanCount++
                i = end
                continue
            }

            // XML/HTML tag name: <tagName or </tagName
            if (isXmlComment && ch == '<') {
                val nameStart = if (i + 1 < len && line[i + 1] == '/') i + 2 else i + 1
                if (nameStart < len && (line[nameStart].isLetter() || line[nameStart] == '_')) {
                    var nameEnd = nameStart + 1
                    while (nameEnd < len &&
                        (line[nameEnd].isLetterOrDigit() || line[nameEnd] == '_' || line[nameEnd] == '-' || line[nameEnd] == ':')
                    ) {
                        nameEnd++
                    }
                    append(line, i, nameStart)
                    withStyle(keywordStyle) {
                        append(line, nameStart, nameEnd)
                    }
                    spanCount++
                    i = nameEnd
                    continue
                }
            }

            // Annotation / decorator: @Identifier
            if (isAnnotationSupported && ch == '@' && i + 1 < len && (line[i + 1].isLetter() || line[i + 1] == '_')) {
                var end = i + 2
                while (end < len && (line[end].isLetterOrDigit() || line[end] == '_')) {
                    end++
                }
                withStyle(annotationStyle) {
                    append(line, i, end)
                }
                spanCount++
                i = end
                continue
            }

            // String literal (including JS/TS template literals)
            if (ch == '"' || ch == '\'' || (isTemplateLiteral && ch == '`')) {
                val end = scanStringEnd(line, i, ch)
                withStyle(stringStyle) {
                    append(line, i, end)
                }
                spanCount++
                i = end
                continue
            }

            // Numeric literal
            if (ch.isDigit()) {
                val end = scanNumberEnd(line, i)
                withStyle(numberStyle) {
                    append(line, i, end)
                }
                spanCount++
                i = end
                continue
            }

            // Identifier / keyword (only emit SpanStyle for keywords; plain text uses editor default)
            if (ch.isLetter() || ch == '_') {
                var end = i + 1
                while (end < len && (line[end].isLetterOrDigit() || line[end] == '_')) {
                    end++
                }
                if (isCodeKeyword(line, i, end)) {
                    withStyle(keywordStyle) {
                        append(line, i, end)
                    }
                    spanCount++
                } else {
                    append(line, i, end)
                }
                i = end
                continue
            }

            // Other characters (punctuation, operators, whitespace) use editor default color without spans
            var end = i + 1
            while (end < len) {
                val next = line[end]
                if (next.isLetterOrDigit() ||
                    next == '_' ||
                    next == '"' ||
                    next == '\'' ||
                    (isTemplateLiteral && next == '`') ||
                    (isLineSlashComment && next == '/' && end + 1 < len && line[end + 1] == '/') ||
                    (isBlockSlashComment && next == '/' && end + 1 < len && line[end + 1] == '*') ||
                    (isHashComment && next == '#') ||
                    (isDashComment && next == '-' && end + 1 < len && line[end + 1] == '-') ||
                    (isXmlComment && next == '<') ||
                    (isAnnotationSupported && next == '@')
                ) {
                    break
                }
                end++
            }
            append(line, i, end)
            i = end
        }
    }
}

private fun isCodeKeyword(line: CharSequence, start: Int, end: Int): Boolean {
    val tokenLen = end - start
    if (tokenLen < MIN_KEYWORD_LENGTH || tokenLen > MAX_KEYWORD_LENGTH) return false
    val firstCode = line[start].code
    if (firstCode >= 128) return false
    val candidates = KEYWORD_BUCKETS[tokenLen]?.get(firstCode) ?: return false
    for (candidate in candidates) {
        var matches = true
        for (k in 1 until tokenLen) {
            if (line[start + k] != candidate[k]) {
                matches = false
                break
            }
        }
        if (matches) return true
    }
    return false
}

private fun indexOfCloseBlockComment(line: CharSequence, startIndex: Int): Int {
    val limit = line.length - 1
    var idx = startIndex
    while (idx < limit) {
        if (line[idx] == '*' && line[idx + 1] == '/') return idx
        idx++
    }
    return -1
}

private fun startsWithXmlCommentOpen(line: CharSequence, startIndex: Int): Boolean =
    startIndex + 3 < line.length &&
        line[startIndex] == '<' &&
        line[startIndex + 1] == '!' &&
        line[startIndex + 2] == '-' &&
        line[startIndex + 3] == '-'

private fun indexOfCloseXmlComment(line: CharSequence, startIndex: Int): Int {
    val limit = line.length - 2
    var idx = startIndex
    while (idx < limit) {
        if (line[idx] == '-' && line[idx + 1] == '-' && line[idx + 2] == '>') return idx
        idx++
    }
    return -1
}

private fun scanStringEnd(line: CharSequence, start: Int, quote: Char): Int {
    val len = line.length
    var end = start + 1
    while (end < len) {
        val ch = line[end]
        if (ch == '\\' && end + 1 < len) {
            end += 2
        } else if (ch == quote) {
            return end + 1
        } else {
            end++
        }
    }
    return len
}

private fun scanNumberEnd(line: CharSequence, start: Int): Int {
    val len = line.length
    var end = start + 1
    if (line[start] == '0' && end < len && (line[end] == 'x' || line[end] == 'X')) {
        end++
        while (end < len && (line[end].isHexDigit() || line[end] == '_')) {
            end++
        }
        while (end < len && isIntegerNumberSuffix(line[end])) {
            end++
        }
        return end
    }
    if (line[start] == '0' && end < len && (line[end] == 'b' || line[end] == 'B')) {
        end++
        while (end < len && (line[end] == '0' || line[end] == '1' || line[end] == '_')) {
            end++
        }
        while (end < len && isIntegerNumberSuffix(line[end])) {
            end++
        }
        return end
    }

    while (end < len && (line[end].isDigit() || line[end] == '_')) {
        end++
    }
    if (end + 1 < len && line[end] == '.' && line[end + 1].isDigit()) {
        end += 2
        while (end < len && (line[end].isDigit() || line[end] == '_')) {
            end++
        }
    }
    if (end < len && (line[end] == 'e' || line[end] == 'E')) {
        var expEnd = end + 1
        if (expEnd < len && (line[expEnd] == '+' || line[expEnd] == '-')) {
            expEnd++
        }
        if (expEnd < len && line[expEnd].isDigit()) {
            end = expEnd + 1
            while (end < len && (line[end].isDigit() || line[end] == '_')) {
                end++
            }
        }
    }
    while (end < len && isDecimalNumberSuffix(line[end])) {
        end++
    }
    return end
}

private fun Char.isHexDigit(): Boolean =
    isDigit() || this in 'a'..'f' || this in 'A'..'F'
