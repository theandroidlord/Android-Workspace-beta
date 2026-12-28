package com.androidworkspace.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CopilotStreamAdapterTest {

    @Test
    fun buildExecArgs_includesRequiredFlagsOptionalModelAndResume() {
        val minimal = CopilotStreamAdapter.buildExecArgs(prompt = "Fix bug")
        assertEquals(
            listOf(
                "/usr/local/bin/copilot",
                "--prompt=Fix bug",
                "--output-format", "json",
                "--allow-all",
                "--no-ask-user",
                "--no-auto-update"
            ),
            minimal
        )

        val full = CopilotStreamAdapter.buildExecArgs(
            prompt = "Refactor parser",
            sessionId = "  sess-42  ",
            model = " claude-sonnet-4.5 ",
            executablePath = "/opt/copilot"
        )
        assertEquals(
            listOf(
                "/opt/copilot",
                "--prompt=Refactor parser",
                "--output-format", "json",
                "--allow-all",
                "--no-ask-user",
                "--no-auto-update",
                "--model", "claude-sonnet-4.5",
                "--resume=sess-42"
            ),
            full
        )
    }

    @Test
    fun parseEventLine_parsesSessionTextReasoningToolUsageAndErrorEvents() {
        val start = CopilotStreamAdapter.parseEventLine(
            """{"type":"session.start","data":{"sessionId":"s-1"}}"""
        )
        assertEquals(CopilotStreamEvent.SessionStarted("s-1"), start)

        val delta = CopilotStreamAdapter.parseEventLine(
            """{"type":"assistant.message_delta","data":{"sessionId":"s-1","deltaContent":"Hello "}}"""
        )
        assertEquals(CopilotStreamEvent.Text("s-1", "Hello ", isDelta = true), delta)

        val fullMsg = CopilotStreamAdapter.parseEventLine(
            """{"type":"assistant.message","data":{"sessionId":"s-1","content":"Hello world"}}"""
        )
        assertEquals(CopilotStreamEvent.Text("s-1", "Hello world", isDelta = false), fullMsg)

        val reasoning = CopilotStreamAdapter.parseEventLine(
            """{"type":"assistant.reasoning_delta","data":{"sessionId":"s-1","deltaContent":"Thinking..."}}"""
        )
        assertEquals(CopilotStreamEvent.Reasoning("s-1", "Thinking...", isDelta = true), reasoning)

        val toolStart = CopilotStreamAdapter.parseEventLine(
            """{"type":"tool.execution_start","data":{"sessionId":"s-1","toolCallId":"c-1","toolName":"bash","arguments":{"cmd":"ls"}}}"""
        ) as CopilotStreamEvent.ToolUse
        assertEquals("c-1", toolStart.callId)
        assertEquals("bash", toolStart.toolName)
        assertEquals("running", toolStart.status)
        assertTrue(toolStart.inputJson.contains("ls"))

        val toolComplete = CopilotStreamAdapter.parseEventLine(
            """{"type":"tool.execution_complete","data":{"sessionId":"s-1","toolCallId":"c-1","toolName":"bash","success":true,"result":{"content":"file.kt"}}}"""
        ) as CopilotStreamEvent.ToolUse
        assertEquals("completed", toolComplete.status)
        assertEquals("file.kt", toolComplete.output)

        val usage = CopilotStreamAdapter.parseEventLine(
            """{"type":"session.usage_record","data":{"sessionId":"s-1","inputTokens":10,"outputTokens":20,"reasoningTokens":5}}"""
        ) as CopilotStreamEvent.TurnCompleted
        assertEquals(35, usage.usage?.totalTokens)

        val error = CopilotStreamAdapter.parseEventLine(
            """{"type":"session.error","data":{"sessionId":"s-1","message":"Boom"}}"""
        )
        assertEquals(CopilotStreamEvent.Error("s-1", "Boom"), error)

        assertNull(CopilotStreamAdapter.parseEventLine("plain stdout line"))
        assertNull(CopilotStreamAdapter.parseEventLine(""))
    }

    @Test
    fun classifyCopilotFailure_mapsAuthAndSubscriptionErrors() {
        val authErr = CopilotStreamAdapter.classifyCopilotFailure("HTTP 401 Unauthorized", 1)
        assertTrue(authErr.contains("sign-in required", ignoreCase = true))

        val subErr = CopilotStreamAdapter.classifyCopilotFailure("403 No Copilot subscription", 1)
        assertTrue(subErr.contains("active GitHub Copilot access", ignoreCase = true))

        val napiErr = CopilotStreamAdapter.classifyCopilotFailure(
            "Node-API symbol napi_create_function has not been loaded",
            1
        )
        assertTrue(napiErr.contains("Node-API", ignoreCase = true))

        assertEquals("Custom error", CopilotStreamAdapter.classifyCopilotFailure("  Custom error  ", 2))
        assertEquals("GitHub Copilot exited with code 7", CopilotStreamAdapter.classifyCopilotFailure("   ", 7))
    }
}
