package com.androidworkspace.ui.terminal

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.androidworkspace.ui.theme.AgyMotion

private val KeyBarBackground = Color(0xFF11161F)
private val KeyBarDivider = Color(0xFF1F2735)
private val KeySurfaceDefault = Color(0xFF1C2331)
private val KeySurfaceBorder = Color(0xFF2B3447)
private val KeyTextDefault = Color(0xFFDDE5F0)
private val KeyStopContainer = Color(0xFF3A1E24)
private val KeyStopContent = Color(0xFFFF8F8F)
private val KeyShape = RoundedCornerShape(10.dp)

/**
 * Compact, minimal extra-keys strip docked below the custom terminal canvas.
 * Keeps only essential mobile terminal keys so the shell keeps maximum screen space.
 */
@Composable
fun ExtraKeysToolbar(
    isCtrlActive: Boolean,
    onCtrlToggle: () -> Unit,
    onKey: (SpecialKey) -> Unit,
    onToggleKeyboard: () -> Unit,
    onPaste: () -> Unit,
    modifier: Modifier = Modifier,
    ctrlState: ModifierState = if (isCtrlActive) ModifierState.LATCHED else ModifierState.OFF,
    enabled: Boolean = true
) {
    val scrollState = rememberScrollState()
    val haptic = LocalHapticFeedback.current

    val tapHaptic = {
        try {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        } catch (_: Exception) {
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(KeyBarBackground)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(KeyBarDivider)
                .align(Alignment.TopCenter)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(scrollState),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TerminalKeyButton(
                    label = "ESC",
                    contentDescription = "Escape",
                    enabled = enabled,
                    onClick = { tapHaptic(); onKey(SpecialKey.ESC) }
                )
                TerminalKeyButton(
                    label = "TAB",
                    contentDescription = "Tab autocomplete",
                    enabled = enabled,
                    onClick = { tapHaptic(); onKey(SpecialKey.TAB) }
                )

                val keyEffectsSpec = AgyMotion.effectsFast<Color>()
                val ctrlBg by animateColorAsState(
                    targetValue = when (ctrlState) {
                        ModifierState.LOCKED -> MaterialTheme.colorScheme.tertiary
                        ModifierState.LATCHED -> MaterialTheme.colorScheme.primary
                        ModifierState.OFF -> KeySurfaceDefault
                    },
                    animationSpec = keyEffectsSpec,
                    label = "term_ctrl_bg"
                )
                val ctrlFg by animateColorAsState(
                    targetValue = when (ctrlState) {
                        ModifierState.LOCKED -> MaterialTheme.colorScheme.onTertiary
                        ModifierState.LATCHED -> MaterialTheme.colorScheme.onPrimary
                        ModifierState.OFF -> KeyTextDefault
                    },
                    animationSpec = keyEffectsSpec,
                    label = "term_ctrl_fg"
                )

                TerminalToggleKey(
                    label = if (ctrlState == ModifierState.LOCKED) "CTRL*" else "CTRL",
                    state = ctrlState,
                    containerColor = ctrlBg,
                    contentColor = ctrlFg,
                    enabled = enabled,
                    onClick = { tapHaptic(); onCtrlToggle() }
                )

                TerminalKeyButton(
                    label = "^C",
                    contentDescription = "Stop command (Ctrl+C)",
                    containerColor = KeyStopContainer,
                    contentColor = KeyStopContent,
                    borderColor = KeyStopContent.copy(alpha = 0.25f),
                    enabled = enabled,
                    onClick = { tapHaptic(); onKey(SpecialKey.CTRL_C) }
                )

                TerminalKeyButton(
                    icon = Icons.Rounded.KeyboardArrowUp,
                    contentDescription = "Arrow up",
                    enabled = enabled,
                    onClick = { tapHaptic(); onKey(SpecialKey.ARROW_UP) }
                )
                TerminalKeyButton(
                    icon = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "Arrow down",
                    enabled = enabled,
                    onClick = { tapHaptic(); onKey(SpecialKey.ARROW_DOWN) }
                )
                TerminalKeyButton(
                    icon = Icons.Rounded.KeyboardArrowLeft,
                    contentDescription = "Arrow left",
                    enabled = enabled,
                    onClick = { tapHaptic(); onKey(SpecialKey.ARROW_LEFT) }
                )
                TerminalKeyButton(
                    icon = Icons.Rounded.KeyboardArrowRight,
                    contentDescription = "Arrow right",
                    enabled = enabled,
                    onClick = { tapHaptic(); onKey(SpecialKey.ARROW_RIGHT) }
                )

                TerminalKeyButton(
                    label = "/",
                    contentDescription = "Slash",
                    enabled = enabled,
                    onClick = { tapHaptic(); onKey(SpecialKey.SLASH) }
                )
                TerminalKeyButton(
                    label = "-",
                    contentDescription = "Dash",
                    enabled = enabled,
                    onClick = { tapHaptic(); onKey(SpecialKey.DASH) }
                )
                TerminalKeyButton(
                    label = "~",
                    contentDescription = "Tilde",
                    enabled = enabled,
                    onClick = { tapHaptic(); onKey(SpecialKey.TILDE) }
                )
                TerminalKeyButton(
                    label = "|",
                    contentDescription = "Pipe",
                    enabled = enabled,
                    onClick = { tapHaptic(); onKey(SpecialKey.PIPE) }
                )
            }

            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(22.dp)
                    .background(KeyBarDivider)
            )
            Spacer(modifier = Modifier.width(6.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TerminalKeyButton(
                    icon = Icons.Rounded.ContentPaste,
                    contentDescription = "Paste",
                    enabled = enabled,
                    onClick = { tapHaptic(); onPaste() }
                )
                TerminalKeyButton(
                    icon = Icons.Rounded.Keyboard,
                    contentDescription = "Toggle keyboard",
                    onClick = { tapHaptic(); onToggleKeyboard() }
                )
            }
        }
    }
}

@Composable
private fun TerminalKeyButton(
    label: String? = null,
    icon: ImageVector? = null,
    contentDescription: String,
    containerColor: Color = KeySurfaceDefault,
    contentColor: Color = KeyTextDefault,
    borderColor: Color = KeySurfaceBorder,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val bg = if (enabled) containerColor else containerColor.copy(alpha = 0.45f)
    val fg = if (enabled) contentColor else contentColor.copy(alpha = 0.38f)

    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = KeyShape,
        color = bg,
        contentColor = fg,
        border = BorderStroke(0.75.dp, if (enabled) borderColor else borderColor.copy(alpha = 0.35f)),
        modifier = Modifier
            .defaultMinSize(minWidth = 38.dp, minHeight = 36.dp)
            .semantics { this.contentDescription = contentDescription }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            } else if (label != null) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold
                    ),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun TerminalToggleKey(
    label: String,
    state: ModifierState,
    containerColor: Color,
    contentColor: Color,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val active = state != ModifierState.OFF
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = KeyShape,
        color = if (enabled) containerColor else containerColor.copy(alpha = 0.45f),
        contentColor = if (enabled) contentColor else contentColor.copy(alpha = 0.38f),
        border = BorderStroke(
            width = if (active) 1.dp else 0.75.dp,
            color = if (active) contentColor.copy(alpha = 0.55f) else KeySurfaceBorder
        ),
        modifier = Modifier
            .defaultMinSize(minWidth = 44.dp, minHeight = 36.dp)
            .semantics {
                contentDescription = "Control modifier"
                stateDescription = when (state) {
                    ModifierState.OFF -> "Off"
                    ModifierState.LATCHED -> "Latched"
                    ModifierState.LOCKED -> "Locked"
                }
            }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
