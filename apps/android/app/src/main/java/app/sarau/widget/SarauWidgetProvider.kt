package app.sarau.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.RemoteViews
import app.sarau.MainActivity
import app.sarau.R
import app.sarau.SarauApplication
import app.sarau.model.PlaybackStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

class SarauWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        updateWidgets(context, appWidgetManager, appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val app = context.applicationContext as? SarauApplication ?: return
        val container = app.container
        when (intent.action) {
            ACTION_TOGGLE -> container.togglePlayPause()
            ACTION_NEXT -> container.nextTrack()
            ACTION_PREV -> container.previousTrack()
            ACTION_SWITCH_DEVICE -> {
                val snap = container.snapshot.value ?: return
                val playable = snap.devices.filter { it.capabilities.canPlayAudio }
                if (playable.isEmpty()) return
                val currIdx = playable.indexOfFirst { it.id == snap.activeDeviceId }
                val nextDev = playable[(currIdx + 1) % playable.size]
                container.handoffTo(nextDev.id)
            }
            ACTION_REFRESH -> {
                val mgr = AppWidgetManager.getInstance(context)
                val ids = mgr.getAppWidgetIds(ComponentName(context, SarauWidgetProvider::class.java))
                if (ids.isNotEmpty()) updateWidgets(context, mgr, ids)
            }
        }
    }

    companion object {
        const val ACTION_TOGGLE = "app.sarau.widget.TOGGLE"
        const val ACTION_NEXT = "app.sarau.widget.NEXT"
        const val ACTION_PREV = "app.sarau.widget.PREV"
        const val ACTION_SWITCH_DEVICE = "app.sarau.widget.SWITCH_DEVICE"
        const val ACTION_REFRESH = "app.sarau.widget.REFRESH"

        private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        @Volatile
        private var cachedCoverId: String? = null

        @Volatile
        private var cachedBitmap: Bitmap? = null

        fun refreshAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, SarauWidgetProvider::class.java))
            if (ids.isEmpty()) return
            updateWidgets(context, mgr, ids)
        }

        private fun pendingBroadcast(context: Context, action: String, reqCode: Int): PendingIntent {
            val intent = Intent(context, SarauWidgetProvider::class.java).apply {
                this.action = action
            }
            return PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private fun updateWidgets(
            context: Context,
            manager: AppWidgetManager,
            ids: IntArray,
        ) {
            val app = context.applicationContext as? SarauApplication ?: return
            val container = app.container
            val snap = container.snapshot.value
            val track = container.currentTrack(snap)
            val playing = snap?.status == PlaybackStatus.PLAYING
            val activeDevice = snap?.devices?.firstOrNull { it.id == snap.activeDeviceId }

            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openAppPi = PendingIntent.getActivity(
                context,
                10,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val render: (Bitmap?) -> Unit = { bmp ->
                val views = RemoteViews(context.packageName, R.layout.widget_sarau).apply {
                    setTextViewText(R.id.widget_title, track?.title ?: "Sarau")
                    setTextViewText(R.id.widget_artist, track?.artist ?: "Toque para abrir")
                    setTextViewText(
                        R.id.widget_device,
                        activeDevice?.name ?: context.getString(R.string.action_devices),
                    )
                    setImageViewResource(
                        R.id.widget_play_pause,
                        if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                    )
                    if (bmp != null) {
                        setImageViewBitmap(R.id.widget_cover, bmp)
                    } else {
                        setImageViewResource(R.id.widget_cover, R.drawable.ic_sarau)
                    }

                    setOnClickPendingIntent(R.id.widget_root, openAppPi)
                    setOnClickPendingIntent(R.id.widget_cover, openAppPi)
                    setOnClickPendingIntent(R.id.widget_prev, pendingBroadcast(context, ACTION_PREV, 1))
                    setOnClickPendingIntent(R.id.widget_play_pause, pendingBroadcast(context, ACTION_TOGGLE, 2))
                    setOnClickPendingIntent(R.id.widget_next, pendingBroadcast(context, ACTION_NEXT, 3))
                    setOnClickPendingIntent(R.id.widget_device, pendingBroadcast(context, ACTION_SWITCH_DEVICE, 4))
                }
                for (id in ids) {
                    manager.updateAppWidget(id, views)
                }
            }

            val coverId = track?.coverArtId
            if (coverId.isNullOrBlank()) {
                cachedCoverId = null
                cachedBitmap = null
                render(null)
            } else if (coverId == cachedCoverId && cachedBitmap != null) {
                render(cachedBitmap)
            } else {
                render(cachedBitmap)
                bgScope.launch {
                    val bytes = container.api.fetchCoverBytes(container.config.value, coverId, 240)
                    if (bytes != null && bytes.isNotEmpty()) {
                        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        if (decoded != null) {
                            // Keep widget bitmap compact for RemoteViews IPC limits.
                            val scaled = Bitmap.createScaledBitmap(decoded, 180, 180, true)
                            if (scaled !== decoded) decoded.recycle()
                            val out = ByteArrayOutputStream()
                            scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
                            cachedCoverId = coverId
                            cachedBitmap = scaled
                            render(scaled)
                        }
                    }
                }
            }
        }
    }
}
