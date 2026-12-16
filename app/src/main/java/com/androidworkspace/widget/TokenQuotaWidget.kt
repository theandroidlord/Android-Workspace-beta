package com.androidworkspace.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Dp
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
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.unit.ColorProvider
import com.androidworkspace.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class GeminiQuotaWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = GeminiQuotaWidget()
}

class ClaudeQuotaWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ClaudeQuotaWidget()
}

class GeminiQuotaWidget : BaseFamilyQuotaWidget(WidgetModelFamily.GEMINI)

class ClaudeQuotaWidget : BaseFamilyQuotaWidget(WidgetModelFamily.CLAUDE_GPT)

internal enum class WidgetLayoutTier {
    COMPACT_2X2,
    MEDIUM_3X2,
    EXTENDED_4X2
}

internal fun classifyWidgetLayoutTier(size: DpSize): WidgetLayoutTier = when {
    size.width >= 268.dp -> WidgetLayoutTier.EXTENDED_4X2
    size.width >= 185.dp -> WidgetLayoutTier.MEDIUM_3X2
    else -> WidgetLayoutTier.COMPACT_2X2
}

abstract class BaseFamilyQuotaWidget(
    private val family: WidgetModelFamily
) : GlanceAppWidget() {

    companion object {
        private val SIZE_2X2 = DpSize(128.dp, 120.dp)
        private val SIZE_3X2 = DpSize(190.dp, 120.dp)
        private val SIZE_4X2 = DpSize(272.dp, 120.dp)
    }

    override val sizeMode = SizeMode.Responsive(
        sizes = setOf(SIZE_2X2, SIZE_3X2, SIZE_4X2)
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initialSnapshot = WidgetStateStore.readSnapshot(context)
        provideContent {
            val liveSnapshot by WidgetStateStore.snapshotFlow.collectAsState()
            val snapshot = liveSnapshot ?: initialSnapshot
            val currentSize = LocalSize.current
            AgyaWidgetTheme {
                RedesignedQuotaWidgetContent(
                    context = context,
                    family = family,
                    snapshot = snapshot,
                    size = currentSize
                )
            }
        }
    }
}

private data class RefreshButtonSpec(
    val iconRes: Int,
    val colors: WidgetStatusColors,
    val semanticDesc: String,
    val action: Action?
)

private data class QuotaMetricModel(
    val percentText: String,
    val resetText: String,
    val fraction: Float,
    val activeColor: ColorProvider,
    val trackColor: ColorProvider,
    val semanticDesc: String
)

@Composable
private fun RedesignedQuotaWidgetContent(
    context: Context,
    family: WidgetModelFamily,
    snapshot: WidgetStateSnapshot,
    size: DpSize
) {
    val tier = classifyWidgetLayoutTier(size)
    val isAuthenticated = snapshot.setupCompleted && snapshot.hasCredentials
    val group = WidgetStateStore.selectQuotaGroupForFamily(
        groups = snapshot.quotaGroups,
        family = family
    )
    val dailyTokens = snapshot.dailyCountersFor(family).totalTokens
    val tokenHeroText = if (isAuthenticated) formatWidgetHeroCount(dailyTokens) else "--"

    val fiveHourWindow = if (isAuthenticated) group?.fiveHour else null
    val weeklyWindow = if (isAuthenticated) group?.weekly else null

    val fiveHourMetric = buildQuotaMetricModel(
        windowLabel = "5h Limit",
        window = fiveHourWindow,
        isAuthenticated = isAuthenticated,
        setupCompleted = snapshot.setupCompleted,
        nominalActive = AgyaWidgetColors.fiveHourActive,
        nominalTrack = AgyaWidgetColors.fiveHourTrack
    )
    val weeklyMetric = buildQuotaMetricModel(
        windowLabel = "Weekly",
        window = weeklyWindow,
        isAuthenticated = isAuthenticated,
        setupCompleted = snapshot.setupCompleted,
        nominalActive = AgyaWidgetColors.weeklyActive,
        nominalTrack = AgyaWidgetColors.weeklyTrack
    )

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

    val familyTitle = when (family) {
        WidgetModelFamily.GEMINI -> "Gemini"
        WidgetModelFamily.CLAUDE_GPT -> if (tier == WidgetLayoutTier.MEDIUM_3X2 && size.width < 225.dp) {
            "Claude"
        } else {
            "Claude / GPT"
        }
    }

    when (tier) {
        WidgetLayoutTier.EXTENDED_4X2 -> Extended4x2WidgetLayout(
            title = familyTitle,
            tokenHeroText = tokenHeroText,
            fiveHour = fiveHourMetric,
            weekly = weeklyMetric,
            refreshSpec = refreshSpec,
            primaryAction = primaryAction
        )
        WidgetLayoutTier.MEDIUM_3X2 -> Medium3x2WidgetLayout(
            title = familyTitle,
            tokenHeroText = tokenHeroText,
            fiveHour = fiveHourMetric,
            weekly = weeklyMetric,
            refreshSpec = refreshSpec,
            primaryAction = primaryAction
        )
        WidgetLayoutTier.COMPACT_2X2 -> Compact2x2WidgetLayout(
            family = family,
            tokenHeroText = tokenHeroText,
            fiveHour = fiveHourMetric,
            weekly = weeklyMetric,
            refreshSpec = refreshSpec,
            primaryAction = primaryAction,
            compactPadding = 8.dp
        )
    }
}

@Composable
private fun Extended4x2WidgetLayout(
    title: String,
    tokenHeroText: String,
    fiveHour: QuotaMetricModel,
    weekly: QuotaMetricModel,
    refreshSpec: RefreshButtonSpec,
    primaryAction: Action
) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .agyaWidgetRoot(padding = AgyaWidgetSpacing.outerPaddingStandard)
            .clickable(primaryAction)
    ) {
        // Header Row: AW Logo + Family Title + Manual Refresh Button
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_agya_logo),
                contentDescription = "Android WorkSpace",
                colorFilter = ColorFilter.tint(AgyaWidgetColors.titleInk),
                contentScale = ContentScale.Fit,
                modifier = GlanceModifier
                    .width(22.dp)
                    .height(14.dp)
            )
            Spacer(GlanceModifier.width(7.dp))
            WidgetProductSansText(
                text = title,
                fontSizeSp = 15f,
                color = AgyaWidgetColors.titleInk,
                fontResId = R.font.product_sans_bold,
                modifier = GlanceModifier.defaultWeight(),
                maxWidthDp = 170f
            )
            Spacer(GlanceModifier.width(8.dp))
            ManualRefreshCircleButton(
                spec = refreshSpec,
                buttonSize = 28.dp,
                iconSize = 15.dp
            )
        }

        Spacer(GlanceModifier.height(8.dp))

        // Main Split Row: Left Tonal Hero Card + Right Stacked Quota Cards
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .defaultWeight(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = GlanceModifier
                    .width(108.dp)
                    .fillMaxHeight()
                    .background(AgyaWidgetColors.heroContainerBg)
                    .cornerRadius(AgyaWidgetShapes.cardRadius)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .semantics { contentDescription = "Daily Tokens: $tokenHeroText" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.Start
            ) {
                val heroSizeSp = when {
                    tokenHeroText.length <= 5 -> 26f
                    tokenHeroText.length == 6 -> 22f
                    else -> 19f
                }
                WidgetProductSansText(
                    text = tokenHeroText,
                    fontSizeSp = heroSizeSp,
                    color = AgyaWidgetColors.onHeroContainer,
                    fontResId = R.font.product_sans_bold,
                    contentDescription = null,
                    maxWidthDp = 84f
                )
                Spacer(GlanceModifier.height(2.dp))
                WidgetProductSansText(
                    text = "Daily Tokens",
                    fontSizeSp = 11f,
                    color = AgyaWidgetColors.onHeroContainerSub,
                    fontResId = R.font.product_sans_regular,
                    contentDescription = null,
                    maxWidthDp = 84f
                )
            }

            Spacer(GlanceModifier.width(8.dp))

            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .fillMaxHeight()
            ) {
                LinearWavyQuotaCard(
                    title = "5h Limit",
                    metric = fiveHour,
                    showReset = true,
                    barWidthDp = 104f,
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .defaultWeight()
                )
                Spacer(GlanceModifier.height(6.dp))
                LinearWavyQuotaCard(
                    title = "Weekly",
                    metric = weekly,
                    showReset = true,
                    barWidthDp = 104f,
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .defaultWeight()
                )
            }
        }
    }
}

@Composable
private fun Medium3x2WidgetLayout(
    title: String,
    tokenHeroText: String,
    fiveHour: QuotaMetricModel,
    weekly: QuotaMetricModel,
    refreshSpec: RefreshButtonSpec,
    primaryAction: Action
) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .agyaWidgetRoot(padding = AgyaWidgetSpacing.outerPaddingCompact)
            .clickable(primaryAction)
    ) {
        // Header Row: AW Logo + Title + Token Pill + Manual Refresh Button
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_agya_logo),
                contentDescription = "Android WorkSpace",
                colorFilter = ColorFilter.tint(AgyaWidgetColors.titleInk),
                contentScale = ContentScale.Fit,
                modifier = GlanceModifier
                    .width(19.dp)
                    .height(12.dp)
            )
            Spacer(GlanceModifier.width(5.dp))
            WidgetProductSansText(
                text = title,
                fontSizeSp = 13.5f,
                color = AgyaWidgetColors.titleInk,
                fontResId = R.font.product_sans_bold,
                modifier = GlanceModifier.defaultWeight(),
                maxWidthDp = 82f
            )
            Spacer(GlanceModifier.width(4.dp))
            Box(
                modifier = GlanceModifier
                    .background(AgyaWidgetColors.heroContainerBg)
                    .cornerRadius(AgyaWidgetShapes.pillRadius)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .semantics { contentDescription = "Daily Tokens: $tokenHeroText" },
                contentAlignment = Alignment.Center
            ) {
                WidgetProductSansText(
                    text = "$tokenHeroText tok",
                    fontSizeSp = 10.5f,
                    color = AgyaWidgetColors.onHeroContainer,
                    fontResId = R.font.product_sans_bold,
                    contentAlignment = Alignment.Center,
                    contentDescription = null,
                    maxWidthDp = 64f
                )
            }
            Spacer(GlanceModifier.width(5.dp))
            ManualRefreshCircleButton(
                spec = refreshSpec,
                buttonSize = 25.dp,
                iconSize = 13.5.dp
            )
        }

        Spacer(GlanceModifier.height(6.dp))

        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .defaultWeight()
        ) {
            LinearWavyQuotaCard(
                title = "5h Limit",
                metric = fiveHour,
                showReset = false,
                barWidthDp = 136f,
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .defaultWeight()
            )
            Spacer(GlanceModifier.height(6.dp))
            LinearWavyQuotaCard(
                title = "Weekly",
                metric = weekly,
                showReset = false,
                barWidthDp = 136f,
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .defaultWeight()
            )
        }
    }
}

@Composable
private fun Compact2x2WidgetLayout(
    family: WidgetModelFamily,
    tokenHeroText: String,
    fiveHour: QuotaMetricModel,
    weekly: QuotaMetricModel,
    refreshSpec: RefreshButtonSpec,
    primaryAction: Action,
    compactPadding: Dp
) {
    val pillSubtitle = if (family == WidgetModelFamily.GEMINI) "today" else "Claude"
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .agyaWidgetRoot(padding = compactPadding)
            .clickable(primaryAction)
    ) {
        // Top Row: Tonal Token Pill ([AW] 1.48M today) + Manual Refresh Button
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = GlanceModifier
                    .defaultWeight()
                    .background(AgyaWidgetColors.heroContainerBg)
                    .cornerRadius(AgyaWidgetShapes.pillRadius)
                    .padding(horizontal = 6.dp, vertical = 5.dp)
                    .semantics { contentDescription = "Daily Tokens: $tokenHeroText $pillSubtitle" },
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_agya_logo),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(AgyaWidgetColors.onHeroContainer),
                        contentScale = ContentScale.Fit,
                        modifier = GlanceModifier
                            .width(14.dp)
                            .height(10.dp)
                    )
                    Spacer(GlanceModifier.width(3.dp))
                    WidgetProductSansText(
                        text = tokenHeroText,
                        fontSizeSp = if (tokenHeroText.length <= 5) 12f else 10.5f,
                        color = AgyaWidgetColors.onHeroContainer,
                        fontResId = R.font.product_sans_bold,
                        contentAlignment = Alignment.Center,
                        contentDescription = null,
                        maxWidthDp = 44f
                    )
                    Spacer(GlanceModifier.width(3.dp))
                    WidgetProductSansText(
                        text = pillSubtitle,
                        fontSizeSp = 8.5f,
                        color = AgyaWidgetColors.onHeroContainerSub,
                        fontResId = R.font.product_sans_regular,
                        contentAlignment = Alignment.Center,
                        contentDescription = null,
                        maxWidthDp = 32f
                    )
                }
            }

            Spacer(GlanceModifier.width(4.dp))

            ManualRefreshCircleButton(
                spec = refreshSpec,
                buttonSize = 25.dp,
                iconSize = 13.5.dp
            )
        }

        Spacer(GlanceModifier.height(6.dp))

        // Bottom Row: Two Circular Wavy Gauges (5h & Wk)
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .defaultWeight(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularWavyQuotaGauge(
                label = "5h",
                metric = fiveHour,
                ringSize = 52.dp,
                modifier = GlanceModifier
                    .defaultWeight()
                    .fillMaxHeight()
            )
            Spacer(GlanceModifier.width(4.dp))
            CircularWavyQuotaGauge(
                label = "Wk",
                metric = weekly,
                ringSize = 52.dp,
                modifier = GlanceModifier
                    .defaultWeight()
                    .fillMaxHeight()
            )
        }
    }
}

@Composable
private fun LinearWavyQuotaCard(
    title: String,
    metric: QuotaMetricModel,
    showReset: Boolean,
    barWidthDp: Float,
    modifier: GlanceModifier = GlanceModifier
) {
    val activeMask = remember(metric.fraction, barWidthDp) {
        if (metric.fraction > 0f) {
            renderWavyLinearActiveMask(
                fraction = metric.fraction,
                widthDp = barWidthDp
            )
        } else {
            null
        }
    }
    val trackMask = remember(metric.fraction, barWidthDp) {
        if (metric.fraction < 0.995f) {
            renderWavyLinearTrackMask(
                fraction = metric.fraction,
                widthDp = barWidthDp
            )
        } else {
            null
        }
    }

    Box(
        modifier = modifier
            .background(AgyaWidgetColors.quotaCardBorder)
            .cornerRadius(AgyaWidgetShapes.cardRadius)
            .padding(1.dp)
            .semantics { contentDescription = metric.semanticDesc }
    ) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(AgyaWidgetColors.quotaCardBg)
                .cornerRadius(AgyaWidgetShapes.innerCardRadius)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WidgetProductSansText(
                    text = title,
                    fontSizeSp = 11f,
                    color = AgyaWidgetColors.cardLabelInk,
                    fontResId = R.font.product_sans_regular,
                    contentDescription = null,
                    maxWidthDp = 64f
                )
                if (showReset && metric.resetText.isNotEmpty()) {
                    Spacer(GlanceModifier.defaultWeight())
                    WidgetProductSansText(
                        text = metric.resetText,
                        fontSizeSp = 10.5f,
                        color = AgyaWidgetColors.resetLabelInk,
                        fontResId = R.font.product_sans_regular,
                        contentAlignment = Alignment.CenterEnd,
                        contentDescription = null,
                        maxWidthDp = 56f
                    )
                }
            }

            Spacer(GlanceModifier.defaultWeight())

            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = GlanceModifier.width(42.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    WidgetProductSansText(
                        text = metric.percentText,
                        fontSizeSp = 14.5f,
                        color = metric.activeColor,
                        fontResId = R.font.product_sans_bold,
                        contentDescription = null,
                        maxWidthDp = 42f
                    )
                }
                Spacer(GlanceModifier.width(6.dp))
                Box(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .height(14.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (trackMask != null) {
                        Image(
                            provider = ImageProvider(trackMask),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(metric.trackColor),
                            contentScale = ContentScale.FillBounds,
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .height(14.dp)
                        )
                    }
                    if (activeMask != null) {
                        Image(
                            provider = ImageProvider(activeMask),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(metric.activeColor),
                            contentScale = ContentScale.FillBounds,
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .height(14.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CircularWavyQuotaGauge(
    label: String,
    metric: QuotaMetricModel,
    ringSize: Dp,
    modifier: GlanceModifier = GlanceModifier
) {
    val ringDpFloat = ringSize.value
    val trackMask = remember(metric.fraction, ringDpFloat) {
        if (metric.fraction < 0.995f) {
            renderWavyCircularTrackMask(
                fraction = metric.fraction,
                sizeDp = ringDpFloat
            )
        } else {
            null
        }
    }
    val activeMask = remember(metric.fraction, ringDpFloat) {
        if (metric.fraction > 0f) {
            renderWavyCircularActiveMask(
                fraction = metric.fraction,
                sizeDp = ringDpFloat
            )
        } else {
            null
        }
    }

    Column(
        modifier = modifier.semantics { contentDescription = metric.semanticDesc },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = GlanceModifier.size(ringSize),
            contentAlignment = Alignment.Center
        ) {
            if (trackMask != null) {
                Image(
                    provider = ImageProvider(trackMask),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(metric.trackColor),
                    contentScale = ContentScale.Fit,
                    modifier = GlanceModifier.size(ringSize)
                )
            }
            if (activeMask != null) {
                Image(
                    provider = ImageProvider(activeMask),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(metric.activeColor),
                    contentScale = ContentScale.Fit,
                    modifier = GlanceModifier.size(ringSize)
                )
            }
            WidgetProductSansText(
                text = metric.percentText,
                fontSizeSp = 12.5f,
                color = metric.activeColor,
                fontResId = R.font.product_sans_bold,
                contentAlignment = Alignment.Center,
                contentDescription = null,
                maxWidthDp = 36f
            )
        }
        Spacer(GlanceModifier.height(2.dp))
        WidgetProductSansText(
            text = label,
            fontSizeSp = 10.5f,
            color = AgyaWidgetColors.cardLabelInk,
            fontResId = R.font.product_sans_regular,
            contentAlignment = Alignment.Center,
            contentDescription = null,
            maxWidthDp = 36f
        )
    }
}

@Composable
private fun ManualRefreshCircleButton(
    spec: RefreshButtonSpec,
    buttonSize: Dp,
    iconSize: Dp
) {
    Box(
        modifier = GlanceModifier
            .size(buttonSize)
            .background(spec.colors.container)
            .cornerRadius(AgyaWidgetShapes.pillRadius)
            .let { base -> if (spec.action != null) base.clickable(spec.action) else base }
            .semantics { contentDescription = spec.semanticDesc },
        contentAlignment = Alignment.Center
    ) {
        Image(
            provider = ImageProvider(spec.iconRes),
            contentDescription = null,
            colorFilter = ColorFilter.tint(spec.colors.onContainer),
            modifier = GlanceModifier.size(iconSize)
        )
    }
}

@Composable
private fun buildQuotaMetricModel(
    windowLabel: String,
    window: WidgetQuotaWindow?,
    isAuthenticated: Boolean,
    setupCompleted: Boolean,
    nominalActive: ColorProvider,
    nominalTrack: ColorProvider
): QuotaMetricModel {
    val hasQuota = isAuthenticated && window != null && window.hasValidQuota
    val fraction = if (hasQuota) window!!.remainingFraction.coerceIn(0f, 1f) else 0f
    val percentInt = if (hasQuota) window!!.remainingPercentInt else 0
    val isExhausted = hasQuota && (fraction <= 0f || percentInt <= 0)

    val activeColor = if (isExhausted) GlanceTheme.colors.error else nominalActive
    val trackColor = if (isExhausted) GlanceTheme.colors.errorContainer else nominalTrack
    val percentText = if (hasQuota) "$percentInt%" else "--%"
    val resetText = when {
        !setupCompleted -> "Setup"
        !isAuthenticated -> "Sign in"
        hasQuota -> formatWidgetResetLabel(window!!.resetsAtEpochMs)
        else -> "--"
    }
    val semanticDesc = if (hasQuota) {
        val resetSuffix = if (resetText.isNotEmpty()) ", resets $resetText" else ""
        "$windowLabel: $percentInt percent remaining$resetSuffix"
    } else {
        "$windowLabel: unavailable"
    }

    return QuotaMetricModel(
        percentText = percentText,
        resetText = resetText,
        fraction = fraction,
        activeColor = activeColor,
        trackColor = trackColor,
        semanticDesc = semanticDesc
    )
}

@Composable
private fun buildRefreshButtonSpec(
    context: Context,
    snapshot: WidgetStateSnapshot,
    isAuthenticated: Boolean
): RefreshButtonSpec {
    val lastStamp = if (snapshot.quotaRefreshedMs > 0L) {
        ". Last updated ${formatLastRefreshedStamp(snapshot.quotaRefreshedMs)}"
    } else {
        ". Tap to refresh"
    }
    return when {
        !snapshot.setupCompleted -> RefreshButtonSpec(
            iconRes = R.drawable.ic_widget_error,
            colors = AgyaWidgetColors.warning,
            semanticDesc = "Setup incomplete. Tap to finish setup",
            action = WidgetDeepLinkRouter.activityAction(context, "/setup")
        )
        !isAuthenticated -> RefreshButtonSpec(
            iconRes = R.drawable.ic_widget_error,
            colors = AgyaWidgetColors.refreshIdle,
            semanticDesc = "Sign in required. Tap to open setup",
            action = WidgetDeepLinkRouter.activityAction(context, "/setup")
        )
        snapshot.refreshState == WidgetRefreshState.SYNCING -> RefreshButtonSpec(
            iconRes = R.drawable.ic_widget_sync,
            colors = AgyaWidgetColors.primary(),
            semanticDesc = "Syncing quota",
            action = null
        )
        snapshot.refreshState == WidgetRefreshState.SYNCED -> RefreshButtonSpec(
            iconRes = R.drawable.ic_widget_check,
            colors = AgyaWidgetColors.success,
            semanticDesc = "Quota synced",
            action = refreshQuotaAction()
        )
        snapshot.refreshState == WidgetRefreshState.ERROR -> RefreshButtonSpec(
            iconRes = R.drawable.ic_widget_error,
            colors = AgyaWidgetColors.error(),
            semanticDesc = "Quota refresh failed. Tap to retry",
            action = refreshQuotaAction()
        )
        else -> RefreshButtonSpec(
            iconRes = R.drawable.ic_widget_refresh,
            colors = AgyaWidgetColors.refreshIdle,
            semanticDesc = "Refresh quota$lastStamp",
            action = refreshQuotaAction()
        )
    }
}

private const val LINEAR_HEIGHT_DP = 14f
private const val LINEAR_STROKE_DP = 3.1f
private const val LINEAR_TRACK_STROKE_DP = 2.8f
private const val LINEAR_DOT_RADIUS_DP = 3.3f
private const val LINEAR_AMPLITUDE_DP = 2.4f
private const val LINEAR_WAVELENGTH_DP = 17.5f

private fun renderWavyLinearActiveMask(
    fraction: Float,
    widthDp: Float
): Bitmap {
    val scale = 4f
    val clamped = fraction.coerceIn(0f, 1f)
    val widthPx = (widthDp * scale).toInt().coerceAtLeast(16)
    val heightPx = (LINEAR_HEIGHT_DP * scale).toInt().coerceAtLeast(16)
    val cy = heightPx / 2f
    val strokePx = LINEAR_STROKE_DP * scale
    val dotRadiusPx = LINEAR_DOT_RADIUS_DP * scale
    val amplitudePx = LINEAR_AMPLITUDE_DP * scale
    val wavelengthPx = LINEAR_WAVELENGTH_DP * scale
    val leftPad = dotRadiusPx + 1f * scale
    val rightPad = dotRadiusPx + 1f * scale
    val usableWidth = (widthPx - leftPad - rightPad).coerceAtLeast(dotRadiusPx * 2f)
    val dotX = (leftPad + usableWidth * clamped).coerceIn(leftPad, widthPx - rightPad)

    val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    val waveEndX = (dotX - dotRadiusPx * 0.2f).coerceAtLeast(leftPad)
    if (waveEndX > leftPad + 1f) {
        val taperDist = (6f * scale).coerceAtMost((waveEndX - leftPad) * 0.45f)
        val path = Path()
        val steps = ((waveEndX - leftPad) / 1.5f).toInt().coerceAtLeast(8)
        for (i in 0..steps) {
            val t = i.toFloat() / steps.toFloat()
            val x = leftPad + (waveEndX - leftPad) * t
            val distToEnd = waveEndX - x
            val taper = if (taperDist > 0f && distToEnd < taperDist) {
                val u = distToEnd / taperDist
                0.5f - 0.5f * cos(PI * u).toFloat()
            } else {
                1f
            }
            val phase = ((x - leftPad) / wavelengthPx) * (2.0 * PI)
            val y = cy - amplitudePx * taper * sin(phase).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = strokePx
            color = android.graphics.Color.WHITE
        }
        canvas.drawPath(path, strokePaint)
    }

    val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = android.graphics.Color.WHITE
    }
    canvas.drawCircle(dotX, cy, dotRadiusPx, dotPaint)
    return bitmap
}

private fun renderWavyLinearTrackMask(
    fraction: Float,
    widthDp: Float
): Bitmap {
    val scale = 4f
    val clamped = fraction.coerceIn(0f, 1f)
    val widthPx = (widthDp * scale).toInt().coerceAtLeast(16)
    val heightPx = (LINEAR_HEIGHT_DP * scale).toInt().coerceAtLeast(16)
    val cy = heightPx / 2f
    val trackStrokePx = LINEAR_TRACK_STROKE_DP * scale
    val dotRadiusPx = LINEAR_DOT_RADIUS_DP * scale
    val leftPad = dotRadiusPx + 1f * scale
    val rightPad = dotRadiusPx + 1f * scale
    val usableWidth = (widthPx - leftPad - rightPad).coerceAtLeast(dotRadiusPx * 2f)
    val dotX = (leftPad + usableWidth * clamped).coerceIn(leftPad, widthPx - rightPad)

    val trackStartX = if (clamped > 0f) {
        dotX + dotRadiusPx + 4.5f * scale
    } else {
        leftPad
    }
    val trackEndX = widthPx - rightPad

    val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
    if (trackStartX < trackEndX - 1f) {
        val canvas = Canvas(bitmap)
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = trackStrokePx
            color = android.graphics.Color.WHITE
        }
        canvas.drawLine(trackStartX, cy, trackEndX, cy, trackPaint)
    }
    return bitmap
}

private const val CIRCULAR_WAVE_COUNT = 11
private const val CIRCULAR_STROKE_DP = 3.2f
private const val CIRCULAR_DOT_RADIUS_DP = 3.2f
private const val CIRCULAR_AMPLITUDE_DP = 1.9f
private const val CIRCULAR_GAP_START_RAD = 0.27f
private const val CIRCULAR_GAP_END_RAD = 0.34f

private fun renderWavyCircularActiveMask(
    fraction: Float,
    sizeDp: Float
): Bitmap {
    val scale = 4f
    val clamped = fraction.coerceIn(0f, 1f)
    val sizePx = (sizeDp * scale).toInt().coerceAtLeast(32)
    val center = sizePx / 2f
    val strokePx = CIRCULAR_STROKE_DP * scale
    val dotRadiusPx = CIRCULAR_DOT_RADIUS_DP * scale
    val amplitudePx = CIRCULAR_AMPLITUDE_DP * scale
    val baseRadius = (sizePx / 2f) - strokePx / 2f - amplitudePx - 1.5f * scale

    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val twoPi = (2.0 * PI).toFloat()
    val fullRing = clamped >= 0.995f
    val endTheta = if (fullRing) twoPi else (twoPi * clamped).coerceAtLeast(0.10f)

    val path = Path()
    val steps = (180 * (endTheta / twoPi)).toInt().coerceAtLeast(16)
    val taperArc = if (fullRing) 0f else 0.16f.coerceAtMost(endTheta * 0.35f)

    for (i in 0..steps) {
        val theta = (i.toFloat() / steps.toFloat()) * endTheta
        val startTaper = if (!fullRing && taperArc > 0f && theta < taperArc) {
            0.5f - 0.5f * cos(PI * (theta / taperArc)).toFloat()
        } else {
            1f
        }
        val endTaper = if (!fullRing && taperArc > 0f && (endTheta - theta) < taperArc) {
            0.5f - 0.5f * cos(PI * ((endTheta - theta) / taperArc)).toFloat()
        } else {
            1f
        }
        val r = baseRadius + amplitudePx * startTaper * endTaper * sin(CIRCULAR_WAVE_COUNT * theta)
        val alpha = (-PI / 2.0) + theta
        val x = center + r * cos(alpha).toFloat()
        val y = center + r * sin(alpha).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }

    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = strokePx
        color = android.graphics.Color.WHITE
    }
    canvas.drawPath(path, strokePaint)

    if (!fullRing) {
        val endAlpha = (-PI / 2.0) + endTheta
        val dotX = center + baseRadius * cos(endAlpha).toFloat()
        val dotY = center + baseRadius * sin(endAlpha).toFloat()
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = android.graphics.Color.WHITE
        }
        canvas.drawCircle(dotX, dotY, dotRadiusPx, dotPaint)
    }
    return bitmap
}

private fun renderWavyCircularTrackMask(
    fraction: Float,
    sizeDp: Float
): Bitmap {
    val scale = 4f
    val clamped = fraction.coerceIn(0f, 1f)
    val sizePx = (sizeDp * scale).toInt().coerceAtLeast(32)
    val center = sizePx / 2f
    val strokePx = CIRCULAR_STROKE_DP * scale
    val amplitudePx = CIRCULAR_AMPLITUDE_DP * scale
    val baseRadius = (sizePx / 2f) - strokePx / 2f - amplitudePx - 1.5f * scale

    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val twoPi = (2.0 * PI).toFloat()

    val hasActive = clamped > 0f
    val endTheta = if (hasActive) (twoPi * clamped).coerceAtLeast(0.10f) else 0f
    val startTheta = if (hasActive) endTheta + CIRCULAR_GAP_END_RAD else 0f
    val finishTheta = if (hasActive) twoPi - CIRCULAR_GAP_START_RAD else twoPi
    val span = finishTheta - startTheta
    if (span <= 0.08f) return bitmap

    val path = Path()
    val steps = (180 * (span / twoPi)).toInt().coerceAtLeast(12)
    for (i in 0..steps) {
        val theta = startTheta + (i.toFloat() / steps.toFloat()) * span
        val r = baseRadius + amplitudePx * sin(CIRCULAR_WAVE_COUNT * theta)
        val alpha = (-PI / 2.0) + theta
        val x = center + r * cos(alpha).toFloat()
        val y = center + r * sin(alpha).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }

    val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = strokePx
        color = android.graphics.Color.WHITE
    }
    canvas.drawPath(path, trackPaint)
    return bitmap
}
