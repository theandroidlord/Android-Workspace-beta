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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight, process-death-safe bridge syncing Quota & Daily Token Usage to TokenQuotaWidget.
 */
object WidgetSyncManager {
    private const val TAG = "WidgetSyncManager"

    private val started = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val storeMutex = Mutex()

    fun start(context: Context) {
        if (!started.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        val streamManager = StreamJsonManager.getInstance(appContext)
        val appSettings = AppSettings.getInstance(appContext)
        val modelRepo = DynamicModelRepository.getInstance(appContext)
        val authManager = AuthManager(appContext)
        val homeDir = EnvironmentBootstrapper(appContext).homeDir

        // 1. Accumulate live completed turn tokens into today's persistent daily counter
        scope.launch {
            streamManager.turnTokenUsageEvents.collect { turnUsage ->
                storeMutex.withLock {
                    val current = WidgetStateStore.readSnapshot(appContext)
                    val updated = WidgetStateStore.accumulateDailyTurn(current, turnUsage)
                    WidgetStateStore.writeSnapshot(appContext, updated)
                    updateWidgets(appContext)
                }
            }
        }

        // 2. Sync quota, active model, session tokens, and auth/setup flags
        scope.launch {
            combine(
                streamManager.activeModel,
                streamManager.sessionTokenUsage,
                modelRepo.quotaInfo,
                appSettings.setupCompleted,
                appSettings.selectedModel
            ) { activeModel, sessionTokens, quotaInfo, setupCompleted, selectedModel ->
                val resolvedModel = activeModel?.takeIf { it.isNotBlank() } ?: selectedModel
                QuotaSyncSlice(
                    setupCompleted = setupCompleted,
                    hasCredentials = authManager.hasSavedCredentials(homeDir),
                    activeModel = resolvedModel,
                    sessionTotalTokens = sessionTokens.totalTokens,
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
                            sessionTotalTokens = slice.sessionTotalTokens,
                            quotaGroups = slice.quotaGroups,
                            quotaRefreshedMs = slice.quotaRefreshedMs
                        )
                        WidgetStateStore.writeSnapshot(appContext, updated)
                        updateWidgets(appContext)
                    }
                }
        }
    }

    suspend fun updateWidgets(context: Context) {
        runCatching {
            TokenQuotaWidget().updateAll(context)
        }.onFailure {
            Log.w(TAG, "Failed updating TokenQuotaWidget: ${it.message}")
        }
    }

    private data class QuotaSyncSlice(
        val setupCompleted: Boolean,
        val hasCredentials: Boolean,
        val activeModel: String,
        val sessionTotalTokens: Int,
        val quotaGroups: List<WidgetQuotaGroup>,
        val quotaRefreshedMs: Long
    )
}
