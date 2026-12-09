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
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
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
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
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

abstract class BaseFamilyQuotaWidget(
    private val family: WidgetModelFamily
) : GlanceAppWidget() {

    companion object {
        private val SIZE_2X2 = DpSize(110.dp, 110.dp)
        private val SIZE_4X2 = DpSize(215.dp, 110.dp)
        private val SIZE_4X3 = DpSize(215.dp, 170.dp)
    }

    override val sizeMode = SizeMode.Responsive(setOf(SIZE_2X2, SIZE_4X2, SIZE_4X3))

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

private data class RefreshPillSpec(
    val label: String,
    val iconRes: Int,
    val colors: WidgetStatusColors,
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
    val isWide = size.width >= 215.dp
    val isTall4x3 = size.height >= 170.dp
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

    val refreshPill = buildRefreshPillSpec(
        context = context,
        snapshot = snapshot,
        isAuthenticated = isAuthenticated
    )

    val fiveHourWindow = if (isAuthenticated) selectedGroup?.fiveHour else null
    val weeklyWindow = if (isAuthenticated) selectedGroup?.weekly else null

    val trackColor = GlanceTheme.colors.outline
    val primaryColor = GlanceTheme.colors.primary
    val tertiaryColor = GlanceTheme.colors.tertiary
    val warningColor = AgyaWidgetColors.warning.accent
    val errorColor = GlanceTheme.colors.error

    if (isWide) {
        SingleColumnM3QuotaWidget(
            snapshot = snapshot,
            dailyCounters = dailyCounters,
            groupLabel = groupLabel,
            isAuthenticated = isAuthenticated,
            isTall4x3 = isTall4x3,
            fiveHour = fiveHourWindow,
            weekly = weeklyWindow,
            refreshPill = refreshPill,
            primaryAction = primaryAction,
            trackColor = trackColor,
            fiveHourColor = primaryColor,
            weeklyColor = tertiaryColor,
            warningColor = warningColor,
            errorColor = errorColor
        )
    } else {
        CompactM3QuotaWidget(
            snapshot = snapshot,
            dailyCounters = dailyCounters,
            groupLabel = groupLabel,
            isAuthenticated = isAuthenticated,
            fiveHour = fiveHourWindow,
            weekly = weeklyWindow,
            refreshPill = refreshPill,
            primaryAction = primaryAction,
            trackColor = trackColor,
            fiveHourColor = primaryColor,
            weeklyColor = tertiaryColor,
            warningColor = warningColor,
            errorColor = errorColor
        )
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
            label = "Setup",
            iconRes = R.drawable.ic_widget_error,
            colors = AgyaWidgetColors.warning,
            semanticDesc = "Setup incomplete. Tap to finish setup",
            action = WidgetDeepLinkRouter.activityAction(context, "/setup")
        )
        !isAuthenticated -> RefreshPillSpec(
            label = "Offline",
            iconRes = R.drawable.ic_widget_error,
            colors = AgyaWidgetColors.neutral(),
            semanticDesc = "Offline. Tap to sign in",
            action = WidgetDeepLinkRouter.activityAction(context, "/setup")
        )
        snapshot.refreshState == WidgetRefreshState.SYNCING -> RefreshPillSpec(
            label = "Syncing...",
            iconRes = R.drawable.ic_widget_sync,
            colors = AgyaWidgetColors.primary(),
            semanticDesc = "Syncing quota",
            action = null
        )
        snapshot.refreshState == WidgetRefreshState.SYNCED -> RefreshPillSpec(
            label = "Synced",
            iconRes = R.drawable.ic_widget_check,
            colors = AgyaWidgetColors.success,
            semanticDesc = "Quota synced",
            action = refreshQuotaAction()
        )
        snapshot.refreshState == WidgetRefreshState.ERROR -> RefreshPillSpec(
            label = "Retry",
            iconRes = R.drawable.ic_widget_error,
            colors = AgyaWidgetColors.error(),
            semanticDesc = "Quota refresh failed. Tap to retry",
            action = refreshQuotaAction()
        )
        snapshot.quotaRefreshedMs <= 0L -> RefreshPillSpec(
            label = "Refresh",
            iconRes = R.drawable.ic_widget_refresh,
            colors = AgyaWidgetColors.primary(),
            semanticDesc = "Refresh quota. Tap to load",
            action = refreshQuotaAction()
        )
        else -> RefreshPillSpec(
            label = "Refresh",
            iconRes = R.drawable.ic_widget_refresh,
            colors = AgyaWidgetColors.neutral(),
            semanticDesc = "Refresh quota$lastStamp",
            action = refreshQuotaAction()
        )
    }
}

@Composable
private fun CompactM3QuotaWidget(
    snapshot: WidgetStateSnapshot,
    dailyCounters: DailyTokenCounters,
    groupLabel: String,
    isAuthenticated: Boolean,
    fiveHour: WidgetQuotaWindow?,
    weekly: WidgetQuotaWindow?,
    refreshPill: RefreshPillSpec,
    primaryAction: Action,
    trackColor: ColorProvider,
    fiveHourColor: ColorProvider,
    weeklyColor: ColorProvider,
    warningColor: ColorProvider,
    errorColor: ColorProvider
) {
    Column(
        modifier = GlanceModifier
            .agyaWidgetRoot(padding = 8.dp)
            .clickable(primaryAction)
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WorkSpaceSquircleLogo(size = 20.dp, contentDescription = "Android WorkSpace")
            Spacer(GlanceModifier.width(4.dp))
            Box(
                modifier = GlanceModifier.defaultWeight(),
                contentAlignment = Alignment.CenterStart
            ) {
                WidgetExpressiveTitle(
                    title = groupLabel,
                    fontSizeSp = 12f,
                    maxWidthDp = 42f
                )
            }
            Spacer(GlanceModifier.width(4.dp))
            Box(
                modifier = GlanceModifier
                    .size(22.dp)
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
                    modifier = GlanceModifier.size(12.dp)
                )
            }
        }

        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .defaultWeight(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            M3QuotaWindowRow(
                shortLabel = "5h",
                spokenLabel = "5 hour quota",
                window = fiveHour,
                isAuthenticated = isAuthenticated,
                layoutMode = QuotaRowLayoutMode.COMPACT_2X2,
                trackColor = trackColor,
                nominalActiveColor = fiveHourColor,
                warningColor = warningColor,
                errorColor = errorColor
            )
            Spacer(GlanceModifier.height(2.dp))
            M3QuotaWindowRow(
                shortLabel = "Wk",
                spokenLabel = "Weekly quota",
                window = weekly,
                isAuthenticated = isAuthenticated,
                layoutMode = QuotaRowLayoutMode.COMPACT_2X2,
                trackColor = trackColor,
                nominalActiveColor = weeklyColor,
                warningColor = warningColor,
                errorColor = errorColor
            )
        }

        val hasDailyUsage = dailyCounters.totalTokens > 0L
        val showSetupPill = !snapshot.setupCompleted && !hasDailyUsage
        val showOfflinePill = !isAuthenticated && !hasDailyUsage
        val isRecovery = showSetupPill || showOfflinePill
        val pillBg = if (isRecovery) {
            GlanceTheme.colors.errorContainer
        } else {
            GlanceTheme.colors.secondaryContainer
        }
        val pillFg = if (isRecovery) {
            GlanceTheme.colors.onErrorContainer
        } else {
            GlanceTheme.colors.onSecondaryContainer
        }
        val iconTint = if (isRecovery) pillFg else GlanceTheme.colors.primary
        val pillLabel = when {
            showSetupPill -> "Setup"
            showOfflinePill -> "Sign in"
            else -> "${formatCompactCount(dailyCounters.totalTokens)} tok"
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
                .background(pillBg)
                .cornerRadius(AgyaWidgetShapes.pillRadius)
                .padding(horizontal = 8.dp, vertical = 2.dp)
                .semantics { contentDescription = pillSemanticDesc },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                provider = ImageProvider(
                    if (isRecovery) R.drawable.ic_widget_error else R.drawable.ic_widget_token
                ),
                contentDescription = null,
                colorFilter = ColorFilter.tint(iconTint),
                modifier = GlanceModifier.size(11.dp)
            )
            Spacer(GlanceModifier.width(4.dp))
            WidgetProductSansText(
                text = pillLabel,
                fontSizeSp = 10f,
                color = pillFg,
                contentDescription = null,
                maxWidthDp = 62f
            )
        }
    }
}

private enum class QuotaRowLayoutMode {
    COMPACT_2X2,
    WIDE_4X2,
    WIDE_4X3
}

@Composable
private fun SingleColumnM3QuotaWidget(
    snapshot: WidgetStateSnapshot,
    dailyCounters: DailyTokenCounters,
    groupLabel: String,
    isAuthenticated: Boolean,
    isTall4x3: Boolean,
    fiveHour: WidgetQuotaWindow?,
    weekly: WidgetQuotaWindow?,
    refreshPill: RefreshPillSpec,
    primaryAction: Action,
    trackColor: ColorProvider,
    fiveHourColor: ColorProvider,
    weeklyColor: ColorProvider,
    warningColor: ColorProvider,
    errorColor: ColorProvider
) {
    val hasUsage = dailyCounters.totalTokens > 0L || dailyCounters.turnCount > 0
    val rowMode = if (isTall4x3) QuotaRowLayoutMode.WIDE_4X3 else QuotaRowLayoutMode.WIDE_4X2

    Column(
        modifier = GlanceModifier
            .agyaWidgetRoot(
                padding = if (isTall4x3) AgyaWidgetSpacing.outerPaddingStandard else AgyaWidgetSpacing.outerPaddingCompact
            )
            .clickable(primaryAction)
    ) {
        // Header: Brand squircle + centered secondaryContainer model pill + circular refresh icon button
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WorkSpaceSquircleLogo(
                size = if (isTall4x3) 28.dp else 24.dp,
                contentDescription = "Android WorkSpace"
            )
            Spacer(GlanceModifier.width(8.dp))
            Box(
                modifier = GlanceModifier.defaultWeight(),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = GlanceModifier
                        .background(GlanceTheme.colors.secondaryContainer)
                        .cornerRadius(AgyaWidgetShapes.pillRadius)
                        .padding(horizontal = 10.dp, vertical = if (isTall4x3) 3.dp else 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    WidgetProductSansText(
                        text = groupLabel,
                        fontSizeSp = if (isTall4x3) 14f else 13f,
                        color = GlanceTheme.colors.onSecondaryContainer,
                        contentAlignment = Alignment.Center,
                        maxWidthDp = if (isTall4x3) 96f else 112f
                    )
                }
            }
            Spacer(GlanceModifier.width(8.dp))
            Box(
                modifier = GlanceModifier
                    .size(if (isTall4x3) 28.dp else 24.dp)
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
                    modifier = GlanceModifier.size(if (isTall4x3) 15.dp else 14.dp)
                )
            }
        }

        // Full-width quota rows
        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .defaultWeight(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            M3QuotaWindowRow(
                shortLabel = "5h",
                spokenLabel = "5 hour quota",
                window = fiveHour,
                isAuthenticated = isAuthenticated,
                layoutMode = rowMode,
                trackColor = trackColor,
                nominalActiveColor = fiveHourColor,
                warningColor = warningColor,
                errorColor = errorColor
            )
            Spacer(GlanceModifier.height(3.dp))
            M3QuotaWindowRow(
                shortLabel = "Wk",
                spokenLabel = "Weekly quota",
                window = weekly,
                isAuthenticated = isAuthenticated,
                layoutMode = rowMode,
                trackColor = trackColor,
                nominalActiveColor = weeklyColor,
                warningColor = warningColor,
                errorColor = errorColor
            )
        }

        // Bottom summary pill (Today usage or recovery)
        val showSetupPill = !snapshot.setupCompleted && !hasUsage
        val showOfflinePill = !isAuthenticated && !hasUsage
        val isRecovery = showSetupPill || showOfflinePill
        val pillBg = if (isRecovery) {
            GlanceTheme.colors.errorContainer
        } else {
            GlanceTheme.colors.secondaryContainer
        }
        val pillFg = if (isRecovery) {
            GlanceTheme.colors.onErrorContainer
        } else {
            GlanceTheme.colors.onSecondaryContainer
        }
        val iconTint = if (isRecovery) pillFg else GlanceTheme.colors.primary
        val pillLabel = when {
            showSetupPill -> "Finish setup"
            showOfflinePill -> "Sign in"
            else -> "Today: ${formatCompactCount(dailyCounters.totalTokens)} · ${dailyCounters.turnCount}t"
        }
        val pillSemanticDesc = when {
            showSetupPill -> "Setup incomplete. Tap to finish setup"
            showOfflinePill -> "Offline. Tap to sign in"
            !isAuthenticated && hasUsage -> "Offline. Used today for $groupLabel: ${dailyCounters.totalTokens} tokens across ${dailyCounters.turnCount} turns"
            else -> "Used today for $groupLabel: ${dailyCounters.totalTokens} tokens across ${dailyCounters.turnCount} turns"
        }

        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(pillBg)
                .cornerRadius(AgyaWidgetShapes.pillRadius)
                .padding(horizontal = 10.dp, vertical = if (isTall4x3) 3.dp else 2.dp)
                .semantics { contentDescription = pillSemanticDesc },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                provider = ImageProvider(
                    if (isRecovery) R.drawable.ic_widget_error else R.drawable.ic_widget_token
                ),
                contentDescription = null,
                colorFilter = ColorFilter.tint(iconTint),
                modifier = GlanceModifier.size(12.dp)
            )
            Spacer(GlanceModifier.width(6.dp))
            WidgetProductSansText(
                text = pillLabel,
                fontSizeSp = if (isTall4x3) 11.5f else 11f,
                color = pillFg,
                contentDescription = null,
                maxWidthDp = if (isTall4x3) 150f else 158f
            )
        }

        if (isTall4x3 && hasUsage) {
            Spacer(GlanceModifier.height(3.dp))
            Box(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .background(GlanceTheme.colors.surfaceVariant)
                    .cornerRadius(AgyaWidgetShapes.pillRadius)
                    .padding(horizontal = 10.dp, vertical = 3.dp)
                    .semantics {
                        contentDescription = "Input ${dailyCounters.inputTokens} tokens, Output ${dailyCounters.outputTokens} tokens, Thinking ${dailyCounters.thinkingTokens} tokens"
                    },
                contentAlignment = Alignment.Center
            ) {
                WidgetProductSansText(
                    text = "In ${formatCompactCount(dailyCounters.inputTokens)} · Out ${formatCompactCount(dailyCounters.outputTokens)} · Thk ${formatCompactCount(dailyCounters.thinkingTokens)}",
                    fontSizeSp = 10.5f,
                    color = GlanceTheme.colors.onSurfaceVariant,
                    contentAlignment = Alignment.Center,
                    contentDescription = null,
                    maxWidthDp = 168f
                )
            }
        }
    }
}

@Composable
private fun M3QuotaWindowRow(
    shortLabel: String,
    spokenLabel: String,
    window: WidgetQuotaWindow?,
    isAuthenticated: Boolean,
    layoutMode: QuotaRowLayoutMode,
    trackColor: ColorProvider,
    nominalActiveColor: ColorProvider,
    warningColor: ColorProvider,
    errorColor: ColorProvider
) {
    val hasQuota = isAuthenticated && window != null && window.hasValidQuota
    val fraction = if (hasQuota) window!!.remainingFraction.coerceIn(0f, 1f) else 0f
    val percentInt = if (hasQuota) window!!.remainingPercentInt else 0
    val isExhausted = hasQuota && (fraction <= 0f || percentInt <= 0)
    val isLow = hasQuota && !isExhausted && percentInt in 1..25

    val resetText = if (hasQuota) {
        when (layoutMode) {
            QuotaRowLayoutMode.WIDE_4X3 -> formatResetCountdown(window!!.resetsAtEpochMs).ifBlank {
                if (isExhausted) "Exhausted" else "--"
            }
            QuotaRowLayoutMode.WIDE_4X2 -> formatCompactResetCountdown(window!!.resetsAtEpochMs).ifBlank {
                if (isExhausted) "0%" else "--"
            }
            QuotaRowLayoutMode.COMPACT_2X2 -> ""
        }
    } else {
        if (layoutMode == QuotaRowLayoutMode.COMPACT_2X2) "" else "--"
    }

    val activeColor = when {
        !hasQuota -> trackColor
        isExhausted -> errorColor
        isLow -> warningColor
        else -> nominalActiveColor
    }
    val valueColor = when {
        isExhausted -> errorColor
        isLow -> warningColor
        hasQuota -> GlanceTheme.colors.onSurface
        else -> GlanceTheme.colors.onSurfaceVariant
    }

    val targetWidthDp = when (layoutMode) {
        QuotaRowLayoutMode.WIDE_4X3 -> 191f
        QuotaRowLayoutMode.WIDE_4X2 -> 68f
        QuotaRowLayoutMode.COMPACT_2X2 -> 94f
    }
    val targetHeightDp = when (layoutMode) {
        QuotaRowLayoutMode.WIDE_4X3 -> 8f
        QuotaRowLayoutMode.WIDE_4X2 -> 9f
        QuotaRowLayoutMode.COMPACT_2X2 -> 5f
    }
    val barHeight = targetHeightDp.dp

    val trackMaskBitmap = remember(targetWidthDp, targetHeightDp, isExhausted) {
        renderM3LinearTrackMaskBitmap(
            targetWidthDp = targetWidthDp,
            targetHeightDp = targetHeightDp,
            isExhausted = isExhausted
        )
    }
    val fillMaskBitmap = remember(fraction, hasQuota, isExhausted, targetWidthDp, targetHeightDp) {
        if (hasQuota && !isExhausted && fraction > 0f) {
            renderM3LinearFillMaskBitmap(
                fraction = fraction,
                targetWidthDp = targetWidthDp,
                targetHeightDp = targetHeightDp
            )
        } else {
            null
        }
    }

    val rowSemanticDesc = if (hasQuota) {
        if (resetText.isNotEmpty()) {
            "$spokenLabel: $percentInt percent remaining, $resetText"
        } else {
            "$spokenLabel: $percentInt percent remaining"
        }
    } else {
        "$spokenLabel: unavailable"
    }

    if (layoutMode == QuotaRowLayoutMode.WIDE_4X2) {
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .semantics { contentDescription = rowSemanticDesc },
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isExhausted || isLow) {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_error),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(if (isExhausted) errorColor else warningColor),
                    modifier = GlanceModifier.size(11.dp)
                )
                Spacer(GlanceModifier.width(3.dp))
            }
            WidgetProductSansText(
                text = shortLabel,
                fontSizeSp = 11f,
                color = GlanceTheme.colors.onSurfaceVariant,
                contentDescription = null
            )
            Spacer(GlanceModifier.width(4.dp))
            WidgetProductSansText(
                text = if (hasQuota) "$percentInt%" else "--%",
                fontSizeSp = 15f,
                color = valueColor,
                contentDescription = null
            )
            Spacer(GlanceModifier.width(6.dp))
            Box(
                modifier = GlanceModifier
                    .defaultWeight()
                    .height(barHeight)
            ) {
                M3ProgressTrackAndFill(
                    trackMaskBitmap = trackMaskBitmap,
                    fillMaskBitmap = fillMaskBitmap,
                    trackTint = if (isExhausted) errorColor else trackColor,
                    activeColor = activeColor,
                    barHeight = barHeight
                )
            }
            Spacer(GlanceModifier.width(6.dp))
            WidgetProductSansText(
                text = resetText,
                fontSizeSp = 11f,
                color = GlanceTheme.colors.onSurfaceVariant,
                contentAlignment = Alignment.CenterEnd,
                contentDescription = null,
                maxWidthDp = 42f
            )
        }
    } else {
        val isTall4x3 = layoutMode == QuotaRowLayoutMode.WIDE_4X3
        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .semantics { contentDescription = rowSemanticDesc }
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isExhausted || isLow) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_error),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(if (isExhausted) errorColor else warningColor),
                        modifier = GlanceModifier.size(if (isTall4x3) 12.dp else 10.dp)
                    )
                    Spacer(GlanceModifier.width(if (isTall4x3) 3.dp else 2.dp))
                }
                WidgetProductSansText(
                    text = shortLabel,
                    fontSizeSp = if (isTall4x3) 12f else 10f,
                    color = GlanceTheme.colors.onSurfaceVariant,
                    contentDescription = null
                )
                Spacer(GlanceModifier.width(if (isTall4x3) 5.dp else 3.dp))
                WidgetProductSansText(
                    text = if (hasQuota) "$percentInt%" else "--%",
                    fontSizeSp = if (isTall4x3) 14f else 12f,
                    color = valueColor,
                    contentDescription = null
                )
                if (isTall4x3) {
                    Spacer(GlanceModifier.defaultWeight())
                    WidgetProductSansText(
                        text = resetText,
                        fontSizeSp = 11.5f,
                        color = GlanceTheme.colors.onSurfaceVariant,
                        contentAlignment = Alignment.CenterEnd,
                        contentDescription = null,
                        maxWidthDp = 88f
                    )
                }
            }
            Spacer(GlanceModifier.height(if (isTall4x3) 2.dp else 1.dp))
            Box(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .height(barHeight)
            ) {
                M3ProgressTrackAndFill(
                    trackMaskBitmap = trackMaskBitmap,
                    fillMaskBitmap = fillMaskBitmap,
                    trackTint = if (isExhausted) errorColor else trackColor,
                    activeColor = activeColor,
                    barHeight = barHeight
                )
            }
        }
    }
}

@Composable
private fun M3ProgressTrackAndFill(
    trackMaskBitmap: Bitmap,
    fillMaskBitmap: Bitmap?,
    trackTint: ColorProvider,
    activeColor: ColorProvider,
    barHeight: androidx.compose.ui.unit.Dp
) {
    Image(
        provider = ImageProvider(trackMaskBitmap),
        contentDescription = null,
        colorFilter = ColorFilter.tint(trackTint),
        contentScale = ContentScale.FillBounds,
        modifier = GlanceModifier
            .fillMaxWidth()
            .height(barHeight)
    )
    if (fillMaskBitmap != null) {
        Image(
            provider = ImageProvider(fillMaskBitmap),
            contentDescription = null,
            colorFilter = ColorFilter.tint(activeColor),
            contentScale = ContentScale.FillBounds,
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(barHeight)
        )
    }
}

/**
 * Renders a white alpha-mask track pill for [ColorFilter.tint] so Light/Dark theme switches
 * adapt natively in the launcher process.
 */
private fun renderM3LinearTrackMaskBitmap(
    targetWidthDp: Float,
    targetHeightDp: Float,
    isExhausted: Boolean
): Bitmap {
    val scale = 3f
    val widthPx = (targetWidthDp * scale).toInt().coerceAtLeast(1)
    val heightPx = (targetHeightDp * scale).toInt().coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val radius = heightPx / 2f
    val trackRect = RectF(0f, 0f, widthPx.toFloat(), heightPx.toFloat())

    val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = if (isExhausted) 0x2EFFFFFF else 0x38FFFFFF
    }
    canvas.drawRoundRect(trackRect, radius, radius, trackPaint)

    if (isExhausted) {
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.25f * scale
            color = 0x99FFFFFF.toInt()
        }
        val inset = borderPaint.strokeWidth / 2f
        canvas.drawRoundRect(
            RectF(inset, inset, widthPx - inset, heightPx - inset),
            radius,
            radius,
            borderPaint
        )
    }
    return bitmap
}

/**
 * Renders a white alpha-mask active fill pill for [ColorFilter.tint] so Light/Dark theme switches
 * adapt natively in the launcher process.
 */
private fun renderM3LinearFillMaskBitmap(
    fraction: Float,
    targetWidthDp: Float,
    targetHeightDp: Float
): Bitmap {
    val scale = 3f
    val widthPx = (targetWidthDp * scale).toInt().coerceAtLeast(1)
    val heightPx = (targetHeightDp * scale).toInt().coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val radius = heightPx / 2f
    val trackRect = RectF(0f, 0f, widthPx.toFloat(), heightPx.toFloat())
    val clipPath = android.graphics.Path().apply {
        addRoundRect(trackRect, radius, radius, android.graphics.Path.Direction.CW)
    }
    val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = android.graphics.Color.WHITE
    }

    canvas.save()
    canvas.clipPath(clipPath)
    val clamped = fraction.coerceIn(0f, 1f)
    val fillWidth = (widthPx * clamped).coerceAtLeast(heightPx.toFloat()).coerceAtMost(widthPx.toFloat())
    canvas.drawRoundRect(
        RectF(0f, 0f, fillWidth, heightPx.toFloat()),
        radius,
        radius,
        activePaint
    )
    canvas.restore()
    return bitmap
}
