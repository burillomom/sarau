package app.sarau.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import app.sarau.MainActivity
import app.sarau.SarauApplication
import app.sarau.model.RepeatMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class SarauPlaybackService : MediaLibraryService() {
    private var mediaSession: MediaLibrarySession? = null
    private var player: ExoPlayer? = null
    private var sessionPlayer: SarauSessionPlayer? = null
    private var libraryCallback: SarauMediaLibraryCallback? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val container = (application as SarauApplication).container

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(30_000)

        val dataSourceFactory = DefaultDataSource.Factory(this, httpFactory)

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setAudioProcessors(arrayOf(container.spectrumProcessor))
                    .build()
            }
        }

        val exo = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        exo.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && mediaItem != null) {
                    container.handleGaplessAutoTransition(mediaItem.mediaId)
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    container.handleTrackEnded()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.e("SarauPlayer", "ExoPlayer error (${error.errorCodeName}): ${error.message}", error)
                container.reportPlaybackError(
                    "Erro ao tocar áudio (${error.errorCodeName}).",
                )
            }
        })

        val wrapped = SarauSessionPlayer(exo, container)
        val callback = SarauMediaLibraryCallback(this, container)
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val initialSnap = container.snapshot.value
        val session = MediaLibrarySession.Builder(this, wrapped, callback)
            .setSessionActivity(sessionActivity)
            .setCustomLayout(
                callback.buildCustomLayout(
                    starred = container.currentTrackStarred.value,
                    shuffle = initialSnap?.shuffle ?: false,
                    repeat = initialSnap?.repeat ?: RepeatMode.OFF,
                ),
            )
            .build()

        player = exo
        sessionPlayer = wrapped
        libraryCallback = callback
        mediaSession = session

        // Attach raw ExoPlayer to container so directives never recurse through SarauSessionPlayer.
        container.attachPlayer(exo)

        serviceScope.launch {
            var lastLayout: Triple<Boolean, Boolean, RepeatMode>? = null
            combine(container.snapshot, container.currentTrackStarred) { snap, starred ->
                Triple(
                    starred,
                    snap?.shuffle ?: false,
                    snap?.repeat ?: RepeatMode.OFF,
                )
            }.collect { state ->
                val (starred, shuffle, repeat) = state
                wrapped.notifySessionStateChanged(shuffle, repeat)
                if (state != lastLayout) {
                    lastLayout = state
                    session.setCustomLayout(callback.buildCustomLayout(starred, shuffle, repeat))
                }
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val exo = player
        if (exo == null || !exo.playWhenReady || exo.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        libraryCallback?.release()
        libraryCallback = null
        val container = (application as SarauApplication).container
        container.detachPlayer()
        mediaSession?.run {
            release()
            mediaSession = null
        }
        player?.release()
        player = null
        sessionPlayer = null
        super.onDestroy()
    }
}
