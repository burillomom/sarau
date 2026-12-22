package app.sarau

import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalConfiguration
import app.sarau.ui.phone.PhoneApp
import app.sarau.ui.tablet.TabletApp
import app.sarau.ui.theme.SarauTheme
import app.sarau.ui.tv.TvApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestHighRefreshRate()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        val container = (application as SarauApplication).container
        val isTv = container.configStore.isTelevision()

        setContent {
            val config by container.config.collectAsState()
            val dynamicAccent by container.dynamicAccent.collectAsState()
            SarauTheme(tint = config.tint, dynamicAccent = dynamicAccent) {
                val screenCfg = LocalConfiguration.current
                val isTablet = screenCfg.smallestScreenWidthDp >= 600 || screenCfg.screenWidthDp >= 840
                when {
                    isTv -> TvApp(container)
                    isTablet -> TabletApp(container)
                    else -> PhoneApp(container)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        (application as SarauApplication).container.refreshWeather(force = false)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            val container = (application as SarauApplication).container
            if (container.activeRemoteVolumeDevice() != null) {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    val delta = if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP) 5 else -5
                    container.stepRemoteVolume(delta)
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun requestHighRefreshRate() {
        val currentDisplay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            display
        } else {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay
        } ?: return

        val activeMode = currentDisplay.mode ?: return
        val bestMode = currentDisplay.supportedModes
            .filter {
                it.physicalWidth == activeMode.physicalWidth &&
                    it.physicalHeight == activeMode.physicalHeight
            }
            .maxByOrNull { it.refreshRate } ?: return

        window.attributes = window.attributes.apply {
            preferredDisplayModeId = bestMode.modeId
            preferredRefreshRate = bestMode.refreshRate
        }
    }
}
