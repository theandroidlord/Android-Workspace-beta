package com.androidworkspace.widget

import com.androidworkspace.model.TokenUsage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

        // Midnight rollover resets daily counters before adding new day's turn
        val nextDay = WidgetStateStore.accumulateDailyTurn(after2, turn2, today = "2026-12-06")
        assertEquals("2026-12-06", nextDay.dailyDate)
        assertEquals(300L, nextDay.dailyInputTokens)
        assertEquals(600L, nextDay.dailyTotalTokens)
        assertEquals(1, nextDay.dailyTurnCount)
    }

    @Test
    fun `selectQuotaGroup matches active model family and guards negative fraction`() {
        val groups = listOf(
            WidgetQuotaGroup("Gemini Models", 0.72f, 123456L),
            WidgetQuotaGroup("Claude and GPT models", -1f, 0L)
        )

        val gemini = WidgetStateStore.selectQuotaGroup(groups, "gemini-4-hydrogen-medium")
        assertEquals("Gemini Models", gemini?.groupName)
        assertTrue(gemini?.hasValidQuota == true)
        assertEquals(72, gemini?.remainingPercentInt)

        val claude = WidgetStateStore.selectQuotaGroup(groups, "claude-3.7-sonnet")
        assertEquals("Claude and GPT models", claude?.groupName)
        assertFalse(claude?.hasValidQuota == true)
    }

    @Test
    fun `json roundtrip preserves quota and daily token state`() {
        val original = WidgetStateSnapshot(
            updatedAtMs = 9999L,
            setupCompleted = true,
            hasCredentials = true,
            activeModel = "gemini-4-hydrogen-medium",
            dailyDate = "2026-12-05",
            dailyInputTokens = 12000L,
            dailyOutputTokens = 4400L,
            dailyThinkingTokens = 2000L,
            dailyTotalTokens = 18400L,
            dailyTurnCount = 5,
            sessionTotalTokens = 6200,
            quotaGroups = listOf(WidgetQuotaGroup("Gemini Models", 0.85f, 50000L)),
            quotaRefreshedMs = 8888L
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
