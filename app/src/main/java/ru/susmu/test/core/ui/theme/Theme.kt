package ru.susmu.test.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf

private val LightColorScheme = lightColorScheme(
    primary = SusmuGreen,
    onPrimary = SusmuOnPrimary,
    primaryContainer = SusmuPrimaryContainer,
    onPrimaryContainer = SusmuOnPrimaryContainer,
    secondary = SusmuGraphite,
    onSecondary = SusmuOnSecondary,
    secondaryContainer = SusmuSecondaryContainer,
    onSecondaryContainer = SusmuOnSecondaryContainer,
    background = SusmuBackgroundLight,
    onBackground = SusmuOnSurfaceLight,
    surface = SusmuSurfaceLight,
    onSurface = SusmuOnSurfaceLight,
    surfaceContainerLowest = SusmuSurfaceContainerLowestLight,
    surfaceVariant = SusmuSurfaceVariantLight,
    onSurfaceVariant = SusmuOnSurfaceVariantLight,
    outline = SusmuOutlineLight,
    outlineVariant = SusmuOutlineVariantLight,
    error = SusmuErrorLight,
    onError = SusmuOnErrorLight,
    errorContainer = SusmuErrorContainerLight,
    onErrorContainer = SusmuOnErrorContainerLight
)

private val DarkColorScheme = darkColorScheme(
    primary = SusmuGreenDark,
    onPrimary = SusmuOnPrimaryDark,
    primaryContainer = SusmuPrimaryContainerDark,
    onPrimaryContainer = SusmuOnPrimaryContainerDark,
    secondary = SusmuSecondaryDark,
    onSecondary = SusmuOnSecondaryDark,
    secondaryContainer = SusmuSecondaryContainerDark,
    onSecondaryContainer = SusmuOnSecondaryContainerDark,
    background = SusmuBackgroundDark,
    onBackground = SusmuOnSurfaceDark,
    surface = SusmuSurfaceDark,
    onSurface = SusmuOnSurfaceDark,
    surfaceContainerLowest = SusmuSurfaceContainerLowestDark,
    surfaceVariant = SusmuSurfaceVariantDark,
    onSurfaceVariant = SusmuOnSurfaceVariantDark,
    outline = SusmuOutlineDark,
    outlineVariant = SusmuOutlineVariantDark,
    error = SusmuErrorDark,
    onError = SusmuOnErrorDark,
    errorContainer = SusmuErrorContainerDark,
    onErrorContainer = SusmuOnErrorContainerDark
)

val LocalSusmuSemanticColors = staticCompositionLocalOf { LightSusmuSemanticColors }

object SusmuThemeTokens {
    val semanticColors: SusmuSemanticColors
        @Composable
        @ReadOnlyComposable
        get() = LocalSusmuSemanticColors.current
}

@Composable
fun SusmuTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semanticColors = if (darkTheme) DarkSusmuSemanticColors else LightSusmuSemanticColors

    CompositionLocalProvider(LocalSusmuSemanticColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SusmuTypography,
            content = content
        )
    }
}
