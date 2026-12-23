package com.androidworkspace.chat

import com.androidworkspace.runtime.IncrementalUtf8Decoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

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

    @Test
    fun incrementalUtf8DecoderPreservesSplitMultiByteGlyphs() {
        val sample = "╭─⠋ Thinking… 🚀 ⚠️ done─╮"
        val raw = sample.toByteArray(StandardCharsets.UTF_8)
        val decoder = IncrementalUtf8Decoder(chunkCapacity = 16)
        val rebuilt = StringBuilder()

        // Slice at 1-byte and 2-byte offsets to split every 3-byte and 4-byte UTF-8 sequence
        var offset = 0
        var step = 1
        while (offset < raw.size) {
            val len = minOf(step, raw.size - offset)
            rebuilt.append(decoder.decode(raw, offset, len))
            offset += len
            step = if (step == 1) 2 else 1
        }
        rebuilt.append(decoder.finish())

        assertFalse(rebuilt.toString().contains('\uFFFD'))
        assertEquals(sample, rebuilt.toString())
    }

    @Test
    fun vtScreenBufferHandlesOsc8DcsC1AndSyncOutput() {
        val buffer = VtScreenBuffer(rows = 8, cols = 60)
        buffer.feed("\u001B[?2026h")
        assertTrue(buffer.isSyncOutputActive())
        buffer.feed("\u001BP1;2ignored\u001B\\")
        buffer.feed("Open \u001B]8;;https://antigravity.google\u001B\\Docs\u001B]8;;\u001B\\")
        buffer.feed("\r\n\u009B1GReplaced")
        buffer.feed("\u001B[?2026l")

        assertFalse(buffer.isSyncOutputActive())
        assertEquals(listOf("Open Docs", "Replaced"), buffer.snapshotLines())
    }

    @Test
    fun vtScreenBufferRespectsDecstbmScrollRegionsAndAltScreenSaveRestore() {
        val buffer = VtScreenBuffer(rows = 5, cols = 30, maxScrollback = 20)
        // Pin footer on row 5 (1-indexed), scroll only rows 1..3
        buffer.feed("\u001B[5;1HFOOTER")
        buffer.feed("\u001B[1;3r")
        buffer.feed("A1\r\nA2\r\nA3\r\nA4")

        val primary = buffer.snapshotLines()
        assertEquals(listOf("A1", "A2", "A3", "A4", "", "FOOTER"), primary)

        // Enter alt screen, write overlay, exit alt screen -> primary intact
        buffer.feed("\u001B[?1049hALT ONLY")
        assertEquals(listOf("ALT ONLY"), buffer.snapshotLines())

        buffer.feed("\u001B[?1049l")
        assertEquals(primary, buffer.snapshotLines())
    }

    @Test
    fun vtScreenBufferHandlesWideEmojisCombiningMarksAndSoftWrapJoining() {
        val buffer = VtScreenBuffer(rows = 6, cols = 16)
        buffer.feed("⚠️🚀 Hello world from a wrapped line")

        val lines = buffer.snapshotLines()
        assertEquals(1, lines.size)
        assertEquals("⚠️🚀 Hello world from a wrapped line", lines[0])
    }

    @Test
    fun vtScreenBufferRepliesToTerminalQueries() {
        val replies = mutableListOf<String>()
        val buffer = VtScreenBuffer(rows = 10, cols = 40) { replies.add(it) }
        buffer.feed("\u001B[3;5H")
        buffer.feed("\u001B[6n")
        buffer.feed("\u001B[c")
        buffer.feed("\u001B[>c")
        buffer.feed("\u001B[?2026\$p")
        buffer.feed("\u001B]10;?\u0007")

        assertEquals(
            listOf(
                "\u001B[3;5R",
                "\u001B[?62;22c",
                "\u001B[>0;0;0c",
                "\u001B[?2026;2\$y",
                "\u001B]10;rgb:ffff/ffff/ffff\u0007"
            ),
            replies
        )
    }

    @Test
    fun parserHandlesConsecutiveIdenticalPromptsWithoutLeakingPreviousTurn() {
        val turn1Screen = listOf(
            "│ ❯ hello │",
            "● First answer",
            "────────────────────────",
            "│ ❯                    │",
            "? for shortcuts",
            "remote · CLI Project · gemini-4-neon"
        )
        val baseline = RemotePtyTranscriptParser.computeBaselineLineCount(turn1Screen)
        assertEquals(2, baseline)

        // Turn 2 sent identical prompt "hello" and spinner started before prompt echoed
        val turn2Spinning = listOf(
            "│ ❯ hello │",
            "● First answer",
            "⠹ Thinking...",
            "esc to interrupt"
        )
        val spinningSnapshot = RemotePtyTranscriptParser.parseTurn(
            lines = turn2Spinning,
            baselineLineCount = baseline,
            lastUserPromptFirstLine = "hello",
            hasSeenTurnActivity = false
        )
        assertEquals("Thinking...", spinningSnapshot.activeStatus)
        assertEquals("", spinningSnapshot.assistantText)
        assertFalse(spinningSnapshot.isPromptIdle)

        // Turn 2 echoed and responded
        val turn2Complete = listOf(
            "│ ❯ hello │",
            "● First answer",
            "│ ❯ hello │",
            "● Second answer",
            "────────────────────────",
            "│ ❯                    │",
            "? for shortcuts",
            "remote · CLI Project · gemini-4-neon"
        )
        val completeSnapshot = RemotePtyTranscriptParser.parseTurn(
            lines = turn2Complete,
            baselineLineCount = baseline,
            lastUserPromptFirstLine = "hello",
            hasSeenTurnActivity = true
        )
        assertEquals("Second answer", completeSnapshot.assistantText)
        assertTrue(completeSnapshot.isPromptIdle)
    }

    @Test
    fun parserPreservesBlockquotesCodeBlocksAndConvertsGlamourTables() {
        val lines = listOf(
            "│ ❯ Show summary │",
            "  ● Summary:",
            "  > Important: keep this blockquote intact",
            "  Read(config.json) returned true.",
            "  Col A │ Col B",
            "  ──────┼──────",
            "  Val 1 │ Val 2",
            "  ```txt",
            "  a │ b",
            "  > inside fence",
            "  ```",
            "────────────────────────────────────────",
            "│ ❯                                    │",
            "? for shortcuts",
            "remote · CLI Project · gemini-4-neon"
        )

        val snapshot = RemotePtyTranscriptParser.parseTurn(
            lines = lines,
            baselineLineCount = 0,
            lastUserPromptFirstLine = "Show summary",
            hasSeenTurnActivity = true
        )

        assertTrue(snapshot.isPromptIdle)
        assertEquals(
            """
            Summary:
            > Important: keep this blockquote intact
            Read(config.json) returned true.
            Col A | Col B
            | --- | --- |
            Val 1 | Val 2
            ```txt
            a │ b
            > inside fence
            ```
            """.trimIndent(),
            snapshot.assistantText
        )
    }

    @Test
    fun parserStripsWrappedToolCallsWithoutDeletingEarlierProse() {
        val lines = listOf(
            "❯ run check",
            "● Checking repository state:",
            "● Ran (echo 1 &&",
            "  echo 2) (ctrl+o to expand)",
            "  ⎿ 1",
            "  … +3 lines (ctrl+o to expand)",
            "● All checks passed.",
            "? for shortcuts"
        )

        val snapshot = RemotePtyTranscriptParser.parseTurn(
            lines = lines,
            baselineLineCount = 0,
            lastUserPromptFirstLine = "run check",
            hasSeenTurnActivity = true
        )

        assertEquals(
            "Checking repository state:\nAll checks passed.",
            snapshot.assistantText
        )
    }

    @Test
    fun parserIgnoresPartialUnboxedPromptEchoOnFirstTurnAndWhileSpinning() {
        val unsubmittedLines = listOf(
            "> hello ho",
            "? for shortcuts",
            "remote · CLI Project · gemini-4-neon"
        )
        val unsubmitted = RemotePtyTranscriptParser.parseTurn(
            lines = unsubmittedLines,
            baselineLineCount = 0,
            lastUserPromptFirstLine = "hello how are",
            hasSeenTurnActivity = false
        )
        assertEquals("", unsubmitted.assistantText)
        assertNull(unsubmitted.activeStatus)

        val spinningLines = listOf(
            "❯ hello ho█",
            "⠋ Thinking...",
            "esc to interrupt"
        )
        val spinning = RemotePtyTranscriptParser.parseTurn(
            lines = spinningLines,
            baselineLineCount = 0,
            lastUserPromptFirstLine = "hello how are",
            hasSeenTurnActivity = false
        )
        assertEquals("", spinning.assistantText)
        assertEquals("Thinking...", spinning.activeStatus)
        assertFalse(spinning.isPromptIdle)
    }

    @Test
    fun parserStripsMultilineBoxedPartialPromptEchoWithoutDroppingDiagrams() {
        val boxedPromptLines = listOf(
            "╭──────────────────────────────╮",
            "│ ❯ hello ho                   │",
            "│                              │",
            "╰──────────────────────────────╯",
            "⠋ Thinking...",
            "esc to interrupt"
        )
        val boxedSpinning = RemotePtyTranscriptParser.parseTurn(
            lines = boxedPromptLines,
            baselineLineCount = 0,
            lastUserPromptFirstLine = "hello how are",
            hasSeenTurnActivity = false
        )
        assertEquals("", boxedSpinning.assistantText)
        assertEquals("Thinking...", boxedSpinning.activeStatus)

        val idleBoxedLines = listOf(
            "● Previous answer",
            "╭──────────────────────────────╮",
            "│ ❯ hello ho                   │",
            "│                              │",
            "╰──────────────────────────────╯",
            "? for shortcuts",
            "remote · CLI Project · gemini-4-neon"
        )
        assertEquals(1, RemotePtyTranscriptParser.computeBaselineLineCount(idleBoxedLines))

        val roundedDiagramLines = listOf(
            "● Diagram:",
            "╭────╮",
            "│ DB │",
            "╰────╯",
            "? for shortcuts"
        )
        assertEquals(4, RemotePtyTranscriptParser.computeBaselineLineCount(roundedDiagramLines))
    }

    @Test
    fun parserPreservesBlockquoteMatchingPromptAfterPromptMarkerIsFound() {
        val lines = listOf(
            "│ ❯ hello how are │",
            "● Reply:",
            "> hello ho",
            "────────────────────────────────────────",
            "│ ❯                                    │",
            "? for shortcuts"
        )
        val snapshot = RemotePtyTranscriptParser.parseTurn(
            lines = lines,
            baselineLineCount = 0,
            lastUserPromptFirstLine = "hello how are",
            hasSeenTurnActivity = true
        )
        assertEquals("Reply:\n> hello ho", snapshot.assistantText)
        assertTrue(snapshot.isPromptIdle)
    }
}
