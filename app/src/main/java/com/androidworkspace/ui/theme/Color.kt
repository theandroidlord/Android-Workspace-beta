package com.androidworkspace.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Five curated, soft light-pale (low-saturation pastel) Material 3 theme presets.
 * Designed to avoid harsh neon-bright accents or heavy dark tones.
 */
enum class AppThemePalette(
    val id: String,
    val label: String,
    val description: String,
    val swatchColor: Color,
    val lightScheme: ColorScheme,
    val darkScheme: ColorScheme
) {
    PALE_MIST(
        id = "pale_mist",
        label = "Pale Mist",
        description = "Soft powder blue & cool slate",
        swatchColor = Color(0xFFB8CBE6),
        lightScheme = lightColorScheme(
            primary = Color(0xFF4A6583),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFDCE6F4),
            onPrimaryContainer = Color(0xFF1A2E45),
            inversePrimary = Color(0xFFB8CBE6),

            secondary = Color(0xFF5D6D7E),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFE3EAF2),
            onSecondaryContainer = Color(0xFF22303F),

            tertiary = Color(0xFF6B6580),
            onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFEBE7F4),
            onTertiaryContainer = Color(0xFF2A253B),

            background = Color(0xFFF7F9FC),
            onBackground = Color(0xFF1E242B),
            surface = Color(0xFFF7F9FC),
            onSurface = Color(0xFF1E242B),
            surfaceVariant = Color(0xFFE4E9F0),
            onSurfaceVariant = Color(0xFF4C5562),
            inverseSurface = Color(0xFF31373F),
            inverseOnSurface = Color(0xFFF1F4F8),

            surfaceDim = Color(0xFFE0E6EE),
            surfaceBright = Color(0xFFFCFDFF),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF2F5FA),
            surfaceContainer = Color(0xFFECF0F6),
            surfaceContainerHigh = Color(0xFFE5EAF2),
            surfaceContainerHighest = Color(0xFFDEE4EE),

            outline = Color(0xFF7B8492),
            outlineVariant = Color(0xFFC8D0DC),

            error = Color(0xFFA84A4A),
            onError = Color(0xFFFFFFFF),
            errorContainer = Color(0xFFF7E0E0),
            onErrorContainer = Color(0xFF4A1818)
        ),
        darkScheme = darkColorScheme(
            primary = Color(0xFFB8CBE6),
            onPrimary = Color(0xFF1E3249),
            primaryContainer = Color(0xFF334963),
            onPrimaryContainer = Color(0xFFDCE6F4),
            inversePrimary = Color(0xFF4A6583),

            secondary = Color(0xFFBFCBD9),
            onSecondary = Color(0xFF263342),
            secondaryContainer = Color(0xFF3C4A59),
            onSecondaryContainer = Color(0xFFE3EAF2),

            tertiary = Color(0xFFCCC6DF),
            onTertiary = Color(0xFF312C42),
            tertiaryContainer = Color(0xFF474259),
            onTertiaryContainer = Color(0xFFEBE7F4),

            background = Color(0xFF16191D),
            onBackground = Color(0xFFE3E7EC),
            surface = Color(0xFF16191D),
            onSurface = Color(0xFFE3E7EC),
            surfaceVariant = Color(0xFF424852),
            onSurfaceVariant = Color(0xFFC2C8D1),
            inverseSurface = Color(0xFFE3E7EC),
            inverseOnSurface = Color(0xFF2D3138),

            surfaceDim = Color(0xFF16191D),
            surfaceBright = Color(0xFF393E45),
            surfaceContainerLowest = Color(0xFF111417),
            surfaceContainerLow = Color(0xFF1D2126),
            surfaceContainer = Color(0xFF22262C),
            surfaceContainerHigh = Color(0xFF2C3138),
            surfaceContainerHighest = Color(0xFF363C44),

            outline = Color(0xFF8C939E),
            outlineVariant = Color(0xFF424852),

            error = Color(0xFFE5B4B4),
            onError = Color(0xFF541F1F),
            errorContainer = Color(0xFF733232),
            onErrorContainer = Color(0xFFF7E0E0)
        )
    ),

    PALE_SAGE(
        id = "pale_sage",
        label = "Pale Sage",
        description = "Soft eucalyptus & mint linen",
        swatchColor = Color(0xFFB9D3C2),
        lightScheme = lightColorScheme(
            primary = Color(0xFF466956),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFDAEBE0),
            onPrimaryContainer = Color(0xFF163123),
            inversePrimary = Color(0xFFB9D3C2),

            secondary = Color(0xFF5A6D62),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFE2EDE6),
            onSecondaryContainer = Color(0xFF1F3026),

            tertiary = Color(0xFF5A6B7A),
            onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFE1EAEF),
            onTertiaryContainer = Color(0xFF1D2D3A),

            background = Color(0xFFF6FAF7),
            onBackground = Color(0xFF1D2420),
            surface = Color(0xFFF6FAF7),
            onSurface = Color(0xFF1D2420),
            surfaceVariant = Color(0xFFE2EBE5),
            onSurfaceVariant = Color(0xFF49564E),
            inverseSurface = Color(0xFF303833),
            inverseOnSurface = Color(0xFFF0F5F2),

            surfaceDim = Color(0xFFDDE7E0),
            surfaceBright = Color(0xFFFBFEFC),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF0F6F2),
            surfaceContainer = Color(0xFFEAF1EC),
            surfaceContainerHigh = Color(0xFFE3ECE6),
            surfaceContainerHighest = Color(0xFFDCE6E0),

            outline = Color(0xFF78867E),
            outlineVariant = Color(0xFFC4D1C9),

            error = Color(0xFFA84A4A),
            onError = Color(0xFFFFFFFF),
            errorContainer = Color(0xFFF7E0E0),
            onErrorContainer = Color(0xFF4A1818)
        ),
        darkScheme = darkColorScheme(
            primary = Color(0xFFB9D3C2),
            onPrimary = Color(0xFF1B3627),
            primaryContainer = Color(0xFF304D3D),
            onPrimaryContainer = Color(0xFFDAEBE0),
            inversePrimary = Color(0xFF466956),

            secondary = Color(0xFFBFD1C6),
            onSecondary = Color(0xFF23352B),
            secondaryContainer = Color(0xFF394B41),
            onSecondaryContainer = Color(0xFFE2EDE6),

            tertiary = Color(0xFFBFCFD9),
            onTertiary = Color(0xFF23333E),
            tertiaryContainer = Color(0xFF394955),
            onTertiaryContainer = Color(0xFFE1EAEF),

            background = Color(0xFF151A17),
            onBackground = Color(0xFFE2E8E4),
            surface = Color(0xFF151A17),
            onSurface = Color(0xFFE2E8E4),
            surfaceVariant = Color(0xFF404A44),
            onSurfaceVariant = Color(0xFFC0CBC4),
            inverseSurface = Color(0xFFE2E8E4),
            inverseOnSurface = Color(0xFF2C332F),

            surfaceDim = Color(0xFF151A17),
            surfaceBright = Color(0xFF383F3B),
            surfaceContainerLowest = Color(0xFF101412),
            surfaceContainerLow = Color(0xFF1C221E),
            surfaceContainer = Color(0xFF212723),
            surfaceContainerHigh = Color(0xFF2B322E),
            surfaceContainerHighest = Color(0xFF353D38),

            outline = Color(0xFF8A968F),
            outlineVariant = Color(0xFF404A44),

            error = Color(0xFFE5B4B4),
            onError = Color(0xFF541F1F),
            errorContainer = Color(0xFF733232),
            onErrorContainer = Color(0xFFF7E0E0)
        )
    ),

    PALE_LAVENDER(
        id = "pale_lavender",
        label = "Pale Lavender",
        description = "Soft lilac & wisteria haze",
        swatchColor = Color(0xFFCCC0E3),
        lightScheme = lightColorScheme(
            primary = Color(0xFF5E527D),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFE8E2F6),
            onPrimaryContainer = Color(0xFF241C3A),
            inversePrimary = Color(0xFFCCC0E3),

            secondary = Color(0xFF69607A),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFECE8F3),
            onSecondaryContainer = Color(0xFF292236),

            tertiary = Color(0xFF7A5D6E),
            onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFF3E6EE),
            onTertiaryContainer = Color(0xFF35202D),

            background = Color(0xFFF9F7FC),
            onBackground = Color(0xFF211E26),
            surface = Color(0xFFF9F7FC),
            onSurface = Color(0xFF211E26),
            surfaceVariant = Color(0xFFEAE5F2),
            onSurfaceVariant = Color(0xFF524D5C),
            inverseSurface = Color(0xFF35313B),
            inverseOnSurface = Color(0xFFF4F1F8),

            surfaceDim = Color(0xFFE6E0EE),
            surfaceBright = Color(0xFFFDFCFF),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF4F1FA),
            surfaceContainer = Color(0xFFEEEAF5),
            surfaceContainerHigh = Color(0xFFE8E3F0),
            surfaceContainerHighest = Color(0xFFE1DCEB),

            outline = Color(0xFF817B8C),
            outlineVariant = Color(0xFFCEC8D9),

            error = Color(0xFFA84A4A),
            onError = Color(0xFFFFFFFF),
            errorContainer = Color(0xFFF7E0E0),
            onErrorContainer = Color(0xFF4A1818)
        ),
        darkScheme = darkColorScheme(
            primary = Color(0xFFCCC0E3),
            onPrimary = Color(0xFF2B2242),
            primaryContainer = Color(0xFF42385B),
            onPrimaryContainer = Color(0xFFE8E2F6),
            inversePrimary = Color(0xFF5E527D),

            secondary = Color(0xFFCCC5DA),
            onSecondary = Color(0xFF30293E),
            secondaryContainer = Color(0xFF463F55),
            onSecondaryContainer = Color(0xFFECE8F3),

            tertiary = Color(0xFFDCC3D1),
            onTertiary = Color(0xFF3C2532),
            tertiaryContainer = Color(0xFF533A48),
            onTertiaryContainer = Color(0xFFF3E6EE),

            background = Color(0xFF18161C),
            onBackground = Color(0xFFE7E4EC),
            surface = Color(0xFF18161C),
            onSurface = Color(0xFFE7E4EC),
            surfaceVariant = Color(0xFF46424E),
            onSurfaceVariant = Color(0xFFC8C3D1),
            inverseSurface = Color(0xFFE7E4EC),
            inverseOnSurface = Color(0xFF302D36),

            surfaceDim = Color(0xFF18161C),
            surfaceBright = Color(0xFF3C3843),
            surfaceContainerLowest = Color(0xFF121015),
            surfaceContainerLow = Color(0xFF1F1C24),
            surfaceContainer = Color(0xFF25222B),
            surfaceContainerHigh = Color(0xFF2F2B36),
            surfaceContainerHighest = Color(0xFF393541),

            outline = Color(0xFF918B9C),
            outlineVariant = Color(0xFF46424E),

            error = Color(0xFFE5B4B4),
            onError = Color(0xFF541F1F),
            errorContainer = Color(0xFF733232),
            onErrorContainer = Color(0xFFF7E0E0)
        )
    ),

    PALE_ROSE(
        id = "pale_rose",
        label = "Pale Blossom",
        description = "Soft blush rose & warm cream",
        swatchColor = Color(0xFFE5C2C8),
        lightScheme = lightColorScheme(
            primary = Color(0xFF7A5058),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFF5E3E6),
            onPrimaryContainer = Color(0xFF361A20),
            inversePrimary = Color(0xFFE5C2C8),

            secondary = Color(0xFF775E62),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFF3E8EA),
            onSecondaryContainer = Color(0xFF332326),

            tertiary = Color(0xFF786250),
            onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFF3EAE2),
            onTertiaryContainer = Color(0xFF342519),

            background = Color(0xFFFCF7F8),
            onBackground = Color(0xFF251E20),
            surface = Color(0xFFFCF7F8),
            onSurface = Color(0xFF251E20),
            surfaceVariant = Color(0xFFF0E4E6),
            onSurfaceVariant = Color(0xFF5A4D50),
            inverseSurface = Color(0xFF393032),
            inverseOnSurface = Color(0xFFF8F1F2),

            surfaceDim = Color(0xFFEDE0E2),
            surfaceBright = Color(0xFFFFFCFC),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF9F1F2),
            surfaceContainer = Color(0xFFF4EAEC),
            surfaceContainerHigh = Color(0xFFEEE3E5),
            surfaceContainerHighest = Color(0xFFE8DCE0),

            outline = Color(0xFF8A7A7E),
            outlineVariant = Color(0xFFD8C6CA),

            error = Color(0xFFA84A4A),
            onError = Color(0xFFFFFFFF),
            errorContainer = Color(0xFFF7E0E0),
            onErrorContainer = Color(0xFF4A1818)
        ),
        darkScheme = darkColorScheme(
            primary = Color(0xFFE5C2C8),
            onPrimary = Color(0xFF3E2026),
            primaryContainer = Color(0xFF58363D),
            onPrimaryContainer = Color(0xFFF5E3E6),
            inversePrimary = Color(0xFF7A5058),

            secondary = Color(0xFFDCC6C9),
            onSecondary = Color(0xFF38272A),
            secondaryContainer = Color(0xFF503D40),
            onSecondaryContainer = Color(0xFFF3E8EA),

            tertiary = Color(0xFFDECAC0),
            onTertiary = Color(0xFF39291C),
            tertiaryContainer = Color(0xFF513F31),
            onTertiaryContainer = Color(0xFFF3EAE2),

            background = Color(0xFF1B1617),
            onBackground = Color(0xFFECE3E5),
            surface = Color(0xFF1B1617),
            onSurface = Color(0xFFECE3E5),
            surfaceVariant = Color(0xFF4D4244),
            onSurfaceVariant = Color(0xFFD1C2C5),
            inverseSurface = Color(0xFFECE3E5),
            inverseOnSurface = Color(0xFF342D2E),

            surfaceDim = Color(0xFF1B1617),
            surfaceBright = Color(0xFF42383A),
            surfaceContainerLowest = Color(0xFF151011),
            surfaceContainerLow = Color(0xFF231C1E),
            surfaceContainer = Color(0xFF292224),
            surfaceContainerHigh = Color(0xFF342B2D),
            surfaceContainerHighest = Color(0xFF3E3537),

            outline = Color(0xFF9A8B8E),
            outlineVariant = Color(0xFF4D4244),

            error = Color(0xFFE5B4B4),
            onError = Color(0xFF541F1F),
            errorContainer = Color(0xFF733232),
            onErrorContainer = Color(0xFFF7E0E0)
        )
    ),

    PALE_SAND(
        id = "pale_sand",
        label = "Pale Sand",
        description = "Soft oat linen & warm stone",
        swatchColor = Color(0xFFDFD0B8),
        lightScheme = lightColorScheme(
            primary = Color(0xFF6E5E47),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFF2EADE),
            onPrimaryContainer = Color(0xFF2E2416),
            inversePrimary = Color(0xFFDFD0B8),

            secondary = Color(0xFF6B6256),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFEFEAE2),
            onSecondaryContainer = Color(0xFF2B251D),

            tertiary = Color(0xFF58695B),
            onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFE2EBE3),
            onTertiaryContainer = Color(0xFF1B2B1E),

            background = Color(0xFFFAF8F4),
            onBackground = Color(0xFF22201C),
            surface = Color(0xFFFAF8F4),
            onSurface = Color(0xFF22201C),
            surfaceVariant = Color(0xFFECE6DC),
            onSurfaceVariant = Color(0xFF544E45),
            inverseSurface = Color(0xFF35322C),
            inverseOnSurface = Color(0xFFF5F2EC),

            surfaceDim = Color(0xFFE8E2D7),
            surfaceBright = Color(0xFFFEFCF9),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF5F2EC),
            surfaceContainer = Color(0xFFEFEBE3),
            surfaceContainerHigh = Color(0xFFE9E4DB),
            surfaceContainerHighest = Color(0xFFE3DDD3),

            outline = Color(0xFF837C71),
            outlineVariant = Color(0xFFD2CBBF),

            error = Color(0xFFA84A4A),
            onError = Color(0xFFFFFFFF),
            errorContainer = Color(0xFFF7E0E0),
            onErrorContainer = Color(0xFF4A1818)
        ),
        darkScheme = darkColorScheme(
            primary = Color(0xFFDFD0B8),
            onPrimary = Color(0xFF352A1A),
            primaryContainer = Color(0xFF4E412F),
            onPrimaryContainer = Color(0xFFF2EADE),
            inversePrimary = Color(0xFF6E5E47),

            secondary = Color(0xFFD4CBC0),
            onSecondary = Color(0xFF312B22),
            secondaryContainer = Color(0xFF494238),
            onSecondaryContainer = Color(0xFFEFEAE2),

            tertiary = Color(0xFFC0D0C2),
            onTertiary = Color(0xFF223325),
            tertiaryContainer = Color(0xFF384A3B),
            onTertiaryContainer = Color(0xFFE2EBE3),

            background = Color(0xFF181714),
            onBackground = Color(0xFFE8E4DD),
            surface = Color(0xFF181714),
            onSurface = Color(0xFFE8E4DD),
            surfaceVariant = Color(0xFF48443C),
            onSurfaceVariant = Color(0xFFCAC4BA),
            inverseSurface = Color(0xFFE8E4DD),
            inverseOnSurface = Color(0xFF312E28),

            surfaceDim = Color(0xFF181714),
            surfaceBright = Color(0xFF3E3B34),
            surfaceContainerLowest = Color(0xFF12110F),
            surfaceContainerLow = Color(0xFF201E1A),
            surfaceContainer = Color(0xFF26231F),
            surfaceContainerHigh = Color(0xFF302D28),
            surfaceContainerHighest = Color(0xFF3A3630),

            outline = Color(0xFF938D83),
            outlineVariant = Color(0xFF48443C),

            error = Color(0xFFE5B4B4),
            onError = Color(0xFF541F1F),
            errorContainer = Color(0xFF733232),
            onErrorContainer = Color(0xFFF7E0E0)
        )
    );

    companion object {
        fun fromId(id: String?): AppThemePalette =
            entries.firstOrNull { it.id == id } ?: PALE_MIST
    }
}

// Keep legacy aliases pointing to the default Pale Mist palette so existing references remain valid
val ExpressiveDarkColorScheme = AppThemePalette.PALE_MIST.darkScheme
val ExpressiveLightColorScheme = AppThemePalette.PALE_MIST.lightScheme

// Explicit semantic success colors for diff additions and pass/unrestricted status badges,
// kept separate from the M3 secondary tonal accent palette.
val SemanticSuccessDark = Color(0xFFA3C9B4)
val SemanticSuccessLight = Color(0xFF3B6B51)
val SemanticSuccessContainerDark = Color(0xFF254D38)
val SemanticSuccessContainerLight = Color(0xFFDCEEE2)
val OnSemanticSuccessContainerDark = Color(0xFFDCEEE2)
val OnSemanticSuccessContainerLight = Color(0xFF153122)

fun semanticSuccessColor(isDark: Boolean): Color =
    if (isDark) SemanticSuccessDark else SemanticSuccessLight

fun semanticSuccessContainerColor(isDark: Boolean): Color =
    if (isDark) SemanticSuccessContainerDark else SemanticSuccessContainerLight

fun onSemanticSuccessContainerColor(isDark: Boolean): Color =
    if (isDark) OnSemanticSuccessContainerDark else OnSemanticSuccessContainerLight
