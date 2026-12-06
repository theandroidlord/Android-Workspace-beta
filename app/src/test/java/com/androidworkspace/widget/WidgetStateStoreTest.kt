package com.androidworkspace.widget

import com.androidworkspace.model.TokenUsage
import com.androidworkspace.runtime.QuotaGroup
import com.androidworkspace.runtime.QuotaInfo
import com.androidworkspace.runtime.QuotaWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetStateStoreTest {

    @Test
    fun `accumulateDailyTurn sums tokens within same day and rolls over at midnight`() {
        val initial = WidgetStateSnapshot(dailyDate = "2026-12-05")
        val turn1 = TokenUsage(inputTokens = 1000, outputTokens = 500, thinkingTokens = 200, totalTokens = 1700)
        val turn2 = TokenUsage(inputTokens = 300, outputTokens = 200, thinkingTokens = 100, totalTokens = 600)

        val after1 = WidgetStateStore.accumulateDailyTurn(initial, turn1, today = "2026-12-05")
        val after2 = WidgetStateStore.accumulateDailyTurn(after1, turn2, today = "2026-12-05")

        assertEquals("2026-12-05", after2.dailyDate)
        assertEquals(1300L, after2.dailyInputTokens)
        assertEquals(700L, after2.dailyOutputTokens)
        assertEquals(300L, after2.dailyThinkingTokens)
        assertEquals(2300L, after2.dailyTotalTokens)
        assertEquals(2, after2.dailyTurnCount)

        val nextDay = WidgetStateStore.accumulateDailyTurn(after2, turn2, today = "2026-12-06")
        assertEquals("2026-12-06", nextDay.dailyDate)
        assertEquals(300L, nextDay.dailyInputTokens)
        assertEquals(600L, nextDay.dailyTotalTokens)
        assertEquals(1, nextDay.dailyTurnCount)
    }

    @Test
    fun `mapQuotaGroups classifies both 5h and weekly windows accurately`() {
        val now = 1_700_000_000_000L
        val quotaInfo = QuotaInfo(
            groups = listOf(
                QuotaGroup(
                    groupName = "Gemini Models",
                    windows = listOf(
                        QuotaWindow(windowName = "weekly", label = "Weekly", remainingFraction = 0.64f, resetsAtEpochMs = now + 86_400_000L),
                        QuotaWindow(windowName = "5h", label = "5-hour", remainingFraction = 0.82f, resetsAtEpochMs = now + 3_600_000L)
                    )
                ),
                QuotaGroup(
                    groupName = "Claude and GPT models",
                    windows = listOf(
                        QuotaWindow(windowName = "gemini-weekly", label = "7-day limit", remainingFraction = 0.50f, resetsAtEpochMs = now + 172_800_000L)
                    )
                )
            ),
            lastRefreshedMs = now
        )

        val mapped = WidgetStateStore.mapQuotaGroups(quotaInfo, nowMs = now)
        assertEquals(2, mapped.size)

        val gemini = mapped[0]
        assertNotNull(gemini.fiveHour)
        assertNotNull(gemini.weekly)
        assertEquals(82, gemini.fiveHour?.remainingPercentInt)
        assertEquals(64, gemini.weekly?.remainingPercentInt)

        val claude = mapped[1]
        assertNull(claude.fiveHour)
        assertNotNull(claude.weekly)
        assertEquals(50, claude.weekly?.remainingPercentInt)
        assertTrue(claude.hasValidQuota)
    }

    @Test
    fun `reconcileStaleRefreshState resets expired SYNCING and SYNCED states`() {
        val now = 100_000L
        val staleSyncing = WidgetStateSnapshot(
            refreshState = WidgetRefreshState.SYNCING,
            refreshStateUpdatedAtMs = now - 50_000L
        )
        assertEquals(WidgetRefreshState.IDLE, WidgetStateStore.reconcileStaleRefreshState(staleSyncing, now).refreshState)

        val freshSynced = WidgetStateSnapshot(
            refreshState = WidgetRefreshState.SYNCED,
            refreshStateUpdatedAtMs = now - 2_000L
        )
        assertEquals(WidgetRefreshState.SYNCED, WidgetStateStore.reconcileStaleRefreshState(freshSynced, now).refreshState)

        val staleSynced = WidgetStateSnapshot(
            refreshState = WidgetRefreshState.SYNCED,
            refreshStateUpdatedAtMs = now - 8_000L
        )
        assertEquals(WidgetRefreshState.IDLE, WidgetStateStore.reconcileStaleRefreshState(staleSynced, now).refreshState)
    }

    @Test
    fun `selectQuotaGroup matches active model family and guards negative fraction`() {
        val groups = listOf(
            WidgetQuotaGroup("Gemini Models", 0.72f, 123456L, fiveHour = WidgetQuotaWindow("5h", 0.72f, 123456L)),
            WidgetQuotaGroup("Claude and GPT models", -1f, 0L)
        )

        val gemini = WidgetStateStore.selectQuotaGroup(groups, "gemini-4-hydrogen-medium")
        assertEquals("Gemini Models", gemini?.groupName)
        assertTrue(gemini?.hasValidQuota == true)

        val claude = WidgetStateStore.selectQuotaGroup(groups, "claude-3.7-sonnet")
        assertEquals("Claude and GPT models", claude?.groupName)
        assertFalse(claude?.hasValidQuota == true)
    }

    @Test
    fun `json roundtrip preserves 5h, weekly, refreshState, and daily token state`() {
        val original = WidgetStateSnapshot(
            schemaVersion = 3,
            updatedAtMs = 9999L,
            setupCompleted = true,
            hasCredentials = true,
            activeModel = "gemini-4-hydrogen-medium",
            dailyDate = "2026-12-06",
            dailyInputTokens = 12000L,
            dailyOutputTokens = 4400L,
            dailyThinkingTokens = 2000L,
            dailyTotalTokens = 18400L,
            dailyTurnCount = 5,
            sessionTotalTokens = 6200,
            quotaGroups = listOf(
                WidgetQuotaGroup(
                    groupName = "Gemini Models",
                    remainingFraction = 0.85f,
                    resetsAtEpochMs = 50000L,
                    fiveHour = WidgetQuotaWindow("5h", 0.85f, 50000L),
                    weekly = WidgetQuotaWindow("Weekly", 0.64f, 250000L)
                )
            ),
            quotaRefreshedMs = 8888L,
            refreshState = WidgetRefreshState.SYNCED,
            refreshStateUpdatedAtMs = 9900L
        )

        val decoded = WidgetStateStore.fromJson(WidgetStateStore.toJson(original))
        assertEquals(original, decoded)
    }

    @Test
    fun `formatCompactCount avoids 1000k rollover and handles negative values`() {
        assertEquals("0", formatCompactCount(-10L))
        assertEquals("999", formatCompactCount(999L))
        assertEquals("1.0k", formatCompactCount(1_000L))
        assertEquals("1.0M", formatCompactCount(999_999L))
        assertEquals("1.0B", formatCompactCount(999_999_999L))
    }
}
