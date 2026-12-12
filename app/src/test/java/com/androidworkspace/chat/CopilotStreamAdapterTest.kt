package com.androidworkspace.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CopilotStreamAdapterTest {

    @Test
    fun testBuildExecArgs_withAndWithoutSessionAndModel() {
        val fresh = CopilotStreamAdapter.buildExecArgs("explain main.kt", sessionId = null, model = "gpt-5")
        assertEquals(
            listOf(
                "/usr/local/bin/copilot",
                "-p",
                "explain main.kt",
                "--output-format",
                "json",
                "--silent",
                "--no-ask-user",
                "--allow-all-tools",
                "--model",
                "gpt-5"
            ),
            fresh
        )

        val resumed = CopilotStreamAdapter.buildExecArgs("next", sessionId = "sess_99", model = "")
        assertTrue(resumed.contains("--resume"))
        assertTrue(resumed.contains("sess_99"))
    }

    @Test
    fun testParseEventLine_handlesMessageToolIdleAndError() {
        assertNull(CopilotStreamAdapter.parseEventLine(""))
        assertNull(CopilotStreamAdapter.parseEventLine("plain text"))

        val msg = CopilotStreamAdapter.parseEventLine(
            """{"id":"m1","type":"assistant.message","data":{"content":"Hello from Copilot"}}"""
        ) as CopilotStreamEvent.Text
        assertEquals("Hello from Copilot", msg.text)

        val toolStart = CopilotStreamAdapter.parseEventLine(
            """{"id":"t1","type":"tool.execution_start","data":{"toolName":"shell","arguments":{"command":"ls"}}}"""
        ) as CopilotStreamEvent.ToolUse
        assertEquals("shell", toolStart.toolName)
        assertEquals("running", toolStart.status)

        val idle = CopilotStreamAdapter.parseEventLine(
            """{"id":"e1","sessionId":"s_42","type":"session.idle","data":{"status":"waiting_for_user_input"}}"""
        ) as CopilotStreamEvent.SessionIdle
        assertEquals("s_42", idle.sessionId)

        val err = CopilotStreamAdapter.parseEventLine(
            """{"type":"error","data":{"message":"Not authenticated"}}"""
        ) as CopilotStreamEvent.Error
        assertEquals("Not authenticated", err.message)
    }
}
