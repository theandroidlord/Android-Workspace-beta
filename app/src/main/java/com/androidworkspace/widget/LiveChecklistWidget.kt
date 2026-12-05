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

class LiveChecklistWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = LiveChecklistWidget()
}

class LiveChecklistWidget : GlanceAppWidget() {

    companion object {
        private const val COMPLETED_PIVOT_MS = 5 * 60_000L
        private val SIZE_4X2 = DpSize(250.dp, 110.dp)
        private val SIZE_4X3 = DpSize(250.dp, 180.dp)
        private val SIZE_4X4 = DpSize(250.dp, 250.dp)
    }

    override val sizeMode = SizeMode.Responsive(setOf(SIZE_4X2, SIZE_4X3, SIZE_4X4))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = WidgetStateStore.readSnapshot(context)
        provideContent {
            AgyaWidgetTheme {
                LiveChecklistContent(context = context, snapshot = snapshot)
            }
        }
    }
}

@Composable
private fun LiveChecklistContent(
    context: Context,
    snapshot: WidgetStateSnapshot
) {
    val size = LocalSize.current
    val now = System.currentTimeMillis()
    val isSetupIncomplete = !snapshot.setupCompleted

    val steps = snapshot.steps
    val doneCount = steps.count {
        it.status.equals("done", ignoreCase = true) ||
            it.status.equals("completed", ignoreCase = true)
    }
    val allDone = steps.isNotEmpty() && doneCount == steps.size
    val completedAgoMs = if (allDone && snapshot.stepsCompletedAtMs > 0L) {
        (now - snapshot.stepsCompletedAtMs).coerceAtLeast(0L)
    } else 0L

    val showActiveChecklist = !isSetupIncomplete &&
        steps.isNotEmpty() &&
        !snapshot.stepsDismissed &&
        (!allDone || completedAgoMs <= 5 * 60_000L)

    if (showActiveChecklist) {
        val maxRows = when {
            size.height >= 210.dp -> 6
            size.height >= 150.dp -> 4
            else -> 3
        }
        val prioritized = prioritizeChecklistSteps(steps, maxRows)
        val hiddenCount = (steps.size - prioritized.size).coerceAtLeast(0)
        val pillColors = if (allDone) AgyaWidgetColors.success else AgyaWidgetColors.primary()

        Column(
            modifier = GlanceModifier
                .agyaWidgetRoot(AgyaWidgetSpacing.outerPaddingStandard)
                .clickable(WidgetDeepLinkRouter.activityAction(context, "/chat"))
        ) {
            AgyaWidgetHeader(
                title = snapshot.activeWorkspaceName.ifBlank { "WorkSpace Steps" },
                statusLabel = "$doneCount/${steps.size}",
                statusColors = pillColors
            )
            Spacer(GlanceModifier.height(8.dp))
            Column(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                prioritized.forEachIndexed { idx, step ->
                    ChecklistStepRow(step)
                    if (idx < prioritized.lastIndex) {
                        Spacer(GlanceModifier.height(4.dp))
                    }
                }
            }
            if (hiddenCount > 0) {
                Spacer(GlanceModifier.height(4.dp))
                Text(
                    text = "+$hiddenCount more",
                    style = AgyaWidgetTypography.labelSmall.copy(
                        color = GlanceTheme.colors.onSurfaceVariant
                    ),
                    maxLines = 1
                )
            }
        }
    } else {
        // Pivot to Recent Activity & Quick Launch or Setup Recovery
        val statusText = when {
            isSetupIncomplete -> "Setup"
            allDone -> "Done"
            !snapshot.hasCredentials -> "Offline"
            else -> "Ready"
        }
        val statusColors = when {
            isSetupIncomplete -> AgyaWidgetColors.warning
            allDone -> AgyaWidgetColors.success
            else -> AgyaWidgetColors.neutral()
        }

        Column(
            modifier = GlanceModifier.agyaWidgetRoot(AgyaWidgetSpacing.outerPaddingStandard)
        ) {
            AgyaWidgetHeader(
                title = if (isSetupIncomplete) "Setup Incomplete"
                else snapshot.activeWorkspaceName.ifBlank { "Android WorkSpace" },
                statusLabel = statusText,
                statusColors = statusColors
            )
            Spacer(GlanceModifier.height(4.dp))
            Text(
                text = when {
                    isSetupIncomplete -> "Complete setup to run workspace tasks"
                    allDone && completedAgoMs > 0L ->
                        "Last task: $doneCount/${steps.size} done · ${completedAgoMs / 60_000L}m ago"
                    snapshot.activeModel.isNotBlank() -> "Model: ${snapshot.activeModel}"
                    else -> "Ready in ${snapshot.activeWorkspaceName.ifBlank { "Default Home" }}"
                },
                style = AgyaWidgetTypography.bodySmall.copy(
                    color = GlanceTheme.colors.onSurfaceVariant
                ),
                maxLines = 1
            )
            Spacer(GlanceModifier.defaultWeight())

            if (isSetupIncomplete) {
                Box(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(GlanceTheme.colors.primary)
                        .cornerRadius(AgyaWidgetShapes.pillRadius)
                        .clickable(WidgetDeepLinkRouter.activityAction(context, "/setup")),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Complete Setup",
                        style = AgyaWidgetTypography.labelLarge.copy(
                            color = GlanceTheme.colors.onPrimary
                        ),
                        maxLines = 1
                    )
                }
            } else {
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = GlanceModifier
                            .defaultWeight()
                            .height(48.dp)
                            .background(GlanceTheme.colors.primaryContainer)
                            .cornerRadius(AgyaWidgetShapes.pillRadius)
                            .clickable(WidgetDeepLinkRouter.activityAction(context, "/new_chat"))
                            .padding(horizontal = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            provider = ImageProvider(R.drawable.ic_widget_add),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimaryContainer),
                            modifier = GlanceModifier.size(18.dp)
                        )
                        Spacer(GlanceModifier.width(6.dp))
                        Text(
                            text = "New Chat",
                            style = AgyaWidgetTypography.labelLarge.copy(
                                color = GlanceTheme.colors.onPrimaryContainer
                            ),
                            maxLines = 1
                        )
                    }
                    Spacer(GlanceModifier.width(8.dp))
                    Box(
                        modifier = GlanceModifier
                            .size(48.dp)
                            .background(GlanceTheme.colors.secondaryContainer)
                            .cornerRadius(AgyaWidgetShapes.pillRadius)
                            .clickable(WidgetDeepLinkRouter.activityAction(context, "/voice")),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            provider = ImageProvider(R.drawable.ic_widget_mic),
                            contentDescription = "Start Live Voice",
                            colorFilter = ColorFilter.tint(GlanceTheme.colors.onSecondaryContainer),
                            modifier = GlanceModifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChecklistStepRow(step: WidgetStepItem) {
    val status = step.status.lowercase()
    val iconRes = when (status) {
        "done", "completed" -> R.drawable.ic_widget_check
        "in_progress" -> R.drawable.ic_widget_play
        "failed", "error" -> R.drawable.ic_widget_error
        else -> R.drawable.ic_widget_pending
    }
    val spokenStatus = when (status) {
        "done", "completed" -> "Done"
        "in_progress" -> "In progress"
        "failed", "error" -> "Failed"
        else -> "Pending"
    }
    val iconTint = when (status) {
        "done", "completed" -> AgyaWidgetColors.success.accent
        "in_progress" -> GlanceTheme.colors.primary
        "failed", "error" -> GlanceTheme.colors.error
        else -> GlanceTheme.colors.outline
    }
    val textColor = when (status) {
        "in_progress" -> GlanceTheme.colors.onSurface
        "failed", "error" -> GlanceTheme.colors.onErrorContainer
        else -> GlanceTheme.colors.onSurfaceVariant
    }
    val rowMod = when (status) {
        "in_progress" -> GlanceModifier
            .background(GlanceTheme.colors.primaryContainer)
            .cornerRadius(8.dp)
        "failed", "error" -> GlanceModifier
            .background(GlanceTheme.colors.errorContainer)
            .cornerRadius(8.dp)
        else -> GlanceModifier
    }

    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .then(rowMod)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            provider = ImageProvider(iconRes),
            contentDescription = spokenStatus,
            colorFilter = ColorFilter.tint(iconTint),
            modifier = GlanceModifier.size(14.dp)
        )
        Spacer(GlanceModifier.width(8.dp))
        Text(
            text = step.title,
            style = AgyaWidgetTypography.bodySmall.copy(
                color = textColor,
                fontWeight = if (status == "in_progress") FontWeight.Medium else FontWeight.Normal
            ),
            maxLines = 1,
            modifier = GlanceModifier.defaultWeight()
        )
    }
}

private fun prioritizeChecklistSteps(
    steps: List<WidgetStepItem>,
    maxRows: Int
): List<WidgetStepItem> {
    if (steps.size <= maxRows) return steps
    val focusIdx = steps.indexOfFirst {
        it.status.equals("in_progress", ignoreCase = true) ||
            it.status.equals("failed", ignoreCase = true)
    }
    if (focusIdx < 0) return steps.take(maxRows)
    val start = (focusIdx - 1).coerceAtLeast(0).coerceAtMost(steps.size - maxRows)
    return steps.subList(start, start + maxRows)
}
