package ru.susmu.test

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import org.koin.android.ext.android.inject
import org.koin.androidx.compose.KoinAndroidContext
import ru.susmu.test.core.ui.theme.SusmuTheme
import ru.susmu.test.feature.student.ActiveStudentSessionHolder
import ru.susmu.test.feature.student.security.ExamSecurityManager
import ru.susmu.test.navigation.SusmuNavGraph

class MainActivity : ComponentActivity() {

    private val examSecurityManager: ExamSecurityManager by inject()
    private val studentSessionHolder: ActiveStudentSessionHolder by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIncomingIntent(intent)
        enableEdgeToEdge()
        setContent {
            KoinAndroidContext {
                SusmuTheme {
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
        if (incoming?.action == Intent.ACTION_VIEW) {
            val uri = incoming.data ?: return
            studentSessionHolder.setExternalMtestUri(uri)
        }
    }
}
