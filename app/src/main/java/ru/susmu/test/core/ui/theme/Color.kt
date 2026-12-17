package ru.susmu.test.core.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Официальные цвета ЮУГМУ (Брендбук 2023) — Светлая тема
val SusmuGreen = Color(0xFF0C672F)
val SusmuOnPrimary = Color(0xFFFFFFFF)
val SusmuPrimaryContainer = Color(0xFFE6F0EA)
val SusmuOnPrimaryContainer = Color(0xFF083B1B)

val SusmuGraphite = Color(0xFF1D1D1B)
val SusmuOnSecondary = Color(0xFFFFFFFF)
val SusmuSecondaryContainer = Color(0xFFE6E6E6)
val SusmuOnSecondaryContainer = Color(0xFF1D1D1B)

val SusmuBackgroundLight = Color(0xFFF6F8F7)
val SusmuSurfaceLight = Color(0xFFF6F8F7)
val SusmuSurfaceContainerLowestLight = Color(0xFFFFFFFF)
val SusmuSurfaceVariantLight = Color(0xFFEDF2EE)
val SusmuOnSurfaceLight = Color(0xFF1D1D1B)
val SusmuOnSurfaceVariantLight = Color(0xFF555A56)
val SusmuOutlineLight = Color(0xFFC5CEC8)
val SusmuOutlineVariantLight = Color(0xFFDCE3DE)

val SusmuErrorLight = Color(0xFFB3261E)
val SusmuOnErrorLight = Color(0xFFFFFFFF)
val SusmuErrorContainerLight = Color(0xFFFDECEC)
val SusmuOnErrorContainerLight = Color(0xFF6E130E)

// Спокойная тёмно-графитовая палитра без кислотных оттенков — Тёмная тема
val SusmuGreenDark = Color(0xFF52B775)
val SusmuOnPrimaryDark = Color(0xFF092814)
val SusmuPrimaryContainerDark = Color(0xFF193C26)
val SusmuOnPrimaryContainerDark = Color(0xFFCFE8D6)

val SusmuSecondaryDark = Color(0xFFD2D6D3)
val SusmuOnSecondaryDark = Color(0xFF1D1D1B)
val SusmuSecondaryContainerDark = Color(0xFF282D2A)
val SusmuOnSecondaryContainerDark = Color(0xFFE6EAE7)

val SusmuBackgroundDark = Color(0xFF141715)
val SusmuSurfaceDark = Color(0xFF141715)
val SusmuSurfaceContainerLowestDark = Color(0xFF1D221F)
val SusmuSurfaceVariantDark = Color(0xFF242A26)
val SusmuOnSurfaceDark = Color(0xFFE6EAE7)
val SusmuOnSurfaceVariantDark = Color(0xFFA7B0AA)
val SusmuOutlineDark = Color(0xFF424B45)
val SusmuOutlineVariantDark = Color(0xFF2C332E)

val SusmuErrorDark = Color(0xFFE58B84)
val SusmuOnErrorDark = Color(0xFF4A0D0A)
val SusmuErrorContainerDark = Color(0xFF471C19)
val SusmuOnErrorContainerDark = Color(0xFFF7D4D1)

/**
 * Семантические цвета статуса (Готов / Проверить / Ошибка).
 */
@Immutable
data class SusmuSemanticColors(
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val success: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val error: Color,
    val errorContainer: Color,
    val onErrorContainer: Color
)

val LightSusmuSemanticColors = SusmuSemanticColors(
    warning = Color(0xFFC97A00),
    warningContainer = Color(0xFFFFF4E0),
    onWarningContainer = Color(0xFF593500),
    success = SusmuGreen,
    successContainer = SusmuPrimaryContainer,
    onSuccessContainer = SusmuOnPrimaryContainer,
    error = SusmuErrorLight,
    errorContainer = SusmuErrorContainerLight,
    onErrorContainer = SusmuOnErrorContainerLight
)

val DarkSusmuSemanticColors = SusmuSemanticColors(
    warning = Color(0xFFE2A64B),
    warningContainer = Color(0xFF3A2B12),
    onWarningContainer = Color(0xFFF9DFAF),
    success = SusmuGreenDark,
    successContainer = SusmuPrimaryContainerDark,
    onSuccessContainer = SusmuOnPrimaryContainerDark,
    error = SusmuErrorDark,
    errorContainer = SusmuErrorContainerDark,
    onErrorContainer = SusmuOnErrorContainerDark
)
