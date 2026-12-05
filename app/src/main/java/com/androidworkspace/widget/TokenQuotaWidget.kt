package com.androidworkspace.widget

import android.content.Context
import android.content.res.Configuration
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
import com.androidworkspace.ui.theme.ExpressiveDarkColorScheme
import com.androidworkspace.ui.theme.ExpressiveLightColorScheme

class TokenQuotaWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TokenQuotaWidget()
}

class TokenQuotaWidget : GlanceAppWidget() {

    companion object {
        private val SIZE_COMPACT = DpSize(110.dp, 110.dp)
        private val SIZE_EXPANDED = DpSize(180.dp, 180.dp)
    }

    override val sizeMode = SizeMode.Responsive(setOf(SIZE_COMPACT, SIZE_EXPANDED))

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
    val isDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES

    val selectedGroup = WidgetStateStore.selectQuotaGroup(
        groups = snapshot.quotaGroups,
        activeModel = snapshot.activeModel
    )
    // Crucial: QuotaWindow.remainingPercent defaults to 100f when remainingFraction == -1f.
    // Always guard with hasValidQuota (remainingFraction >= 0f).
    val hasQuota = selectedGroup != null && selectedGroup.hasValidQuota
    val fraction = if (hasQuota) selectedGroup!!.remainingFraction.coerceIn(0f, 1f) else 0f
    val percentInt = if (hasQuota) selectedGroup!!.remainingPercentInt else 0
    val isExhausted = hasQuota && percentInt <= 0

    val ringSizeDp = if (size.height >= 150.dp) 76.dp else 64.dp
    val gaugeBitmap = renderQuotaArcBitmap(
        fraction = fraction,
        hasQuota = hasQuota,
        isDark = isDark
    )

    val groupLabel = selectedGroup?.groupName
        ?.replace(" Models", "", ignoreCase = true)
        ?.replace(" models", "", ignoreCase = true)
        ?.ifBlank { "Quota" }
        ?: snapshot.activeModel.ifBlank { "Quota" }

    val resetText = if (hasQuota) {
        formatResetCountdown(selectedGroup!!.resetsAtEpochMs).ifBlank { "Synced" }
    } else if (!snapshot.setupCompleted || !snapshot.hasCredentials) {
        "Sign in to sync"
    } else {
        "Tap to sync"
    }

    val isAuthenticated = snapshot.setupCompleted && snapshot.hasCredentials
    val primaryAction = if (isAuthenticated) {
        WidgetDeepLinkRouter.activityAction(context, "/usage")
    } else {
        WidgetDeepLinkRouter.activityAction(context, "/setup")
    }

    Column(
        modifier = GlanceModifier.agyaWidgetRoot(AgyaWidgetSpacing.outerPaddingCompact)
    ) {
        // Header: Brand Squircle + Active Model Group
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WorkSpaceSquircleLogo(size = 24.dp, contentDescription = null)
            Spacer(GlanceModifier.width(8.dp))
            Text(
                text = groupLabel,
                style = AgyaWidgetTypography.labelMedium.copy(
                    color = GlanceTheme.colors.onSurface,
                    fontWeight = FontWeight.Medium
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
                .clickable(primaryAction),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = GlanceModifier.size(ringSizeDp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        provider = ImageProvider(gaugeBitmap),
                        contentDescription = if (hasQuota) "$percentInt percent quota remaining" else "Quota unavailable",
                        modifier = GlanceModifier.size(ringSizeDp)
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
                            text = when {
                                isExhausted -> "Limit"
                                hasQuota -> "left"
                                else -> "No data"
                            },
                            style = AgyaWidgetTypography.labelSmall.copy(
                                color = GlanceTheme.colors.onSurfaceVariant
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

        Spacer(GlanceModifier.height(4.dp))

        // Bottom 48dp Pill: Session Tokens or Offline/Sign-in Recovery
        val showOfflinePill = !isAuthenticated && snapshot.sessionTotalTokens <= 0
        val pillBg = if (showOfflinePill) {
            GlanceTheme.colors.secondaryContainer
        } else {
            GlanceTheme.colors.surfaceVariant
        }
        val pillFg = if (showOfflinePill) {
            GlanceTheme.colors.onSecondaryContainer
        } else {
            GlanceTheme.colors.onSurface
        }
        val pillLabel = if (showOfflinePill) {
            "Offline · Sign in"
        } else {
            formatCompactTokens(snapshot.sessionTotalTokens)
        }

        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(48.dp)
                .background(pillBg)
                .cornerRadius(AgyaWidgetShapes.innerCardRadius)
                .clickable(primaryAction)
                .padding(horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                provider = ImageProvider(
                    if (showOfflinePill) R.drawable.ic_widget_error else R.drawable.ic_widget_token
                ),
                contentDescription = null,
                colorFilter = ColorFilter.tint(pillFg),
                modifier = GlanceModifier.size(15.dp)
            )
            Spacer(GlanceModifier.width(6.dp))
            Text(
                text = pillLabel,
                style = AgyaWidgetTypography.labelMedium.copy(color = pillFg),
                maxLines = 1
            )
        }
    }
}

private fun renderQuotaArcBitmap(
    fraction: Float,
    hasQuota: Boolean,
    isDark: Boolean
): Bitmap {
    val sizePx = 240
    val strokePx = 22f
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    val scheme = if (isDark) ExpressiveDarkColorScheme else ExpressiveLightColorScheme
    val trackColor = scheme.outlineVariant.toArgb()
    val activeColor = when {
        !hasQuota -> trackColor
        fraction <= 0f -> scheme.error.toArgb()
        fraction <= 0.25f -> scheme.tertiary.toArgb()
        else -> scheme.primary.toArgb()
    }

    val pad = strokePx / 2f + 4f
    val rect = RectF(pad, pad, sizePx - pad, sizePx - pad)

    val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokePx
        strokeCap = Paint.Cap.ROUND
        color = trackColor
    }
    canvas.drawArc(rect, 140f, 260f, false, trackPaint)

    if (hasQuota && fraction > 0f) {
        val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            strokeCap = Paint.Cap.ROUND
            color = activeColor
        }
        canvas.drawArc(rect, 140f, 260f * fraction.coerceIn(0f, 1f), false, activePaint)
    }

    return bitmap
}
