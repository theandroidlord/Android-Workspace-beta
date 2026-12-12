package com.androidworkspace.ui.components

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.androidworkspace.R
import com.androidworkspace.ui.theme.LocalReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun vibrateOneSecond(context: Context) {
    runCatching {
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        if (vibrator?.hasVibrator() == true) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(1000L, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(1000L)
            }
        }
    }
}

/**
 * Full-screen AW logo powering-up animation shown when the user enables
 * Android Workspace Max before opening the Workspace Max screen.
 */
@Composable
fun WorkspaceMaxPowerUpOverlay(
    visible: Boolean,
    onPowerUpComplete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val reducedMotion = LocalReducedMotion.current
    val logoScale = remember { Animatable(0.68f) }
    val auraScale = remember { Animatable(0.75f) }
    val auraAlpha = remember { Animatable(0f) }
    val contentAlpha = remember { Animatable(0f) }
    val progressAnim = remember { Animatable(0f) }

    val pulseTransition = rememberInfiniteTransition(label = "aw_powerup_pulse")
    val continuousPulse by pulseTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "aw_continuous_pulse"
    )

    LaunchedEffect(visible) {
        if (visible) {
            vibrateOneSecond(context)
            if (reducedMotion) {
                logoScale.snapTo(1f)
                auraScale.snapTo(1.2f)
                auraAlpha.snapTo(0f)
                contentAlpha.snapTo(1f)
                progressAnim.snapTo(1f)
                delay(4200L)
            } else {
                logoScale.snapTo(0.68f)
                auraScale.snapTo(0.75f)
                auraAlpha.snapTo(0.75f)
                contentAlpha.snapTo(0f)
                progressAnim.snapTo(0f)

                launch {
                    contentAlpha.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing)
                    )
                }
                launch {
                    progressAnim.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 5050, easing = LinearEasing)
                    )
                }
                launch {
                    logoScale.animateTo(
                        targetValue = 1.12f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )
                    logoScale.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium
                        )
                    )
                }
                launch {
                    repeat(3) {
                        auraScale.snapTo(0.85f)
                        auraAlpha.snapTo(0.68f)
                        launch {
                            auraScale.animateTo(
                                targetValue = 1.9f,
                                animationSpec = tween(durationMillis = 1550, easing = FastOutSlowInEasing)
                            )
                        }
                        auraAlpha.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(durationMillis = 1550, easing = FastOutSlowInEasing)
                        )
                    }
                }
                delay(5150L)
            }
            onPowerUpComplete()
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(durationMillis = if (reducedMotion) 0 else 220)),
        exit = fadeOut(animationSpec = tween(durationMillis = if (reducedMotion) 0 else 260)),
        modifier = modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.96f),
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.98f)
                        )
                    )
                )
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent()
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 32.dp)
                    .alpha(contentAlpha.value),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                        modifier = Modifier
                            .size(124.dp)
                            .graphicsLayer {
                                scaleX = auraScale.value
                                scaleY = auraScale.value
                                alpha = auraAlpha.value
                            }
                    ) {}

                    Surface(
                        shape = RoundedCornerShape(34.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        tonalElevation = 10.dp,
                        shadowElevation = 16.dp,
                        modifier = Modifier
                            .size(116.dp)
                            .graphicsLayer {
                                val effectiveScale = if (reducedMotion) 1f else logoScale.value * continuousPulse
                                scaleX = effectiveScale
                                scaleY = effectiveScale
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_agya_logo),
                                contentDescription = "Android Workspace Max Aw Logo",
                                modifier = Modifier.size(78.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = "Android Workspace Max",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LoadingMorphIndicator(size = 20.dp)
                    Text(
                        text = "Powering up multi-engine workspace...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }

                LinearProgressIndicator(
                    progress = { progressAnim.value },
                    strokeCap = StrokeCap.Round,
                    modifier = Modifier.width(200.dp)
                )
            }
        }
    }
}
