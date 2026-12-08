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
    val isWide4x2 = size.width >= 215.dp
    val showTokenBreakdown = size.height >= 170.dp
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

    if (isWide4x2) {
        WideM3QuotaWidget(
            snapshot = snapshot,
            dailyCounters = dailyCounters,
            groupLabel = groupLabel,
            isAuthenticated = isAuthenticated,
            showTokenBreakdown = showTokenBreakdown,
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
            .agyaWidgetRoot(padding = 10.dp)
            .clickable(primaryAction)
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WorkSpaceSquircleLogo(size = 24.dp, contentDescription = "Android WorkSpace")
            Spacer(GlanceModifier.width(6.dp))
            Box(
                modifier = GlanceModifier.defaultWeight(),
                contentAlignment = Alignment.CenterStart
            ) {
                WidgetExpressiveTitle(
                    title = groupLabel,
                    fontSizeSp = 13f
                )
            }
            Spacer(GlanceModifier.width(4.dp))
            Box(
                modifier = GlanceModifier
                    .background(refreshPill.colors.container)
                    .cornerRadius(AgyaWidgetShapes.pillRadius)
                    .let { base -> if (refreshPill.action != null) base.clickable(refreshPill.action) else base }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .semantics { contentDescription = refreshPill.semanticDesc },
                contentAlignment = Alignment.Center
            ) {
                Image(
                    provider = ImageProvider(refreshPill.iconRes),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(refreshPill.colors.onContainer),
                    modifier = GlanceModifier.size(14.dp)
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
                isWide4x2 = false,
                trackColor = trackColor,
                nominalActiveColor = fiveHourColor,
                warningColor = warningColor,
                errorColor = errorColor
            )
            Spacer(GlanceModifier.height(5.dp))
            M3QuotaWindowRow(
                shortLabel = "Wk",
                spokenLabel = "Weekly quota",
                window = weekly,
                isAuthenticated = isAuthenticated,
                isWide4x2 = false,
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
                .background(pillBg)
                .cornerRadius(AgyaWidgetShapes.pillRadius)
                .padding(horizontal = 10.dp, vertical = 5.dp)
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
            Spacer(GlanceModifier.width(5.dp))
            WidgetProductSansText(
                text = pillLabel,
                fontSizeSp = 11f,
                color = pillFg,
                contentDescription = null
            )
        }
    }
}

@Composable
private fun WideM3QuotaWidget(
    snapshot: WidgetStateSnapshot,
    dailyCounters: DailyTokenCounters,
    groupLabel: String,
    isAuthenticated: Boolean,
    showTokenBreakdown: Boolean,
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

    Column(
        modifier = GlanceModifier
            .agyaWidgetRoot(padding = 12.dp)
            .clickable(primaryAction)
    ) {
        // Header: Brand squircle + clean M3 Expressive title + Tonal status/refresh pill
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WorkSpaceSquircleLogo(size = 28.dp, contentDescription = "Android WorkSpace")
            Spacer(GlanceModifier.width(8.dp))
            Box(
                modifier = GlanceModifier.defaultWeight(),
                contentAlignment = Alignment.CenterStart
            ) {
                WidgetExpressiveTitle(
                    title = groupLabel,
                    fontSizeSp = 15f
                )
            }
            Spacer(GlanceModifier.width(8.dp))
            Row(
                modifier = GlanceModifier
                    .background(refreshPill.colors.container)
                    .cornerRadius(AgyaWidgetShapes.pillRadius)
                    .let { base -> if (refreshPill.action != null) base.clickable(refreshPill.action) else base }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .semantics { contentDescription = refreshPill.semanticDesc },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    provider = ImageProvider(refreshPill.iconRes),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(refreshPill.colors.onContainer),
                    modifier = GlanceModifier.size(13.dp)
                )
                Spacer(GlanceModifier.width(5.dp))
                WidgetProductSansText(
                    text = refreshPill.label,
                    fontSizeSp = 11f,
                    color = refreshPill.colors.onContainer,
                    contentDescription = null
                )
            }
        }

        Spacer(GlanceModifier.height(8.dp))

        // Two-pane M3 body: Quota progress card + Daily usage tonal card
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .defaultWeight(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left Pane: 5h & Weekly M3 linear progress indicators
            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .fillMaxHeight()
                    .background(GlanceTheme.colors.surfaceVariant)
                    .cornerRadius(R.dimen.widget_inner_radius)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                M3QuotaWindowRow(
                    shortLabel = "5h",
                    spokenLabel = "5 hour quota",
                    window = fiveHour,
                    isAuthenticated = isAuthenticated,
                    isWide4x2 = true,
                    trackColor = trackColor,
                    nominalActiveColor = fiveHourColor,
                    warningColor = warningColor,
                    errorColor = errorColor
                )
                Spacer(GlanceModifier.height(7.dp))
                M3QuotaWindowRow(
                    shortLabel = "Wk",
                    spokenLabel = "Weekly quota",
                    window = weekly,
                    isAuthenticated = isAuthenticated,
                    isWide4x2 = true,
                    trackColor = trackColor,
                    nominalActiveColor = weeklyColor,
                    warningColor = warningColor,
                    errorColor = errorColor
                )
                if (isAuthenticated && snapshot.quotaRefreshedMs > 0L) {
                    Spacer(GlanceModifier.height(4.dp))
                    WidgetProductSansText(
                        text = formatLastRefreshedStamp(snapshot.quotaRefreshedMs),
                        fontSizeSp = 10f,
                        color = GlanceTheme.colors.onSurfaceVariant
                    )
                }
            }

            Spacer(GlanceModifier.width(8.dp))

            // Right Pane: Daily Token Usage M3 Tonal Card
            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .fillMaxHeight()
                    .background(GlanceTheme.colors.secondaryContainer)
                    .cornerRadius(R.dimen.widget_inner_radius)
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
                    WidgetProductSansText(
                        text = "Used Today",
                        fontSizeSp = 11f,
                        color = GlanceTheme.colors.onSecondaryContainer,
                        modifier = GlanceModifier.defaultWeight()
                    )
                    if (hasUsage) {
                        Box(
                            modifier = GlanceModifier
                                .background(GlanceTheme.colors.widgetBackground)
                                .cornerRadius(AgyaWidgetShapes.pillRadius)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            WidgetProductSansText(
                                text = "${dailyCounters.turnCount}t",
                                fontSizeSp = 10f,
                                color = GlanceTheme.colors.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(GlanceModifier.height(3.dp))

                when {
                    !snapshot.setupCompleted && !hasUsage -> {
                        WidgetProductSansText(
                            text = "Finish setup",
                            fontSizeSp = 14f,
                            color = GlanceTheme.colors.onSecondaryContainer
                        )
                        WidgetProductSansText(
                            text = "Track daily tokens",
                            fontSizeSp = 11f,
                            color = GlanceTheme.colors.onSecondaryContainer
                        )
                    }
                    !isAuthenticated && !hasUsage -> {
                        WidgetProductSansText(
                            text = "Sign in to track",
                            fontSizeSp = 14f,
                            color = GlanceTheme.colors.onSecondaryContainer
                        )
                        WidgetProductSansText(
                            text = "Daily tokens & turns",
                            fontSizeSp = 11f,
                            color = GlanceTheme.colors.onSecondaryContainer
                        )
                    }
                    !hasUsage -> {
                        Row(verticalAlignment = Alignment.Bottom) {
                            WidgetProductSansText(
                                text = "0",
                                fontSizeSp = 18f,
                                color = GlanceTheme.colors.onSecondaryContainer
                            )
                            WidgetProductSansText(
                                text = " tok",
                                fontSizeSp = 10f,
                                color = GlanceTheme.colors.onSecondaryContainer
                            )
                        }
                        WidgetProductSansText(
                            text = "No usage today",
                            fontSizeSp = 11f,
                            color = GlanceTheme.colors.onSecondaryContainer
                        )
                    }
                    else -> {
                        Row(
                            modifier = GlanceModifier.semantics {
                                contentDescription = "${dailyCounters.totalTokens} tokens used today across ${dailyCounters.turnCount} turns"
                            },
                            verticalAlignment = Alignment.Bottom
                        ) {
                            WidgetProductSansText(
                                text = formatCompactCount(dailyCounters.totalTokens),
                                fontSizeSp = 19f,
                                color = GlanceTheme.colors.onSecondaryContainer,
                                contentDescription = null
                            )
                            WidgetProductSansText(
                                text = " tok",
                                fontSizeSp = 11f,
                                color = GlanceTheme.colors.onSecondaryContainer,
                                contentDescription = null
                            )
                        }
                        if (showTokenBreakdown) {
                            Spacer(GlanceModifier.height(6.dp))
                            Row(
                                modifier = GlanceModifier
                                    .fillMaxWidth()
                                    .semantics {
                                        contentDescription = "Input ${dailyCounters.inputTokens} tokens, Output ${dailyCounters.outputTokens} tokens, Thinking ${dailyCounters.thinkingTokens} tokens"
                                    },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TokenBreakdownCell(
                                    label = "In",
                                    count = dailyCounters.inputTokens,
                                    modifier = GlanceModifier.defaultWeight()
                                )
                                Spacer(GlanceModifier.width(4.dp))
                                TokenBreakdownCell(
                                    label = "Out",
                                    count = dailyCounters.outputTokens,
                                    modifier = GlanceModifier.defaultWeight()
                                )
                                Spacer(GlanceModifier.width(4.dp))
                                TokenBreakdownCell(
                                    label = "Thk",
                                    count = dailyCounters.thinkingTokens,
                                    modifier = GlanceModifier.defaultWeight()
                                )
                            }
                        }
                    }
                }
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
    isWide4x2: Boolean,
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

    val resetCompact = if (hasQuota) {
        formatCompactResetCountdown(window!!.resetsAtEpochMs).ifBlank {
            if (isExhausted) "0%" else "--"
        }
    } else {
        "--"
    }

    val activeColor = when {
        !hasQuota -> trackColor
        isExhausted -> errorColor
        isLow -> warningColor
        else -> nominalActiveColor
    }

    val barHeight = if (isWide4x2) 7.dp else 6.dp
    val trackMaskBitmap = remember(isWide4x2, isExhausted) {
        renderM3LinearTrackMaskBitmap(
            isWide4x2 = isWide4x2,
            isExhausted = isExhausted
        )
    }
    val fillMaskBitmap = remember(fraction, hasQuota, isExhausted, isWide4x2) {
        if (hasQuota && !isExhausted && fraction > 0f) {
            renderM3LinearFillMaskBitmap(
                fraction = fraction,
                isWide4x2 = isWide4x2
            )
        } else {
            null
        }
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
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isExhausted || isLow) {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_error),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(
                        if (isExhausted) errorColor else warningColor
                    ),
                    modifier = GlanceModifier.size(11.dp)
                )
                Spacer(GlanceModifier.width(3.dp))
            }
            WidgetProductSansText(
                text = shortLabel,
                fontSizeSp = if (isWide4x2) 11f else 10f,
                color = GlanceTheme.colors.onSurfaceVariant,
                contentDescription = null
            )
            Spacer(GlanceModifier.width(4.dp))
            WidgetProductSansText(
                text = if (hasQuota) "$percentInt%" else "--%",
                fontSizeSp = if (isWide4x2) 14f else 13f,
                color = when {
                    isExhausted -> errorColor
                    isLow -> warningColor
                    hasQuota -> GlanceTheme.colors.onSurface
                    else -> GlanceTheme.colors.onSurfaceVariant
                },
                contentDescription = null
            )
            Spacer(GlanceModifier.defaultWeight())
            WidgetProductSansText(
                text = resetCompact,
                fontSizeSp = 10f,
                color = GlanceTheme.colors.onSurfaceVariant,
                contentDescription = null
            )
        }
        Spacer(GlanceModifier.height(4.dp))
        Box(
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(barHeight)
        ) {
            Image(
                provider = ImageProvider(trackMaskBitmap),
                contentDescription = null,
                colorFilter = ColorFilter.tint(if (isExhausted) errorColor else trackColor),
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
    }
}

@Composable
private fun TokenBreakdownCell(
    label: String,
    count: Long,
    modifier: GlanceModifier = GlanceModifier
) {
    Column(
        modifier = modifier
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(AgyaWidgetShapes.statTileRadius)
            .padding(horizontal = 3.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        WidgetProductSansText(
            text = label,
            fontSizeSp = 9f,
            color = GlanceTheme.colors.onSurfaceVariant,
            contentAlignment = Alignment.Center,
            contentDescription = null
        )
        WidgetProductSansText(
            text = formatCompactCount(count),
            fontSizeSp = 11f,
            color = GlanceTheme.colors.onSurface,
            contentAlignment = Alignment.Center,
            contentDescription = null
        )
    }
}

/**
 * Renders a white alpha-mask track pill for [ColorFilter.tint] so Light/Dark theme switches
 * adapt natively in the launcher process.
 */
private fun renderM3LinearTrackMaskBitmap(
    isWide4x2: Boolean,
    isExhausted: Boolean
): Bitmap {
    val scale = 3f
    val targetWidthDp = if (isWide4x2) 160f else 120f
    val targetHeightDp = if (isWide4x2) 7f else 6f

    val widthPx = (targetWidthDp * scale).toInt()
    val heightPx = (targetHeightDp * scale).toInt()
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
    isWide4x2: Boolean
): Bitmap {
    val scale = 3f
    val targetWidthDp = if (isWide4x2) 160f else 120f
    val targetHeightDp = if (isWide4x2) 7f else 6f

    val widthPx = (targetWidthDp * scale).toInt()
    val heightPx = (targetHeightDp * scale).toInt()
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
