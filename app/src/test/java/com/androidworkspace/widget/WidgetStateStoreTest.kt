package com.androidworkspace.widget

import com.androidworkspace.model.SwarmWorkerState
import com.androidworkspace.model.WorkspaceFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetStateStoreTest {

    @Test
    fun `reconcileStaleProcessState downgrades active flags when ownerPid differs`() {
        val snapshot = WidgetStateSnapshot(
            ownerPid = 1001,
            isGenerating = true,
            swarmActive = true,
            steps = listOf(
                WidgetStepItem("Step 1", "done"),
                WidgetStepItem("Step 2", "in_progress")
            ),
            swarmWorkers = listOf(
                WidgetSwarmWorker("coder-1", SwarmWorkerState.WORKING.name, "Editing"),
                WidgetSwarmWorker("reviewer", SwarmWorkerState.COMPLETED.name, "Done")
            )
        )

        val reconciled = WidgetStateStore.reconcileStaleProcessState(snapshot, currentPid = 2002)

        assertFalse(reconciled.isGenerating)
        assertFalse(reconciled.swarmActive)
        assertEquals("pending", reconciled.steps[1].status)
        assertEquals(SwarmWorkerState.STOPPED.name, reconciled.swarmWorkers[0].state)
        assertEquals(SwarmWorkerState.COMPLETED.name, reconciled.swarmWorkers[1].state)
    }

    @Test
    fun `reconcileStaleProcessState preserves active flags when ownerPid matches`() {
        val snapshot = WidgetStateSnapshot(
            ownerPid = 2002,
            isGenerating = true,
            swarmActive = true,
            swarmWorkers = listOf(WidgetSwarmWorker("coder-1", SwarmWorkerState.WORKING.name))
        )

        val reconciled = WidgetStateStore.reconcileStaleProcessState(snapshot, currentPid = 2002)

        assertTrue(reconciled.isGenerating)
        assertTrue(reconciled.swarmActive)
        assertEquals(SwarmWorkerState.WORKING.name, reconciled.swarmWorkers[0].state)
    }

    @Test
    fun `selectQuotaGroup matches active model family and guards negative fraction`() {
        val groups = listOf(
            WidgetQuotaGroup("Gemini Models", 0.72f, 123456L),
            WidgetQuotaGroup("Claude and GPT models", -1f, 0L)
        )

        val gemini = WidgetStateStore.selectQuotaGroup(groups, "gemini-2.5-pro")
        assertEquals("Gemini Models", gemini?.groupName)
        assertTrue(gemini?.hasValidQuota == true)
        assertEquals(72, gemini?.remainingPercentInt)

        val claude = WidgetStateStore.selectQuotaGroup(groups, "claude-3.7-sonnet")
        assertEquals("Claude and GPT models", claude?.groupName)
        assertFalse(claude?.hasValidQuota == true)
    }

    @Test
    fun `orderWorkspacesForDock puts active first then sorts by lastAccessed`() {
        val folders = listOf(
            WorkspaceFolder("1", "Alpha", "/ws/alpha", lastAccessed = 100L),
            WorkspaceFolder("2", "Beta", "/ws/beta", lastAccessed = 500L),
            WorkspaceFolder("3", "Gamma", "/ws/gamma", lastAccessed = 300L),
            WorkspaceFolder("4", "Delta", "/ws/delta", lastAccessed = 900L),
            WorkspaceFolder("5", "Epsilon", "/ws/epsilon", lastAccessed = 50L)
        )

        val ordered = WidgetStateStore.orderWorkspacesForDock(
            folders = folders,
            activeWorkspacePath = "/ws/alpha",
            previousAccessMap = mapOf("/ws/gamma" to 700L)
        )

        assertEquals(4, ordered.size)
        assertEquals("Alpha", ordered[0].name) // Active always first
        assertEquals("Delta", ordered[1].name) // 900L
        assertEquals("Gamma", ordered[2].name) // 700L from previousAccessMap
        assertEquals("Beta", ordered[3].name)  // 500L
    }

    @Test
    fun `json roundtrip preserves widget state`() {
        val original = WidgetStateSnapshot(
            ownerPid = 4242,
            updatedAtMs = 9999L,
            setupCompleted = true,
            hasCredentials = true,
            conversationId = "conv-123",
            isGenerating = false,
            activeModel = "gemini-2.5-pro",
            steps = listOf(WidgetStepItem("Build widgets", "in_progress")),
            swarmActive = false,
            swarmTitle = "Design",
            swarmWorkers = listOf(WidgetSwarmWorker("ui-1", "COMPLETED", "Done")),
            sessionTotalTokens = 18400,
            quotaGroups = listOf(WidgetQuotaGroup("Gemini Models", 0.85f, 50000L)),
            activeWorkspacePath = "/ws/beta",
            activeWorkspaceName = "Beta",
            workspaces = listOf(WidgetWorkspaceItem("w1", "Beta", "/ws/beta", lastAccessedMs = 1000L))
        )

        val decoded = WidgetStateStore.fromJson(WidgetStateStore.toJson(original))
        assertEquals(original, decoded)
    }
}
