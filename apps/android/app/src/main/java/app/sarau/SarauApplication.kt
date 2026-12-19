package app.sarau

import android.app.Application
import app.sarau.playback.SarauAppContainer

class SarauApplication : Application() {
    lateinit var container: SarauAppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = SarauAppContainer(this)
        container.start()
    }
}
