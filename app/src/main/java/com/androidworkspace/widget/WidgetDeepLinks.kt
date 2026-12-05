package com.androidworkspace.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.glance.GlanceId
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import com.androidworkspace.MainActivity
import com.androidworkspace.chat.StreamJsonManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Canonical deep-link routes and background ActionCallbacks for Android WorkSpace widgets.
 * Every route uses a distinct Intent.data URI so PendingIntent.filterEquals() never collides.
 */
sealed class WidgetRequest {
    data object OpenChat : WidgetRequest()
    data object NewChat : WidgetRequest()
    data object OpenVoice : WidgetRequest()
    data object OpenSwarm : WidgetRequest()
    data object StartSwarm : WidgetRequest()
    data object OpenUsage : WidgetRequest()
    data object OpenWorkspaces : WidgetRequest()
    data object OpenTerminal : WidgetRequest()
    data object OpenSetup : WidgetRequest()
    data class SwitchWorkspace(val path: String) : WidgetRequest()
}

object WidgetDeepLinkRouter {
    const val SCHEME = "androidworkspace"
    const val HOST = "widget"

    private val _pendingRequest = MutableStateFlow<WidgetRequest?>(null)
    val pendingRequest: StateFlow<WidgetRequest?> = _pendingRequest.asStateFlow()

    fun enqueueFromIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != SCHEME || data.host != HOST) return
        val req = when (data.path) {
            "/chat" -> WidgetRequest.OpenChat
            "/new_chat" -> WidgetRequest.NewChat
            "/voice" -> WidgetRequest.OpenVoice
            "/swarm" -> WidgetRequest.OpenSwarm
            "/start_swarm" -> WidgetRequest.StartSwarm
            "/usage" -> WidgetRequest.OpenUsage
            "/workspaces" -> WidgetRequest.OpenWorkspaces
            "/terminal" -> WidgetRequest.OpenTerminal
            "/setup" -> WidgetRequest.OpenSetup
            "/workspace" -> {
                val path = data.getQueryParameter("path").orEmpty()
                if (path.isNotBlank()) WidgetRequest.SwitchWorkspace(path) else WidgetRequest.OpenWorkspaces
            }
            else -> null
        }
        if (req != null) {
            _pendingRequest.value = req
        }
    }

    fun consume(request: WidgetRequest) {
        if (_pendingRequest.value == request) {
            _pendingRequest.value = null
        }
    }

    fun buildIntent(context: Context, path: String, queryPath: String? = null): Intent {
        val builder = Uri.Builder()
            .scheme(SCHEME)
            .authority(HOST)
            .path(path)
        if (!queryPath.isNullOrBlank()) {
            builder.appendQueryParameter("path", queryPath)
        }
        return Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = builder.build()
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
    }

    fun activityAction(context: Context, path: String, queryPath: String? = null): Action =
        actionStartActivity(buildIntent(context, path, queryPath))
}

/**
 * Background-safe ActionCallback for the Swarm Monitor "Stop" button.
 * Calls suspending stopSessionAndAwait() without invoking startService() or killing Terminal sessions.
 */
class StopSwarmActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        StreamJsonManager.getInstance(context).stopSessionAndAwait()
        val prev = WidgetStateStore.readSnapshot(context)
        val updated = prev.copy(
            isGenerating = false,
            swarmActive = false,
            swarmWorkers = prev.swarmWorkers.map { w ->
                if (w.state == "WORKING") w.copy(state = "STOPPED") else w
            },
            updatedAtMs = System.currentTimeMillis()
        )
        WidgetStateStore.writeSnapshot(context, updated)
        WidgetSyncManager.updateAllWidgets(context)
    }
}

fun stopSwarmAction(): Action = actionRunCallback<StopSwarmActionCallback>()
