package ru.susmu.test.core.storage

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Режим оформления интерфейса приложения.
 */
enum class AppThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

/**
 * Хранилище выбранной пользователем темы (Системная / Светлая / Тёмная).
 */
interface ThemePreferenceStore {
    val themeMode: StateFlow<AppThemeMode>
    fun setThemeMode(mode: AppThemeMode)
    fun cycleThemeMode(): AppThemeMode
}

/**
 * Реализация [ThemePreferenceStore] поверх SharedPreferences.
 */
class SharedPreferencesThemePreferenceStore(
    context: Context
) : ThemePreferenceStore {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _themeMode = MutableStateFlow(loadSavedMode())
    override val themeMode: StateFlow<AppThemeMode> = _themeMode.asStateFlow()

    override fun setThemeMode(mode: AppThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _themeMode.value = mode
    }

    override fun cycleThemeMode(): AppThemeMode {
        val next = when (_themeMode.value) {
            AppThemeMode.SYSTEM -> AppThemeMode.LIGHT
            AppThemeMode.LIGHT -> AppThemeMode.DARK
            AppThemeMode.DARK -> AppThemeMode.SYSTEM
        }
        setThemeMode(next)
        return next
    }

    private fun loadSavedMode(): AppThemeMode {
        val raw = prefs.getString(KEY_THEME_MODE, AppThemeMode.SYSTEM.name)
        return AppThemeMode.entries.firstOrNull { it.name == raw } ?: AppThemeMode.SYSTEM
    }

    private companion object {
        const val PREFS_NAME = "susmu_theme_prefs"
        const val KEY_THEME_MODE = "app_theme_mode"
    }
}
