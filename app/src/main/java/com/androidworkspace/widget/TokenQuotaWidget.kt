package com.androidworkspace.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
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
import androidx.glance.unit.ColorProvider
import com.androidworkspace.R
import java.util.Locale

class GeminiQuotaWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = GeminiQuotaWidget()
}

class ClaudeQuotaWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ClaudeQuotaWidget()
}

class GeminiQuotaWidget : BaseFamilyQuotaWidget(WidgetModelFamily.GEMINI)

class ClaudeQuotaWidget : BaseFamilyQuotaWidget(WidgetModelFamily.CLAUDE_GPT)

abstract class BaseFamilyQuotaWidget(
    @Suppress("unused") private val family: WidgetModelFamily
) : GlanceAppWidget() {

    override val sizeMode = SizeMode.Single

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initialSnapshot = WidgetStateStore.readSnapshot(context)
        provideContent {
            val liveSnapshot by WidgetStateStore.snapshotFlow.collectAsState()
            val snapshot = liveSnapshot ?: initialSnapshot
            AgyaWidgetTheme {
                UnifiedQuotaWidgetContent(
                    context = context,
                    snapshot = snapshot
                )
            }
        }
    }
}

private data class RefreshPillSpec(
    val iconRes: Int,
    val colors: WidgetStatusColors,
    val semanticDesc: String,
    val action: Action?
)

private val GeminiCardBg = ColorProvider(
    day = Color(0xFFE8F0FE),
    night = Color(0xFF1E293B)
)

private val ClaudeCardBg = ColorProvider(
    day = Color(0xFFF1E6FF),
    night = Color(0xFF2B213A)
)

private val BottomBarBg = ColorProvider(
    day = Color(0xFFEFEAE6),
    night = Color(0xFF282B30)
)

private val GeminiGaugeColor = ColorProvider(
    day = Color(0xFF1A73E8),
    night = Color(0xFF8AB4F8)
)

private val ClaudeGaugeColor = ColorProvider(
    day = Color(0xFF7C3AED),
    night = Color(0xFFC4B5FD)
)

private val ClaudeIconColor = ColorProvider(
    day = Color(0xFFD97757),
    night = Color(0xFFE89B80)
)

@Composable
private fun UnifiedQuotaWidgetContent(
    context: Context,
    snapshot: WidgetStateSnapshot
) {
    val isAuthenticated = snapshot.setupCompleted && snapshot.hasCredentials
    val geminiGroup = WidgetStateStore.selectQuotaGroupForFamily(
        groups = snapshot.quotaGroups,
        family = WidgetModelFamily.GEMINI
    )
    val claudeGroup = WidgetStateStore.selectQuotaGroupForFamily(
        groups = snapshot.quotaGroups,
        family = WidgetModelFamily.CLAUDE_GPT
    )
    val combinedDailyTokens = snapshot.dailyGemini.totalTokens + snapshot.dailyClaude.totalTokens

    val primaryAction = if (isAuthenticated) {
        WidgetDeepLinkRouter.activityAction(context, "/usage")
    } else {
        WidgetDeepLinkRouter.activityAction(context, "/setup")
    }

    val refreshPill = buildRefreshPillSpec(
        context = context,
        snapshot = snapshot,
        isAuthenticated = isAuthenticated
    )

    Column(
        modifier = GlanceModifier
            .agyaWidgetRoot(padding = AgyaWidgetSpacing.outerPaddingCompact)
            .clickable(primaryAction)
    ) {
        // Header Row
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_agya_logo),
                contentDescription = "Android Workspace",
                colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurface),
                contentScale = ContentScale.Fit,
                modifier = GlanceModifier
                    .width(24.dp)
                    .height(16.dp)
            )
            Spacer(GlanceModifier.width(8.dp))
            WidgetProductSansText(
                text = "Android Workspace",
                fontSizeSp = 14.5f,
                color = GlanceTheme.colors.onSurface,
                modifier = GlanceModifier.defaultWeight(),
                maxWidthDp = 160f
            )
            Spacer(GlanceModifier.width(8.dp))
            Box(
                modifier = GlanceModifier
                    .size(28.dp)
                    .background(refreshPill.colors.container)
                    .cornerRadius(AgyaWidgetShapes.pillRadius)
                    .let { base -> if (refreshPill.action != null) base.clickable(refreshPill.action) else base }
                    .semantics { contentDescription = refreshPill.semanticDesc },
                contentAlignment = Alignment.Center
            ) {
                Image(
                    provider = ImageProvider(refreshPill.iconRes),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(refreshPill.colors.onContainer),
                    modifier = GlanceModifier.size(15.dp)
                )
            }
        }

        Spacer(GlanceModifier.height(5.dp))

        // Middle Row: Dual Family Cards
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .defaultWeight(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FamilyQuotaCard(
                title = "Gemini",
                iconRes = R.drawable.ic_widget_gemini,
                iconTint = GeminiGaugeColor,
                cardBg = GeminiCardBg,
                nominalGaugeColor = GeminiGaugeColor,
                fiveHour = if (isAuthenticated) geminiGroup?.fiveHour else null,
                weekly = if (isAuthenticated) geminiGroup?.weekly else null,
                isAuthenticated = isAuthenticated,
                modifier = GlanceModifier
                    .defaultWeight()
                    .fillMaxHeight()
            )
            Spacer(GlanceModifier.width(6.dp))
            FamilyQuotaCard(
                title = "Claude / GPT",
                iconRes = R.drawable.ic_widget_claude,
                iconTint = ClaudeIconColor,
                cardBg = ClaudeCardBg,
                nominalGaugeColor = ClaudeGaugeColor,
                fiveHour = if (isAuthenticated) claudeGroup?.fiveHour else null,
                weekly = if (isAuthenticated) claudeGroup?.weekly else null,
                isAuthenticated = isAuthenticated,
                modifier = GlanceModifier
                    .defaultWeight()
                    .fillMaxHeight()
            )
        }

        Spacer(GlanceModifier.height(5.dp))

        // Bottom Bar
        UnifiedBottomBar(
            snapshot = snapshot,
            isAuthenticated = isAuthenticated,
            combinedDailyTokens = combinedDailyTokens
        )
    }
}

@Composable
private fun FamilyQuotaCard(
    title: String,
    @DrawableRes iconRes: Int,
    iconTint: ColorProvider,
    cardBg: ColorProvider,
    nominalGaugeColor: ColorProvider,
    fiveHour: WidgetQuotaWindow?,
    weekly: WidgetQuotaWindow?,
    isAuthenticated: Boolean,
    modifier: GlanceModifier = GlanceModifier
) {
    Column(
        modifier = modifier
            .background(cardBg)
            .cornerRadius(16.dp)
            .padding(horizontal = 6.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                provider = ImageProvider(iconRes),
                contentDescription = null,
                colorFilter = ColorFilter.tint(iconTint),
                modifier = GlanceModifier.size(14.dp)
            )
            Spacer(GlanceModifier.width(4.dp))
            WidgetProductSansText(
                text = title,
                fontSizeSp = 12f,
                color = GlanceTheme.colors.onSurface,
                modifier = GlanceModifier.defaultWeight(),
                maxWidthDp = 70f
            )
            Image(
                provider = ImageProvider(R.drawable.ic_widget_chevron_right),
                contentDescription = null,
                colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                modifier = GlanceModifier.size(12.dp)
            )
        }

        Spacer(GlanceModifier.height(2.dp))

        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .defaultWeight(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SemiCircularQuotaGauge(
                label = "5-hour window",
                window = fiveHour,
                isAuthenticated = isAuthenticated,
                nominalColor = nominalGaugeColor,
                modifier = GlanceModifier.defaultWeight()
            )
            Box(
                modifier = GlanceModifier
                    .width(1.dp)
                    .height(26.dp)
                    .background(ColorProvider(day = Color(0x26000000), night = Color(0x2EFFFFFF)))
            ) {}
            SemiCircularQuotaGauge(
                label = "Weekly",
                window = weekly,
                isAuthenticated = isAuthenticated,
                nominalColor = nominalGaugeColor,
                modifier = GlanceModifier.defaultWeight()
            )
        }
    }
}

@Composable
private fun SemiCircularQuotaGauge(
    label: String,
    window: WidgetQuotaWindow?,
    isAuthenticated: Boolean,
    nominalColor: ColorProvider,
    modifier: GlanceModifier = GlanceModifier
) {
    val hasQuota = isAuthenticated && window != null && window.hasValidQuota
    val fraction = if (hasQuota) window!!.remainingFraction.coerceIn(0f, 1f) else 0f
    val percentInt = if (hasQuota) window!!.remainingPercentInt else 0
    val isExhausted = hasQuota && (fraction <= 0f || percentInt <= 0)
    val isLow = hasQuota && !isExhausted && percentInt in 1..25

    val trackColor = if (isExhausted) {
        GlanceTheme.colors.error
    } else {
        ColorProvider(day = Color(0x24000000), night = Color(0x2BFFFFFF))
    }
    val activeColor = when {
        !hasQuota -> trackColor
        isExhausted -> GlanceTheme.colors.error
        isLow -> AgyaWidgetColors.warning.accent
        else -> nominalColor
    }
    val valueColor = when {
        isExhausted -> GlanceTheme.colors.error
        isLow -> AgyaWidgetColors.warning.accent
        hasQuota -> GlanceTheme.colors.onSurface
        else -> GlanceTheme.colors.onSurfaceVariant
    }

    val trackMask = remember(isExhausted) {
        renderSemiCircularArcMask(fraction = 1f, isTrack = true)
    }
    val fillMask = remember(fraction, hasQuota, isExhausted) {
        if (hasQuota && !isExhausted && fraction > 0f) {
            renderSemiCircularArcMask(fraction = fraction, isTrack = false)
        } else {
            null
        }
    }

    val semanticText = if (hasQuota) {
        "$label: $percentInt percent remaining"
    } else {
        "$label: unavailable"
    }

    Column(
        modifier = modifier.semantics { contentDescription = semanticText },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = GlanceModifier
                .width(46.dp)
                .height(26.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Image(
                provider = ImageProvider(trackMask),
                contentDescription = null,
                colorFilter = ColorFilter.tint(trackColor),
                contentScale = ContentScale.FillBounds,
                modifier = GlanceModifier
                    .width(46.dp)
                    .height(26.dp)
            )
            if (fillMask != null) {
                Image(
                    provider = ImageProvider(fillMask),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(activeColor),
                    contentScale = ContentScale.FillBounds,
                    modifier = GlanceModifier
                        .width(46.dp)
                        .height(26.dp)
                )
            }
            Box(
                modifier = GlanceModifier.padding(bottom = 1.dp),
                contentAlignment = Alignment.Center
            ) {
                WidgetProductSansText(
                    text = if (hasQuota) "$percentInt%" else "--%",
                    fontSizeSp = 11.5f,
                    color = valueColor,
                    contentAlignment = Alignment.Center,
                    contentDescription = null
                )
            }
        }
        Spacer(GlanceModifier.height(2.dp))
        WidgetProductSansText(
            text = label,
            fontSizeSp = 7.5f,
            color = GlanceTheme.colors.onSurfaceVariant,
            contentAlignment = Alignment.Center,
            contentDescription = null,
            maxWidthDp = 49f
        )
    }
}

@Composable
private fun UnifiedBottomBar(
    snapshot: WidgetStateSnapshot,
    isAuthenticated: Boolean,
    combinedDailyTokens: Long
) {
    val errorColors = AgyaWidgetColors.error()
    val successColors = AgyaWidgetColors.success

    val (statusLabel, statusColors) = when {
        !snapshot.setupCompleted -> "Finish setup" to errorColors
        !isAuthenticated -> "Sign in" to errorColors
        snapshot.quotaRefreshedMs > 0L -> {
            val stamp = formatLastRefreshedStamp(snapshot.quotaRefreshedMs).removePrefix("↻ ")
            "Updated $stamp" to successColors
        }
        else -> "Last updated" to successColors
    }

    val dailyText = "DAILY TOKEN : ${formatCompactCount(combinedDailyTokens).uppercase(Locale.US)}"

    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .background(BottomBarBg)
            .cornerRadius(AgyaWidgetShapes.pillRadius)
            .padding(horizontal = 12.dp, vertical = 3.dp)
            .semantics { contentDescription = "$dailyText, $statusLabel" },
        verticalAlignment = Alignment.CenterVertically
    ) {
        WidgetProductSansText(
            text = dailyText,
            fontSizeSp = 12.5f,
            color = GlanceTheme.colors.onSurface,
            modifier = GlanceModifier.defaultWeight(),
            contentDescription = null,
            maxWidthDp = 120f
        )
        Spacer(GlanceModifier.width(8.dp))
        Box(
            modifier = GlanceModifier
                .background(statusColors.container)
                .cornerRadius(AgyaWidgetShapes.pillRadius)
                .padding(horizontal = 8.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            WidgetProductSansText(
                text = statusLabel,
                fontSizeSp = 10f,
                color = statusColors.onContainer,
                contentAlignment = Alignment.Center,
                contentDescription = null,
                maxWidthDp = 80f
            )
        }
    }
}

@Composable
private fun buildRefreshPillSpec(
    context: Context,
    snapshot: WidgetStateSnapshot,
    isAuthenticated: Boolean
): RefreshPillSpec {
    val lastStamp = if (snapshot.quotaRefreshedMs > 0L) {
        ". Last updated ${formatLastRefreshedStamp(snapshot.quotaRefreshedMs)}"
    } else {
        ". Tap to load"
    }
    return when {
        !snapshot.setupCompleted -> RefreshPillSpec(
            iconRes = R.drawable.ic_widget_error,
            colors = AgyaWidgetColors.warning,
            semanticDesc = "Setup incomplete. Tap to finish setup",
            action = WidgetDeepLinkRouter.activityAction(context, "/setup")
        )
        !isAuthenticated -> RefreshPillSpec(
            iconRes = R.drawable.ic_widget_error,
            colors = AgyaWidgetColors.neutral(),
            semanticDesc = "Offline. Tap to sign in",
            action = WidgetDeepLinkRouter.activityAction(context, "/setup")
        )
        snapshot.refreshState == WidgetRefreshState.SYNCING -> RefreshPillSpec(
            iconRes = R.drawable.ic_widget_sync,
            colors = AgyaWidgetColors.primary(),
            semanticDesc = "Syncing quota",
            action = null
        )
        snapshot.refreshState == WidgetRefreshState.SYNCED -> RefreshPillSpec(
            iconRes = R.drawable.ic_widget_check,
            colors = AgyaWidgetColors.success,
            semanticDesc = "Quota synced",
            action = refreshQuotaAction()
        )
        snapshot.refreshState == WidgetRefreshState.ERROR -> RefreshPillSpec(
            iconRes = R.drawable.ic_widget_error,
            colors = AgyaWidgetColors.error(),
            semanticDesc = "Quota refresh failed. Tap to retry",
            action = refreshQuotaAction()
        )
        snapshot.quotaRefreshedMs <= 0L -> RefreshPillSpec(
            iconRes = R.drawable.ic_widget_refresh,
            colors = AgyaWidgetColors.primary(),
            semanticDesc = "Refresh quota. Tap to load",
            action = refreshQuotaAction()
        )
        else -> RefreshPillSpec(
            iconRes = R.drawable.ic_widget_refresh,
            colors = AgyaWidgetColors.neutral(),
            semanticDesc = "Refresh quota$lastStamp",
            action = refreshQuotaAction()
        )
    }
}

/**
 * Renders a 4x supersampled 46x26 dp white alpha-mask semi-circular arc bitmap
 * for [ColorFilter.tint] so Light/Dark theme switches adapt in the launcher process.
 */
private fun renderSemiCircularArcMask(
    fraction: Float,
    isTrack: Boolean
): Bitmap {
    val scale = 4f
    val widthDp = 46f
    val heightDp = 26f
    val strokeDp = 4.5f
    val widthPx = (widthDp * scale).toInt()
    val heightPx = (heightDp * scale).toInt()
    val strokePx = strokeDp * scale
    val halfStroke = strokePx / 2f

    val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val arcDiameter = widthPx - strokePx
    val oval = RectF(
        halfStroke,
        halfStroke,
        halfStroke + arcDiameter,
        halfStroke + arcDiameter
    )

    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = strokePx
        color = if (isTrack) 0x4DFFFFFF else android.graphics.Color.WHITE
    }

    val sweepAngle = (180f * fraction.coerceIn(0f, 1f)).coerceAtLeast(if (isTrack) 180f else 1f)
    canvas.drawArc(oval, 180f, sweepAngle, false, paint)
    return bitmap
}
