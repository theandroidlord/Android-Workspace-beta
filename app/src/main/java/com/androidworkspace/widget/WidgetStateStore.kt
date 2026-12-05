package com.androidworkspace.widget

import android.content.Context
import android.os.Process
import android.util.Log
import com.androidworkspace.model.ChecklistStep
import com.androidworkspace.model.SwarmSession
import com.androidworkspace.model.SwarmWorkerState
import com.androidworkspace.model.WorkspaceFolder
import com.androidworkspace.runtime.QuotaInfo
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Persisted, process-death-safe snapshot for all Android WorkSpace home screen widgets.
 * Uses org.json + atomic file replacement (zero reflection, R8-safe).
 */
data class WidgetStateSnapshot(
    val schemaVersion: Int = 1,
    val ownerPid: Int = 0,
    val updatedAtMs: Long = 0L,
    val setupCompleted: Boolean = false,
    val hasCredentials: Boolean = false,
    val conversationId: String? = null,
    val isGenerating: Boolean = false,
    val activeModel: String = "",
    val steps: List<WidgetStepItem> = emptyList(),
    val stepsCompletedAtMs: Long = 0L,
    val stepsDismissed: Boolean = false,
    val swarmActive: Boolean = false,
    val swarmTitle: String = "",
    val swarmWorkers: List<WidgetSwarmWorker> = emptyList(),
    val swarmCompletedAtMs: Long = 0L,
    val sessionTotalTokens: Int = 0,
    val latestTurnTotalTokens: Int = 0,
    val quotaGroups: List<WidgetQuotaGroup> = emptyList(),
    val quotaRefreshedMs: Long = 0L,
    val activeWorkspacePath: String = "",
    val activeWorkspaceName: String = "",
    val workspaces: List<WidgetWorkspaceItem> = emptyList()
)

data class WidgetStepItem(
    val title: String,
    val status: String
)

data class WidgetSwarmWorker(
    val name: String,
    val state: String,
    val currentTask: String = ""
)

data class WidgetQuotaGroup(
    val groupName: String,
    val remainingFraction: Float,
    val resetsAtEpochMs: Long = 0L
) {
    val hasValidQuota: Boolean get() = remainingFraction >= 0f
    val remainingPercentInt: Int get() = (remainingFraction.coerceIn(0f, 1f) * 100f).toInt()
}

data class WidgetWorkspaceItem(
    val id: String,
    val name: String,
    val path: String,
    val isExternal: Boolean = false,
    val exists: Boolean = true,
    val lastAccessedMs: Long = 0L
)

object WidgetStateStore {
    private const val TAG = "WidgetStateStore"
    private const val FILE_NAME = "widget_state_store.json"
    private val fileLock = Any()

    fun readSnapshot(
        context: Context,
        currentPid: Int = Process.myPid()
    ): WidgetStateSnapshot {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.exists()) return WidgetStateSnapshot(ownerPid = currentPid)
        return try {
            val raw = synchronized(fileLock) { file.readText() }
            if (raw.isBlank()) return WidgetStateSnapshot(ownerPid = currentPid)
            reconcileStaleProcessState(fromJson(raw), currentPid)
        } catch (e: Exception) {
            Log.w(TAG, "Failed reading widget state snapshot: ${e.message}")
            WidgetStateSnapshot(ownerPid = currentPid)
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
     * Downgrades in-flight active flags if the owning app process died/restarted
     * so widgets never stay stuck showing "Generating..." or "WORKING".
     */
    internal fun reconcileStaleProcessState(
        snapshot: WidgetStateSnapshot,
        currentPid: Int
    ): WidgetStateSnapshot {
        if (snapshot.ownerPid == 0 || snapshot.ownerPid == currentPid) {
            return snapshot
        }
        val fixedWorkers = snapshot.swarmWorkers.map { worker ->
            if (worker.state == SwarmWorkerState.WORKING.name) {
                worker.copy(state = SwarmWorkerState.STOPPED.name)
            } else {
                worker
            }
        }
        val fixedSteps = snapshot.steps.map { step ->
            if (step.status.equals("in_progress", ignoreCase = true)) {
                step.copy(status = "pending")
            } else {
                step
            }
        }
        return snapshot.copy(
            isGenerating = false,
            swarmActive = false,
            swarmWorkers = fixedWorkers,
            steps = fixedSteps
        )
    }

    fun selectQuotaGroup(
        groups: List<WidgetQuotaGroup>,
        activeModel: String
    ): WidgetQuotaGroup? {
        if (groups.isEmpty()) return null
        val lowerModel = activeModel.lowercase()
        val matched = when {
            lowerModel.contains("claude") || lowerModel.contains("gpt") || lowerModel.contains("sonnet") || lowerModel.contains("opus") ->
                groups.firstOrNull {
                    val g = it.groupName.lowercase()
                    g.contains("claude") || g.contains("gpt")
                }
            lowerModel.contains("gemini") ->
                groups.firstOrNull { it.groupName.lowercase().contains("gemini") }
            else -> null
        }
        return matched
            ?: groups.filter { it.hasValidQuota }.minByOrNull { it.remainingFraction }
            ?: groups.firstOrNull()
    }

    fun mapSteps(steps: List<ChecklistStep>): List<WidgetStepItem> =
        steps.take(10).map { WidgetStepItem(title = it.title, status = it.status) }

    fun mapSwarmWorkers(session: SwarmSession): List<WidgetSwarmWorker> =
        session.workers.take(6).map { worker ->
            WidgetSwarmWorker(
                name = worker.name,
                state = worker.state.name,
                currentTask = worker.currentTask.take(80)
            )
        }

    fun mapQuotaGroups(quotaInfo: QuotaInfo): List<WidgetQuotaGroup> =
        quotaInfo.groups.take(3).map { group ->
            val primaryWindow = group.windows.firstOrNull()
            WidgetQuotaGroup(
                groupName = group.displayName,
                remainingFraction = primaryWindow?.remainingFraction ?: -1f,
                resetsAtEpochMs = primaryWindow?.resetsAtEpochMs ?: 0L
            )
        }

    fun orderWorkspacesForDock(
        folders: List<WorkspaceFolder>,
        activeWorkspacePath: String,
        previousAccessMap: Map<String, Long>
    ): List<WidgetWorkspaceItem> {
        return folders
            .map { folder ->
                val accessMs = maxOf(
                    folder.lastAccessed,
                    previousAccessMap[folder.path] ?: 0L
                )
                WidgetWorkspaceItem(
                    id = folder.id,
                    name = folder.name,
                    path = folder.path,
                    isExternal = folder.isExternal,
                    exists = folder.exists,
                    lastAccessedMs = accessMs
                )
            }
            .sortedWith(
                compareByDescending<WidgetWorkspaceItem> { it.path == activeWorkspacePath }
                    .thenByDescending { it.lastAccessedMs }
                    .thenBy { it.name.lowercase() }
            )
            .take(4)
    }

    internal fun toJson(s: WidgetStateSnapshot): String {
        val root = JSONObject().apply {
            put("schemaVersion", s.schemaVersion)
            put("ownerPid", s.ownerPid)
            put("updatedAtMs", s.updatedAtMs)
            put("setupCompleted", s.setupCompleted)
            put("hasCredentials", s.hasCredentials)
            put("conversationId", s.conversationId ?: JSONObject.NULL)
            put("isGenerating", s.isGenerating)
            put("activeModel", s.activeModel)
            put("stepsCompletedAtMs", s.stepsCompletedAtMs)
            put("stepsDismissed", s.stepsDismissed)
            put("swarmActive", s.swarmActive)
            put("swarmTitle", s.swarmTitle)
            put("swarmCompletedAtMs", s.swarmCompletedAtMs)
            put("sessionTotalTokens", s.sessionTotalTokens)
            put("latestTurnTotalTokens", s.latestTurnTotalTokens)
            put("quotaRefreshedMs", s.quotaRefreshedMs)
            put("activeWorkspacePath", s.activeWorkspacePath)
            put("activeWorkspaceName", s.activeWorkspaceName)

            put("steps", JSONArray().apply {
                s.steps.forEach { step ->
                    put(JSONObject().apply {
                        put("title", step.title)
                        put("status", step.status)
                    })
                }
            })

            put("swarmWorkers", JSONArray().apply {
                s.swarmWorkers.forEach { w ->
                    put(JSONObject().apply {
                        put("name", w.name)
                        put("state", w.state)
                        put("currentTask", w.currentTask)
                    })
                }
            })

            put("quotaGroups", JSONArray().apply {
                s.quotaGroups.forEach { g ->
                    put(JSONObject().apply {
                        put("groupName", g.groupName)
                        put("remainingFraction", g.remainingFraction.toDouble())
                        put("resetsAtEpochMs", g.resetsAtEpochMs)
                    })
                }
            })

            put("workspaces", JSONArray().apply {
                s.workspaces.forEach { ws ->
                    put(JSONObject().apply {
                        put("id", ws.id)
                        put("name", ws.name)
                        put("path", ws.path)
                        put("isExternal", ws.isExternal)
                        put("exists", ws.exists)
                        put("lastAccessedMs", ws.lastAccessedMs)
                    })
                }
            })
        }
        return root.toString()
    }

    internal fun fromJson(raw: String): WidgetStateSnapshot {
        val obj = JSONObject(raw)
        val stepsArr = obj.optJSONArray("steps") ?: JSONArray()
        val steps = buildList(stepsArr.length()) {
            for (i in 0 until stepsArr.length()) {
                val item = stepsArr.optJSONObject(i) ?: continue
                add(
                    WidgetStepItem(
                        title = item.optString("title", ""),
                        status = item.optString("status", "pending")
                    )
                )
            }
        }

        val workersArr = obj.optJSONArray("swarmWorkers") ?: JSONArray()
        val workers = buildList(workersArr.length()) {
            for (i in 0 until workersArr.length()) {
                val item = workersArr.optJSONObject(i) ?: continue
                add(
                    WidgetSwarmWorker(
                        name = item.optString("name", ""),
                        state = item.optString("state", SwarmWorkerState.STOPPED.name),
                        currentTask = item.optString("currentTask", "")
                    )
                )
            }
        }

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

        val wsArr = obj.optJSONArray("workspaces") ?: JSONArray()
        val workspaces = buildList(wsArr.length()) {
            for (i in 0 until wsArr.length()) {
                val item = wsArr.optJSONObject(i) ?: continue
                add(
                    WidgetWorkspaceItem(
                        id = item.optString("id", ""),
                        name = item.optString("name", ""),
                        path = item.optString("path", ""),
                        isExternal = item.optBoolean("isExternal", false),
                        exists = item.optBoolean("exists", true),
                        lastAccessedMs = item.optLong("lastAccessedMs", 0L)
                    )
                )
            }
        }

        val convIdRaw = obj.opt("conversationId")
        val convId = if (convIdRaw == null || convIdRaw == JSONObject.NULL) null else convIdRaw.toString()

        return WidgetStateSnapshot(
            schemaVersion = obj.optInt("schemaVersion", 1),
            ownerPid = obj.optInt("ownerPid", 0),
            updatedAtMs = obj.optLong("updatedAtMs", 0L),
            setupCompleted = obj.optBoolean("setupCompleted", false),
            hasCredentials = obj.optBoolean("hasCredentials", false),
            conversationId = convId,
            isGenerating = obj.optBoolean("isGenerating", false),
            activeModel = obj.optString("activeModel", ""),
            steps = steps,
            stepsCompletedAtMs = obj.optLong("stepsCompletedAtMs", 0L),
            stepsDismissed = obj.optBoolean("stepsDismissed", false),
            swarmActive = obj.optBoolean("swarmActive", false),
            swarmTitle = obj.optString("swarmTitle", ""),
            swarmCompletedAtMs = obj.optLong("swarmCompletedAtMs", 0L),
            swarmWorkers = workers,
            sessionTotalTokens = obj.optInt("sessionTotalTokens", 0),
            latestTurnTotalTokens = obj.optInt("latestTurnTotalTokens", 0),
            quotaGroups = quotaGroups,
            quotaRefreshedMs = obj.optLong("quotaRefreshedMs", 0L),
            activeWorkspacePath = obj.optString("activeWorkspacePath", ""),
            activeWorkspaceName = obj.optString("activeWorkspaceName", ""),
            workspaces = workspaces
        )
    }
}
