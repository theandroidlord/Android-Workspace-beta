package com.androidworkspace.service

import com.androidworkspace.model.ChatMessage
import com.androidworkspace.model.TokenUsage
import com.androidworkspace.model.ToolCall
import com.androidworkspace.model.clusterAdjacentTools
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ConversationManagerTest {

    @Test
    fun testCleanUserPromptStandardAntigravityFormat() {
        val raw = """
            <USER_REQUEST>
            hi
            </USER_REQUEST>
            <ADDITIONAL_METADATA>
            The current local time is: 2026-11-16T06:41:58Z.
            </ADDITIONAL_METADATA>
            <USER_SETTINGS_CHANGE>
            The user changed setting `Model Selection` from None to Gemini 3.8 Flash (Medium). No need to comment on this change if the user doesn't ask about it.
            </USER_SETTINGS_CHANGE>
        """.trimIndent()

        val cleaned = ConversationManager.cleanUserPrompt(raw)
        assertEquals("hi", cleaned)
    }

    @Test
    fun testCleanUserPromptMultilineContent() {
        val raw = """
            <USER_REQUEST>
            Line 1 of request.
            Line 2 of request.
            Line 3 of request.
            </USER_REQUEST>
            <ADDITIONAL_METADATA>
            The current local time is: 2026-11-16T06:41:58Z.
            </ADDITIONAL_METADATA>
        """.trimIndent()

        val cleaned = ConversationManager.cleanUserPrompt(raw)
        assertEquals("Line 1 of request.\nLine 2 of request.\nLine 3 of request.", cleaned)
    }

    @Test
    fun testCleanUserPromptWithoutMetadataTags() {
        val raw = "Hello Antigravity, please help me build this feature."
        val cleaned = ConversationManager.cleanUserPrompt(raw)
        assertEquals(raw, cleaned)
    }

    @Test
    fun testCleanUserPromptMalformedOrMissingAngleBrackets() {
        val raw = """
            USER_REQUEST>
            fix the login issue
            USER_REQUEST>
            <ADDITIONAL_METADATA>
            The current local time is: 2026-11-16T06:41:58Z.
            ADDITIONAL_METADATA>
        """.trimIndent()

        val cleaned = ConversationManager.cleanUserPrompt(raw)
        assertEquals("fix the login issue", cleaned)
    }

    @Test
    fun testCleanUserPromptEmptyAndWhitespace() {
        assertEquals("", ConversationManager.cleanUserPrompt(""))
        assertEquals("", ConversationManager.cleanUserPrompt("   \n\t  "))
    }

    @Test
    fun testCleanUserPromptStripsVoiceInstructionsAndExtractsLatestTalkerUserLine() {
        val raw = """
            <voice_instructions>
            With <talker_agent_context>, a live voice handles casual chat, sends tasks here, and speaks your reply.
            </voice_instructions>
            <talker_agent_context>
            [2026-12-03T04:12:01-08:00] user: "Hi, how are you doing?"
            [2026-12-03T04:12:02-08:00] talker: "I'm doing well, thanks for asking!"
            [2026-12-03T04:12:13-08:00] user: "Can you check when will the anti-gravity will allow the argon or neon usage on ProTile?"
            [2026-12-03T04:12:23-08:00] talker: "I'll look into the ProTile specifications"
            </talker_agent_context>
        """.trimIndent()

        val cleaned = ConversationManager.cleanUserPrompt(raw)
        assertEquals(
            "Can you check when will the anti-gravity will allow the argon or neon usage on ProTile?",
            cleaned
        )
    }

    @Test
    fun testCleanUserPromptUnwrapsUserRequestContainingVoiceInstructionsAndTalkerContext() {
        val raw = """
            <USER_REQUEST>
            <voice_instructions>
            With <talker_agent_context>, a live voice handles casual chat, sends tasks here, and speaks your reply.
            </voice_instructions>
            <talker_agent_context>
            [2026-12-03T20:27:37-08:00] user: "Hello."
            [2026-12-03T20:27:38-08:00] talker: "Hello there, I'm here if you need any assistance today."
            [2026-12-03T20:28:06-08:00] user: "Can you"
            [2026-12-03T20:28:08-08:00] talker: "I'll search for the latest schedule"
            </talker_agent_context>
            </USER_REQUEST>
            <ADDITIONAL_METADATA>
            The current local time is: 2026-12-04T10:53:28Z.
            </ADDITIONAL_METADATA>
        """.trimIndent()

        val cleaned = ConversationManager.cleanUserPrompt(raw)
        assertEquals("Can you", cleaned)
    }

    @Test
    fun testLoadConversationsFromDirFiltersSubagentsAndSwarmWorkersWhilePreservingMainChats() {
        val brainDir = Files.createTempDirectory("brain_test").toFile()
        try {
            fun writeTranscript(convId: String, lines: List<String>) {
                val logsDir = File(brainDir, "$convId/.system_generated/logs")
                logsDir.mkdirs()
                File(logsDir, "transcript.jsonl").writeText(lines.joinToString("\n"))
            }

            // 1. Main conversation with DB summary title
            writeTranscript(
                "main-conv-1",
                listOf(
                    """{"type":"USER_INPUT","content":"<USER_REQUEST>Fix voice mode</USER_REQUEST>"}""",
                    """{"type":"PLANNER_RESPONSE","content":"Done"}"""
                )
            )

            // 2. Brand-new main conversation not yet in DB summaries (must be preserved!)
            writeTranscript(
                "brand-new-main-2",
                listOf(
                    """{"type":"USER_INPUT","content":"<USER_REQUEST>New unindexed chat</USER_REQUEST>"}"""
                )
            )

            // 3. Subagent conversation marked in DB (even though it starts with USER_INPUT)
            writeTranscript(
                "subagent-db-3",
                listOf(
                    """{"type":"USER_INPUT","content":"Investigate timer bug"}"""
                )
            )

            // 4. Swarm worker listed in main-conv-1's swarm/members.json (not yet in DB)
            writeTranscript(
                "swarm-worker-4",
                listOf(
                    """{"type":"USER_INPUT","content":"Audit ViewModels"}"""
                )
            )
            val swarmDir = File(brainDir, "main-conv-1/.system_generated/swarm")
            swarmDir.mkdirs()
            File(swarmDir, "members.json").writeText(
                """
                {
                  "members": {
                    "coordinator": { "conversation_id": "main-conv-1", "role": "coordinator" },
                    "auditor-1": { "conversation_id": "swarm-worker-4", "role": "worker" }
                  }
                }
                """.trimIndent()
            )

            // 5. System-initiated subagent/workflow transcript starting with SYSTEM_MESSAGE
            writeTranscript(
                "system-subagent-5",
                listOf(
                    """{"type":"SYSTEM_MESSAGE","content":"Subagent bootstrap"}""",
                    """{"type":"USER_INPUT","content":"Internal task"}"""
                )
            )

            val summaries = mapOf(
                "main-conv-1" to ConversationSummaryMeta(
                    title = "Voice Mode Investigation",
                    agentName = "",
                    parentConversationId = "",
                    nestingDepth = 0
                ),
                "subagent-db-3" to ConversationSummaryMeta(
                    title = "Timer Investigator",
                    agentName = "research",
                    parentConversationId = "main-conv-1",
                    nestingDepth = 1
                )
            )

            val result = ConversationManager.loadConversationsFromDir(
                brainDir = brainDir,
                summaries = summaries,
                relativeTimeFormatter = { "just now" }
            )

            assertEquals(listOf("main-conv-1", "brand-new-main-2").sorted(), result.map { it.id }.sorted())
            val mainItem = result.first { it.id == "main-conv-1" }
            assertEquals("Voice Mode Investigation", mainItem.title)
            assertEquals(2, mainItem.turnCount)
            val newItem = result.first { it.id == "brand-new-main-2" }
            assertEquals("New unindexed chat", newItem.title)
        } finally {
            brainDir.deleteRecursively()
        }
    }

    @Test
    fun testParseTranscriptMessagesAssignsUniqueIdsWhenStepIndexRepeats() {
        val tempFile = Files.createTempFile("transcript_dup", ".jsonl").toFile()
        try {
            tempFile.writeText(
                listOf(
                    """{"step_index":27,"type":"USER_INPUT","content":"<USER_REQUEST>First</USER_REQUEST>"}""",
                    """{"step_index":27,"type":"PLANNER_RESPONSE","content":"Checking alpha"}""",
                    """{"step_index":27,"type":"PLANNER_RESPONSE","content":"Checking beta","tool_calls":[{"name":"read_file","args":{"Path":"a.kt"}}]}""",
                    """{"step_index":27,"type":"PLANNER_RESPONSE","content":"Finished gamma"}"""
                ).joinToString("\n")
            )

            val parsed = ConversationManager.parseTranscriptMessages(tempFile)
            val ids = parsed.map { it.id }
            assertEquals("Expected all parsed message IDs to be unique, got $ids", ids.size, ids.distinct().size)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun testClusterAdjacentToolsGuaranteesUniqueTimelineIds() {
        val messages = listOf(
            com.androidworkspace.model.ChatMessage.Agent(id = "agent-27", content = "First response"),
            com.androidworkspace.model.ChatMessage.Agent(id = "agent-27", content = "Second response"),
            com.androidworkspace.model.ChatMessage.User(id = "user-1", content = "Hello"),
            com.androidworkspace.model.ChatMessage.User(id = "user-1", content = "Again")
        )

        val timeline = messages.clusterAdjacentTools()
        val ids = timeline.map { it.id }
        assertEquals(4, ids.size)
        assertEquals("Expected all timeline item IDs to be unique, got $ids", ids.size, ids.distinct().size)
    }

    @Test
    fun testIsValidConversationIdRejectsTraversalAndFlagInjection() {
        assertTrue(ConversationManager.isValidConversationId("ses_abc123XYZ"))
        assertTrue(ConversationManager.isValidConversationId("019d2fac-1234-5678-9abc-def012345678"))
        assertTrue(ConversationManager.isValidConversationId("conv_1.2-beta"))
        assertFalse(ConversationManager.isValidConversationId(""))
        assertFalse(ConversationManager.isValidConversationId("   "))
        assertFalse(ConversationManager.isValidConversationId("."))
        assertFalse(ConversationManager.isValidConversationId(".."))
        assertFalse(ConversationManager.isValidConversationId("../secret"))
        assertFalse(ConversationManager.isValidConversationId("a/b"))
        assertFalse(ConversationManager.isValidConversationId("a\\b"))
        assertFalse(ConversationManager.isValidConversationId("--session"))
        assertFalse(ConversationManager.isValidConversationId("-flag"))
        assertFalse(ConversationManager.isValidConversationId("id with space"))
        assertFalse(ConversationManager.isValidConversationId("id\u0000null"))
        assertFalse(ConversationManager.isValidConversationId("foo..bar"))
    }

    @Test
    fun testExternalTranscriptSaveListLoadAndMetadataPreservation() {
        val rootDir = Files.createTempDirectory("ext_hist_test").toFile()
        try {
            val openCodeMsgs = listOf(
                ChatMessage.User(id = "u1", timestamp = 1000L, content = "Explain PRoot networking"),
                ChatMessage.Tool(
                    id = "t1",
                    timestamp = 1500L,
                    toolCall = ToolCall(
                        stepIndex = 1,
                        toolName = "bash",
                        parametersJson = """{"command":"ip addr"}""",
                        output = "lo: 127.0.0.1",
                        isExecuting = false,
                        durationSeconds = 0.4,
                        isError = false
                    )
                ),
                ChatMessage.Agent(
                    id = "a1",
                    timestamp = 2000L,
                    content = "PRoot shares the host network namespace.",
                    isStreaming = false,
                    durationSeconds = 1.2,
                    usage = TokenUsage(inputTokens = 100, outputTokens = 50, thinkingTokens = 10, totalTokens = 160),
                    modelTier = "opencode/big-pickle",
                    thinking = "Check network bindings"
                )
            )

            assertTrue(
                ConversationManager.saveExternalTranscript(
                    rootDir = rootDir,
                    engine = EngineType.OPENCODE,
                    conversationId = "ses_test_001",
                    messages = openCodeMsgs,
                    model = "opencode/big-pickle",
                    nowMs = 5000L
                )
            )

            val list = ConversationManager.loadExternalConversationsFromDir(
                rootDir = rootDir,
                engine = EngineType.OPENCODE,
                relativeTimeFormatter = { "2m ago" }
            )
            assertEquals(1, list.size)
            assertEquals("ses_test_001", list[0].id)
            assertEquals(EngineType.OPENCODE, list[0].engine)
            assertEquals("Explain PRoot networking", list[0].title)
            assertEquals(2, list[0].turnCount)
            assertEquals("2m ago", list[0].relativeTime)

            val loaded = ConversationManager.parseExternalTranscriptMessages(File(list[0].transcriptPath))
            assertEquals(3, loaded.size)
            assertEquals("Explain PRoot networking", (loaded[0] as ChatMessage.User).content)
            val loadedTool = loaded[1] as ChatMessage.Tool
            assertEquals("bash", loadedTool.toolCall.toolName)
            assertEquals("lo: 127.0.0.1", loadedTool.toolCall.output)
            assertFalse(loadedTool.toolCall.isExecuting)
            val loadedAgent = loaded[2] as ChatMessage.Agent
            assertEquals("PRoot shares the host network namespace.", loadedAgent.content)
            assertEquals("Check network bindings", loadedAgent.thinking)
            assertEquals(160, loadedAgent.usage?.totalTokens)
            assertEquals("opencode/big-pickle", loadedAgent.modelTier)

            val md = ConversationManager.formatMessagesAsMarkdown("ses_test_001", EngineType.OPENCODE, loaded)
            assertTrue(md.contains("**Engine:** OpenCode"))
            assertTrue(md.contains("Explain PRoot networking"))
            assertTrue(md.contains("PRoot shares the host network namespace."))
        } finally {
            rootDir.deleteRecursively()
        }
    }

    @Test
    fun testCodexRolloutDiscoveryParsingAndDeduplication() {
        val sessionsDir = Files.createTempDirectory("codex_sessions_test").toFile()
        try {
            val threadId = "019d2fac-1234-5678-9abc-def012345678"
            val dayDir = File(sessionsDir, "2026/12/20").apply { mkdirs() }
            val rolloutFile = File(dayDir, "rollout-2026-12-20T10-00-00-$threadId.jsonl")
            rolloutFile.writeText(
                listOf(
                    """{"timestamp":"2026-12-20T10:00:00Z","type":"session_meta","payload":{"id":"$threadId","cwd":"/root"}}""",
                    """{"timestamp":"2026-12-20T10:00:01Z","type":"response_item","payload":{"type":"message","role":"user","content":[{"type":"input_text","text":"<environment_context>android</environment_context>"}]}}""",
                    """{"timestamp":"2026-12-20T10:00:02Z","type":"response_item","payload":{"type":"message","role":"user","content":[{"type":"input_text","text":"Refactor parser"}]}}""",
                    """{"timestamp":"2026-12-20T10:00:02Z","type":"event_msg","payload":{"type":"user_message","message":"Refactor parser"}}""",
                    """{"timestamp":"2026-12-20T10:00:03Z","type":"response_item","payload":{"type":"function_call","name":"shell","call_id":"call_1","arguments":"{\"cmd\":\"ls\"}"}}""",
                    """{"timestamp":"2026-12-20T10:00:04Z","type":"response_item","payload":{"type":"function_call_output","call_id":"call_1","output":"README.md"}}""",
                    """{"timestamp":"2026-12-20T10:00:05Z","type":"response_item","payload":{"type":"message","role":"assistant","content":[{"type":"output_text","text":"Parser refactored."}]}}""",
                    """{"timestamp":"2026-12-20T10:00:05Z","type":"event_msg","payload":{"type":"agent_message","message":"Parser refactored."}}"""
                ).joinToString("\n")
            )

            val list = ConversationManager.loadCodexConversationsFromDir(sessionsDir) { "1h ago" }
            assertEquals(1, list.size)
            assertEquals(threadId, list[0].id)
            assertEquals(EngineType.CODEX, list[0].engine)
            assertEquals("Refactor parser", list[0].title)
            assertEquals(2, list[0].turnCount)

            val parsed = ConversationManager.parseCodexRolloutMessages(rolloutFile)
            assertEquals(3, parsed.size)
            assertEquals("Refactor parser", (parsed[0] as ChatMessage.User).content)
            val tool = parsed[1] as ChatMessage.Tool
            assertEquals("shell", tool.toolCall.toolName)
            assertEquals("README.md", tool.toolCall.output)
            assertEquals("Parser refactored.", (parsed[2] as ChatMessage.Agent).content)
        } finally {
            sessionsDir.deleteRecursively()
        }
    }

    @Test
    fun testOpenCodeLegacyStorageDiscoveryAndMessageLoading() {
        val dataDir = Files.createTempDirectory("opencode_legacy_test").toFile()
        try {
            val storageDir = File(dataDir, "storage")
            val sessionDir = File(storageDir, "session/proj_1").apply { mkdirs() }
            val sid = "ses_legacy_42"
            File(sessionDir, "$sid.json").writeText(
                """{"id":"$sid","title":"Fix Gradle build","time":{"updated":1767036582}}"""
            )
            // Subagent child session must be excluded
            File(sessionDir, "ses_child_99.json").writeText(
                """{"id":"ses_child_99","parentID":"$sid","title":"Child task","time":{"updated":1767036599}}"""
            )

            val msgDir = File(storageDir, "message/$sid").apply { mkdirs() }
            File(msgDir, "msg_1.json").writeText("""{"id":"msg_1","role":"user","time":{"created":1767036500}}""")
            File(msgDir, "msg_2.json").writeText("""{"id":"msg_2","role":"assistant","time":{"created":1767036550}}""")

            val part1Dir = File(storageDir, "part/msg_1").apply { mkdirs() }
            File(part1Dir, "prt_1.json").writeText("""{"type":"text","text":"Why is build failing?"}""")

            val part2Dir = File(storageDir, "part/msg_2").apply { mkdirs() }
            File(part2Dir, "prt_1.json").writeText("""{"type":"reasoning","text":"Checking deps"}""")
            File(part2Dir, "prt_2.json").writeText("""{"type":"tool","tool":"bash","state":{"status":"completed","input":{"command":"./gradlew"},"output":"BUILD SUCCESSFUL"}}""")
            File(part2Dir, "prt_3.json").writeText("""{"type":"text","text":"Build is fixed now."}""")

            val list = ConversationManager.loadOpenCodeLegacyConversations(storageDir) { "5m ago" }
            assertEquals(1, list.size)
            assertEquals(sid, list[0].id)
            assertEquals(EngineType.OPENCODE, list[0].engine)
            assertEquals("Fix Gradle build", list[0].title)
            assertEquals(2, list[0].turnCount)
            assertEquals("Why is build failing?", list[0].firstUserPrompt)
            // Seconds epoch normalized to millis
            assertEquals(1767036582000L, list[0].lastModified)

            val messages = ConversationManager.loadOpenCodeLegacyMessages(storageDir, sessionId = sid)
            assertEquals(4, messages.size)
            assertEquals("Why is build failing?", (messages[0] as ChatMessage.User).content)
            assertEquals("Checking deps", (messages[1] as ChatMessage.Agent).thinking)
            assertEquals("bash", (messages[2] as ChatMessage.Tool).toolCall.toolName)
            assertEquals("BUILD SUCCESSFUL", (messages[2] as ChatMessage.Tool).toolCall.output)
            assertEquals("Build is fixed now.", (messages[3] as ChatMessage.Agent).content)
        } finally {
            dataDir.deleteRecursively()
        }
    }

    @Test
    fun testMergeConversationListsAndTombstones() {
        val rootDir = Files.createTempDirectory("tombstone_test").toFile()
        try {
            val tombstoneFile = File(rootDir, "deleted_ids.json")
            val nativeItems = listOf(
                com.androidworkspace.model.ConversationItem(
                    id = "ses_1",
                    title = "OpenCode ses_1",
                    lastModified = 1000L,
                    relativeTime = "old",
                    turnCount = 1,
                    firstUserPrompt = "",
                    transcriptPath = "/db",
                    engine = EngineType.OPENCODE
                ),
                com.androidworkspace.model.ConversationItem(
                    id = "ses_deleted",
                    title = "Deleted chat",
                    lastModified = 3000L,
                    relativeTime = "now",
                    turnCount = 4,
                    firstUserPrompt = "hi",
                    transcriptPath = "/db",
                    engine = EngineType.OPENCODE
                )
            )
            val mirrorItems = listOf(
                com.androidworkspace.model.ConversationItem(
                    id = "ses_1",
                    title = "Real Chat Title",
                    lastModified = 2000L,
                    relativeTime = "1m ago",
                    turnCount = 3,
                    firstUserPrompt = "Build app",
                    transcriptPath = "/mirror",
                    engine = EngineType.OPENCODE
                )
            )

            ConversationManager.addTombstone(tombstoneFile, EngineType.OPENCODE, "ses_deleted")
            val tombstones = ConversationManager.loadTombstones(tombstoneFile)
            val merged = ConversationManager.mergeConversationLists(
                nativeItems = nativeItems,
                mirrorItems = mirrorItems,
                engine = EngineType.OPENCODE,
                tombstones = tombstones
            )
            assertEquals(1, merged.size)
            assertEquals("ses_1", merged[0].id)
            assertEquals("Real Chat Title", merged[0].title)
            assertEquals(3, merged[0].turnCount)
            assertEquals(2000L, merged[0].lastModified)

            // Re-adding clears tombstone
            ConversationManager.removeTombstone(tombstoneFile, EngineType.OPENCODE, "ses_deleted")
            val afterRemove = ConversationManager.mergeConversationLists(
                nativeItems = nativeItems,
                mirrorItems = mirrorItems,
                engine = EngineType.OPENCODE,
                tombstones = ConversationManager.loadTombstones(tombstoneFile)
            )
            assertEquals(2, afterRemove.size)
        } finally {
            rootDir.deleteRecursively()
        }
    }
}
