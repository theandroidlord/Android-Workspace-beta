package com.androidworkspace.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.text.TextPaint
import android.text.TextUtils
import androidx.annotation.FontRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.androidworkspace.R
import com.androidworkspace.ui.theme.ExpressiveDarkColorScheme
import com.androidworkspace.ui.theme.ExpressiveLightColorScheme
import com.androidworkspace.ui.theme.OnSemanticSuccessContainerDark
import com.androidworkspace.ui.theme.OnSemanticSuccessContainerLight
import com.androidworkspace.ui.theme.SemanticSuccessContainerDark
import com.androidworkspace.ui.theme.SemanticSuccessContainerLight
import com.androidworkspace.ui.theme.SemanticSuccessDark
import com.androidworkspace.ui.theme.SemanticSuccessLight
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.ceil

val AgyaGlanceColorProviders = ColorProviders(
    light = ExpressiveLightColorScheme,
    dark = ExpressiveDarkColorScheme
)

@Composable
fun AgyaWidgetTheme(content: @Composable () -> Unit) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        GlanceTheme { content() }
    } else {
        GlanceTheme(colors = AgyaGlanceColorProviders) { content() }
    }
}

data class WidgetStatusColors(
    val accent: ColorProvider,
    val container: ColorProvider,
    val onContainer: ColorProvider
)

object AgyaWidgetColors {
    val success = WidgetStatusColors(
        accent = ColorProvider(day = SemanticSuccessLight, night = SemanticSuccessDark),
        container = ColorProvider(day = SemanticSuccessContainerLight, night = SemanticSuccessContainerDark),
        onContainer = ColorProvider(day = OnSemanticSuccessContainerLight, night = OnSemanticSuccessContainerDark)
    )

    val warning = WidgetStatusColors(
        accent = ColorProvider(day = Color(0xFF785900), night = Color(0xFFF5BF48)),
        container = ColorProvider(day = Color(0xFFFFDEA6), night = Color(0xFF5B4300)),
        onContainer = ColorProvider(day = Color(0xFF261900), night = Color(0xFFFFDEA6))
    )

    @Composable
    fun primary(): WidgetStatusColors = WidgetStatusColors(
        accent = GlanceTheme.colors.primary,
        container = GlanceTheme.colors.primaryContainer,
        onContainer = GlanceTheme.colors.onPrimaryContainer
    )

    @Composable
    fun neutral(): WidgetStatusColors = WidgetStatusColors(
        accent = GlanceTheme.colors.onSurfaceVariant,
        container = GlanceTheme.colors.secondaryContainer,
        onContainer = GlanceTheme.colors.onSecondaryContainer
    )

    @Composable
    fun error(): WidgetStatusColors = WidgetStatusColors(
        accent = GlanceTheme.colors.error,
        container = GlanceTheme.colors.errorContainer,
        onContainer = GlanceTheme.colors.onErrorContainer
    )
}

object AgyaWidgetShapes {
    val innerCardRadius = 20.dp
    val statTileRadius = 12.dp
    val compactTileRadius = 16.dp
    val pillRadius = 100.dp
}

object AgyaWidgetSpacing {
    val outerPaddingCompact = 8.dp
    val outerPaddingStandard = 12.dp
    val sectionGap = 8.dp
    val inlineGap = 8.dp
}

object AgyaWidgetTypography {
    val titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp
    )
    val titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp
    )
    val bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp
    )
    val labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp
    )
    val labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp
    )
    val labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp
    )
    val monoMetricHero = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp
    )
    val monoMetric = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp
    )
}

@Composable
fun GlanceModifier.agyaWidgetRoot(padding: Dp = AgyaWidgetSpacing.outerPaddingStandard): GlanceModifier =
    this.fillMaxSize()
        .appWidgetBackground()
        .background(GlanceTheme.colors.widgetBackground)
        .cornerRadius(R.dimen.widget_outer_radius)
        .padding(padding)

/**
 * Android WorkSpace brand squircle badge.
 * Uses XML-backed dark squircle + untinted two-tone ic_agya_logo for API 29+ fidelity.
 */
@Composable
fun WorkSpaceSquircleLogo(
    size: Dp = 28.dp,
    contentDescription: String? = null,
    modifier: GlanceModifier = GlanceModifier
) {
    val innerSize = (size.value * 0.88f).dp
    Box(
        modifier = modifier
            .size(size)
            .background(ImageProvider(R.drawable.bg_widget_brand_squircle)),
        contentAlignment = Alignment.Center
    ) {
        Image(
            provider = ImageProvider(R.drawable.ic_agya_logo),
            contentDescription = contentDescription,
            modifier = GlanceModifier.size(innerSize)
        )
    }
}

/**
 * Renders widget text using the app's custom Product Sans font via a supersampled white
 * alpha-mask Bitmap tinted with Glance [ColorFilter.tint]. Tinting at the RemoteViews layer
 * ensures Day/Night [ColorProvider]s update automatically in the launcher when Dark Mode changes.
 */
@Composable
fun WidgetProductSansText(
    text: String,
    fontSizeSp: Float,
    color: ColorProvider = GlanceTheme.colors.onSurface,
    modifier: GlanceModifier = GlanceModifier,
    @FontRes fontResId: Int = R.font.product_sans_bold,
    contentAlignment: Alignment = Alignment.CenterStart,
    contentDescription: String? = text,
    maxWidthDp: Float? = null
) {
    val glanceContext = LocalContext.current
    val scale = 4f
    val textBitmap = remember(text, fontSizeSp, fontResId, scale, maxWidthDp) {
        renderWidgetCustomFontBitmap(
            context = glanceContext,
            text = text,
            fontResId = fontResId,
            fontSizeSp = fontSizeSp,
            textColorArgb = android.graphics.Color.WHITE,
            scale = scale,
            maxWidthDp = maxWidthDp
        )
    }
    val widthDp = (textBitmap.width / scale).dp
    val heightDp = (textBitmap.height / scale).dp

    Box(
        modifier = if (contentDescription != null) {
            modifier.semantics { this.contentDescription = contentDescription }
        } else {
            modifier
        },
        contentAlignment = contentAlignment
    ) {
        Image(
            provider = ImageProvider(textBitmap),
            contentDescription = null,
            colorFilter = ColorFilter.tint(color),
            contentScale = ContentScale.Fit,
            modifier = GlanceModifier
                .width(widthDp)
                .height(heightDp)
        )
    }
}

@Composable
fun WidgetExpressiveTitle(
    title: String,
    fontSizeSp: Float,
    modifier: GlanceModifier = GlanceModifier,
    maxWidthDp: Float? = null
) {
    WidgetProductSansText(
        text = title,
        fontSizeSp = fontSizeSp,
        color = GlanceTheme.colors.onSurface,
        modifier = modifier,
        fontResId = R.font.product_sans_bold,
        contentAlignment = Alignment.CenterStart,
        contentDescription = title,
        maxWidthDp = maxWidthDp
    )
}

private fun renderWidgetCustomFontBitmap(
    context: Context,
    text: String,
    @FontRes fontResId: Int,
    fontSizeSp: Float,
    textColorArgb: Int,
    scale: Float = 4f,
    maxWidthDp: Float? = null
): Bitmap {
    val safeScale = scale.coerceAtLeast(1f)
    val safeFontSizeSp = fontSizeSp.coerceAtLeast(1f)
    val typeface = runCatching {
        ResourcesCompat.getFont(context, fontResId)
    }.getOrNull() ?: Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)

    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = textColorArgb
        textSize = safeFontSizeSp * safeScale
        this.typeface = typeface
        isSubpixelText = true
    }
    val padX = ceil(1.5f * safeScale)
    val padY = ceil(1.0f * safeScale)
    val displayText = when {
        text.isEmpty() -> ""
        maxWidthDp != null && maxWidthDp <= 0f -> ""
        maxWidthDp != null -> {
            val availableTextWidthPx = (maxWidthDp * safeScale - padX * 2f).coerceAtLeast(1f)
            TextUtils.ellipsize(text, TextPaint(paint), availableTextWidthPx, TextUtils.TruncateAt.END).toString()
        }
        else -> text
    }
    val fm = paint.fontMetrics
    val textWidth = (ceil(paint.measureText(displayText).toDouble()).toInt() + (padX * 2f).toInt()).coerceAtLeast(1)
    val textHeight = (ceil((fm.bottom - fm.top).toDouble()).toInt() + (padY * 2f).toInt()).coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(textWidth, textHeight, Bitmap.Config.ARGB_8888)
    if (displayText.isNotEmpty()) {
        val canvas = Canvas(bitmap)
        canvas.drawText(displayText, padX, -fm.top + padY, paint)
    }
    return bitmap
}

@Composable
fun AgyaWidgetHeader(
    title: String,
    statusLabel: String,
    statusColors: WidgetStatusColors,
    modifier: GlanceModifier = GlanceModifier,
    logoSize: Dp = 24.dp
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        WorkSpaceSquircleLogo(size = logoSize, contentDescription = "Android WorkSpace")
        Spacer(GlanceModifier.width(8.dp))
        Text(
            text = title,
            style = AgyaWidgetTypography.titleSmall.copy(
                color = GlanceTheme.colors.onSurface
            ),
            maxLines = 1,
            modifier = GlanceModifier.defaultWeight()
        )
        Spacer(GlanceModifier.width(8.dp))
        Box(
            modifier = GlanceModifier
                .background(statusColors.container)
                .cornerRadius(AgyaWidgetShapes.pillRadius)
                .padding(horizontal = 8.dp, vertical = 3.dp)
                .semantics { contentDescription = "Quota status: $statusLabel" },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = statusLabel,
                style = AgyaWidgetTypography.labelSmall.copy(
                    color = statusColors.onContainer
                ),
                maxLines = 1
            )
        }
    }
}

fun formatCompactTokens(tokens: Int): String = formatCompactTokens(tokens.toLong())

fun formatCompactTokens(tokens: Long): String = "${formatCompactCount(tokens)} tok"

fun formatCompactCount(tokens: Long): String {
    val safe = tokens.coerceAtLeast(0L)
    return when {
        safe >= 999_950_000L -> String.format(Locale.US, "%.1fB", safe / 1_000_000_000.0)
        safe >= 999_950L -> String.format(Locale.US, "%.1fM", safe / 1_000_000.0)
        safe >= 1_000L -> String.format(Locale.US, "%.1fk", safe / 1_000.0)
        else -> "$safe"
    }
}

fun formatResetCountdown(resetsAtEpochMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    if (resetsAtEpochMs <= 0L) return ""
    val diffMs = resetsAtEpochMs - nowMs
    if (diffMs <= 0L) return "Resets soon"
    val totalMinutes = diffMs / 60_000L
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return when {
        hours >= 24 -> "Resets ${hours / 24}d ${hours % 24}h"
        hours > 0 -> "Resets ${hours}h ${minutes}m"
        else -> "Resets ${minutes.coerceAtLeast(1)}m"
    }
}

fun formatCompactResetCountdown(resetsAtEpochMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    if (resetsAtEpochMs <= 0L) return ""
    val diffMs = resetsAtEpochMs - nowMs
    if (diffMs <= 0L) return "soon"
    val totalMinutes = diffMs / 60_000L
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return when {
        hours >= 24 -> "${hours / 24}d${hours % 24}h"
        hours > 0 -> "${hours}h${minutes}m"
        else -> "${minutes.coerceAtLeast(1)}m"
    }
}

fun formatLastRefreshedStamp(
    refreshedMs: Long,
    nowMs: Long = System.currentTimeMillis()
): String {
    if (refreshedMs <= 0L) return "Tap Refresh"
    val calNow = Calendar.getInstance().apply { timeInMillis = nowMs }
    val calRef = Calendar.getInstance().apply { timeInMillis = refreshedMs }
    val sameDay = calNow.get(Calendar.YEAR) == calRef.get(Calendar.YEAR) &&
        calNow.get(Calendar.DAY_OF_YEAR) == calRef.get(Calendar.DAY_OF_YEAR)
    return if (sameDay) {
        val timeFmt = DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault())
        "↻ ${timeFmt.format(Date(refreshedMs))}"
    } else {
        val dateFmt = SimpleDateFormat("MMM d", Locale.getDefault())
        "↻ ${dateFmt.format(Date(refreshedMs))}"
    }
}
