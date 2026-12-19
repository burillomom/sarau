package app.sarau

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import app.sarau.ui.theme.SarauTheme
import app.sarau.ui.tv.TvApp

class TvActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as SarauApplication).container

        setContent {
            val config by container.config.collectAsState()
            val dynamicAccent by container.dynamicAccent.collectAsState()
            SarauTheme(tint = config.tint, dynamicAccent = dynamicAccent) {
                TvApp(container)
            }
        }
    }
}
