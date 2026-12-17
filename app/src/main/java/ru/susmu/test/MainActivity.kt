package ru.susmu.test

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import ru.susmu.test.core.ui.theme.SusmuTheme
import ru.susmu.test.navigation.SusmuNavGraph

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SusmuTheme {
                SusmuNavGraph()
            }
        }
    }
}
