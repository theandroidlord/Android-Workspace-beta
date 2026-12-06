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
import androidx.compose.ui.unit.sp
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
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import com.androidworkspace.R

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

private data class RefreshPillSpec(
    val label: String,
    val iconRes: Int,
    val colors: WidgetStatusColors,
    val semanticDesc: String,
    val action: Action
)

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

    val groupLabel = selectedGroup?.groupName
        ?.replace(" Models", "", ignoreCase = true)
        ?.replace(" models", "", ignoreCase = true)
        ?.ifBlank { "Quota" }
        ?: snapshot.activeModel.ifBlank { "WorkSpace" }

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

    val trackArgb = GlanceTheme.colors.outline.getColor(glanceContext).toArgb()
    val primaryArgb = GlanceTheme.colors.primary.getColor(glanceContext).toArgb()
    val warningArgb = AgyaWidgetColors.warning.accent.getColor(glanceContext).toArgb()
    val errorArgb = GlanceTheme.colors.error.getColor(glanceContext).toArgb()

    if (isWide4x2) {
        WideQuotaAndDailyTokens4x2(
            snapshot = snapshot,
            groupLabel = groupLabel,
            isAuthenticated = isAuthenticated,
            fiveHour = fiveHourWindow,
            weekly = weeklyWindow,
            refreshPill = refreshPill,
            primaryAction = primaryAction,
            trackArgb = trackArgb,
            primaryArgb = primaryArgb,
            warningArgb = warningArgb,
            errorArgb = errorArgb
        )
    } else {
        CompactQuotaAndDailyTokens2x2(
            snapshot = snapshot,
            groupLabel = groupLabel,
            isAuthenticated = isAuthenticated,
            fiveHour = fiveHourWindow,
            weekly = weeklyWindow,
            refreshPill = refreshPill,
            primaryAction = primaryAction,
            trackArgb = trackArgb,
            primaryArgb = primaryArgb,
            warningArgb = warningArgb,
            errorArgb = errorArgb
        )
    }
}

@Composable
private fun buildRefreshPillSpec(
    context: Context,
    snapshot: WidgetStateSnapshot,
    isAuthenticated: Boolean
): RefreshPillSpec = when {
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
        action = refreshQuotaAction()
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
    else -> RefreshPillSpec(
        label = "Refresh",
        iconRes = R.drawable.ic_widget_refresh,
        colors = WidgetStatusColors(
            accent = GlanceTheme.colors.onSurfaceVariant,
            container = GlanceTheme.colors.surfaceVariant,
            onContainer = GlanceTheme.colors.onSurfaceVariant
        ),
        semanticDesc = "Refresh quota",
        action = refreshQuotaAction()
    )
}

@Composable
private fun CompactQuotaAndDailyTokens2x2(
    snapshot: WidgetStateSnapshot,
    groupLabel: String,
    isAuthenticated: Boolean,
    fiveHour: WidgetQuotaWindow?,
    weekly: WidgetQuotaWindow?,
    refreshPill: RefreshPillSpec,
    primaryAction: Action,
    trackArgb: Int,
    primaryArgb: Int,
    warningArgb: Int,
    errorArgb: Int
) {
    Column(
        modifier = GlanceModifier
            .agyaWidgetRoot(padding = 6.dp)
            .clickable(primaryAction)
    ) {
        // Header: 18dp Squircle + Group Label + Compact Icon-Only Refresh Pill
        Row(
            modifier = GlanceModifier.fillMaxWidth().padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WorkSpaceSquircleLogo(size = 18.dp, contentDescription = "Android WorkSpace")
            Spacer(GlanceModifier.width(5.dp))
            Text(
                text = groupLabel,
                style = AgyaWidgetTypography.labelMedium.copy(
                    color = GlanceTheme.colors.onSurface,
                    fontWeight = FontWeight.SemiBold
                ),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight()
            )
            Spacer(GlanceModifier.width(4.dp))
            Box(
                modifier = GlanceModifier
                    .background(refreshPill.colors.container)
                    .cornerRadius(AgyaWidgetShapes.pillRadius)
                    .clickable(refreshPill.action)
                    .padding(horizontal = 6.dp, vertical = 3.dp)
                    .semantics { contentDescription = refreshPill.semanticDesc },
                contentAlignment = Alignment.Center
            ) {
                Image(
                    provider = ImageProvider(refreshPill.iconRes),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(refreshPill.colors.onContainer),
                    modifier = GlanceModifier.size(13.dp)
                )
            }
        }

        Spacer(GlanceModifier.height(4.dp))

        // Middle: Both 5h and Weekly Quota Bars
        Column(
            modifier = GlanceModifier.fillMaxWidth().defaultWeight().padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            QuotaWindowRow(
                shortLabel = "5h",
                spokenLabel = "5 hour quota",
                window = fiveHour,
                isAuthenticated = isAuthenticated,
                trackArgb = trackArgb,
                primaryArgb = primaryArgb,
                warningArgb = warningArgb,
                errorArgb = errorArgb
            )
            Spacer(GlanceModifier.height(4.dp))
            QuotaWindowRow(
                shortLabel = "Wk",
                spokenLabel = "Weekly quota",
                window = weekly,
                isAuthenticated = isAuthenticated,
                trackArgb = trackArgb,
                primaryArgb = primaryArgb,
                warningArgb = warningArgb,
                errorArgb = errorArgb
            )
        }

        Spacer(GlanceModifier.height(3.dp))

        // Bottom Daily Token / Recovery Pill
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
                .padding(horizontal = 8.dp, vertical = 3.dp)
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
                modifier = GlanceModifier.size(12.dp)
            )
            Spacer(GlanceModifier.width(4.dp))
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
    isAuthenticated: Boolean,
    fiveHour: WidgetQuotaWindow?,
    weekly: WidgetQuotaWindow?,
    refreshPill: RefreshPillSpec,
    primaryAction: Action,
    trackArgb: Int,
    primaryArgb: Int,
    warningArgb: Int,
    errorArgb: Int
) {
    val hasUsage = snapshot.dailyTotalTokens > 0L || snapshot.dailyTurnCount > 0

    Column(
        modifier = GlanceModifier
            .agyaWidgetRoot(padding = 8.dp)
            .clickable(primaryAction)
    ) {
        // Header: Brand Squircle + Group Name + Interactive Refresh Pill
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
            Spacer(GlanceModifier.width(6.dp))
            Row(
                modifier = GlanceModifier
                    .background(refreshPill.colors.container)
                    .cornerRadius(AgyaWidgetShapes.pillRadius)
                    .clickable(refreshPill.action)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
                    .semantics { contentDescription = refreshPill.semanticDesc },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    provider = ImageProvider(refreshPill.iconRes),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(refreshPill.colors.onContainer),
                    modifier = GlanceModifier.size(12.dp)
                )
                Spacer(GlanceModifier.width(4.dp))
                Text(
                    text = refreshPill.label,
                    style = AgyaWidgetTypography.labelSmall.copy(
                        color = refreshPill.colors.onContainer
                    ),
                    maxLines = 1
                )
            }
        }

        Spacer(GlanceModifier.height(6.dp))

        Row(
            modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left Pane: Both 5h & Weekly Quota Bars (uncarded on widgetBackground)
            Column(
                modifier = GlanceModifier
                    .width(98.dp)
                    .fillMaxHeight(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                QuotaWindowRow(
                    shortLabel = "5h",
                    spokenLabel = "5 hour quota",
                    window = fiveHour,
                    isAuthenticated = isAuthenticated,
                    trackArgb = trackArgb,
                    primaryArgb = primaryArgb,
                    warningArgb = warningArgb,
                    errorArgb = errorArgb
                )
                Spacer(GlanceModifier.height(8.dp))
                QuotaWindowRow(
                    shortLabel = "Wk",
                    spokenLabel = "Weekly quota",
                    window = weekly,
                    isAuthenticated = isAuthenticated,
                    trackArgb = trackArgb,
                    primaryArgb = primaryArgb,
                    warningArgb = warningArgb,
                    errorArgb = errorArgb
                )
            }

            Spacer(GlanceModifier.width(8.dp))

            // Right Pane: Tonal Daily Token Consumption Card
            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .fillMaxHeight()
                    .background(GlanceTheme.colors.surfaceVariant)
                    .cornerRadius(AgyaWidgetShapes.innerCardRadius)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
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
                        modifier = GlanceModifier.size(12.dp)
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
                            text = "${snapshot.dailyTurnCount}t",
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
                        Text(
                            text = "Track daily tokens",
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
                        Text(
                            text = "No usage today",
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
                                contentDescription = "${snapshot.dailyTotalTokens} tokens used today across ${snapshot.dailyTurnCount} turns"
                            }
                        )
                        Spacer(GlanceModifier.height(2.dp))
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
private fun QuotaWindowRow(
    shortLabel: String,
    spokenLabel: String,
    window: WidgetQuotaWindow?,
    isAuthenticated: Boolean,
    trackArgb: Int,
    primaryArgb: Int,
    warningArgb: Int,
    errorArgb: Int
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

    val activeArgb = when {
        !hasQuota -> trackArgb
        isExhausted -> errorArgb
        isLow -> warningArgb
        else -> primaryArgb
    }

    val barBitmap = renderLinearQuotaBarBitmap(
        fraction = fraction,
        hasQuota = hasQuota,
        isExhausted = isExhausted,
        trackColorArgb = trackArgb,
        activeColorArgb = activeArgb
    )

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
                        if (isExhausted) GlanceTheme.colors.error else AgyaWidgetColors.warning.accent
                    ),
                    modifier = GlanceModifier.size(10.dp)
                )
                Spacer(GlanceModifier.width(3.dp))
            }
            Text(
                text = shortLabel,
                style = AgyaWidgetTypography.labelSmall.copy(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 10.sp
                ),
                maxLines = 1
            )
            Spacer(GlanceModifier.width(4.dp))
            Text(
                text = if (hasQuota) "$percentInt%" else "--%",
                style = AgyaWidgetTypography.labelSmall.copy(
                    color = when {
                        isExhausted -> GlanceTheme.colors.error
                        hasQuota -> GlanceTheme.colors.onSurface
                        else -> GlanceTheme.colors.onSurfaceVariant
                    },
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp
                ),
                maxLines = 1
            )
            Spacer(GlanceModifier.defaultWeight())
            Text(
                text = resetCompact,
                style = AgyaWidgetTypography.labelSmall.copy(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 10.sp
                ),
                maxLines = 1
            )
        }
        Spacer(GlanceModifier.height(2.dp))
        Image(
            provider = ImageProvider(barBitmap),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = GlanceModifier.fillMaxWidth().height(4.dp)
        )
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
                fontWeight = FontWeight.Normal,
                fontSize = 10.sp
            ),
            maxLines = 1
        )
        Text(
            text = formatCompactCount(count),
            style = AgyaWidgetTypography.labelSmall.copy(
                color = GlanceTheme.colors.onSurface,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp
            ),
            maxLines = 1
        )
    }
}

private fun renderLinearQuotaBarBitmap(
    fraction: Float,
    hasQuota: Boolean,
    isExhausted: Boolean,
    trackColorArgb: Int,
    activeColorArgb: Int
): Bitmap {
    val widthPx = 240
    val heightPx = 12
    val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val radius = heightPx / 2f

    val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = if (isExhausted) {
            (activeColorArgb and 0x00FFFFFF) or (0x40 shl 24)
        } else {
            (trackColorArgb and 0x00FFFFFF) or (0x59 shl 24)
        }
    }
    canvas.drawRoundRect(RectF(0f, 0f, widthPx.toFloat(), heightPx.toFloat()), radius, radius, trackPaint)

    if (hasQuota && !isExhausted && fraction > 0f) {
        val fillWidth = (widthPx * fraction.coerceIn(0f, 1f)).coerceAtLeast(heightPx.toFloat())
        val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = activeColorArgb
        }
        canvas.drawRoundRect(RectF(0f, 0f, fillWidth, heightPx.toFloat()), radius, radius, activePaint)
    } else if (isExhausted) {
        val capPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = activeColorArgb
        }
        canvas.drawRoundRect(RectF(0f, 0f, heightPx.toFloat(), heightPx.toFloat()), radius, radius, capPaint)
    }

    // Subtle 25% low-quota threshold marker
    if (hasQuota) {
        val markerX = widthPx * 0.25f
        val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = (trackColorArgb and 0x00FFFFFF) or (0x99 shl 24)
        }
        canvas.drawRect(markerX - 1f, 0f, markerX + 1f, heightPx.toFloat(), tickPaint)
    }

    return bitmap
}
