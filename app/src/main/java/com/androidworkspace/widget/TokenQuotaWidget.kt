package com.androidworkspace.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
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
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import com.androidworkspace.R
import kotlin.math.cos
import kotlin.math.sin

class TokenQuotaWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TokenQuotaWidget()
}

class TokenQuotaWidget : GlanceAppWidget() {

    companion object {
        private val SIZE_2X2 = DpSize(110.dp, 110.dp)
        private val SIZE_4X2 = DpSize(215.dp, 110.dp)
    }

    override val sizeMode = SizeMode.Responsive(setOf(SIZE_2X2, SIZE_4X2))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = WidgetStateStore.readSnapshot(context)
        provideContent {
            AgyaWidgetTheme {
                TokenQuotaContent(context = context, snapshot = snapshot)
            }
        }
    }
}

@Composable
private fun TokenQuotaContent(
    context: Context,
    snapshot: WidgetStateSnapshot
) {
    val size = LocalSize.current
    val glanceContext = LocalContext.current
    val isWide4x2 = size.width >= 215.dp
    val isAuthenticated = snapshot.setupCompleted && snapshot.hasCredentials

    val selectedGroup = WidgetStateStore.selectQuotaGroup(
        groups = snapshot.quotaGroups,
        activeModel = snapshot.activeModel
    )
    // Guard against stale cached quota when signed out / setup incomplete,
    // and against QuotaWindow.remainingPercent defaulting to 100f when remainingFraction == -1f.
    val hasQuota = isAuthenticated && selectedGroup != null && selectedGroup.hasValidQuota
    val fraction = if (hasQuota) selectedGroup!!.remainingFraction.coerceIn(0f, 1f) else 0f
    val percentInt = if (hasQuota) selectedGroup!!.remainingPercentInt else 0
    val isExhausted = hasQuota && (fraction <= 0f || percentInt <= 0)
    val isLow = hasQuota && !isExhausted && percentInt in 1..25

    val trackArgb = GlanceTheme.colors.outlineVariant.getColor(glanceContext).toArgb()
    val activeArgb = when {
        !hasQuota -> trackArgb
        isExhausted -> GlanceTheme.colors.error.getColor(glanceContext).toArgb()
        isLow -> AgyaWidgetColors.warning.accent.getColor(glanceContext).toArgb()
        else -> GlanceTheme.colors.primary.getColor(glanceContext).toArgb()
    }

    val gaugeBitmap = renderQuotaArcBitmap(
        fraction = fraction,
        hasQuota = hasQuota,
        isExhausted = isExhausted,
        trackColorArgb = trackArgb,
        activeColorArgb = activeArgb
    )

    val groupLabel = selectedGroup?.groupName
        ?.replace(" Models", "", ignoreCase = true)
        ?.replace(" models", "", ignoreCase = true)
        ?.ifBlank { "Quota" }
        ?: snapshot.activeModel.ifBlank { "WorkSpace Quota" }

    val resetText = when {
        hasQuota -> formatResetCountdown(selectedGroup!!.resetsAtEpochMs)
            .ifBlank { if (isExhausted) "Limit reached" else "Synced" }
        !snapshot.setupCompleted -> "Finish setup"
        !snapshot.hasCredentials -> "Sign in to sync"
        else -> "Tap to sync"
    }

    val primaryAction = if (isAuthenticated) {
        WidgetDeepLinkRouter.activityAction(context, "/usage")
    } else {
        WidgetDeepLinkRouter.activityAction(context, "/setup")
    }

    if (isWide4x2) {
        WideQuotaAndDailyTokens4x2(
            snapshot = snapshot,
            groupLabel = groupLabel,
            hasQuota = hasQuota,
            percentInt = percentInt,
            isExhausted = isExhausted,
            isLow = isLow,
            isAuthenticated = isAuthenticated,
            resetText = resetText,
            gaugeBitmap = gaugeBitmap,
            primaryAction = primaryAction
        )
    } else {
        CompactQuotaAndDailyTokens2x2(
            snapshot = snapshot,
            groupLabel = groupLabel,
            hasQuota = hasQuota,
            percentInt = percentInt,
            isExhausted = isExhausted,
            isLow = isLow,
            isAuthenticated = isAuthenticated,
            resetText = resetText,
            gaugeBitmap = gaugeBitmap,
            primaryAction = primaryAction
        )
    }
}

@Composable
private fun CompactQuotaAndDailyTokens2x2(
    snapshot: WidgetStateSnapshot,
    groupLabel: String,
    hasQuota: Boolean,
    percentInt: Int,
    isExhausted: Boolean,
    isLow: Boolean,
    isAuthenticated: Boolean,
    resetText: String,
    gaugeBitmap: Bitmap,
    primaryAction: Action
) {
    val gaugeSubLabel = when {
        isExhausted -> "Limit"
        isLow -> "Low"
        hasQuota -> "left"
        else -> "No data"
    }
    val gaugeSemanticDesc = if (hasQuota) {
        "$percentInt percent quota $gaugeSubLabel. $resetText"
    } else {
        "Quota unavailable. $resetText"
    }

    Column(
        modifier = GlanceModifier
            .agyaWidgetRoot(8.dp)
            .clickable(primaryAction)
    ) {
        // Header: Brand Squircle + Active Model Group
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WorkSpaceSquircleLogo(size = 22.dp, contentDescription = "Android WorkSpace")
            Spacer(GlanceModifier.width(6.dp))
            Text(
                text = groupLabel,
                style = AgyaWidgetTypography.titleSmall.copy(
                    color = GlanceTheme.colors.onSurface
                ),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight()
            )
        }

        // Center Arc Gauge
        Box(
            modifier = GlanceModifier
                .fillMaxWidth()
                .defaultWeight()
                .semantics { contentDescription = gaugeSemanticDesc },
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = GlanceModifier.size(54.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        provider = ImageProvider(gaugeBitmap),
                        contentDescription = null,
                        modifier = GlanceModifier.size(54.dp)
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = if (hasQuota) "$percentInt%" else "--%",
                            style = AgyaWidgetTypography.labelLarge.copy(
                                color = if (hasQuota) GlanceTheme.colors.onSurface else GlanceTheme.colors.onSurfaceVariant,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                        Text(
                            text = gaugeSubLabel,
                            style = AgyaWidgetTypography.labelSmall.copy(
                                color = if (isExhausted) GlanceTheme.colors.error else GlanceTheme.colors.onSurfaceVariant
                            ),
                            maxLines = 1
                        )
                    }
                }
                Text(
                    text = resetText,
                    style = AgyaWidgetTypography.labelSmall.copy(
                        color = GlanceTheme.colors.onSurfaceVariant
                    ),
                    maxLines = 1
                )
            }
        }

        Spacer(GlanceModifier.height(2.dp))

        // Bottom Daily Token / Recovery Pill (natural height so gauge isn't crushed at 110dp)
        val hasDailyUsage = snapshot.dailyTotalTokens > 0L
        val showSetupPill = !snapshot.setupCompleted && !hasDailyUsage
        val showOfflinePill = !isAuthenticated && !hasDailyUsage
        val pillBg = if (showSetupPill || showOfflinePill) {
            GlanceTheme.colors.secondaryContainer
        } else {
            GlanceTheme.colors.surfaceVariant
        }
        val pillFg = if (showSetupPill || showOfflinePill) {
            GlanceTheme.colors.onSecondaryContainer
        } else {
            GlanceTheme.colors.onSurface
        }
        val pillLabel = when {
            showSetupPill -> "Finish setup"
            showOfflinePill -> "Offline · Sign in"
            else -> "Today: ${formatCompactCount(snapshot.dailyTotalTokens)}"
        }
        val pillSemanticDesc = when {
            showSetupPill -> "Setup incomplete. Tap to finish setup"
            showOfflinePill -> "Offline. Tap to sign in"
            else -> "Used today: ${snapshot.dailyTotalTokens} tokens"
        }

        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(pillBg)
                .cornerRadius(AgyaWidgetShapes.compactTileRadius)
                .padding(horizontal = 8.dp, vertical = 5.dp)
                .semantics { contentDescription = pillSemanticDesc },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                provider = ImageProvider(
                    if (showSetupPill || showOfflinePill) R.drawable.ic_widget_error else R.drawable.ic_widget_token
                ),
                contentDescription = null,
                colorFilter = ColorFilter.tint(pillFg),
                modifier = GlanceModifier.size(13.dp)
            )
            Spacer(GlanceModifier.width(5.dp))
            Text(
                text = pillLabel,
                style = AgyaWidgetTypography.labelSmall.copy(
                    color = pillFg,
                    fontWeight = FontWeight.Medium
                ),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun WideQuotaAndDailyTokens4x2(
    snapshot: WidgetStateSnapshot,
    groupLabel: String,
    hasQuota: Boolean,
    percentInt: Int,
    isExhausted: Boolean,
    isLow: Boolean,
    isAuthenticated: Boolean,
    resetText: String,
    gaugeBitmap: Bitmap,
    primaryAction: Action
) {
    val statusLabel = when {
        !snapshot.setupCompleted -> "Setup"
        !isAuthenticated -> "Offline"
        isExhausted -> "Limit"
        isLow -> "Low"
        hasQuota -> "Synced"
        else -> "No data"
    }
    val statusColors = when {
        !snapshot.setupCompleted -> AgyaWidgetColors.warning
        !isAuthenticated -> AgyaWidgetColors.neutral()
        isExhausted -> AgyaWidgetColors.error()
        isLow -> AgyaWidgetColors.warning
        hasQuota -> AgyaWidgetColors.success
        else -> AgyaWidgetColors.neutral()
    }

    val hasUsage = snapshot.dailyTotalTokens > 0L || snapshot.dailyTurnCount > 0
    val gaugeSubLabel = when {
        isExhausted -> "Limit"
        isLow -> "Low"
        hasQuota -> "left"
        else -> "No data"
    }
    val gaugeSemanticDesc = if (hasQuota) {
        "$percentInt percent quota $gaugeSubLabel. $resetText"
    } else {
        "Quota unavailable. $resetText"
    }

    Column(
        modifier = GlanceModifier
            .agyaWidgetRoot(AgyaWidgetSpacing.outerPaddingCompact)
            .clickable(primaryAction)
    ) {
        AgyaWidgetHeader(
            title = "$groupLabel · Quota",
            statusLabel = statusLabel,
            statusColors = statusColors,
            logoSize = 24.dp
        )
        Spacer(GlanceModifier.height(4.dp))

        Row(
            modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Quota Arc Gauge + Reset Countdown
            Column(
                modifier = GlanceModifier
                    .width(78.dp)
                    .fillMaxHeight()
                    .semantics { contentDescription = gaugeSemanticDesc },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = GlanceModifier.size(56.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        provider = ImageProvider(gaugeBitmap),
                        contentDescription = null,
                        modifier = GlanceModifier.size(56.dp)
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = if (hasQuota) "$percentInt%" else "--%",
                            style = AgyaWidgetTypography.monoMetric.copy(
                                color = if (hasQuota) GlanceTheme.colors.onSurface else GlanceTheme.colors.onSurfaceVariant
                            ),
                            maxLines = 1
                        )
                        Text(
                            text = gaugeSubLabel,
                            style = AgyaWidgetTypography.labelSmall.copy(
                                color = if (isExhausted) GlanceTheme.colors.error else GlanceTheme.colors.onSurfaceVariant
                            ),
                            maxLines = 1
                        )
                    }
                }
                Text(
                    text = resetText,
                    style = AgyaWidgetTypography.labelSmall.copy(
                        color = GlanceTheme.colors.onSurfaceVariant
                    ),
                    maxLines = 1
                )
            }

            Spacer(GlanceModifier.width(8.dp))

            // Right: Tonal Daily Token Consumption Card
            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .fillMaxHeight()
                    .background(GlanceTheme.colors.surfaceVariant)
                    .cornerRadius(AgyaWidgetShapes.innerCardRadius)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_token),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
                        modifier = GlanceModifier.size(13.dp)
                    )
                    Spacer(GlanceModifier.width(4.dp))
                    Text(
                        text = "Used Today",
                        style = AgyaWidgetTypography.labelSmall.copy(
                            color = GlanceTheme.colors.onSurfaceVariant
                        ),
                        maxLines = 1,
                        modifier = GlanceModifier.defaultWeight()
                    )
                    if (hasUsage) {
                        Text(
                            text = "${snapshot.dailyTurnCount} turns",
                            style = AgyaWidgetTypography.labelSmall.copy(
                                color = GlanceTheme.colors.onSurfaceVariant
                            ),
                            maxLines = 1
                        )
                    }
                }

                Spacer(GlanceModifier.height(2.dp))

                when {
                    !snapshot.setupCompleted && !hasUsage -> {
                        Text(
                            text = "Finish setup",
                            style = AgyaWidgetTypography.titleSmall.copy(
                                color = GlanceTheme.colors.onSurface
                            ),
                            maxLines = 1
                        )
                        Spacer(GlanceModifier.height(2.dp))
                        Text(
                            text = "Track daily token usage",
                            style = AgyaWidgetTypography.labelSmall.copy(
                                color = GlanceTheme.colors.onSurfaceVariant
                            ),
                            maxLines = 1
                        )
                    }
                    !isAuthenticated && !hasUsage -> {
                        Text(
                            text = "Sign in to track",
                            style = AgyaWidgetTypography.titleSmall.copy(
                                color = GlanceTheme.colors.onSurface
                            ),
                            maxLines = 1
                        )
                        Spacer(GlanceModifier.height(2.dp))
                        Text(
                            text = "Daily tokens & turns",
                            style = AgyaWidgetTypography.labelSmall.copy(
                                color = GlanceTheme.colors.onSurfaceVariant
                            ),
                            maxLines = 1
                        )
                    }
                    !hasUsage -> {
                        Text(
                            text = "0 tok",
                            style = AgyaWidgetTypography.monoMetricHero.copy(
                                color = GlanceTheme.colors.onSurfaceVariant
                            ),
                            maxLines = 1
                        )
                        Spacer(GlanceModifier.height(2.dp))
                        Text(
                            text = "No usage recorded today",
                            style = AgyaWidgetTypography.labelSmall.copy(
                                color = GlanceTheme.colors.onSurfaceVariant
                            ),
                            maxLines = 1
                        )
                    }
                    else -> {
                        Text(
                            text = formatCompactTokens(snapshot.dailyTotalTokens),
                            style = AgyaWidgetTypography.monoMetricHero.copy(
                                color = GlanceTheme.colors.onSurface
                            ),
                            maxLines = 1,
                            modifier = GlanceModifier.semantics {
                                contentDescription = "${snapshot.dailyTotalTokens} tokens used today"
                            }
                        )
                        Spacer(GlanceModifier.height(3.dp))
                        Row(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .semantics {
                                    contentDescription = "Input ${snapshot.dailyInputTokens} tokens, Output ${snapshot.dailyOutputTokens} tokens, Thinking ${snapshot.dailyThinkingTokens} tokens"
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TokenBreakdownCell(
                                label = "In",
                                count = snapshot.dailyInputTokens,
                                modifier = GlanceModifier.defaultWeight()
                            )
                            TokenBreakdownCell(
                                label = "Out",
                                count = snapshot.dailyOutputTokens,
                                modifier = GlanceModifier.defaultWeight()
                            )
                            TokenBreakdownCell(
                                label = "Thk",
                                count = snapshot.dailyThinkingTokens,
                                modifier = GlanceModifier.defaultWeight()
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TokenBreakdownCell(
    label: String,
    count: Long,
    modifier: GlanceModifier = GlanceModifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "$label ",
            style = AgyaWidgetTypography.labelSmall.copy(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontWeight = FontWeight.Normal
            ),
            maxLines = 1
        )
        Text(
            text = formatCompactCount(count),
            style = AgyaWidgetTypography.labelSmall.copy(
                color = GlanceTheme.colors.onSurface,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
    }
}

private fun renderQuotaArcBitmap(
    fraction: Float,
    hasQuota: Boolean,
    isExhausted: Boolean,
    trackColorArgb: Int,
    activeColorArgb: Int
): Bitmap {
    val sizePx = 240
    val strokePx = 20f
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    val pad = strokePx / 2f + 4f
    val rect = RectF(pad, pad, sizePx - pad, sizePx - pad)

    val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokePx
        strokeCap = Paint.Cap.ROUND
        color = if (isExhausted) {
            (activeColorArgb and 0x00FFFFFF) or (0x47 shl 24)
        } else {
            (trackColorArgb and 0x00FFFFFF) or (0x8C shl 24)
        }
    }
    canvas.drawArc(rect, 135f, 270f, false, trackPaint)

    if (hasQuota) {
        val tickAngleRad = Math.toRadians((135f + 270f * 0.25f).toDouble())
        val radius = (sizePx / 2f) - pad
        val cx = sizePx / 2f
        val cy = sizePx / 2f
        val innerR = radius - strokePx * 0.35f
        val outerR = radius + strokePx * 0.35f
        val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            strokeCap = Paint.Cap.ROUND
            color = (trackColorArgb and 0x00FFFFFF) or (0xB3 shl 24)
        }
        canvas.drawLine(
            (cx + innerR * cos(tickAngleRad)).toFloat(),
            (cy + innerR * sin(tickAngleRad)).toFloat(),
            (cx + outerR * cos(tickAngleRad)).toFloat(),
            (cy + outerR * sin(tickAngleRad)).toFloat(),
            tickPaint
        )
    }

    if (hasQuota && !isExhausted && fraction > 0f) {
        val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            strokeCap = Paint.Cap.ROUND
            color = activeColorArgb
        }
        canvas.drawArc(rect, 135f, 270f * fraction.coerceIn(0f, 1f), false, activePaint)
    } else if (isExhausted) {
        val capPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            strokeCap = Paint.Cap.ROUND
            color = activeColorArgb
        }
        canvas.drawArc(rect, 135f, 1f, false, capPaint)
    }

    return bitmap
}
