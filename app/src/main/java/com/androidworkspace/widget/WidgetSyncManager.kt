package com.androidworkspace.widget

import android.content.Context
import android.os.Process
import android.util.Log
import androidx.glance.appwidget.updateAll
import com.androidworkspace.chat.StreamJsonManager
import com.androidworkspace.runtime.AuthManager
import com.androidworkspace.runtime.DynamicModelRepository
import com.androidworkspace.service.AppSettings
import com.androidworkspace.service.WorkspaceManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Throttled, process-death-safe state bridge between app flows and the 4 Glance widgets.
 * Never observes raw chat message deltas (50ms); projects only lightweight widget slices.
 */
object WidgetSyncManager {
    private const val TAG = "WidgetSyncManager"
    private const val ACTIVE_THROTTLE_MS = 1600L

    private val started = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var throttleJob: Job? = null

    fun start(context: Context) {
        if (!started.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        val streamManager = StreamJsonManager.getInstance(appContext)
        val appSettings = AppSettings.getInstance(appContext)
        val modelRepo = DynamicModelRepository.getInstance(appContext)
        val workspaceManager = WorkspaceManager(appContext)
        val authManager = AuthManager(appContext)
        val homeDir = com.androidworkspace.runtime.EnvironmentBootstrapper(appContext).homeDir

        scope.launch {
            var lastSnapshot = WidgetStateStore.readSnapshot(appContext)
            var cachedWorkspaces = runCatching {
                val folders = workspaceManager.listWorkspaces()
                val accessMap = lastSnapshot.workspaces.associate { it.path to it.lastAccessedMs }
                WidgetStateStore.orderWorkspacesForDock(folders, appSettings.activeWorkspace.value, accessMap)
            }.getOrDefault(lastSnapshot.workspaces)

            var lastWorkspacePath = appSettings.activeWorkspace.value

            combine(
                streamManager.liveSteps,
                streamManager.swarmSession,
                streamManager.isGenerating,
                streamManager.activeModel,
                streamManager.sessionTokenUsage,
                streamManager.latestTurnTokenUsage,
                modelRepo.quotaInfo,
                appSettings.activeWorkspace,
                appSettings.setupCompleted,
                appSettings.selectedModel
            ) { values ->
                @Suppress("UNCHECKED_CAST")
                val steps = values[0] as List<com.androidworkspace.model.ChecklistStep>
                val swarm = values[1] as com.androidworkspace.model.SwarmSession
                val isGenerating = values[2] as Boolean
                val activeModel = values[3] as String?
                val sessionTokens = values[4] as com.androidworkspace.model.TokenUsage
                val latestTurnTokens = values[5] as com.androidworkspace.model.TokenUsage
                val quotaInfo = values[6] as com.androidworkspace.runtime.QuotaInfo
                val activeWsPath = values[7] as String
                val setupCompleted = values[8] as Boolean
                val selectedModel = values[9] as String

                val resolvedModel = activeModel?.takeIf { it.isNotBlank() } ?: selectedModel
                val mappedSteps = WidgetStateStore.mapSteps(steps)
                val mappedWorkers = WidgetStateStore.mapSwarmWorkers(swarm)
                val mappedQuota = WidgetStateStore.mapQuotaGroups(quotaInfo)

                val allStepsDone = mappedSteps.isNotEmpty() && mappedSteps.all {
                    it.status.equals("done", ignoreCase = true) ||
                        it.status.equals("completed", ignoreCase = true)
                }
                val now = System.currentTimeMillis()
                val stepsCompletedAt = when {
                    !allStepsDone -> 0L
                    lastSnapshot.stepsCompletedAtMs > 0L -> lastSnapshot.stepsCompletedAtMs
                    else -> now
                }
                val stepsDismissed = if (mappedSteps.isEmpty() || !allStepsDone) false else lastSnapshot.stepsDismissed

                val swarmCompletedAt = when {
                    swarm.isActive -> 0L
                    mappedWorkers.isNotEmpty() && lastSnapshot.swarmActive -> now
                    mappedWorkers.isNotEmpty() -> lastSnapshot.swarmCompletedAtMs
                    else -> 0L
                }

                if (activeWsPath != lastWorkspacePath) {
                    lastWorkspacePath = activeWsPath
                    val folders = runCatching { workspaceManager.listWorkspaces() }.getOrNull()
                    if (folders != null) {
                        val accessMap = lastSnapshot.workspaces.associate { it.path to it.lastAccessedMs } +
                            (activeWsPath to now)
                        cachedWorkspaces = WidgetStateStore.orderWorkspacesForDock(folders, activeWsPath, accessMap)
                    }
                }

                val activeWsName = cachedWorkspaces.firstOrNull { it.path == activeWsPath }?.name
                    ?: File(activeWsPath).name.ifBlank { "Default Home" }

                WidgetStateSnapshot(
                    schemaVersion = 1,
                    ownerPid = Process.myPid(),
                    updatedAtMs = now,
                    setupCompleted = setupCompleted,
                    hasCredentials = authManager.hasSavedCredentials(homeDir),
                    conversationId = streamManager.conversationId.value,
                    isGenerating = isGenerating,
                    activeModel = resolvedModel,
                    steps = mappedSteps,
                    stepsCompletedAtMs = stepsCompletedAt,
                    stepsDismissed = stepsDismissed,
                    swarmActive = swarm.isActive,
                    swarmTitle = swarm.title,
                    swarmWorkers = mappedWorkers,
                    swarmCompletedAtMs = swarmCompletedAt,
                    sessionTotalTokens = sessionTokens.totalTokens,
                    latestTurnTotalTokens = latestTurnTokens.totalTokens,
                    quotaGroups = mappedQuota,
                    quotaRefreshedMs = quotaInfo.lastRefreshedMs,
                    activeWorkspacePath = activeWsPath,
                    activeWorkspaceName = activeWsName,
                    workspaces = cachedWorkspaces
                )
            }
                .distinctUntilChanged { old, new ->
                    old.copy(updatedAtMs = 0L) == new.copy(updatedAtMs = 0L)
                }
                .collect { next ->
                    val terminalTransition =
                        (lastSnapshot.isGenerating && !next.isGenerating) ||
                            (lastSnapshot.swarmActive && !next.swarmActive) ||
                            (lastSnapshot.activeWorkspacePath != next.activeWorkspacePath) ||
                            (lastSnapshot.quotaRefreshedMs != next.quotaRefreshedMs) ||
                            (lastSnapshot.setupCompleted != next.setupCompleted)

                    lastSnapshot = next
                    if (terminalTransition || (!next.isGenerating && !next.swarmActive)) {
                        throttleJob?.cancel()
                        WidgetStateStore.writeSnapshot(appContext, next)
                        updateAllWidgets(appContext)
                    } else {
                        if (throttleJob?.isActive != true) {
                            throttleJob = scope.launch {
                                delay(ACTIVE_THROTTLE_MS)
                                WidgetStateStore.writeSnapshot(appContext, lastSnapshot)
                                updateAllWidgets(appContext)
                            }
                        }
                    }
                }
        }
    }

    fun refreshWorkspacesAsync(context: Context) {
        val appContext = context.applicationContext
        scope.launch {
            runCatching {
                val wm = WorkspaceManager(appContext)
                val activePath = AppSettings.getInstance(appContext).activeWorkspace.value
                val prev = WidgetStateStore.readSnapshot(appContext)
                val accessMap = prev.workspaces.associate { it.path to it.lastAccessedMs }
                val ordered = WidgetStateStore.orderWorkspacesForDock(wm.listWorkspaces(), activePath, accessMap)
                val activeName = ordered.firstOrNull { it.path == activePath }?.name ?: prev.activeWorkspaceName
                val updated = prev.copy(
                    ownerPid = Process.myPid(),
                    updatedAtMs = System.currentTimeMillis(),
                    activeWorkspacePath = activePath,
                    activeWorkspaceName = activeName,
                    workspaces = ordered
                )
                WidgetStateStore.writeSnapshot(appContext, updated)
                WorkspaceDockWidget().updateAll(appContext)
            }.onFailure {
                Log.w(TAG, "Failed refreshing workspace dock: ${it.message}")
            }
        }
    }

    suspend fun updateAllWidgets(context: Context) {
        runCatching { LiveChecklistWidget().updateAll(context) }
        runCatching { SwarmMonitorWidget().updateAll(context) }
        runCatching { TokenQuotaWidget().updateAll(context) }
        runCatching { WorkspaceDockWidget().updateAll(context) }
    }
}
