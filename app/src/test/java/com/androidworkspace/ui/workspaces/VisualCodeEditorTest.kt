package com.androidworkspace.ui.workspaces

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VisualCodeEditorTest {

    // ---- CodeEditorTextOps.insertTextAtCursor ----

    @Test
    fun insertTextAtCursor_insertsAtCollapsedCursorAndAdvancesCaret() {
        val initial = TextFieldValue("hello world", TextRange(5))
        val updated = CodeEditorTextOps.insertTextAtCursor(initial, " brave")

        assertEquals("hello brave world", updated.text)
        assertEquals(TextRange(11), updated.selection)
    }

    @Test
    fun insertTextAtCursor_replacesForwardAndReversedSelectionsCleanly() {
        val forward = TextFieldValue("hello world", TextRange(6, 11))
        val updatedForward = CodeEditorTextOps.insertTextAtCursor(forward, "compose")
        assertEquals("hello compose", updatedForward.text)
        assertEquals(TextRange(13), updatedForward.selection)

        val reversed = TextFieldValue("hello world", TextRange(11, 6))
        val updatedReversed = CodeEditorTextOps.insertTextAtCursor(reversed, "kotlin")
        assertEquals("hello kotlin", updatedReversed.text)
        assertEquals(TextRange(12), updatedReversed.selection)
    }

    @Test
    fun insertTextAtCursor_respectsCursorOffsetFromEndAndClampsBounds() {
        val initial = TextFieldValue("fn()", TextRange(3))
        val inside = CodeEditorTextOps.insertTextAtCursor(initial, "arg1, arg2", cursorOffsetFromEnd = 6)
        assertEquals("fn(arg1, arg2)", inside.text)
        assertEquals(TextRange(7), inside.selection)

        val clampedHigh = CodeEditorTextOps.insertTextAtCursor(
            TextFieldValue("ab", TextRange(99)),
            "c",
            cursorOffsetFromEnd = 50
        )
        assertEquals("abc", clampedHigh.text)
        assertEquals(TextRange(0), clampedHigh.selection)
    }

    // ---- CodeEditorTextOps.smartPairOrInsert ----

    @Test
    fun smartPairOrInsert_pairsDelimitersAndPlacesCursorInside() {
        val pairs = listOf("{}", "()", "[]", "\"\"", "''", "<>")
        for (pair in pairs) {
            val base = TextFieldValue("val x = ", TextRange(8))
            val result = CodeEditorTextOps.smartPairOrInsert(base, pair)
            assertEquals("val x = $pair", result.text)
            assertEquals(TextRange(9), result.selection)
        }
    }

    @Test
    fun smartPairOrInsert_wrapsSelectedTextInsidePairedDelimiters() {
        val forward = TextFieldValue("hello world", TextRange(6, 11))
        val wrappedForward = CodeEditorTextOps.smartPairOrInsert(forward, "\"\"")
        assertEquals("hello \"world\"", wrappedForward.text)
        assertEquals(TextRange(7, 12), wrappedForward.selection)

        val reversed = TextFieldValue("val x = foo", TextRange(11, 8))
        val wrappedReversed = CodeEditorTextOps.smartPairOrInsert(reversed, "()")
        assertEquals("val x = (foo)", wrappedReversed.text)
        assertEquals(TextRange(9, 12), wrappedReversed.selection)
    }

    @Test
    fun smartPairOrInsert_tabInsertsTwoSpacesAndOtherTokensInsertVerbatim() {
        val base = TextFieldValue("line", TextRange(0))
        val tabbed = CodeEditorTextOps.smartPairOrInsert(base, "Tab")
        assertEquals("  line", tabbed.text)
        assertEquals(TextRange(2), tabbed.selection)

        for (token in listOf("=", "\"", "'", ";", ":", "/")) {
            val inserted = CodeEditorTextOps.smartPairOrInsert(TextFieldValue("a", TextRange(1)), token)
            assertEquals("a$token", inserted.text)
            assertEquals(TextRange(2), inserted.selection)
        }
    }

    // ---- CodeEditorTextOps.findMatchRanges ----

    @Test
    fun findMatchRanges_isCaseInsensitiveAndNonOverlapping() {
        val matches = CodeEditorTextOps.findMatchRanges("Foo foo FOO", "foo")
        assertEquals(listOf(0..2, 4..6, 8..10), matches)

        val nonOverlapping = CodeEditorTextOps.findMatchRanges("aaaaa", "aa")
        assertEquals(listOf(0..1, 2..3), nonOverlapping)
    }

    @Test
    fun findMatchRanges_returnsEmptyForEmptyTextOrQuery() {
        assertTrue(CodeEditorTextOps.findMatchRanges("", "abc").isEmpty())
        assertTrue(CodeEditorTextOps.findMatchRanges("abc", "").isEmpty())
    }

    // ---- CodeEditorTextOps.lineColumnForOffset ----

    @Test
    fun lineColumnForOffset_returnsOneBasedCoordinatesAndClamps() {
        val text = "first\nsecond\nthird"
        assertEquals(1 to 1, CodeEditorTextOps.lineColumnForOffset(text, -5))
        assertEquals(1 to 1, CodeEditorTextOps.lineColumnForOffset(text, 0))
        assertEquals(1 to 6, CodeEditorTextOps.lineColumnForOffset(text, 5))
        assertEquals(2 to 1, CodeEditorTextOps.lineColumnForOffset(text, 6))
        assertEquals(2 to 4, CodeEditorTextOps.lineColumnForOffset(text, 9))
        assertEquals(3 to 6, CodeEditorTextOps.lineColumnForOffset(text, 999))
    }

    // ---- CodeEditorHistory ----

    @Test
    fun history_groupsRapidSingleCharTypingWithin600ms() {
        var clock = 1_000L
        val history = CodeEditorHistory("").apply { nowProvider = { clock } }

        assertFalse(history.canUndo)
        assertFalse(history.canRedo)

        history.record(TextFieldValue("h", TextRange(1)))
        clock += 120L
        history.record(TextFieldValue("he", TextRange(2)))
        clock += 120L
        history.record(TextFieldValue("hel", TextRange(3)))
        clock += 120L
        history.record(TextFieldValue("hell", TextRange(4)))
        clock += 120L
        history.record(TextFieldValue("hello", TextRange(5)))

        assertTrue(history.canUndo)
        val undone = history.undo(TextFieldValue("hello", TextRange(5)))
        assertNotNull(undone)
        assertEquals("", undone!!.text)
        assertFalse(history.canUndo)
        assertTrue(history.canRedo)

        val redone = history.redo(undone)
        assertNotNull(redone)
        assertEquals("hello", redone!!.text)
        assertEquals(TextRange(5), redone.selection)
        assertFalse(history.canRedo)
    }

    @Test
    fun history_breaksSnapshotOnTimeoutWhitespaceNewlinePunctuationAndForce() {
        var clock = 1_000L
        val history = CodeEditorHistory("").apply { nowProvider = { clock } }

        // Word 1: "ab"
        history.record(TextFieldValue("a", TextRange(1)))
        clock += 100L
        history.record(TextFieldValue("ab", TextRange(2)))

        // Space boundary
        clock += 100L
        history.record(TextFieldValue("ab ", TextRange(3)))

        // Word 2: "cd"
        clock += 100L
        history.record(TextFieldValue("ab c", TextRange(4)))
        clock += 100L
        history.record(TextFieldValue("ab cd", TextRange(5)))

        // Pause > 600ms
        clock += 700L
        history.record(TextFieldValue("ab cde", TextRange(6)))

        // Punctuation boundary
        clock += 50L
        history.record(TextFieldValue("ab cde;", TextRange(7)))

        // Newline boundary
        clock += 50L
        history.record(TextFieldValue("ab cde;\n", TextRange(8)))

        // Force snapshot even on rapid letter
        clock += 50L
        history.record(TextFieldValue("ab cde;\nx", TextRange(9)))
        clock += 50L
        history.record(TextFieldValue("ab cde;\nxy", TextRange(10)), forceSnapshot = true)

        assertEquals("ab cde;\nx", history.undo(TextFieldValue("ab cde;\nxy"))?.text)
        assertEquals("ab cde;\n", history.undo(TextFieldValue("ab cde;\nx"))?.text)
        assertEquals("ab cde;", history.undo(TextFieldValue("ab cde;\n"))?.text)
        assertEquals("ab cde", history.undo(TextFieldValue("ab cde;"))?.text)
        assertEquals("ab cd", history.undo(TextFieldValue("ab cde"))?.text)
        assertEquals("ab ", history.undo(TextFieldValue("ab cd"))?.text)
        assertEquals("ab", history.undo(TextFieldValue("ab "))?.text)
        assertEquals("", history.undo(TextFieldValue("ab"))?.text)
        assertNull(history.undo(TextFieldValue("")))
    }

    @Test
    fun history_clearsRedoBranchOnNewEditAndIgnoresSelectionOnlyChanges() {
        var clock = 1_000L
        val history = CodeEditorHistory("start").apply { nowProvider = { clock } }

        // Selection-only update should not create an undo entry
        history.record(TextFieldValue("start", TextRange(2)))
        assertFalse(history.canUndo)

        clock += 100L
        history.record(TextFieldValue("start1", TextRange(6)))
        clock += 700L
        history.record(TextFieldValue("start12", TextRange(7)))

        val undone = history.undo(TextFieldValue("start12", TextRange(7)))
        assertEquals("start1", undone?.text)
        assertTrue(history.canRedo)

        // New edit discards redo tail ("start12") and must not merge into restored "start1"
        clock += 50L
        history.record(TextFieldValue("start1x", TextRange(7)))
        assertFalse(history.canRedo)
        assertNull(history.redo(TextFieldValue("start1x", TextRange(7))))

        assertEquals("start1", history.undo(TextFieldValue("start1x", TextRange(7)))?.text)
        assertEquals("start", history.undo(TextFieldValue("start1", TextRange(6)))?.text)
    }

    @Test
    fun history_enforcesMaxSnapshotsAndSupportsReset() {
        var clock = 1_000L
        val history = CodeEditorHistory("0", maxSnapshots = 4).apply { nowProvider = { clock } }

        for (i in 1..6) {
            clock += 700L
            history.record(TextFieldValue("0".repeat(i + 1), TextRange(i + 1)))
        }

        val popped = mutableListOf<String>()
        var current = TextFieldValue("0".repeat(7))
        while (history.canUndo) {
            val prev = history.undo(current)!!
            popped.add(prev.text)
            current = prev
        }

        // maxSnapshots = 4 retains 4 states -> 3 undo steps
        assertEquals(listOf("000000", "00000", "0000"), popped)

        history.reset("fresh")
        assertFalse(history.canUndo)
        assertFalse(history.canRedo)
        assertNull(history.undo(TextFieldValue("fresh")))
        assertNull(history.redo(TextFieldValue("fresh")))
    }

    @Test
    fun history_clampsOutOfBoundsInitialSelectionAndRecordSelection() {
        var clock = 1_000L
        val history = CodeEditorHistory(
            initialText = "abc",
            initialSelection = TextRange(999)
        ).apply { nowProvider = { clock } }

        clock += 700L
        history.record(TextFieldValue("abcd", TextRange(0, 999)))

        val undone = history.undo(TextFieldValue("abcd", TextRange(4)))
        assertNotNull(undone)
        assertEquals("abc", undone!!.text)
        assertEquals(TextRange(3), undone.selection)

        val redone = history.redo(undone)
        assertNotNull(redone)
        assertEquals("abcd", redone!!.text)
        assertEquals(TextRange(0, 4), redone.selection)
    }

    @Test
    fun history_preservesZeroInitialSelectionAndHandlesCrlfAndLargeJsxPayload() {
        val crlfText = "import React from 'react';\r\nexport function App() {\r\n  return <div>Hello</div>;\r\n}\r\n"
        val largeJsx = crlfText.repeat(150) // > 12,000 chars with CRLF
        var clock = 1_000L
        val history = CodeEditorHistory(
            initialText = largeJsx,
            initialSelection = TextRange(0)
        ).apply { nowProvider = { clock } }

        clock += 700L
        val edited = largeJsx + "// tail\r\n"
        history.record(TextFieldValue(edited, TextRange(edited.length)))

        val undone = history.undo(TextFieldValue(edited, TextRange(edited.length)))
        assertNotNull(undone)
        assertEquals(largeJsx, undone!!.text)
        assertEquals(TextRange(0), undone.selection)
    }

    @Test
    fun lineColumnForOffset_handlesEmptyTextAndCrlfLineEndings() {
        assertEquals(1 to 1, CodeEditorTextOps.lineColumnForOffset("", 0))
        assertEquals(1 to 1, CodeEditorTextOps.lineColumnForOffset("", 10))

        val crlf = "ab\r\ncd\r\nef"
        assertEquals(1 to 3, CodeEditorTextOps.lineColumnForOffset(crlf, 2))
        assertEquals(1 to 4, CodeEditorTextOps.lineColumnForOffset(crlf, 3))
        assertEquals(2 to 1, CodeEditorTextOps.lineColumnForOffset(crlf, 4))
        assertEquals(3 to 3, CodeEditorTextOps.lineColumnForOffset(crlf, crlf.length))
    }

    @Test
    fun findMatchRanges_handlesLargeJsxPayloadAccurately() {
        val line = "const [count, setCount] = useState(0);\r\n"
        val largeText = line.repeat(250)
        val matches = CodeEditorTextOps.findMatchRanges(largeText, "useState")
        assertEquals(250, matches.size)
        assertEquals(largeText.indexOf("useState"), matches.first().first)
    }

    @Test
    fun offsetForLine_returnsLineStartAndClampsBounds() {
        val text = "alpha\nbeta\ngamma"
        assertEquals(0, CodeEditorTextOps.offsetForLine("", 1))
        assertEquals(0, CodeEditorTextOps.offsetForLine("", 5))
        assertEquals(0, CodeEditorTextOps.offsetForLine(text, -2))
        assertEquals(0, CodeEditorTextOps.offsetForLine(text, 1))
        assertEquals(6, CodeEditorTextOps.offsetForLine(text, 2))
        assertEquals(11, CodeEditorTextOps.offsetForLine(text, 3))
        assertEquals(11, CodeEditorTextOps.offsetForLine(text, 99))
    }

    @Test
    fun replaceRange_replacesTargetRangeAndAdvancesCaret() {
        val initial = TextFieldValue("hello world!", TextRange(0))
        val updated = CodeEditorTextOps.replaceRange(initial, 6..10, "Android")
        assertEquals("hello Android!", updated.text)
        assertEquals(TextRange(13), updated.selection)

        val empty = CodeEditorTextOps.replaceRange(TextFieldValue("ab", TextRange(0)), 5..2, "x")
        assertEquals("abx", empty.text)
        assertEquals(TextRange(3), empty.selection)
    }

    @Test
    fun replaceAllOccurrences_replacesCaseInsensitiveNonOverlappingMatches() {
        val initial = TextFieldValue("Foo foo aaaa", TextRange(2))
        val (updated, count) = CodeEditorTextOps.replaceAllOccurrences(initial, "foo", "bar")
        assertEquals(2, count)
        assertEquals("bar bar aaaa", updated.text)
        assertEquals(TextRange(2), updated.selection)

        val (overlapUpdated, overlapCount) = CodeEditorTextOps.replaceAllOccurrences(
            TextFieldValue("aaaa", TextRange(4)),
            "aa",
            "b"
        )
        assertEquals(2, overlapCount)
        assertEquals("bb", overlapUpdated.text)

        val (noChange, zeroCount) = CodeEditorTextOps.replaceAllOccurrences(initial, "", "x")
        assertEquals(0, zeroCount)
        assertEquals(initial, noChange)
    }

    @Test
    fun history_groupsRapidSingleCharDeletionsAndSeparatesInsertAndDelete() {
        var clock = 1_000L
        val history = CodeEditorHistory("hello world").apply { nowProvider = { clock } }

        // Rapid backspace over "world" (within 600ms, non-boundary chars)
        history.record(TextFieldValue("hello worl", TextRange(10)))
        clock += 100L
        history.record(TextFieldValue("hello wor", TextRange(9)))
        clock += 100L
        history.record(TextFieldValue("hello wo", TextRange(8)))
        clock += 100L
        history.record(TextFieldValue("hello w", TextRange(7)))
        clock += 100L
        history.record(TextFieldValue("hello ", TextRange(6)))

        // Deleting the space is a boundary char -> new snapshot
        clock += 100L
        history.record(TextFieldValue("hello", TextRange(5)))

        // Immediately typing '!' after deletion must not merge into the deletion snapshot
        clock += 100L
        history.record(TextFieldValue("hello!", TextRange(6)))

        assertEquals("hello", history.undo(TextFieldValue("hello!"))?.text)
        assertEquals("hello ", history.undo(TextFieldValue("hello"))?.text)
        assertEquals("hello world", history.undo(TextFieldValue("hello "))?.text)
        assertFalse(history.canUndo)
    }

    @Test
    fun shouldUseVirtualizedRenderer_detectsCharLineLengthAndLineCountBudgets() {
        val smallClean = "fun main() {\n    println(\"hi\")\n}\n"
        assertFalse(CodeEditorTextOps.shouldUseVirtualizedRenderer(smallClean))

        // Long minified single line (above 300 chars even under 8KB total)
        val minifiedSmall = "var a=" + "x".repeat(350) + ";"
        assertTrue(CodeEditorTextOps.shouldUseVirtualizedRenderer(minifiedSmall))

        // Many short lines (above 250 lines)
        val manyLines = buildString {
            repeat(251) { idx -> append("val x$idx = $idx\n") }
        }
        assertTrue(CodeEditorTextOps.shouldUseVirtualizedRenderer(manyLines))

        // Above 8000 total chars across moderate lines (like react.js)
        val mediumBundle = buildString {
            repeat(40) { append("function f() { return ${"a".repeat(205)}; }\n") }
        }
        assertTrue(mediumBundle.length > 8_000)
        assertTrue(CodeEditorTextOps.shouldUseVirtualizedRenderer(mediumBundle))
    }

    @Test
    fun buildDisplaySegments_handlesEmptyCrlfAndLongMinifiedLines() {
        val emptySegments = CodeEditorTextOps.buildDisplaySegments("", maxSegmentChars = 200)
        assertEquals(1, emptySegments.size)
        assertEquals(CodeDisplaySegment(0, 1, false, 0, 0), emptySegments[0])

        val crlfText = "alpha\r\nbeta\r\n"
        val crlfSegments = CodeEditorTextOps.buildDisplaySegments(crlfText, maxSegmentChars = 64)
        assertEquals(3, crlfSegments.size)
        assertEquals("alpha", crlfText.substring(crlfSegments[0].startOffset, crlfSegments[0].endOffset))
        assertFalse(crlfSegments[0].isContinuation)
        assertEquals("beta", crlfText.substring(crlfSegments[1].startOffset, crlfSegments[1].endOffset))
        assertEquals(13, crlfSegments[2].startOffset)
        assertEquals(13, crlfSegments[2].endOffset)
        assertEquals(3, crlfSegments[2].oneBasedLine)

        val longLine = "0123456789".repeat(10) // 100 chars
        val wrapped = CodeEditorTextOps.buildDisplaySegments(longLine, maxSegmentChars = 32)
        assertEquals(4, wrapped.size)
        assertFalse(wrapped[0].isContinuation)
        assertEquals(0, wrapped[0].startOffset)
        assertEquals(32, wrapped[0].endOffset)
        assertTrue(wrapped[1].isContinuation)
        assertEquals(32, wrapped[1].startOffset)
        assertEquals(64, wrapped[1].endOffset)
        assertEquals(1, wrapped[3].oneBasedLine)
        assertEquals(96, wrapped[3].startOffset)
        assertEquals(100, wrapped[3].endOffset)
    }

    @Test
    fun findSegmentIndexForOffset_binarySearchesLinesAndContinuationSegments() {
        val text = "${"a".repeat(80)}\nshort\n${"b".repeat(45)}"
        val segments = CodeEditorTextOps.buildDisplaySegments(text, maxSegmentChars = 32)
        // Line 1 (0..80) -> 3 segments: 0..32 (idx 0), 32..64 (idx 1), 64..80 (idx 2)
        // Line 2 (81..86) -> idx 3
        // Line 3 (87..132) -> idx 4 (87..119), idx 5 (119..132)
        assertEquals(6, segments.size)
        assertEquals(0, CodeEditorTextOps.findSegmentIndexForOffset(segments, 0))
        assertEquals(1, CodeEditorTextOps.findSegmentIndexForOffset(segments, 32))
        assertEquals(2, CodeEditorTextOps.findSegmentIndexForOffset(segments, 79))
        assertEquals(3, CodeEditorTextOps.findSegmentIndexForOffset(segments, 81))
        assertEquals(3, CodeEditorTextOps.findSegmentIndexForOffset(segments, 86))
        assertEquals(4, CodeEditorTextOps.findSegmentIndexForOffset(segments, 87))
        assertEquals(5, CodeEditorTextOps.findSegmentIndexForOffset(segments, 119))
        assertEquals(5, CodeEditorTextOps.findSegmentIndexForOffset(segments, 999))
    }

    // ---- CodeEditorTextOps.findMatchRanges (matchCase / wholeWord / useRegex) ----

    @Test
    fun findMatchRanges_respectsMatchCaseAndWholeWord() {
        val text = "Foo foo foobar _foo foo_bar"

        val caseSensitive = CodeEditorTextOps.findMatchRanges(text, "Foo", matchCase = true)
        assertEquals(listOf(0..2), caseSensitive)

        val wholeWordCaseInsensitive = CodeEditorTextOps.findMatchRanges(text, "foo", wholeWord = true)
        assertEquals(listOf(0..2, 4..6), wholeWordCaseInsensitive)

        val wholeWordCaseSensitive = CodeEditorTextOps.findMatchRanges(
            text,
            "foo",
            matchCase = true,
            wholeWord = true
        )
        assertEquals(listOf(4..6), wholeWordCaseSensitive)
    }

    @Test
    fun findMatchRanges_supportsRegexWholeWordAndHandlesInvalidOrZeroLengthRegexSafely() {
        val text = "item1 item22 myitem1"

        val regexMatches = CodeEditorTextOps.findMatchRanges(
            text,
            "item\\d+",
            matchCase = true,
            wholeWord = false,
            useRegex = true
        )
        assertEquals(listOf(0..4, 6..11, 15..19), regexMatches)

        val regexWholeWord = CodeEditorTextOps.findMatchRanges(
            text,
            "item\\d+",
            matchCase = true,
            wholeWord = true,
            useRegex = true
        )
        assertEquals(listOf(0..4, 6..11), regexWholeWord)

        // Invalid regex must safely return empty list without throwing
        assertTrue(
            CodeEditorTextOps.findMatchRanges(text, "(unclosed[", useRegex = true).isEmpty()
        )

        // Zero-length regex match must terminate without infinite loop
        val zeroLenMatches = CodeEditorTextOps.findMatchRanges("ab", "a*", useRegex = true)
        assertEquals(listOf(0..0), zeroLenMatches)
    }

    // ---- CodeEditorTextOps.replaceAllOccurrences (matchCase / wholeWord / useRegex) ----

    @Test
    fun replaceAllOccurrences_respectsMatchCaseWholeWordAndUseRegex() {
        val text = "Foo foo foobar val1 val22"

        val (caseRes, caseCount) = CodeEditorTextOps.replaceAllOccurrences(
            value = TextFieldValue(text, TextRange(0)),
            query = "foo",
            replacement = "baz",
            matchCase = true
        )
        assertEquals(2, caseCount)
        assertEquals("Foo baz bazbar val1 val22", caseRes.text)

        val (wordRes, wordCount) = CodeEditorTextOps.replaceAllOccurrences(
            value = TextFieldValue(text, TextRange(0)),
            query = "foo",
            replacement = "baz",
            matchCase = false,
            wholeWord = true
        )
        assertEquals(2, wordCount)
        assertEquals("baz baz foobar val1 val22", wordRes.text)

        val (regexRes, regexCount) = CodeEditorTextOps.replaceAllOccurrences(
            value = TextFieldValue(text, TextRange(0)),
            query = "val\\d+",
            replacement = "num",
            useRegex = true
        )
        assertEquals(2, regexCount)
        assertEquals("Foo foo foobar num num", regexRes.text)
    }

    // ---- CodeEditorTextOps.applySmartInputTransform ----

    @Test
    fun applySmartInputTransform_autoIndentsOnNewlineAndExpandsBracePair() {
        // Basic indentation preservation
        val prevBasic = TextFieldValue("  val x = 1", TextRange(11))
        val enterBasic = TextFieldValue("  val x = 1\n", TextRange(12))
        val resBasic = CodeEditorTextOps.applySmartInputTransform(prevBasic, enterBasic)
        assertEquals("  val x = 1\n  ", resBasic.text)
        assertEquals(TextRange(14), resBasic.selection)

        // Extra indent after opening brace
        val prevOpen = TextFieldValue("  fun test() {", TextRange(14))
        val enterOpen = TextFieldValue("  fun test() {\n", TextRange(15))
        val resOpen = CodeEditorTextOps.applySmartInputTransform(prevOpen, enterOpen)
        assertEquals("  fun test() {\n    ", resOpen.text)
        assertEquals(TextRange(19), resOpen.selection)

        // {|} brace expansion on Enter between { and }
        val prevBraces = TextFieldValue("  {}", TextRange(3))
        val enterBraces = TextFieldValue("  {\n}", TextRange(4))
        val resBraces = CodeEditorTextOps.applySmartInputTransform(prevBraces, enterBraces)
        assertEquals("  {\n    \n  }", resBraces.text)
        assertEquals(TextRange(8), resBraces.selection)
    }

    @Test
    fun applySmartInputTransform_autoPairsSkipsClosersAndSmartBackspaces() {
        // Auto-pair '('
        val prevParen = TextFieldValue("fn", TextRange(2))
        val typedParen = TextFieldValue("fn(", TextRange(3))
        val paired = CodeEditorTextOps.applySmartInputTransform(prevParen, typedParen)
        assertEquals("fn()", paired.text)
        assertEquals(TextRange(3), paired.selection)

        // Skip-over closing ')'
        val skipped = CodeEditorTextOps.applySmartInputTransform(
            paired,
            TextFieldValue("fn())", TextRange(4))
        )
        assertEquals("fn()", skipped.text)
        assertEquals(TextRange(4), skipped.selection)

        // Smart backspace on empty pair
        val afterBackspace = CodeEditorTextOps.applySmartInputTransform(
            paired,
            TextFieldValue("fn)", TextRange(2))
        )
        assertEquals("fn", afterBackspace.text)
        assertEquals(TextRange(2), afterBackspace.selection)

        // Opening quote auto-pairs, while closing quote or apostrophe in word does not double
        val openQuote = CodeEditorTextOps.applySmartInputTransform(
            TextFieldValue("val s = ", TextRange(8)),
            TextFieldValue("val s = \"", TextRange(9))
        )
        assertEquals("val s = \"\"", openQuote.text)
        assertEquals(TextRange(9), openQuote.selection)

        val closingQuote = CodeEditorTextOps.applySmartInputTransform(
            TextFieldValue("\"hello", TextRange(6)),
            TextFieldValue("\"hello\"", TextRange(7))
        )
        assertEquals("\"hello\"", closingQuote.text)
        assertEquals(TextRange(7), closingQuote.selection)
    }

    @Test
    fun applySmartInputTransform_bypassesAllTransformsDuringImeComposition() {
        val prev = TextFieldValue("fun a() {", TextRange(9))
        val composing = TextFieldValue(
            text = "fun a() {\n",
            selection = TextRange(10),
            composition = TextRange(9, 10)
        )
        val result = CodeEditorTextOps.applySmartInputTransform(prev, composing)
        assertEquals(composing, result)
    }

    // ---- CodeEditorTextOps.findMatchingBracketPair ----

    @Test
    fun findMatchingBracketPair_matchesNestedAndAdjacentBrackets() {
        val code = "fun f(a: List<Int>) { return (a[0]) }"
        // Cursor right after outer ')' at index 19 (18 is ')')
        assertEquals(5 to 18, CodeEditorTextOps.findMatchingBracketPair(code, 19))
        // Cursor right before '{' at index 20
        assertEquals(20 to 36, CodeEditorTextOps.findMatchingBracketPair(code, 20))
        // Cursor right after inner ']' at index 34 (33 is ']')
        assertEquals(31 to 33, CodeEditorTextOps.findMatchingBracketPair(code, 34))

        assertNull(CodeEditorTextOps.findMatchingBracketPair("(unclosed", 1))
        assertNull(CodeEditorTextOps.findMatchingBracketPair("", 0))
    }

    // ---- CodeEditorTextOps.toggleLineComment ----

    @Test
    fun toggleLineComment_commentsAndUncommentsSingleAndMultiLine() {
        val single = TextFieldValue("  val x = 1", TextRange(6))
        val commentedSingle = CodeEditorTextOps.toggleLineComment(single, "//")
        assertEquals("  // val x = 1", commentedSingle.text)
        assertEquals(TextRange(9), commentedSingle.selection)

        val uncommentedSingle = CodeEditorTextOps.toggleLineComment(commentedSingle, "//")
        assertEquals("  val x = 1", uncommentedSingle.text)
        assertEquals(TextRange(6), uncommentedSingle.selection)

        val multi = TextFieldValue("  val a = 1\n  val b = 2\n  val c = 3", TextRange(2, 20))
        val commentedMulti = CodeEditorTextOps.toggleLineComment(multi, "//")
        assertEquals("  // val a = 1\n  // val b = 2\n  val c = 3", commentedMulti.text)

        val uncommentedMulti = CodeEditorTextOps.toggleLineComment(commentedMulti, "//")
        assertEquals("  val a = 1\n  val b = 2\n  val c = 3", uncommentedMulti.text)

        // Preserves CRLF
        val crlf = TextFieldValue("a\r\nb", TextRange(0, 4))
        val commentedCrlf = CodeEditorTextOps.toggleLineComment(crlf, "#")
        assertEquals("# a\r\n# b", commentedCrlf.text)
        assertEquals("a\r\nb", CodeEditorTextOps.toggleLineComment(commentedCrlf, "#").text)
    }

    // ---- CodeEditorTextOps.moveCursorHorizontal / detectLineEnding / convertLineEnding ----

    @Test
    fun moveCursorHorizontal_clampsBoundsAndCollapsesSelection() {
        val collapsed = TextFieldValue("abcd", TextRange(2))
        assertEquals(TextRange(1), CodeEditorTextOps.moveCursorHorizontal(collapsed, -1).selection)
        assertEquals(TextRange(3), CodeEditorTextOps.moveCursorHorizontal(collapsed, 1).selection)
        assertEquals(TextRange(0), CodeEditorTextOps.moveCursorHorizontal(collapsed, -10).selection)
        assertEquals(TextRange(4), CodeEditorTextOps.moveCursorHorizontal(collapsed, 10).selection)

        val selected = TextFieldValue("abcd", TextRange(1, 3))
        assertEquals(TextRange(1), CodeEditorTextOps.moveCursorHorizontal(selected, -1).selection)
        assertEquals(TextRange(3), CodeEditorTextOps.moveCursorHorizontal(selected, 1).selection)
    }

    @Test
    fun detectAndConvertLineEnding_handlesLfCrlfAndMixedInputs() {
        assertEquals("LF", CodeEditorTextOps.detectLineEnding("a\nb\nc"))
        assertEquals("CRLF", CodeEditorTextOps.detectLineEnding("a\r\nb\r\nc"))

        assertEquals("a\r\nb\r\nc", CodeEditorTextOps.convertLineEnding("a\nb\nc", targetCrlf = true))
        assertEquals("a\r\nb\r\nc", CodeEditorTextOps.convertLineEnding("a\r\nb\nc", targetCrlf = true))
        assertEquals("a\nb\nc", CodeEditorTextOps.convertLineEnding("a\r\nb\r\nc", targetCrlf = false))
    }
}
