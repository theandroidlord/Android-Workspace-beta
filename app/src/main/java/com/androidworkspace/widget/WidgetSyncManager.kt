package com.androidworkspace.widget

import android.content.Context
import android.util.Log
import androidx.glance.appwidget.updateAll
import com.androidworkspace.chat.StreamJsonManager
import com.androidworkspace.runtime.AuthManager
import com.androidworkspace.runtime.DynamicModelRepository
import com.androidworkspace.runtime.EnvironmentBootstrapper
import com.androidworkspace.service.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Lightweight, process-death-safe bridge syncing Gemini & Claude/GPT Quota + Daily Token Usage.
 */
object WidgetSyncManager {
    private const val TAG = "WidgetSyncManager"
    private const val TRANSIENT_STATE_MS = 3_000L

    private val started = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val storeMutex = Mutex()
    private val refreshGeneration = AtomicLong(0L)

    @Volatile
    private var activeRefreshJob: Job? = null

    @Volatile
    private var resetIdleJob: Job? = null

    fun start(context: Context) {
        if (!started.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        val streamManager = StreamJsonManager.getInstance(appContext)
        val appSettings = AppSettings.getInstance(appContext)
        val modelRepo = DynamicModelRepository.getInstance(appContext)
        val authManager = AuthManager(appContext)
        val homeDir = EnvironmentBootstrapper(appContext).homeDir

        // 1. Silently accumulate live completed turn tokens per model family
        scope.launch {
            streamManager.turnTokenUsageEvents.collect { (turnUsage, modelName) ->
                storeMutex.withLock {
                    val current = WidgetStateStore.readSnapshot(appContext)
                    val updated = WidgetStateStore.accumulateDailyTurn(current, turnUsage, modelName)
                    WidgetStateStore.writeSnapshot(appContext, updated)
                }
            }
        }

        // 2. Silently persist quota, active model, and auth/setup flags
        scope.launch {
            combine(
                streamManager.activeModel,
                modelRepo.quotaInfo,
                appSettings.setupCompleted,
                appSettings.selectedModel
            ) { activeModel, quotaInfo, setupCompleted, selectedModel ->
                val resolvedModel = activeModel?.takeIf { it.isNotBlank() } ?: selectedModel
                QuotaSyncSlice(
                    setupCompleted = setupCompleted,
                    hasCredentials = authManager.hasSavedCredentials(homeDir),
                    activeModel = resolvedModel,
                    quotaGroups = WidgetStateStore.mapQuotaGroups(quotaInfo),
                    quotaRefreshedMs = quotaInfo.lastRefreshedMs
                )
            }
                .distinctUntilChanged()
                .collect { slice ->
                    storeMutex.withLock {
                        val current = WidgetStateStore.readSnapshot(appContext)
                        val updated = current.copy(
                            updatedAtMs = System.currentTimeMillis(),
                            setupCompleted = slice.setupCompleted,
                            hasCredentials = slice.hasCredentials,
                            activeModel = slice.activeModel,
                            quotaGroups = slice.quotaGroups,
                            quotaRefreshedMs = slice.quotaRefreshedMs
                        )
                        WidgetStateStore.writeSnapshot(appContext, updated)
                    }
                }
        }
    }

    /**
     * Runs one manual /usage refresh and updates BOTH Gemini & Claude widgets:
     * IDLE -> SYNCING -> SYNCED (for 3s) -> IDLE.
     */
    fun requestManualRefresh(context: Context) {
        val appContext = context.applicationContext
        start(appContext)

        if (activeRefreshJob?.isActive == true) return
        resetIdleJob?.cancel()

        val gen = refreshGeneration.incrementAndGet()
        activeRefreshJob = scope.launch {
            val appSettings = AppSettings.getInstance(appContext)
            val modelRepo = DynamicModelRepository.getInstance(appContext)
            val authManager = AuthManager(appContext)
            val homeDir = EnvironmentBootstrapper(appContext).homeDir

            val isAuthed = appSettings.setupCompleted.value && authManager.hasSavedCredentials(homeDir)
            if (!isAuthed) {
                storeMutex.withLock {
                    val cur = WidgetStateStore.readSnapshot(appContext)
                    WidgetStateStore.writeSnapshot(
                        appContext,
                        cur.copy(
                            updatedAtMs = System.currentTimeMillis(),
                            setupCompleted = appSettings.setupCompleted.value,
                            hasCredentials = authManager.hasSavedCredentials(homeDir),
                            refreshState = WidgetRefreshState.IDLE,
                            refreshStateUpdatedAtMs = 0L
                        )
                    )
                    updateWidgets(appContext)
                }
                return@launch
            }

            // Transition to SYNCING
            storeMutex.withLock {
                val cur = WidgetStateStore.readSnapshot(appContext)
                WidgetStateStore.writeSnapshot(
                    appContext,
                    cur.copy(
                        refreshState = WidgetRefreshState.SYNCING,
                        refreshStateUpdatedAtMs = System.currentTimeMillis()
                    )
                )
                updateWidgets(appContext)
            }

            val beforeRefreshedMs = modelRepo.quotaInfo.value.lastRefreshedMs
            modelRepo.refreshModelsAndQuota(forceRefresh = true)

            val stillAuthed = appSettings.setupCompleted.value && authManager.hasSavedCredentials(homeDir)
            val latestQuota = modelRepo.quotaInfo.value
            val refreshedOk = stillAuthed && latestQuota.lastRefreshedMs > beforeRefreshedMs
            val targetState = when {
                !stillAuthed -> WidgetRefreshState.IDLE
                refreshedOk -> WidgetRefreshState.SYNCED
                else -> WidgetRefreshState.ERROR
            }

            val streamManager = StreamJsonManager.getInstance(appContext)
            val resolvedModel = streamManager.activeModel.value?.takeIf { it.isNotBlank() }
                ?: appSettings.selectedModel.value
            storeMutex.withLock {
                val cur = WidgetStateStore.readSnapshot(appContext)
                WidgetStateStore.writeSnapshot(
                    appContext,
                    cur.copy(
                        updatedAtMs = System.currentTimeMillis(),
                        setupCompleted = appSettings.setupCompleted.value,
                        hasCredentials = authManager.hasSavedCredentials(homeDir),
                        activeModel = resolvedModel,
                        quotaGroups = WidgetStateStore.mapQuotaGroups(latestQuota),
                        quotaRefreshedMs = latestQuota.lastRefreshedMs,
                        refreshState = targetState,
                        refreshStateUpdatedAtMs = System.currentTimeMillis()
                    )
                )
                updateWidgets(appContext)
            }

            if (targetState == WidgetRefreshState.SYNCED || targetState == WidgetRefreshState.ERROR) {
                resetIdleJob = scope.launch {
                    delay(TRANSIENT_STATE_MS)
                    if (refreshGeneration.get() != gen) return@launch
                    storeMutex.withLock {
                        if (refreshGeneration.get() != gen) return@withLock
                        val cur = WidgetStateStore.readSnapshot(appContext)
                        if (cur.refreshState == targetState) {
                            WidgetStateStore.writeSnapshot(
                                appContext,
                                cur.copy(
                                    refreshState = WidgetRefreshState.IDLE,
                                    refreshStateUpdatedAtMs = 0L
                                )
                            )
                            updateWidgets(appContext)
                        }
                    }
                }
            }
        }
    }

    suspend fun updateWidgets(context: Context) {
        runCatching { GeminiQuotaWidget().updateAll(context) }
            .onFailure { Log.w(TAG, "Failed updating GeminiQuotaWidget: ${it.message}") }
        runCatching { ClaudeQuotaWidget().updateAll(context) }
            .onFailure { Log.w(TAG, "Failed updating ClaudeQuotaWidget: ${it.message}") }
    }

    private data class QuotaSyncSlice(
        val setupCompleted: Boolean,
        val hasCredentials: Boolean,
        val activeModel: String,
        val quotaGroups: List<WidgetQuotaGroup>,
        val quotaRefreshedMs: Long
    )
}
