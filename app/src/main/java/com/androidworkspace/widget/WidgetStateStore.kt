package com.androidworkspace.widget

import android.content.Context
import android.util.Log
import com.androidworkspace.model.TokenUsage
import com.androidworkspace.runtime.QuotaInfo
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.LocalDate

/**
 * Persisted, process-death-safe snapshot for the Android WorkSpace Quota & Daily Tokens widget.
 * Uses org.json + atomic file replacement (zero reflection, R8-safe).
 */
data class WidgetStateSnapshot(
    val schemaVersion: Int = 2,
    val updatedAtMs: Long = 0L,
    val setupCompleted: Boolean = false,
    val hasCredentials: Boolean = false,
    val activeModel: String = "",
    val dailyDate: String = "",
    val dailyInputTokens: Long = 0L,
    val dailyOutputTokens: Long = 0L,
    val dailyThinkingTokens: Long = 0L,
    val dailyTotalTokens: Long = 0L,
    val dailyTurnCount: Int = 0,
    val sessionTotalTokens: Int = 0,
    val quotaGroups: List<WidgetQuotaGroup> = emptyList(),
    val quotaRefreshedMs: Long = 0L
)

data class WidgetQuotaGroup(
    val groupName: String,
    val remainingFraction: Float,
    val resetsAtEpochMs: Long = 0L
) {
    val hasValidQuota: Boolean get() = remainingFraction >= 0f
    val remainingPercentInt: Int get() = (remainingFraction.coerceIn(0f, 1f) * 100f).toInt()
}

object WidgetStateStore {
    private const val TAG = "WidgetStateStore"
    private const val FILE_NAME = "widget_state_store.json"
    private val fileLock = Any()

    fun todayKey(): String = LocalDate.now().toString()

    fun readSnapshot(
        context: Context,
        today: String = todayKey()
    ): WidgetStateSnapshot {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.exists()) return WidgetStateSnapshot(dailyDate = today)
        return try {
            val raw = synchronized(fileLock) { file.readText() }
            if (raw.isBlank()) return WidgetStateSnapshot(dailyDate = today)
            rolloverDailyIfNeeded(fromJson(raw), today)
        } catch (e: Exception) {
            Log.w(TAG, "Failed reading widget state snapshot: ${e.message}")
            WidgetStateSnapshot(dailyDate = today)
        }
    }

    fun writeSnapshot(context: Context, snapshot: WidgetStateSnapshot) {
        val target = File(context.filesDir, FILE_NAME)
        val temp = File(context.filesDir, "$FILE_NAME.tmp")
        try {
            val json = toJson(snapshot)
            synchronized(fileLock) {
                temp.writeText(json)
                try {
                    Files.move(
                        temp.toPath(),
                        target.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE
                    )
                } catch (_: Exception) {
                    Files.move(
                        temp.toPath(),
                        target.toPath(),
                        StandardCopyOption.REPLACE_EXISTING
                    )
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed writing widget state snapshot: ${e.message}")
            runCatching { temp.delete() }
        }
    }

    /**
     * Accumulates a completed turn's token usage into today's persistent counter,
     * rolling over cleanly if the calendar date changed.
     */
    internal fun accumulateDailyTurn(
        current: WidgetStateSnapshot,
        turnUsage: TokenUsage,
        today: String = todayKey(),
        nowMs: Long = System.currentTimeMillis()
    ): WidgetStateSnapshot {
        val base = rolloverDailyIfNeeded(current, today)
        if (turnUsage.totalTokens <= 0) return base
        return base.copy(
            updatedAtMs = nowMs,
            dailyDate = today,
            dailyInputTokens = base.dailyInputTokens + turnUsage.inputTokens.coerceAtLeast(0),
            dailyOutputTokens = base.dailyOutputTokens + turnUsage.outputTokens.coerceAtLeast(0),
            dailyThinkingTokens = base.dailyThinkingTokens + turnUsage.thinkingTokens.coerceAtLeast(0),
            dailyTotalTokens = base.dailyTotalTokens + turnUsage.totalTokens.coerceAtLeast(0),
            dailyTurnCount = base.dailyTurnCount + 1
        )
    }

    internal fun rolloverDailyIfNeeded(
        snapshot: WidgetStateSnapshot,
        today: String = todayKey()
    ): WidgetStateSnapshot {
        if (snapshot.dailyDate == today) return snapshot
        return snapshot.copy(
            dailyDate = today,
            dailyInputTokens = 0L,
            dailyOutputTokens = 0L,
            dailyThinkingTokens = 0L,
            dailyTotalTokens = 0L,
            dailyTurnCount = 0
        )
    }

    fun selectQuotaGroup(
        groups: List<WidgetQuotaGroup>,
        activeModel: String
    ): WidgetQuotaGroup? {
        if (groups.isEmpty()) return null
        val lowerModel = activeModel.lowercase()
        val matched = when {
            lowerModel.contains("claude") || lowerModel.contains("gpt") ||
                lowerModel.contains("sonnet") || lowerModel.contains("opus") ->
                groups.firstOrNull {
                    val g = it.groupName.lowercase()
                    g.contains("claude") || g.contains("gpt")
                }
            lowerModel.contains("gemini") || lowerModel.contains("hydrogen") ->
                groups.firstOrNull { it.groupName.lowercase().contains("gemini") }
            else -> null
        }
        return matched
            ?: groups.filter { it.hasValidQuota }.minByOrNull { it.remainingFraction }
            ?: groups.firstOrNull()
    }

    fun mapQuotaGroups(quotaInfo: QuotaInfo): List<WidgetQuotaGroup> =
        quotaInfo.groups.take(3).map { group ->
            val primaryWindow = group.windows.firstOrNull()
            WidgetQuotaGroup(
                groupName = group.groupName,
                remainingFraction = primaryWindow?.remainingFraction ?: -1f,
                resetsAtEpochMs = primaryWindow?.resetsAtEpochMs ?: 0L
            )
        }

    internal fun toJson(s: WidgetStateSnapshot): String {
        val root = JSONObject().apply {
            put("schemaVersion", s.schemaVersion)
            put("updatedAtMs", s.updatedAtMs)
            put("setupCompleted", s.setupCompleted)
            put("hasCredentials", s.hasCredentials)
            put("activeModel", s.activeModel)
            put("dailyDate", s.dailyDate)
            put("dailyInputTokens", s.dailyInputTokens)
            put("dailyOutputTokens", s.dailyOutputTokens)
            put("dailyThinkingTokens", s.dailyThinkingTokens)
            put("dailyTotalTokens", s.dailyTotalTokens)
            put("dailyTurnCount", s.dailyTurnCount)
            put("sessionTotalTokens", s.sessionTotalTokens)
            put("quotaRefreshedMs", s.quotaRefreshedMs)
            put("quotaGroups", JSONArray().apply {
                s.quotaGroups.forEach { g ->
                    put(JSONObject().apply {
                        put("groupName", g.groupName)
                        put("remainingFraction", g.remainingFraction.toDouble())
                        put("resetsAtEpochMs", g.resetsAtEpochMs)
                    })
                }
            })
        }
        return root.toString()
    }

    internal fun fromJson(raw: String): WidgetStateSnapshot {
        val obj = JSONObject(raw)
        val quotaArr = obj.optJSONArray("quotaGroups") ?: JSONArray()
        val quotaGroups = buildList(quotaArr.length()) {
            for (i in 0 until quotaArr.length()) {
                val item = quotaArr.optJSONObject(i) ?: continue
                add(
                    WidgetQuotaGroup(
                        groupName = item.optString("groupName", ""),
                        remainingFraction = item.optDouble("remainingFraction", -1.0).toFloat(),
                        resetsAtEpochMs = item.optLong("resetsAtEpochMs", 0L)
                    )
                )
            }
        }
        return WidgetStateSnapshot(
            schemaVersion = obj.optInt("schemaVersion", 2),
            updatedAtMs = obj.optLong("updatedAtMs", 0L),
            setupCompleted = obj.optBoolean("setupCompleted", false),
            hasCredentials = obj.optBoolean("hasCredentials", false),
            activeModel = obj.optString("activeModel", ""),
            dailyDate = obj.optString("dailyDate", ""),
            dailyInputTokens = obj.optLong("dailyInputTokens", 0L),
            dailyOutputTokens = obj.optLong("dailyOutputTokens", 0L),
            dailyThinkingTokens = obj.optLong("dailyThinkingTokens", 0L),
            dailyTotalTokens = obj.optLong("dailyTotalTokens", 0L),
            dailyTurnCount = obj.optInt("dailyTurnCount", 0),
            sessionTotalTokens = obj.optInt("sessionTotalTokens", 0),
            quotaGroups = quotaGroups,
            quotaRefreshedMs = obj.optLong("quotaRefreshedMs", 0L)
        )
    }
}
