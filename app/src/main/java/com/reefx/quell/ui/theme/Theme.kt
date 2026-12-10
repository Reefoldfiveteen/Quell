package com.reefx.quell.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.reefx.quell.data.local.ThemePreference

@Immutable
data class TelemetrySemanticColors(
    val cpuAccent: Color,
    val ramAccent: Color,
    val netDownAccent: Color,
    val netUpAccent: Color,
    val warning: Color,
    val warningContainer: Color,
    val danger: Color,
    val dangerContainer: Color,
    val success: Color,
    val cardBorder: Color
)

private val DarkSemanticColors = TelemetrySemanticColors(
    cpuAccent = CyanPulse,
    ramAccent = IndigoSignal,
    netDownAccent = EmeraldOk,
    netUpAccent = AmberWarn,
    warning = AmberWarn,
    warningContainer = AmberContainerDark,
    danger = CrimsonAlert,
    dangerContainer = CrimsonContainerDark,
    success = EmeraldOk,
    cardBorder = SlateOutlineVariant
)

private val LightSemanticColors = TelemetrySemanticColors(
    cpuAccent = TealPrimaryLight,
    ramAccent = IndigoPrimaryLight,
    netDownAccent = EmeraldLight,
    netUpAccent = AmberLight,
    warning = AmberLight,
    warningContainer = AmberContainerLight,
    danger = CrimsonLight,
    dangerContainer = CrimsonContainerLight,
    success = EmeraldLight,
    cardBorder = CeramicOutlineVariant
)

val LocalTelemetryColors = staticCompositionLocalOf { DarkSemanticColors }

private val DarkColorScheme = darkColorScheme(
    primary = CyanPulse,
    onPrimary = CyanOnPrimary,
    primaryContainer = CyanContainerDark,
    onPrimaryContainer = CyanPulse,
    secondary = IndigoSignal,
    onSecondary = Color.White,
    secondaryContainer = IndigoContainerDark,
    onSecondaryContainer = IndigoSignal,
    tertiary = AmberWarn,
    onTertiary = Color.Black,
    tertiaryContainer = AmberContainerDark,
    onTertiaryContainer = AmberWarn,
    error = CrimsonAlert,
    onError = Color.White,
    errorContainer = CrimsonContainerDark,
    onErrorContainer = CrimsonAlert,
    background = ObsidianBg,
    onBackground = InkLightPrimary,
    surface = SlateSurface,
    onSurface = InkLightPrimary,
    surfaceVariant = SlateContainer,
    onSurfaceVariant = InkLightSecondary,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = SlateSurface,
    surfaceContainer = SlateContainer,
    surfaceContainerHigh = SlateContainerHigh,
    outline = SlateOutline,
    outlineVariant = SlateOutlineVariant
)

private val LightColorScheme = lightColorScheme(
    primary = TealPrimaryLight,
    onPrimary = Color.White,
    primaryContainer = TealContainerLight,
    onPrimaryContainer = TealPrimaryLight,
    secondary = IndigoPrimaryLight,
    onSecondary = Color.White,
    secondaryContainer = IndigoContainerLight,
    onSecondaryContainer = IndigoPrimaryLight,
    tertiary = AmberLight,
    onTertiary = Color.White,
    tertiaryContainer = AmberContainerLight,
    onTertiaryContainer = AmberLight,
    error = CrimsonLight,
    onError = Color.White,
    errorContainer = CrimsonContainerLight,
    onErrorContainer = CrimsonLight,
    background = CeramicBg,
    onBackground = InkDarkPrimary,
    surface = CeramicSurface,
    onSurface = InkDarkPrimary,
    surfaceVariant = CeramicContainer,
    onSurfaceVariant = InkDarkSecondary,
    surfaceContainerLowest = CeramicSurface,
    surfaceContainerLow = CeramicBg,
    surfaceContainer = CeramicContainer,
    surfaceContainerHigh = CeramicContainerHigh,
    outline = CeramicOutline,
    outlineVariant = CeramicOutlineVariant
)

@Composable
fun SysPulseTheme(
    themePreference: ThemePreference = ThemePreference.DARK,
    content: @Composable () -> Unit
) {
    val useDark = when (themePreference) {
        ThemePreference.DARK -> true
        ThemePreference.LIGHT -> false
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (useDark) DarkColorScheme else LightColorScheme
    val semanticColors = if (useDark) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(LocalTelemetryColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SysPulseTypography,
            content = content
        )
    }
}
