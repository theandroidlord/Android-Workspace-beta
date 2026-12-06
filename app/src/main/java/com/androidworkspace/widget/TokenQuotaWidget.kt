package com.androidworkspace.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.androidworkspace.R

class GeminiQuotaWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = GeminiQuotaWidget()
}

class ClaudeQuotaWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ClaudeQuotaWidget()
}

class GeminiQuotaWidget : BaseFamilyQuotaWidget(WidgetModelFamily.GEMINI)

class ClaudeQuotaWidget : BaseFamilyQuotaWidget(WidgetModelFamily.CLAUDE_GPT)

private object QuotaWidgetPalette {
    val cardBackground = Color(0xFF181922)
    val pillBackground = Color(0xFF282937)
    val textPrimary = Color(0xFFFFFFFF)
    val textSecondary = Color(0xFFA9ACBE)
    val textToday = Color(0xFFF0F1F7)
    val divider = Color(0xFF56586B)
    val bar5hBlue = Color(0xFF2E9BFF)
    val barWeeklyPurple = Color(0xFFD18CFF)
    val tokenBoltPurple = Color(0xFFC87DFF)
    val warningAmber = Color(0xFFF5BF48)
    val errorRed = Color(0xFFFF6B6B)
    val syncedGreen = Color(0xFF5DD39E)
}

abstract class BaseFamilyQuotaWidget(
    private val family: WidgetModelFamily
) : GlanceAppWidget() {

    companion object {
        private val SIZE_2X2 = DpSize(110.dp, 110.dp)
        private val SIZE_4X2 = DpSize(215.dp, 110.dp)
    }

    override val sizeMode = SizeMode.Responsive(setOf(SIZE_2X2, SIZE_4X2))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initialSnapshot = WidgetStateStore.readSnapshot(context)
        provideContent {
            val liveSnapshot by WidgetStateStore.snapshotFlow.collectAsState()
            val snapshot = liveSnapshot ?: initialSnapshot
            AgyaWidgetTheme {
                FamilyQuotaWidgetContent(
                    context = context,
                    snapshot = snapshot,
                    family = family
                )
            }
        }
    }
}

private data class RefreshButtonSpec(
    val iconRes: Int,
    val containerColor: Color,
    val iconTint: Color,
    val semanticDesc: String,
    val action: Action?
)

@Composable
private fun FamilyQuotaWidgetContent(
    context: Context,
    snapshot: WidgetStateSnapshot,
    family: WidgetModelFamily
) {
    val size = LocalSize.current
    val isWide4x2 = size.width >= 215.dp
    val isAuthenticated = snapshot.setupCompleted && snapshot.hasCredentials

    val selectedGroup = WidgetStateStore.selectQuotaGroupForFamily(
        groups = snapshot.quotaGroups,
        family = family
    )
    val dailyCounters = snapshot.dailyCountersFor(family)

    val defaultTitle = when (family) {
        WidgetModelFamily.GEMINI -> "Gemini"
        WidgetModelFamily.CLAUDE_GPT -> "Claude / GPT"
    }
    val groupLabel = selectedGroup?.groupName
        ?.replace(" Models", "", ignoreCase = true)
        ?.replace(" models", "", ignoreCase = true)
        ?.ifBlank { defaultTitle }
        ?: defaultTitle

    val primaryAction = if (isAuthenticated) {
        WidgetDeepLinkRouter.activityAction(context, "/usage")
    } else {
        WidgetDeepLinkRouter.activityAction(context, "/setup")
    }

    val refreshSpec = buildRefreshButtonSpec(
        context = context,
        snapshot = snapshot,
        isAuthenticated = isAuthenticated
    )

    val fiveHourWindow = if (isAuthenticated) selectedGroup?.fiveHour else null
    val weeklyWindow = if (isAuthenticated) selectedGroup?.weekly else null

    QuotaWidgetLayout(
        snapshot = snapshot,
        dailyCounters = dailyCounters,
        groupLabel = groupLabel,
        isAuthenticated = isAuthenticated,
        isWide4x2 = isWide4x2,
        fiveHour = fiveHourWindow,
        weekly = weeklyWindow,
        refreshSpec = refreshSpec,
        primaryAction = primaryAction
    )
}

private fun buildRefreshButtonSpec(
    context: Context,
    snapshot: WidgetStateSnapshot,
    isAuthenticated: Boolean
): RefreshButtonSpec {
    val lastStamp = if (snapshot.quotaRefreshedMs > 0L) {
        ". Last updated ${formatLastRefreshedStamp(snapshot.quotaRefreshedMs)}"
    } else {
        ". Tap to load"
    }
    return when {
        !snapshot.setupCompleted -> RefreshButtonSpec(
            iconRes = R.drawable.ic_widget_error,
            containerColor = QuotaWidgetPalette.pillBackground,
            iconTint = QuotaWidgetPalette.warningAmber,
            semanticDesc = "Setup incomplete. Tap to finish setup",
            action = WidgetDeepLinkRouter.activityAction(context, "/setup")
        )
        !isAuthenticated -> RefreshButtonSpec(
            iconRes = R.drawable.ic_widget_error,
            containerColor = QuotaWidgetPalette.pillBackground,
            iconTint = QuotaWidgetPalette.textSecondary,
            semanticDesc = "Offline. Tap to sign in",
            action = WidgetDeepLinkRouter.activityAction(context, "/setup")
        )
        snapshot.refreshState == WidgetRefreshState.SYNCING -> RefreshButtonSpec(
            iconRes = R.drawable.ic_widget_sync,
            containerColor = QuotaWidgetPalette.pillBackground,
            iconTint = QuotaWidgetPalette.bar5hBlue,
            semanticDesc = "Syncing quota",
            action = null
        )
        snapshot.refreshState == WidgetRefreshState.SYNCED -> RefreshButtonSpec(
            iconRes = R.drawable.ic_widget_check,
            containerColor = QuotaWidgetPalette.pillBackground,
            iconTint = QuotaWidgetPalette.syncedGreen,
            semanticDesc = "Quota synced",
            action = refreshQuotaAction()
        )
        snapshot.refreshState == WidgetRefreshState.ERROR -> RefreshButtonSpec(
            iconRes = R.drawable.ic_widget_error,
            containerColor = QuotaWidgetPalette.pillBackground,
            iconTint = QuotaWidgetPalette.errorRed,
            semanticDesc = "Quota refresh failed. Tap to retry",
            action = refreshQuotaAction()
        )
        else -> RefreshButtonSpec(
            iconRes = R.drawable.ic_widget_refresh,
            containerColor = QuotaWidgetPalette.pillBackground,
            iconTint = QuotaWidgetPalette.textPrimary,
            semanticDesc = "Refresh quota$lastStamp",
            action = refreshQuotaAction()
        )
    }
}

@Composable
private fun QuotaWidgetLayout(
    snapshot: WidgetStateSnapshot,
    dailyCounters: DailyTokenCounters,
    groupLabel: String,
    isAuthenticated: Boolean,
    isWide4x2: Boolean,
    fiveHour: WidgetQuotaWindow?,
    weekly: WidgetQuotaWindow?,
    refreshSpec: RefreshButtonSpec,
    primaryAction: Action
) {
    val refreshBtnSize = if (isWide4x2) 34.dp else 26.dp

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(ColorProvider(QuotaWidgetPalette.cardBackground))
            .cornerRadius(R.dimen.widget_outer_radius)
            .clickable(primaryAction)
            .padding(
                horizontal = if (isWide4x2) 16.dp else 10.dp,
                vertical = if (isWide4x2) 12.dp else 8.dp
            )
    ) {
        // Header: Brand squircle logo + centered family pill + right circular refresh button
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WorkSpaceSquircleLogo(
                size = refreshBtnSize,
                contentDescription = "Android WorkSpace"
            )
            Box(
                modifier = GlanceModifier
                    .defaultWeight()
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = GlanceModifier
                        .background(ColorProvider(QuotaWidgetPalette.pillBackground))
                        .cornerRadius(AgyaWidgetShapes.pillRadius)
                        .padding(
                            horizontal = if (isWide4x2) 22.dp else 10.dp,
                            vertical = if (isWide4x2) 5.dp else 3.dp
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = groupLabel,
                        style = TextStyle(
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (isWide4x2) 16.sp else 12.sp,
                            color = ColorProvider(QuotaWidgetPalette.textPrimary)
                        ),
                        maxLines = 1
                    )
                }
            }
            Box(
                modifier = GlanceModifier
                    .size(refreshBtnSize)
                    .background(ColorProvider(refreshSpec.containerColor))
                    .cornerRadius(AgyaWidgetShapes.pillRadius)
                    .let { base ->
                        if (refreshSpec.action != null) base.clickable(refreshSpec.action) else base
                    }
                    .semantics { contentDescription = refreshSpec.semanticDesc },
                contentAlignment = Alignment.Center
            ) {
                Image(
                    provider = ImageProvider(refreshSpec.iconRes),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(ColorProvider(refreshSpec.iconTint)),
                    modifier = GlanceModifier.size(if (isWide4x2) 18.dp else 14.dp)
                )
            }
        }

        // Quota rows (5h + Wk)
        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .defaultWeight(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            QuotaWindowRow(
                shortLabel = "5h",
                spokenLabel = "5 hour quota",
                window = fiveHour,
                isAuthenticated = isAuthenticated,
                isWide4x2 = isWide4x2,
                nominalActiveColor = QuotaWidgetPalette.bar5hBlue
            )
            Spacer(GlanceModifier.height(if (isWide4x2) 8.dp else 4.dp))
            QuotaWindowRow(
                shortLabel = "Wk",
                spokenLabel = "Weekly quota",
                window = weekly,
                isAuthenticated = isAuthenticated,
                isWide4x2 = isWide4x2,
                nominalActiveColor = QuotaWidgetPalette.barWeeklyPurple
            )
        }

        // Bottom pill: Lightning bolt | Today: 1.1M
        DailyUsageBottomPill(
            snapshot = snapshot,
            dailyCounters = dailyCounters,
            groupLabel = groupLabel,
            isAuthenticated = isAuthenticated,
            isWide4x2 = isWide4x2
        )
    }
}

@Composable
private fun QuotaWindowRow(
    shortLabel: String,
    spokenLabel: String,
    window: WidgetQuotaWindow?,
    isAuthenticated: Boolean,
    isWide4x2: Boolean,
    nominalActiveColor: Color
) {
    val hasQuota = isAuthenticated && window != null && window.hasValidQuota
    val fraction = if (hasQuota) window!!.remainingFraction.coerceIn(0f, 1f) else 0f
    val percentInt = if (hasQuota) window!!.remainingPercentInt else 0
    val isExhausted = hasQuota && (fraction <= 0f || percentInt <= 0)
    val isLow = hasQuota && !isExhausted && percentInt in 1..25

    val resetCompact = if (hasQuota) {
        formatCompactResetCountdown(window!!.resetsAtEpochMs).ifBlank {
            if (isExhausted) "0%" else "--"
        }
    } else {
        "--"
    }

    val activeColor = when {
        !hasQuota -> QuotaWidgetPalette.pillBackground
        isExhausted -> QuotaWidgetPalette.errorRed
        isLow -> QuotaWidgetPalette.warningAmber
        else -> nominalActiveColor
    }

    val percentTextColor = when {
        isExhausted -> QuotaWidgetPalette.errorRed
        isLow -> QuotaWidgetPalette.warningAmber
        hasQuota -> QuotaWidgetPalette.textPrimary
        else -> QuotaWidgetPalette.textSecondary
    }

    val barHeight = if (isWide4x2) 10.dp else 7.dp
    val trackArgb = QuotaWidgetPalette.pillBackground.toArgb()
    val activeArgb = activeColor.toArgb()
    val barBitmap = remember(fraction, hasQuota, isWide4x2, trackArgb, activeArgb) {
        renderCapsuleQuotaBarBitmap(
            fraction = fraction,
            hasQuota = hasQuota,
            isWide4x2 = isWide4x2,
            trackColorArgb = trackArgb,
            activeColorArgb = activeArgb
        )
    }

    val rowSemanticDesc = if (hasQuota) {
        "$spokenLabel: $percentInt percent remaining, resets $resetCompact"
    } else {
        "$spokenLabel: unavailable"
    }

    Column(
        modifier = GlanceModifier
            .fillMaxWidth()
            .semantics { contentDescription = rowSemanticDesc }
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom
        ) {
            Text(
                text = shortLabel,
                style = TextStyle(
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.Normal,
                    fontSize = if (isWide4x2) 14.sp else 11.sp,
                    color = ColorProvider(QuotaWidgetPalette.textSecondary)
                ),
                maxLines = 1
            )
            Spacer(GlanceModifier.width(if (isWide4x2) 8.dp else 4.dp))
            Text(
                text = if (hasQuota) "$percentInt%" else "--%",
                style = TextStyle(
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (isWide4x2) 22.sp else 16.sp,
                    color = ColorProvider(percentTextColor)
                ),
                maxLines = 1
            )
            Spacer(GlanceModifier.defaultWeight())
            Text(
                text = resetCompact,
                style = TextStyle(
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.Normal,
                    fontSize = if (isWide4x2) 14.sp else 11.sp,
                    color = ColorProvider(QuotaWidgetPalette.textSecondary)
                ),
                maxLines = 1
            )
        }
        Spacer(GlanceModifier.height(if (isWide4x2) 4.dp else 2.dp))
        Image(
            provider = ImageProvider(barBitmap),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(barHeight)
        )
    }
}

@Composable
private fun DailyUsageBottomPill(
    snapshot: WidgetStateSnapshot,
    dailyCounters: DailyTokenCounters,
    groupLabel: String,
    isAuthenticated: Boolean,
    isWide4x2: Boolean
) {
    val hasDailyUsage = dailyCounters.totalTokens > 0L
    val showSetupPill = !snapshot.setupCompleted && !hasDailyUsage
    val showOfflinePill = !isAuthenticated && !hasDailyUsage
    val isRecovery = showSetupPill || showOfflinePill

    val iconRes = if (isRecovery) R.drawable.ic_widget_error else R.drawable.ic_widget_token
    val iconTint = when {
        showSetupPill -> QuotaWidgetPalette.warningAmber
        showOfflinePill -> QuotaWidgetPalette.textSecondary
        else -> QuotaWidgetPalette.tokenBoltPurple
    }
    val pillLabel = when {
        showSetupPill -> "Finish setup"
        showOfflinePill -> "Offline · Sign in"
        !isAuthenticated && hasDailyUsage -> "Offline · ${formatCompactCount(dailyCounters.totalTokens)}"
        else -> "Today: ${formatCompactCount(dailyCounters.totalTokens)}"
    }
    val pillSemanticDesc = when {
        showSetupPill -> "Setup incomplete. Tap to finish setup"
        showOfflinePill -> "Offline. Tap to sign in"
        !isAuthenticated && hasDailyUsage -> "Offline. Used today for $groupLabel: ${dailyCounters.totalTokens} tokens"
        else -> "Used today for $groupLabel: ${dailyCounters.totalTokens} tokens"
    }

    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .background(ColorProvider(QuotaWidgetPalette.pillBackground))
            .cornerRadius(AgyaWidgetShapes.pillRadius)
            .padding(
                horizontal = 12.dp,
                vertical = if (isWide4x2) 7.dp else 4.dp
            )
            .semantics { contentDescription = pillSemanticDesc },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            provider = ImageProvider(iconRes),
            contentDescription = null,
            colorFilter = ColorFilter.tint(ColorProvider(iconTint)),
            modifier = GlanceModifier.size(if (isWide4x2) 15.dp else 12.dp)
        )
        Spacer(GlanceModifier.width(if (isWide4x2) 10.dp else 6.dp))
        Box(
            modifier = GlanceModifier
                .width(1.dp)
                .height(if (isWide4x2) 14.dp else 10.dp)
                .background(ColorProvider(QuotaWidgetPalette.divider))
        ) {}
        Spacer(GlanceModifier.width(if (isWide4x2) 10.dp else 6.dp))
        Text(
            text = pillLabel,
            style = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                fontSize = if (isWide4x2) 13.sp else 11.sp,
                color = ColorProvider(QuotaWidgetPalette.textToday)
            ),
            maxLines = 1
        )
    }
}

/**
 * Renders a 4x-supersampled pill-shaped progress bar matching the rounded capsule design.
 */
private fun renderCapsuleQuotaBarBitmap(
    fraction: Float,
    hasQuota: Boolean,
    isWide4x2: Boolean,
    trackColorArgb: Int,
    activeColorArgb: Int
): Bitmap {
    val scale = 4f
    val targetWidthDp = if (isWide4x2) 210f else 104f
    val targetHeightDp = if (isWide4x2) 10f else 7f

    val widthPx = (targetWidthDp * scale).toInt()
    val heightPx = (targetHeightDp * scale).toInt()
    val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val radius = heightPx / 2f

    val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = trackColorArgb
    }
    canvas.drawRoundRect(
        RectF(0f, 0f, widthPx.toFloat(), heightPx.toFloat()),
        radius,
        radius,
        trackPaint
    )

    if (hasQuota) {
        val clamped = fraction.coerceIn(0f, 1f)
        if (clamped > 0f) {
            val fillWidth = (widthPx * clamped).coerceAtLeast(heightPx.toFloat()).coerceAtMost(widthPx.toFloat())
            val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = activeColorArgb
            }
            canvas.drawRoundRect(
                RectF(0f, 0f, fillWidth, heightPx.toFloat()),
                radius,
                radius,
                activePaint
            )
        }
    }

    return bitmap
}
