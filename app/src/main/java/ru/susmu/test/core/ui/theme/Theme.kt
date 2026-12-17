package ru.susmu.test.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColorScheme = lightColorScheme(
    primary = SusmuGreen,
    onPrimary = Color.White,
    primaryContainer = SusmuGreenLight,
    onPrimaryContainer = SusmuGreenDark,
    secondary = SusmuGraphite,
    onSecondary = Color.White,
    secondaryContainer = SusmuPatternGray,
    onSecondaryContainer = SusmuGraphite,
    background = SusmuBackgroundLight,
    onBackground = SusmuGraphite,
    surface = SusmuSurfaceLight,
    onSurface = SusmuGraphite,
    surfaceVariant = SusmuSurfaceVariantLight,
    onSurfaceVariant = Color(0xFF414942),
    outline = SusmuOutlineLight,
    error = SusmuError,
    onError = SusmuOnError
)

private val DarkColorScheme = darkColorScheme(
    primary = SusmuGreenDarkTheme,
    onPrimary = SusmuOnGreenDarkTheme,
    primaryContainer = SusmuGreenContainerDark,
    onPrimaryContainer = SusmuGreenLight,
    secondary = SusmuPatternGray,
    onSecondary = SusmuGraphite,
    secondaryContainer = SusmuSurfaceVariantDark,
    onSecondaryContainer = SusmuPatternGray,
    background = SusmuBackgroundDark,
    onBackground = Color(0xFFE3E7E3),
    surface = SusmuSurfaceDark,
    onSurface = Color(0xFFE3E7E3),
    surfaceVariant = SusmuSurfaceVariantDark,
    onSurfaceVariant = Color(0xFFC1C9C2),
    outline = SusmuOutlineDark,
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005)
)

@Composable
fun SusmuTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = SusmuTypography,
        content = content
    )
}
