package com.androidworkspace.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemotePtyFidelityTest {
    private val footer = listOf("─".repeat(60), "> ", "? for shortcuts")

    private fun parse(vararg body: String) = RemotePtyTranscriptParser.parseTurn(
        lines = listOf("> q") + body + footer,
        baselineLineCount = 0,
        lastUserPromptFirstLine = "q"
    )

    private fun screen(input: String): List<String> =
        VtScreenBuffer(rows = 10, cols = 60).apply { feed(input) }.snapshotLines()

    @Test
    fun bareLineFeedKeepsColumn() {
        assertEquals(listOf("Hello", "     World"), screen("Hello\nWorld"))
    }

    @Test
    fun backTabAndColumnSequencesMoveCursor() {
        assertEquals(listOf("abcdefghXXklmnopqrst"), screen("abcdefghijklmnopqrst\u001B[2ZXX"))
        assertEquals(listOf("abXdef"), screen("abcdef\u001B[3`X"))
    }

    @Test
    fun proseStartingWithToolVerbSurvives() {
        assertEquals(
            "Read the file first, then edit it.\nThis explains why.",
            parse("● Read the file first, then edit it.", "  This explains why.").assistantText
        )
    }

    @Test
    fun replyMentioningKeyHintsSurvivesAndFinishes() {
        val result = parse("  Press esc to cancel the job.", "  Cycle modes with shift+tab")
        assertEquals("Press esc to cancel the job.\nCycle modes with shift+tab", result.assistantText)
        assertTrue(result.isPromptIdle)
    }

    @Test
    fun boxDiagramAtEndOfReplyIsKeptAndFenced() {
        assertEquals(
            "Layout:\n\n```\n┌────┐\n│ DB │\n└────┘\n```",
            parse("  Layout:", "", "  ┌────┐", "  │ DB │", "  └────┘").assistantText
        )
    }

    @Test
    fun indentedCodeIsFencedAcrossBlankLines() {
        assertEquals(
            "Run:\n\n```\ndef f():\n\n    return 1\n```",
            parse("  Run:", "", "    def f():", "", "        return 1").assistantText
        )
    }

    @Test
    fun nestedListIsNotTreatedAsCode() {
        assertEquals(
            "- one\n\n  note (see below)",
            parse("  - one", "", "    note (see below)").assistantText
        )
    }

    @Test
    fun hardWrappedProseIsJoined() {
        val first = "word ".repeat(26).trim() // 129 chars
        assertEquals("$first continued", parse("  $first", "  continued").assistantText)
    }

    @Test
    fun transcriptReplacesScreenTextOnlyWhenWordsMatch() {
        val markdown = "## Setup\n\nRun `npm install` and **then** start it."
        val screenText = "Setup\n\nRun npm install and then start it."
        assertEquals(markdown, TranscriptTextMatcher.match(screenText, listOf("Older answer about cats.", markdown)))
        assertNull(TranscriptTextMatcher.match(screenText, listOf("A completely different reply.")))
    }
}
