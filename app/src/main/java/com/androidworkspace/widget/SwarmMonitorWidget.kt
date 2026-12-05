package com.androidworkspace.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import com.androidworkspace.R
import com.androidworkspace.model.SwarmWorkerState

class SwarmMonitorWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SwarmMonitorWidget()
}

class SwarmMonitorWidget : GlanceAppWidget() {

    companion object {
        private val SIZE_2X2 = DpSize(110.dp, 110.dp)
        private val SIZE_4X2 = DpSize(250.dp, 110.dp)
    }

    override val sizeMode = SizeMode.Responsive(setOf(SIZE_2X2, SIZE_4X2))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = WidgetStateStore.readSnapshot(context)
        provideContent {
            AgyaWidgetTheme {
                SwarmMonitorContent(context = context, snapshot = snapshot)
            }
        }
    }
}

@Composable
private fun SwarmMonitorContent(
    context: Context,
    snapshot: WidgetStateSnapshot
) {
    val size = LocalSize.current
    val isCompact2x2 = size.width < 200.dp

    val workers = snapshot.swarmWorkers
    val workingCount = workers.count { it.state == SwarmWorkerState.WORKING.name }
    val isSwarmActive = snapshot.swarmActive || workingCount > 0
    val isEngineReady = snapshot.setupCompleted && snapshot.hasCredentials

    if (isCompact2x2) {
        CompactSwarm2x2(
            context = context,
            snapshot = snapshot,
            isSwarmActive = isSwarmActive,
            workingCount = workingCount,
            totalCount = workers.size,
            isEngineReady = isEngineReady
        )
    } else if (isSwarmActive) {
        ExpandedSwarm4x2(
            context = context,
            snapshot = snapshot,
            workingCount = workingCount
        )
    } else {
        IdlePulse4x2(
            context = context,
            snapshot = snapshot,
            isEngineReady = isEngineReady
        )
    }
}

@Composable
private fun CompactSwarm2x2(
    context: Context,
    snapshot: WidgetStateSnapshot,
    isSwarmActive: Boolean,
    workingCount: Int,
    totalCount: Int,
    isEngineReady: Boolean
) {
    val badgeColors = when {
        isSwarmActive -> AgyaWidgetColors.primary()
        isEngineReady -> AgyaWidgetColors.success
        else -> AgyaWidgetColors.neutral()
    }
    val badgeText = when {
        isSwarmActive -> "$workingCount/$totalCount"
        isEngineReady -> "Ready"
        else -> "Offline"
    }
    val statusGlyph = when {
        isSwarmActive -> R.drawable.ic_widget_play
        isEngineReady -> R.drawable.ic_widget_check
        else -> R.drawable.ic_widget_pending
    }
    val statusColor = when {
        isSwarmActive -> GlanceTheme.colors.primary
        isEngineReady -> AgyaWidgetColors.success.accent
        else -> GlanceTheme.colors.onSurfaceVariant
    }
    val shortModel = snapshot.activeModel
        .ifBlank { "WorkSpace" }
        .substringAfterLast('/')
        .take(14)

    Column(
        modifier = GlanceModifier.agyaWidgetRoot(AgyaWidgetSpacing.outerPaddingCompact)
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WorkSpaceSquircleLogo(size = 26.dp, contentDescription = null)
            Spacer(GlanceModifier.defaultWeight())
            Box(
                modifier = GlanceModifier
                    .background(badgeColors.container)
                    .cornerRadius(AgyaWidgetShapes.pillRadius)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = badgeText,
                    style = AgyaWidgetTypography.labelSmall.copy(
                        color = badgeColors.onContainer
                    ),
                    maxLines = 1
                )
            }
        }

        Spacer(GlanceModifier.defaultWeight())

        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                provider = ImageProvider(statusGlyph),
                contentDescription = null,
                colorFilter = ColorFilter.tint(statusColor),
                modifier = GlanceModifier.size(14.dp)
            )
            Spacer(GlanceModifier.width(6.dp))
            Text(
                text = if (isSwarmActive) "Swarm active" else shortModel,
                style = AgyaWidgetTypography.labelMedium.copy(
                    color = GlanceTheme.colors.onSurface,
                    fontWeight = FontWeight.Medium
                ),
                maxLines = 1
            )
        }

        Spacer(GlanceModifier.height(8.dp))

        val ctaAction = when {
            !snapshot.setupCompleted -> WidgetDeepLinkRouter.activityAction(context, "/setup")
            isSwarmActive -> WidgetDeepLinkRouter.activityAction(context, "/swarm")
            else -> WidgetDeepLinkRouter.activityAction(context, "/start_swarm")
        }
        Box(
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(48.dp)
                .background(GlanceTheme.colors.primaryContainer)
                .cornerRadius(AgyaWidgetShapes.pillRadius)
                .clickable(ctaAction),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = when {
                    !snapshot.setupCompleted -> "Setup"
                    isSwarmActive -> "Open"
                    else -> "/swarm"
                },
                style = AgyaWidgetTypography.labelLarge.copy(
                    color = GlanceTheme.colors.onPrimaryContainer
                ),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ExpandedSwarm4x2(
    context: Context,
    snapshot: WidgetStateSnapshot,
    workingCount: Int
) {
    val workers = snapshot.swarmWorkers
    val maxWorkerRows = if (LocalSize.current.height < 130.dp) 2 else 3

    Column(
        modifier = GlanceModifier.agyaWidgetRoot(AgyaWidgetSpacing.outerPaddingStandard)
    ) {
        AgyaWidgetHeader(
            title = snapshot.swarmTitle.ifBlank { "Swarm" },
            statusLabel = "$workingCount/${workers.size} Working",
            statusColors = AgyaWidgetColors.primary(),
            logoSize = 24.dp
        )
        Spacer(GlanceModifier.height(6.dp))

        Column(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
            workers.take(maxWorkerRows).forEach { worker ->
                val iconRes = when (worker.state) {
                    SwarmWorkerState.WORKING.name -> R.drawable.ic_widget_play
                    SwarmWorkerState.COMPLETED.name -> R.drawable.ic_widget_check
                    SwarmWorkerState.FAILED.name -> R.drawable.ic_widget_error
                    else -> R.drawable.ic_widget_pending
                }
                val iconTint = when (worker.state) {
                    SwarmWorkerState.WORKING.name -> GlanceTheme.colors.primary
                    SwarmWorkerState.COMPLETED.name -> AgyaWidgetColors.success.accent
                    SwarmWorkerState.FAILED.name -> GlanceTheme.colors.error
                    else -> GlanceTheme.colors.onSurfaceVariant
                }
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .padding(vertical = 1.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        provider = ImageProvider(iconRes),
                        contentDescription = worker.state,
                        colorFilter = ColorFilter.tint(iconTint),
                        modifier = GlanceModifier.size(12.dp)
                    )
                    Spacer(GlanceModifier.width(6.dp))
                    Text(
                        text = worker.name,
                        style = AgyaWidgetTypography.labelMedium.copy(
                            color = GlanceTheme.colors.onSurface
                        ),
                        maxLines = 1
                    )
                    Spacer(GlanceModifier.width(6.dp))
                    Text(
                        text = worker.currentTask.ifBlank { worker.state.lowercase() },
                        style = AgyaWidgetTypography.bodySmall.copy(
                            color = GlanceTheme.colors.onSurfaceVariant
                        ),
                        maxLines = 1,
                        modifier = GlanceModifier.defaultWeight()
                    )
                }
            }
        }

        Spacer(GlanceModifier.height(6.dp))

        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = GlanceModifier
                    .defaultWeight()
                    .height(48.dp)
                    .background(GlanceTheme.colors.primaryContainer)
                    .cornerRadius(AgyaWidgetShapes.pillRadius)
                    .clickable(WidgetDeepLinkRouter.activityAction(context, "/swarm")),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Open Swarm",
                    style = AgyaWidgetTypography.labelLarge.copy(
                        color = GlanceTheme.colors.onPrimaryContainer
                    ),
                    maxLines = 1
                )
            }
            Spacer(GlanceModifier.width(8.dp))
            Row(
                modifier = GlanceModifier
                    .width(92.dp)
                    .height(48.dp)
                    .background(GlanceTheme.colors.errorContainer)
                    .cornerRadius(AgyaWidgetShapes.pillRadius)
                    .clickable(stopSwarmAction())
                    .padding(horizontal = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_stop),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onErrorContainer),
                    modifier = GlanceModifier.size(16.dp)
                )
                Spacer(GlanceModifier.width(4.dp))
                Text(
                    text = "Stop",
                    style = AgyaWidgetTypography.labelLarge.copy(
                        color = GlanceTheme.colors.onErrorContainer
                    ),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun IdlePulse4x2(
    context: Context,
    snapshot: WidgetStateSnapshot,
    isEngineReady: Boolean
) {
    val lastSwarmCount = snapshot.swarmWorkers.size
    val statusColors = when {
        !snapshot.setupCompleted -> AgyaWidgetColors.warning
        isEngineReady -> AgyaWidgetColors.success
        else -> AgyaWidgetColors.neutral()
    }
    val statusLabel = when {
        !snapshot.setupCompleted -> "Setup"
        isEngineReady -> "Ready"
        else -> "Offline"
    }

    Column(
        modifier = GlanceModifier.agyaWidgetRoot(AgyaWidgetSpacing.outerPaddingStandard)
    ) {
        AgyaWidgetHeader(
            title = "Swarm & Pulse",
            statusLabel = statusLabel,
            statusColors = statusColors,
            logoSize = 24.dp
        )
        Spacer(GlanceModifier.height(6.dp))
        Column(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
            Text(
                text = when {
                    !snapshot.setupCompleted -> "Complete setup to launch agent swarms"
                    lastSwarmCount > 0 -> "Last swarm: $lastSwarmCount workers · ${snapshot.activeModel}"
                    snapshot.activeModel.isNotBlank() -> "Model: ${snapshot.activeModel}"
                    else -> "Engine ready for /swarm"
                },
                style = AgyaWidgetTypography.bodySmall.copy(
                    color = GlanceTheme.colors.onSurfaceVariant
                ),
                maxLines = 1
            )
            if (snapshot.activeWorkspaceName.isNotBlank()) {
                Spacer(GlanceModifier.height(2.dp))
                Text(
                    text = "Workspace: ${snapshot.activeWorkspaceName}",
                    style = AgyaWidgetTypography.bodySmall.copy(
                        color = GlanceTheme.colors.onSurfaceVariant
                    ),
                    maxLines = 1
                )
            }
        }
        Spacer(GlanceModifier.height(6.dp))
        val ctaAction = if (!snapshot.setupCompleted) {
            WidgetDeepLinkRouter.activityAction(context, "/setup")
        } else {
            WidgetDeepLinkRouter.activityAction(context, "/start_swarm")
        }
        Box(
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(48.dp)
                .background(GlanceTheme.colors.primary)
                .cornerRadius(AgyaWidgetShapes.pillRadius)
                .clickable(ctaAction),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (!snapshot.setupCompleted) "Complete Setup" else "Start /swarm",
                style = AgyaWidgetTypography.labelLarge.copy(
                    color = GlanceTheme.colors.onPrimary
                ),
                maxLines = 1
            )
        }
    }
}
