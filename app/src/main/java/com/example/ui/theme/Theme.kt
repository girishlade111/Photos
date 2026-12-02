package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.data.model.AccentMode
import com.example.data.model.CuratedAccent
import com.example.data.model.ThemePreference

object LuminaTokens {
    val ScreenHorizontalPadding = 16.dp
    val SectionSpacing = 22.dp
    val CardCornerRadius = 16.dp
    val TileCornerRadius = 12.dp
    val PillCornerRadius = 28.dp
    val FloatingNavBottomInset = 92.dp
}

val LuminaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

data class AccentPalette(
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val onSecondary: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color
)

fun curatedAccentPalette(accent: CuratedAccent, dark: Boolean): AccentPalette {
    return when (accent) {
        CuratedAccent.BLUE -> if (dark) AccentPalette(
            primary = GoogleBlueDark,
            onPrimary = GoogleBlueOnDark,
            primaryContainer = GoogleBlueContainerDark,
            onPrimaryContainer = GoogleBlueOnContainerDark,
            secondary = Color(0xFFBDC7DC),
            onSecondary = Color(0xFF273141),
            secondaryContainer = Color(0xFF2C364A),
            onSecondaryContainer = Color(0xFFD9E3F8)
        ) else AccentPalette(
            primary = GoogleBlueLight,
            onPrimary = Color.White,
            primaryContainer = GoogleBlueContainerLight,
            onPrimaryContainer = GoogleBlueOnContainerLight,
            secondary = Color(0xFF535F70),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFE3ECFA),
            onSecondaryContainer = Color(0xFF101C2B)
        )

        CuratedAccent.GREEN -> if (dark) AccentPalette(
            primary = Color(0xFF81C995),
            onPrimary = Color(0xFF003919),
            primaryContainer = Color(0xFF0F5223),
            onPrimaryContainer = Color(0xFFC4EED0),
            secondary = Color(0xFFB5CCB9),
            onSecondary = Color(0xFF213526),
            secondaryContainer = Color(0xFF263B2B),
            onSecondaryContainer = Color(0xFFD1E8D5)
        ) else AccentPalette(
            primary = Color(0xFF1E8E3E),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFC4EED0),
            onPrimaryContainer = Color(0xFF072711),
            secondary = Color(0xFF4F6353),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFDCEEE0),
            onSecondaryContainer = Color(0xFF0D1F13)
        )

        CuratedAccent.PURPLE -> if (dark) AccentPalette(
            primary = Color(0xFFCBB6FF),
            onPrimary = Color(0xFF33196B),
            primaryContainer = Color(0xFF4B3185),
            onPrimaryContainer = Color(0xFFE8DDFF),
            secondary = Color(0xFFCBC2DC),
            onSecondary = Color(0xFF332D41),
            secondaryContainer = Color(0xFF3A3449),
            onSecondaryContainer = Color(0xFFE7DEF8)
        ) else AccentPalette(
            primary = Color(0xFF6750A4),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFEADDFF),
            onPrimaryContainer = Color(0xFF21005D),
            secondary = Color(0xFF625B71),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFE8DEF8),
            onSecondaryContainer = Color(0xFF1D192B)
        )

        CuratedAccent.PINK -> if (dark) AccentPalette(
            primary = Color(0xFFFFB1C8),
            onPrimary = Color(0xFF5E1133),
            primaryContainer = Color(0xFF7B2949),
            onPrimaryContainer = Color(0xFFFFD9E2),
            secondary = Color(0xFFE2BDC6),
            onSecondary = Color(0xFF422931),
            secondaryContainer = Color(0xFF4A2F38),
            onSecondaryContainer = Color(0xFFFFD9E2)
        ) else AccentPalette(
            primary = Color(0xFFC2185B),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFFFD9E2),
            onPrimaryContainer = Color(0xFF3E001D),
            secondary = Color(0xFF74565F),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFFCE4EC),
            onSecondaryContainer = Color(0xFF2B151C)
        )

        CuratedAccent.ORANGE -> if (dark) AccentPalette(
            primary = Color(0xFFFFB77C),
            onPrimary = Color(0xFF4C2700),
            primaryContainer = Color(0xFF6D3A00),
            onPrimaryContainer = Color(0xFFFFDCC2),
            secondary = Color(0xFFE3C0A6),
            onSecondary = Color(0xFF422C1A),
            secondaryContainer = Color(0xFF4A3321),
            onSecondaryContainer = Color(0xFFFFDCC2)
        ) else AccentPalette(
            primary = Color(0xFFD66A00),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFFFE2C8),
            onPrimaryContainer = Color(0xFF311600),
            secondary = Color(0xFF755843),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFFCEADB),
            onSecondaryContainer = Color(0xFF2B1707)
        )

        CuratedAccent.TEAL -> if (dark) AccentPalette(
            primary = Color(0xFF7DD8CE),
            onPrimary = Color(0xFF003733),
            primaryContainer = Color(0xFF00504A),
            onPrimaryContainer = Color(0xFFA7F2E9),
            secondary = Color(0xFFB1CCC8),
            onSecondary = Color(0xFF1C3532),
            secondaryContainer = Color(0xFF233D3A),
            onSecondaryContainer = Color(0xFFCCE8E4)
        ) else AccentPalette(
            primary = Color(0xFF00796B),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFB2DFDB),
            onPrimaryContainer = Color(0xFF002520),
            secondary = Color(0xFF4A6360),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFDCECE9),
            onSecondaryContainer = Color(0xFF05201D)
        )

        CuratedAccent.NEUTRAL -> if (dark) AccentPalette(
            primary = Color(0xFFD0D5DD),
            onPrimary = Color(0xFF1C1E22),
            primaryContainer = Color(0xFF343840),
            onPrimaryContainer = Color(0xFFE8EAED),
            secondary = Color(0xFFB0B6BF),
            onSecondary = Color(0xFF1E2126),
            secondaryContainer = Color(0xFF2A2E35),
            onSecondaryContainer = Color(0xFFE0E3E8)
        ) else AccentPalette(
            primary = Color(0xFF3C4043),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFE8EAED),
            onPrimaryContainer = Color(0xFF202124),
            secondary = Color(0xFF5F6368),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFF1F3F4),
            onSecondaryContainer = Color(0xFF202124)
        )
    }
}

/**
 * Builds a contrast-safe accessible accent palette from any arbitrary user-selected ARGB color.
 * Ensures legible foregrounds on Light, Dark, and AMOLED surfaces without washed-out text.
 */
fun customAccentPalette(seedArgb: Int, dark: Boolean): AccentPalette {
    val raw = Color(seedArgb or (0xFF shl 24))
    val rawLum = raw.luminance()
    return if (dark) {
        val primary = when {
            rawLum < 0.25f -> lerp(raw, Color.White, 0.45f)
            rawLum < 0.45f -> lerp(raw, Color.White, 0.25f)
            else -> raw
        }
        val onPrimary = if (primary.luminance() > 0.42f) Color(0xFF101318) else Color.White
        val container = lerp(raw, Color(0xFF131419), 0.62f)
        val onContainer = lerp(primary, Color.White, 0.45f)
        AccentPalette(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = container,
            onPrimaryContainer = onContainer,
            secondary = lerp(primary, DarkTextSecondary, 0.45f),
            onSecondary = Color(0xFF16181D),
            secondaryContainer = lerp(raw, DarkSurfaceContainer, 0.78f),
            onSecondaryContainer = onContainer
        )
    } else {
        val primary = when {
            rawLum > 0.60f -> lerp(raw, Color.Black, 0.42f)
            rawLum > 0.42f -> lerp(raw, Color.Black, 0.22f)
            else -> raw
        }
        val onPrimary = if (primary.luminance() > 0.50f) Color(0xFF1A1C1E) else Color.White
        val container = lerp(raw, Color.White, 0.80f)
        val onContainer = lerp(raw, Color.Black, 0.68f)
        AccentPalette(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = container,
            onPrimaryContainer = onContainer,
            secondary = lerp(primary, LightTextSecondary, 0.50f),
            onSecondary = Color.White,
            secondaryContainer = lerp(raw, LightSurfaceContainer, 0.86f),
            onSecondaryContainer = onContainer
        )
    }
}

private fun buildBaseDarkScheme(palette: AccentPalette, amoled: Boolean): ColorScheme {
    return darkColorScheme(
        primary = palette.primary,
        onPrimary = palette.onPrimary,
        primaryContainer = palette.primaryContainer,
        onPrimaryContainer = palette.onPrimaryContainer,
        secondary = palette.secondary,
        onSecondary = palette.onSecondary,
        secondaryContainer = palette.secondaryContainer,
        onSecondaryContainer = palette.onSecondaryContainer,
        tertiary = palette.primary,
        onTertiary = palette.onPrimary,
        tertiaryContainer = palette.primaryContainer,
        onTertiaryContainer = palette.onPrimaryContainer,
        background = if (amoled) AmoledBg else DarkBg,
        onBackground = if (amoled) AmoledTextPrimary else DarkTextPrimary,
        surface = if (amoled) AmoledBg else DarkSurface,
        onSurface = if (amoled) AmoledTextPrimary else DarkTextPrimary,
        surfaceVariant = if (amoled) AmoledSurfaceContainer else DarkSurfaceContainer,
        onSurfaceVariant = if (amoled) AmoledTextSecondary else DarkTextSecondary,
        surfaceContainerLowest = if (amoled) AmoledBg else DarkBg,
        surfaceContainerLow = if (amoled) AmoledSurfaceLow else DarkSurfaceLow,
        surfaceContainer = if (amoled) AmoledSurfaceContainer else DarkSurfaceContainer,
        surfaceContainerHigh = if (amoled) AmoledSurfaceHigh else DarkSurfaceHigh,
        surfaceContainerHighest = if (amoled) AmoledSurfaceHighest else DarkSurfaceHighest,
        outline = if (amoled) AmoledOutline else DarkOutline,
        outlineVariant = if (amoled) AmoledOutlineVariant else DarkOutlineVariant,
        error = SemanticErrorDark,
        onError = SemanticErrorOnDark,
        errorContainer = SemanticErrorContainerDark,
        onErrorContainer = Color(0xFFFFDAD6)
    )
}

private fun buildBaseLightScheme(palette: AccentPalette): ColorScheme {
    return lightColorScheme(
        primary = palette.primary,
        onPrimary = palette.onPrimary,
        primaryContainer = palette.primaryContainer,
        onPrimaryContainer = palette.onPrimaryContainer,
        secondary = palette.secondary,
        onSecondary = palette.onSecondary,
        secondaryContainer = palette.secondaryContainer,
        onSecondaryContainer = palette.onSecondaryContainer,
        tertiary = palette.primary,
        onTertiary = palette.onPrimary,
        tertiaryContainer = palette.primaryContainer,
        onTertiaryContainer = palette.onPrimaryContainer,
        background = LightBg,
        onBackground = LightTextPrimary,
        surface = LightSurface,
        onSurface = LightTextPrimary,
        surfaceVariant = LightSurfaceContainer,
        onSurfaceVariant = LightTextSecondary,
        surfaceContainerLowest = LightBg,
        surfaceContainerLow = LightSurfaceLow,
        surfaceContainer = LightSurfaceContainer,
        surfaceContainerHigh = LightSurfaceHigh,
        surfaceContainerHighest = LightSurfaceHighest,
        outline = LightOutline,
        outlineVariant = LightOutlineVariant,
        error = SemanticErrorLight,
        onError = Color.White,
        errorContainer = SemanticErrorContainerLight,
        onErrorContainer = Color(0xFF410E0B)
    )
}

@Composable
fun LuminaTheme(
    themePreference: ThemePreference = ThemePreference.SYSTEM,
    accentMode: AccentMode = AccentMode.DEFAULT,
    curatedAccent: CuratedAccent = CuratedAccent.BLUE,
    customAccentArgb: Int = 0xFF1A73E8.toInt(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themePreference) {
        ThemePreference.SYSTEM -> systemDark
        ThemePreference.LIGHT -> false
        ThemePreference.DARK, ThemePreference.AMOLED -> true
    }
    val isAmoled = themePreference == ThemePreference.AMOLED
    val effectiveAccentMode = if (dynamicColor && accentMode == AccentMode.DEFAULT) AccentMode.DYNAMIC else accentMode
    val context = LocalContext.current

    val colorScheme = when {
        effectiveAccentMode == AccentMode.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val dyn = if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            if (isAmoled) {
                dyn.copy(
                    background = AmoledBg,
                    surface = AmoledBg,
                    surfaceContainerLowest = AmoledBg,
                    surfaceContainerLow = AmoledSurfaceLow,
                    surfaceContainer = AmoledSurfaceContainer,
                    surfaceContainerHigh = AmoledSurfaceHigh,
                    onBackground = AmoledTextPrimary,
                    onSurface = AmoledTextPrimary
                )
            } else dyn
        }

        else -> {
            val palette = when (effectiveAccentMode) {
                AccentMode.DEFAULT, AccentMode.DYNAMIC -> curatedAccentPalette(CuratedAccent.BLUE, useDark)
                AccentMode.CURATED -> curatedAccentPalette(curatedAccent, useDark)
                AccentMode.CUSTOM -> customAccentPalette(customAccentArgb, useDark)
            }
            if (useDark) buildBaseDarkScheme(palette, isAmoled) else buildBaseLightScheme(palette)
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = LuminaTypography,
        shapes = LuminaShapes,
        content = content
    )
}
