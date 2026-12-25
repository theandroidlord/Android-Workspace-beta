package com.androidworkspace.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CodeHighlighterTest {

    private val testColors = CodeHighlightColors(
        keyword = Color(0xFF112233),
        string = Color(0xFF223344),
        number = Color(0xFF334455),
        comment = Color(0xFF445566),
        defaultText = Color(0xFF556677),
        lineNumber = Color(0xFF667788)
    )

    @Test
    fun highlightCodeLine_jsAndJsxDoNotEmitDefaultTextSpansAndPreserveText() {
        val line = "const Counter = ({ initial = 0 }) => <Button onClick={() => setCount(c => c + 1)}>{`Count: \${count}`}</Button>;"
        val result = highlightCodeLine(line, "jsx", testColors)

        assertEquals(line, result.text)
        assertTrue(result.spanStyles.isNotEmpty())
        assertTrue(
            "Plain identifiers and punctuation should inherit default text without emitting SpanStyles",
            result.spanStyles.none { it.item.color == testColors.defaultText }
        )

        val keywordRanges = result.spanStyles
            .filter { it.item.color == testColors.keyword }
            .map { line.substring(it.start, it.end) to it.item.fontWeight }
        assertTrue(keywordRanges.contains("const" to FontWeight.SemiBold))

        val numberTokens = result.spanStyles
            .filter { it.item.color == testColors.number }
            .map { line.substring(it.start, it.end) }
        assertEquals(listOf("0", "1"), numberTokens)

        val stringTokens = result.spanStyles
            .filter { it.item.color == testColors.string }
            .map { line.substring(it.start, it.end) }
        assertEquals(listOf("`Count: \${count}`"), stringTokens)
    }

    @Test
    fun highlightCodeLine_templateLiteralsSupportedAcrossJsTsFamilyOnly() {
        val line = "const greeting = `hello \\`world\\``;"
        for (lang in listOf("js", "jsx", "javascript", "ts", "tsx", "typescript")) {
            val res = highlightCodeLine(line, lang, testColors)
            assertEquals(line, res.text)
            val strings = res.spanStyles
                .filter { it.item.color == testColors.string }
                .map { line.substring(it.start, it.end) }
            assertEquals("Expected template literal highlight for $lang", listOf("`hello \\`world\\``"), strings)
        }

        val ktRes = highlightCodeLine("val x = `foo`", "kt", testColors)
        assertTrue(ktRes.spanStyles.none { it.item.color == testColors.string })
    }

    @Test
    fun highlightCodeLine_supportsBigIntSuffixOnHexAndBinaryLiterals() {
        val line = "const mask = 0xff_00n | 0b1010n;"
        val res = highlightCodeLine(line, "ts", testColors)

        assertEquals(line, res.text)
        val numbers = res.spanStyles
            .filter { it.item.color == testColors.number }
            .map { line.substring(it.start, it.end) }
        assertEquals(listOf("0xff_00n", "0b1010n"), numbers)
    }

    @Test
    fun highlightCodeLine_capsSpansAt256PerLineAndPreservesExactText() {
        // 350 * 5 = 1750 chars (<= 2000 limit), containing 700 highlightable tokens ("if" and "1")
        val denseLine = "if(1)".repeat(350)
        val res = highlightCodeLine(denseLine, "js", testColors)

        assertEquals(denseLine, res.text)
        assertEquals(256, res.spanStyles.size)
    }

    @Test
    fun highlightCodeLine_returnsPlainAnnotatedStringForLongLinesAndPlainTextLanguages() {
        val overLimit = "const x = 1;".repeat(200) // 2400 chars > 2000
        val longRes = highlightCodeLine(overLimit, "js", testColors)
        assertEquals(overLimit, longRes.text)
        assertTrue(longRes.spanStyles.isEmpty())

        for (plainLang in listOf("txt", "md", "log", "csv", "diff")) {
            val plainRes = highlightCodeLine("const x = 'hello' // 123", plainLang, testColors)
            assertEquals("const x = 'hello' // 123", plainRes.text)
            assertTrue("Expected no spans for $plainLang", plainRes.spanStyles.isEmpty())
        }
    }

    @Test
    fun highlightCodeLine_handlesCommentsCrlfAndUnclosedLiteralsSafely() {
        val cases = listOf(
            "const s = \"unclosed string\r",
            "const t = `unclosed template \${x}\r",
            "/* unclosed block comment 123\r",
            "// line comment with emoji 🚀 and const 42",
            "<!-- html comment --> <div>1</div>"
        )
        for (sample in cases) {
            val lang = if (sample.startsWith("<!--")) "html" else "jsx"
            val res = highlightCodeLine(sample, lang, testColors)
            assertEquals(sample, res.text)
            assertFalse(res.spanStyles.any { it.start < 0 || it.end > sample.length || it.start > it.end })
        }

        val commentRes = highlightCodeLine("// react note", "jsx", testColors)
        assertEquals(1, commentRes.spanStyles.size)
        assertEquals(testColors.comment, commentRes.spanStyles.first().item.color)
        assertEquals(FontStyle.Italic, commentRes.spanStyles.first().item.fontStyle)
    }

    @Test
    fun resolveHighlightLanguageConfig_matchesStringOverloadAcrossLanguagesAndCharSequences() {
        val samples = listOf(
            "kt" to "suspend fun load(count: Int = 42) = \"ok\" // done",
            ".JSX" to "export const flag = true; /* note */",
            "py" to "def run(): return 0x10 # py",
            "sql" to "SELECT id FROM users -- comment",
            "html" to "<!-- tag --><div>1</div>",
            "md" to "const x = 'plain markdown' // 123"
        )
        for ((lang, line) in samples) {
            val expected = highlightCodeLine(line, lang, testColors)
            val config = resolveHighlightLanguageConfig(lang)
            val viaCharSeq = highlightCodeLine(StringBuilder(line), config, testColors)
            assertEquals("Mismatch text for $lang", expected.text, viaCharSeq.text)
            assertEquals("Mismatch spans for $lang", expected.spanStyles, viaCharSeq.spanStyles)
        }
    }
}
