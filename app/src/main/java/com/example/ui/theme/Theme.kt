package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.data.model.ThemePreference

private val ObsidianDarkColorScheme = darkColorScheme(
    primary = AmberGoldBright,
    onPrimary = Color(0xFF1F1400),
    primaryContainer = AmberContainerDark,
    onPrimaryContainer = Color(0xFFFFDEA8),
    secondary = ElectricTeal,
    onSecondary = Color(0xFF00201E),
    secondaryContainer = TealContainerDark,
    onSecondaryContainer = Color(0xFF9DF2EC),
    tertiary = WarmCoral,
    onTertiary = Color(0xFF2E0B07),
    tertiaryContainer = CoralContainerDark,
    onTertiaryContainer = Color(0xFFFFDAD5),
    background = ObsidianBg,
    onBackground = ObsidianText,
    surface = ObsidianSurface,
    onSurface = ObsidianText,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = ObsidianTextMuted,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceVariant,
    surfaceContainerHigh = ObsidianSurfaceHigh,
    surfaceContainerHighest = Color(0xFF2D3445),
    outline = ObsidianOutline,
    outlineVariant = Color(0xFF232836),
    error = ErrorRed,
    onError = Color.White,
    errorContainer = ErrorContainerDark,
    onErrorContainer = Color(0xFFFFDAD6)
)

private val AmoledDarkColorScheme = ObsidianDarkColorScheme.copy(
    background = AmoledBlack,
    surface = AmoledBlack,
    surfaceContainerLowest = AmoledBlack,
    surfaceContainerLow = AmoledSurface,
    surfaceContainer = AmoledSurfaceVariant,
    surfaceContainerHigh = Color(0xFF1B1F2A),
    surfaceVariant = AmoledSurfaceVariant
)

private val WarmPearlLightColorScheme = lightColorScheme(
    primary = AmberGoldDeep,
    onPrimary = Color.White,
    primaryContainer = AmberContainerLight,
    onPrimaryContainer = Color(0xFF311B00),
    secondary = ElectricTealDark,
    onSecondary = Color.White,
    secondaryContainer = TealContainerLight,
    onSecondaryContainer = Color(0xFF002B28),
    tertiary = WarmCoral,
    onTertiary = Color.White,
    tertiaryContainer = CoralContainerLight,
    onTertiaryContainer = Color(0xFF410E0B),
    background = PearlBg,
    onBackground = PearlText,
    surface = PearlSurface,
    onSurface = PearlText,
    surfaceVariant = PearlSurfaceVariant,
    onSurfaceVariant = PearlTextMuted,
    surfaceContainerLowest = PearlSurface,
    surfaceContainerLow = PearlBg,
    surfaceContainer = PearlSurfaceVariant,
    surfaceContainerHigh = PearlSurfaceHigh,
    surfaceContainerHighest = Color(0xFFDDD7CC),
    outline = PearlOutline,
    outlineVariant = Color(0xFFE6E1D8),
    error = ErrorRed,
    onError = Color.White
)

val LuminaShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun LuminaTheme(
    themePreference: ThemePreference = ThemePreference.SYSTEM,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themePreference) {
        ThemePreference.SYSTEM -> systemDark
        ThemePreference.LIGHT -> false
        ThemePreference.DARK, ThemePreference.AMOLED -> true
    }
    val context = LocalContext.current

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val dynamic = if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            if (themePreference == ThemePreference.AMOLED) {
                dynamic.copy(
                    background = AmoledBlack,
                    surface = AmoledBlack,
                    surfaceContainerLowest = AmoledBlack
                )
            } else dynamic
        }
        themePreference == ThemePreference.AMOLED -> AmoledDarkColorScheme
        useDark -> ObsidianDarkColorScheme
        else -> WarmPearlLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = LuminaTypography,
        shapes = LuminaShapes,
        content = content
    )
}
