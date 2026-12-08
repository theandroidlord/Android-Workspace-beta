package com.androidworkspace.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

// Expressive Dark Palette (Cobalt & Cool Slate Seeded)
val ExpressiveDarkColorScheme = darkColorScheme(
    primary = Color(0xFFA8C7FA),
    onPrimary = Color(0xFF062E6F),
    primaryContainer = Color(0xFF0842A0),
    onPrimaryContainer = Color(0xFFD3E3FD),
    inversePrimary = Color(0xFF0B57D0),

    secondary = Color(0xFFB3C7E6),
    onSecondary = Color(0xFF1D304C),
    secondaryContainer = Color(0xFF344763),
    onSecondaryContainer = Color(0xFFD3E3FD),

    tertiary = Color(0xFFD6BEE5),
    onTertiary = Color(0xFF3B2948),
    tertiaryContainer = Color(0xFF523F60),
    onTertiaryContainer = Color(0xFFF2DAFF),

    background = Color(0xFF111318),
    onBackground = Color(0xFFE2E2E9),
    surface = Color(0xFF111318),
    onSurface = Color(0xFFE2E2E9),
    surfaceVariant = Color(0xFF44474E),
    onSurfaceVariant = Color(0xFFC4C6D0),
    inverseSurface = Color(0xFFE2E2E9),
    inverseOnSurface = Color(0xFF2E3036),

    surfaceDim = Color(0xFF111318),
    surfaceBright = Color(0xFF37393E),
    surfaceContainerLowest = Color(0xFF0C0E13),
    surfaceContainerLow = Color(0xFF191C20),
    surfaceContainer = Color(0xFF1D2024),
    surfaceContainerHigh = Color(0xFF282A2F),
    surfaceContainerHighest = Color(0xFF33353A),

    outline = Color(0xFF8E9099),
    outlineVariant = Color(0xFF44474E),

    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6)
)

// Expressive Light Palette (Mirrors Dark Palette hierarchy with crisp card elevation)
val ExpressiveLightColorScheme = lightColorScheme(
    primary = Color(0xFF0B57D0),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD3E3FD),
    onPrimaryContainer = Color(0xFF041E49),
    inversePrimary = Color(0xFFA8C7FA),

    secondary = Color(0xFF4C5F7D),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD6E3F7),
    onSecondaryContainer = Color(0xFF0A1D36),

    tertiary = Color(0xFF6B5778),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF2DAFF),
    onTertiaryContainer = Color(0xFF251431),

    background = Color(0xFFF6F8FC),
    onBackground = Color(0xFF14171C),
    surface = Color(0xFFF6F8FC),
    onSurface = Color(0xFF14171C),
    surfaceVariant = Color(0xFFDFE5F0),
    onSurfaceVariant = Color(0xFF404754),
    inverseSurface = Color(0xFF2E3036),
    inverseOnSurface = Color(0xFFF0F2F7),

    surfaceDim = Color(0xFFD5DCE8),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEEF2F8),
    surfaceContainer = Color(0xFFE7EDF6),
    surfaceContainerHigh = Color(0xFFDFE6F2),
    surfaceContainerHighest = Color(0xFFD3DCEA),

    outline = Color(0xFF5C6575),
    outlineVariant = Color(0xFFBFC8D6),

    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002)
)

// Explicit semantic success colors for diff additions and pass/unrestricted status badges,
// kept separate from the M3 secondary tonal accent palette.
val SemanticSuccessDark = Color(0xFF7CD4AC)
val SemanticSuccessLight = Color(0xFF006D47)
val SemanticSuccessContainerDark = Color(0xFF005234)
val SemanticSuccessContainerLight = Color(0xFFD7F5E5)
val OnSemanticSuccessContainerDark = Color(0xFF99F6C8)
val OnSemanticSuccessContainerLight = Color(0xFF002113)

fun semanticSuccessColor(isDark: Boolean): Color =
    if (isDark) SemanticSuccessDark else SemanticSuccessLight

fun semanticSuccessContainerColor(isDark: Boolean): Color =
    if (isDark) SemanticSuccessContainerDark else SemanticSuccessContainerLight

fun onSemanticSuccessContainerColor(isDark: Boolean): Color =
    if (isDark) OnSemanticSuccessContainerDark else OnSemanticSuccessContainerLight
