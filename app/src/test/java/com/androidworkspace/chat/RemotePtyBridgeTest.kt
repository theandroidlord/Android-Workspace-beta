package com.androidworkspace.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemotePtyBridgeTest {

    @Test
    fun vtScreenBufferResolvesCursorMovesAndLineClears() {
        val buffer = VtScreenBuffer(rows = 10, cols = 40)
        buffer.feed("\u001B[32m⠋ Thinking...\u001B[0m\r\n")
        buffer.feed("\u001B[1A\u001B[2KHere is the answer!\r\n")
        buffer.feed("> \r\n")
        buffer.feed("? for shortcuts")

        val lines = buffer.snapshotLines()
        assertEquals(
            listOf(
                "Here is the answer!",
                ">",
                "? for shortcuts"
            ),
            lines
        )
    }

    @Test
    fun parserExtractsAssistantResponseAndDetectsIdle() {
        val lines = listOf(
            "╭──────────────────────────────────────╮",
            "│ > Explain remote agents              │",
            "╰──────────────────────────────────────╯",
            "Remote Agents run in Google's cloud VM.",
            "They keep running when your phone sleeps.",
            "────────────────────────────────────────",
            "> ",
            "? for shortcuts",
            "remote · CLI Project · gemini-4-neon"
        )

        val snapshot = RemotePtyTranscriptParser.parseTurn(
            lines = lines,
            baselineLineCount = 0,
            lastUserPromptFirstLine = "Explain remote agents"
        )

        assertTrue(snapshot.isReady)
        assertTrue(snapshot.isPromptIdle)
        assertNull(snapshot.activeStatus)
        assertEquals(
            "Remote Agents run in Google's cloud VM.\nThey keep running when your phone sleeps.",
            snapshot.assistantText
        )
    }

    @Test
    fun parserExtractsSpinnerStatusWhileGenerating() {
        val lines = listOf(
            "> List files in repo",
            "⠹ Exploring workspace...",
            "esc to interrupt"
        )

        val snapshot = RemotePtyTranscriptParser.parseTurn(
            lines = lines,
            baselineLineCount = 0,
            lastUserPromptFirstLine = "List files in repo"
        )

        assertFalse(snapshot.isPromptIdle)
        assertEquals("Exploring workspace...", snapshot.activeStatus)
        assertEquals("", snapshot.assistantText)
    }

    @Test
    fun parserDetectsOnboardingAndFatalErrors() {
        assertEquals(
            RemoteOnboardingAction.ACCEPT_TOS,
            RemotePtyTranscriptParser.detectOnboarding("Terms of Service & Data Use\n[Done]")
        )
        assertEquals(
            RemoteOnboardingAction.CONFIRM_ENTER,
            RemotePtyTranscriptParser.detectOnboarding("Choose your color scheme\nenter Confirm")
        )
        assertNull(
            RemotePtyTranscriptParser.extractFatalError(
                listOf("ERROR: logging before google.Init: I1222 21:03:23.518175       1 server_zerog.go:64] Initialized Android local timezone to Asia/Kolkata")
            )
        )
        assertNull(
            RemotePtyTranscriptParser.extractFatalError(
                listOf("Welcome to the Antigravity CLI. You are currently not signed in.")
            )
        )
        assertEquals(
            "error: --remote-agent does not support --print yet.",
            RemotePtyTranscriptParser.extractFatalError(
                listOf("error: --remote-agent does not support --print yet.")
            )
        )
    }
}
