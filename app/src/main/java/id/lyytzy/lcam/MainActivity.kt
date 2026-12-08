package id.lyytzy.lcam

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import id.lyytzy.lcam.ui.LcamApp
import id.lyytzy.lcam.ui.theme.LcamTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { LcamTheme { LcamApp() } }
    }
}
