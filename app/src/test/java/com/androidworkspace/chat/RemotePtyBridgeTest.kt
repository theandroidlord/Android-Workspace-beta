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

    @Test
    fun parserStripsToolExecutionAndExpandChromePreservingSpecs() {
        val lines = listOf(
            "╭────────────────────────────────────────────────────────╮",
            "│ ❯ Tell me the VM specs                                 │",
            "╰────────────────────────────────────────────────────────╯",
            "● Ran (uname -a && cat /etc/os-release | grep PRETTY_NAME &&",
            "  lscpu | grep -E \"Model name|CPU\\(...\") (ctrl+o to expand)",
            "  ⎿ Ubuntu 24.04.5 LTS",
            "  … +12 lines (ctrl+o to expand)",
            "● Here are the specifications of this VM:",
            "• OS: Ubuntu 24.04.5 LTS",
            "• Kernel: Linux 6.18.65 (x86_64)",
            "• CPU: 4 × Intel(R) Xeon(R) CPU @ 2.00GHz",
            "• Memory: 15 GiB RAM (plus 8.0 GiB Swap)",
            "• Disk (/): 98 GiB total (8.1 GiB used, 85 GiB available)",
            "──────────────────────────────────────────────────────────",
            "❯ ",
            "? for shortcuts",
            "remote · CLI Project · gemini-4-neon"
        )

        val snapshot = RemotePtyTranscriptParser.parseTurn(
            lines = lines,
            baselineLineCount = 0,
            lastUserPromptFirstLine = "Tell me the VM specs",
            hasSeenTurnActivity = true
        )

        assertTrue(snapshot.isReady)
        assertTrue(snapshot.isPromptIdle)
        assertEquals(
            """
            Here are the specifications of this VM:
            • OS: Ubuntu 24.04.5 LTS
            • Kernel: Linux 6.18.65 (x86_64)
            • CPU: 4 × Intel(R) Xeon(R) CPU @ 2.00GHz
            • Memory: 15 GiB RAM (plus 8.0 GiB Swap)
            • Disk (/): 98 GiB total (8.1 GiB used, 85 GiB available)
            """.trimIndent(),
            snapshot.assistantText
        )
    }

    @Test
    fun parserIgnoresStalePreTurnScreenBeforePromptEcho() {
        val lines = listOf(
            "Welcome to Antigravity Remote VM",
            "> ",
            "? for shortcuts"
        )

        val snapshot = RemotePtyTranscriptParser.parseTurn(
            lines = lines,
            baselineLineCount = lines.size,
            lastUserPromptFirstLine = "which model is this",
            hasSeenTurnActivity = false
        )

        assertEquals("", snapshot.assistantText)
        assertTrue(snapshot.isReady)
    }

    @Test
    fun vtScreenBufferHandlesCharsetEscapesAndScrollbackEviction() {
        val buffer = VtScreenBuffer(rows = 3, cols = 40, maxScrollback = 2)
        buffer.feed("\u001B(BHello: \u001B[1mWorld\u001B[0m\r\n")
        assertEquals(listOf("Hello: World"), buffer.snapshotLines())

        buffer.feed("Line 2\r\n")
        buffer.feed("Line 3\r\n")
        buffer.feed("Line 4\r\n")
        buffer.feed("Line 5\r\n")
        buffer.feed("Line 6")

        val lines = buffer.snapshotLines()
        assertTrue(buffer.evictedCount() >= 1L)
        assertFalse(lines.any { it.contains("BHello") })
        assertTrue(lines.contains("Line 6"))
    }
}
