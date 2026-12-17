package com.androidworkspace.ui.chat

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.androidworkspace.ui.theme.AgyMotion
import com.androidworkspace.ui.theme.LocalReducedMotion

/**
 * Translucent vertical gradient background brush for the floating Liquid Glass composer shell.
 */
@Composable
fun liquidGlassContainerBrush(
    isDark: Boolean,
    isVoiceDock: Boolean = false,
    isFocused: Boolean = false
): Brush {
    val colorScheme = MaterialTheme.colorScheme
    val topColor = when {
        isDark && isVoiceDock -> colorScheme.surfaceContainer.copy(alpha = 0.84f)
        isDark -> colorScheme.surfaceContainerHigh.copy(alpha = if (isFocused) 0.86f else 0.80f)
        isVoiceDock -> colorScheme.surfaceContainerLow.copy(alpha = 0.88f)
        else -> colorScheme.surfaceContainerLowest.copy(alpha = if (isFocused) 0.92f else 0.88f)
    }
    val bottomColor = when {
        isDark && isVoiceDock -> colorScheme.surfaceContainerLow.copy(alpha = 0.80f)
        isDark -> colorScheme.surfaceContainer.copy(alpha = if (isFocused) 0.82f else 0.76f)
        isVoiceDock -> colorScheme.surfaceContainer.copy(alpha = 0.84f)
        else -> colorScheme.surfaceContainerLow.copy(alpha = if (isFocused) 0.86f else 0.82f)
    }
    return Brush.verticalGradient(colors = listOf(topColor, bottomColor))
}

/**
 * Directional specular rim gradient brush for the Liquid Glass composer border.
 */
@Composable
fun liquidGlassRimBrush(
    isDark: Boolean,
    isFocused: Boolean,
    isActive: Boolean,
    breathAlpha: Float = 0.85f
): Brush {
    val colorScheme = MaterialTheme.colorScheme
    val topAlpha = when {
        isFocused -> if (isDark) 0.36f else 0.90f
        else -> if (isDark) 0.24f else 0.78f
    }
    val midColor = if (isFocused || isActive) {
        colorScheme.primary.copy(alpha = 0.32f)
    } else {
        colorScheme.outlineVariant.copy(alpha = if (isDark) 0.22f else 0.36f)
    }
    val bottomAlpha = when {
        isActive -> (0.45f * breathAlpha).coerceIn(0f, 1f)
        isFocused -> 0.34f
        else -> 0.14f
    }
    return Brush.verticalGradient(
        colorStops = arrayOf(
            0.0f to Color.White.copy(alpha = topAlpha),
            0.48f to midColor,
            1.0f to colorScheme.primary.copy(alpha = bottomAlpha)
        )
    )
}

/**
 * Draws a subtle top-edge specular glass sheen overlay without blocking pointer input.
 */
fun Modifier.liquidGlassInnerSheen(
    isDark: Boolean,
    shape: Shape
): Modifier = this
    .clip(shape)
    .drawWithContent {
        drawContent()
        val sheenHeight = size.height * 0.18f
        if (sheenHeight > 0f) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (isDark) 0.08f else 0.40f),
                        Color.Transparent
                    ),
                    startY = 0f,
                    endY = sheenHeight
                ),
                size = Size(size.width, sheenHeight)
            )
        }
    }

/**
 * Frosted translucent fill color for inner Liquid Glass pills and trays.
 */
@Composable
fun liquidGlassPillContainer(
    isDark: Boolean,
    isSelected: Boolean = false
): Color = if (isSelected) {
    MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (isDark) 0.58f else 0.74f)
} else {
    MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = if (isDark) 0.56f else 0.68f)
}

/**
 * Specular vertical-gradient rim brush for inner Liquid Glass pills and trays.
 */
@Composable
fun liquidGlassPillRim(
    isDark: Boolean,
    isSelected: Boolean = false
): Brush {
    val colorScheme = MaterialTheme.colorScheme
    return Brush.verticalGradient(
        colorStops = arrayOf(
            0.0f to Color.White.copy(alpha = if (isDark) 0.20f else 0.70f),
            0.55f to if (isSelected) {
                colorScheme.primary.copy(alpha = 0.35f)
            } else {
                colorScheme.outlineVariant.copy(alpha = if (isDark) 0.24f else 0.36f)
            },
            1.0f to if (isSelected) {
                colorScheme.primary.copy(alpha = 0.42f)
            } else {
                colorScheme.outlineVariant.copy(alpha = if (isDark) 0.12f else 0.20f)
            }
        )
    )
}

/**
 * Vibrant primary-to-tertiary liquid gradient brush for the active Send button.
 */
fun liquidGlassSendBrush(
    enabled: Boolean,
    primary: Color,
    tertiary: Color,
    muted: Color
): Brush = if (enabled) {
    Brush.linearGradient(colors = listOf(primary, tertiary))
} else {
    SolidColor(muted.copy(alpha = 0.45f))
}

/**
 * Translucent container gradient brush for the Live Voice action button.
 */
fun liquidGlassLiveVoiceBrush(
    primaryContainer: Color,
    tertiaryContainer: Color
): Brush = Brush.linearGradient(
    colors = listOf(
        primaryContainer.copy(alpha = 0.90f),
        tertiaryContainer.copy(alpha = 0.85f)
    )
)

/**
 * Reusable 48.dp touch-target / 38.dp visual glassmorphic icon pill with specular rim,
 * haptic feedback, and spring press-squish animation.
 */
@Composable
fun LiquidGlassIconPill(
    onClick: () -> Unit,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isSelected: Boolean = false,
    shape: Shape = CircleShape,
    visualSize: Dp = 38.dp,
    touchSize: Dp = 48.dp,
    containerColor: Color = liquidGlassPillContainer(isDark = isDark, isSelected = isSelected),
    rimBrush: Brush = liquidGlassPillRim(isDark = isDark, isSelected = isSelected),
    contentDescription: String? = null,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable BoxScope.() -> Unit
) {
    val reducedMotion = LocalReducedMotion.current
    val haptic = LocalHapticFeedback.current
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && enabled && !reducedMotion) 0.90f else 1f,
        animationSpec = AgyMotion.buttonSquish(),
        label = "liquid_glass_pill_scale"
    )

    Box(
        modifier = modifier
            .size(touchSize)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            )
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(visualSize)
                .clip(shape)
                .background(if (enabled) containerColor else containerColor.copy(alpha = 0.45f))
                .border(0.75.dp, rimBrush, shape),
            contentAlignment = Alignment.Center,
            content = content
        )
    }
}

/**
 * Spring-based entry transition for Liquid Glass trays and attachment pills.
 */
@Composable
fun liquidGlassTrayEnter(reducedMotion: Boolean): EnterTransition = if (reducedMotion) {
    EnterTransition.None
} else {
    scaleIn(initialScale = 0.94f, animationSpec = AgyMotion.spatialDefault()) +
        fadeIn(AgyMotion.subtleFadeSpec()) +
        expandVertically(AgyMotion.cardMorphIntSize())
}

/**
 * Spring-based exit transition for Liquid Glass trays and attachment pills.
 */
@Composable
fun liquidGlassTrayExit(reducedMotion: Boolean): ExitTransition = if (reducedMotion) {
    ExitTransition.None
} else {
    scaleOut(targetScale = 0.94f, animationSpec = AgyMotion.effectsFast()) +
        fadeOut(AgyMotion.subtleFadeSpec()) +
        shrinkVertically(AgyMotion.cardMorphIntSize())
}
