package ru.susmu.test

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.android.ext.android.inject
import org.koin.androidx.compose.KoinAndroidContext
import ru.susmu.test.core.storage.AppThemeMode
import ru.susmu.test.core.storage.ThemePreferenceStore
import ru.susmu.test.core.ui.theme.SusmuTheme
import ru.susmu.test.feature.student.ActiveStudentSessionHolder
import ru.susmu.test.feature.student.security.ExamSecurityManager
import ru.susmu.test.navigation.SusmuNavGraph

class MainActivity : ComponentActivity() {

    private val examSecurityManager: ExamSecurityManager by inject()
    private val studentSessionHolder: ActiveStudentSessionHolder by inject()
    private val themePreferenceStore: ThemePreferenceStore by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIncomingIntent(intent)
        enableEdgeToEdge()
        setContent {
            KoinAndroidContext {
                val themeMode by themePreferenceStore.themeMode.collectAsStateWithLifecycle()
                val systemDark = isSystemInDarkTheme()
                val darkTheme = when (themeMode) {
                    AppThemeMode.SYSTEM -> systemDark
                    AppThemeMode.LIGHT -> false
                    AppThemeMode.DARK -> true
                }

                DisposableEffect(darkTheme) {
                    val statusStyle = if (darkTheme) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    }
                    val navStyle = if (darkTheme) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    }
                    enableEdgeToEdge(statusBarStyle = statusStyle, navigationBarStyle = navStyle)
                    onDispose {}
                }

                SusmuTheme(darkTheme = darkTheme) {
                    SusmuNavGraph()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        examSecurityManager.onWindowFocusChanged(this, hasFocus)
    }

    override fun onResume() {
        super.onResume()
        examSecurityManager.onActivityResume(this)
    }

    override fun onStop() {
        super.onStop()
        examSecurityManager.onActivityStop(this)
    }

    private fun handleIncomingIntent(incoming: Intent?) {
        val uri: Uri? = when (incoming?.action) {
            Intent.ACTION_VIEW -> incoming.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(
                incoming,
                Intent.EXTRA_STREAM,
                Uri::class.java
            ) ?: incoming.data
            else -> null
        }
        if (uri != null) {
            studentSessionHolder.setExternalMtestUri(uri)
        }
    }
}
