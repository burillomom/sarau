package app.sarau.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.sarau.connect.ConnectClient
import app.sarau.connect.ConnectionState
import app.sarau.data.AccentTint
import app.sarau.data.SarauApi
import app.sarau.data.SarauConfig
import app.sarau.data.SarauConfigStore
import app.sarau.data.SarauOfflineStore
import app.sarau.model.ClientCommand
import app.sarau.model.ClientMessage
import app.sarau.model.DeviceDirective
import app.sarau.model.DeviceInfo
import app.sarau.model.PartyStatus
import app.sarau.model.PlaybackStatus
import app.sarau.model.Playlist
import app.sarau.model.RepeatMode
import app.sarau.model.ServerMessage
import app.sarau.model.SessionSnapshot
import app.sarau.model.SleepTimer
import app.sarau.model.Track
import app.sarau.model.WeatherCurrentResponse
import app.sarau.ui.theme.DynamicTintExtractor
import app.sarau.widget.SarauWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class SarauAppContainer(context: Context) {
    private val appContext = context.applicationContext
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val configStore = SarauConfigStore(appContext)
    val api = SarauApi()
    val offlineStore = SarauOfflineStore(appContext, api)
    val connect = ConnectClient(api, scope)

    private val _config = MutableStateFlow(configStore.load())
    val config: StateFlow<SarauConfig> = _config

    val connection: StateFlow<ConnectionState> = connect.state

    private val _snapshot = MutableStateFlow<SessionSnapshot?>(null)
    val snapshot: StateFlow<SessionSnapshot?> = _snapshot

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs

    private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
    val playlists: StateFlow<List<Playlist>> = _playlists

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage

    private val _dynamicAccent = MutableStateFlow<Color?>(null)
    val dynamicAccent: StateFlow<Color?> = _dynamicAccent

    private val _currentTrackStarred = MutableStateFlow(false)
    val currentTrackStarred: StateFlow<Boolean> = _currentTrackStarred

    val spectrumProcessor = SpectrumAudioProcessor()
    val spectrum: StateFlow<FloatArray> = spectrumProcessor.spectrum

    private val _weather = MutableStateFlow<WeatherCurrentResponse?>(null)
    val weather: StateFlow<WeatherCurrentResponse?> = _weather
    private var lastWeatherFetchMs = 0L

    private val _partyStatus = MutableStateFlow<PartyStatus?>(null)
    val partyStatus: StateFlow<PartyStatus?> = _partyStatus

    private val _remoteVolumeHud = MutableStateFlow<Pair<String, Int>?>(null)
    val remoteVolumeHud: StateFlow<Pair<String, Int>?> = _remoteVolumeHud.asStateFlow()
    private var remoteVolumeHudJob: Job? = null

    private var player: Player? = null
    private var mediaController: MediaController? = null
    private var pendingDirective: DeviceDirective? = null
    private var activeTrack: Track? = null
    private var gaplessNextTrackId: String? = null
    private var lastWidgetKey: String? = null
    private var localQueue: List<Track> = emptyList()
    private var localIndex: Int = 0
    private var lastExtractedCoverId: String? = null
    private var scrobbledTrackId: String? = null
    private var nowPlayingTrackId: String? = null
    private var started = false

    fun start() {
        if (started) return
        started = true

        // Bind Media3 session controller so PlaybackService stays alive in background.
        val token = SessionToken(appContext, ComponentName(appContext, SarauPlaybackService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        future.addListener({
            runCatching {
                mediaController = future.get()
                if (player == null) {
                    player = mediaController
                    replayPendingDirective()
                }
            }
        }, ContextCompat.getMainExecutor(appContext))

        scope.launch {
            connect.messages.collect(::handleServerMessage)
        }

        scope.launch {
            connect.state.collect { state ->
                if (state == ConnectionState.CONNECTED) {
                    refreshPlaylists()
                    refreshWeather(force = false)
                }
            }
        }

        scope.launch {
            while (isActive) {
                delay(15 * 60 * 1000L)
                if (connect.state.value == ConnectionState.CONNECTED) {
                    refreshWeather(force = false)
                }
            }
        }

        // Smooth local position extrapolation + 1s progress heartbeat from active device.
        scope.launch {
            var tickCount = 0
            while (isActive) {
                delay(250)
                val snap = _snapshot.value ?: continue
                if (snap.status != PlaybackStatus.PLAYING) continue

                val isMe = isThisDeviceActive()
                val p = player
                if (isMe && p != null && p.currentPosition > 0) {
                    _positionMs.value = p.currentPosition
                } else {
                    val elapsed = (System.currentTimeMillis() - snap.updatedAtMs).coerceAtLeast(0L)
                    val track = currentTrack(snap)
                    val maxDur = track?.durationMs?.takeIf { it > 0 } ?: Long.MAX_VALUE
                    _positionMs.value = (snap.positionMs + elapsed).coerceAtMost(maxDur)
                }

                tickCount += 1
                if (tickCount >= 4 && isMe && activeTrack != null && p != null && p.isPlaying) {
                    tickCount = 0
                    val track = activeTrack!!
                    val pos = p.currentPosition.coerceAtLeast(0L)
                    connect.send(ClientMessage.Progress(track.id, pos))

                    val dur = track.durationMs.takeIf { it > 0 } ?: p.duration.coerceAtLeast(0L)
                    val threshold = minOf(dur / 2, 240_000L)
                    if (dur > 10_000L && pos >= threshold && scrobbledTrackId != track.id) {
                        scrobbledTrackId = track.id
                        scope.launch { api.scrobble(_config.value, track.id, submission = true) }
                    }
                }
            }
        }

        connect.start(_config.value)
    }

    fun attachPlayer(exoPlayer: Player) {
        player = exoPlayer
        replayPendingDirective()
    }

    fun detachPlayer() {
        player = mediaController
    }

    fun reportPlaybackError(message: String) {
        _errorMessage.value = message
    }

    private fun replayPendingDirective() {
        val pending = pendingDirective ?: return
        pendingDirective = null
        applyDirective(pending)
    }

    fun isThisDeviceActive(): Boolean =
        _snapshot.value?.activeDeviceId == _config.value.deviceId

    fun currentTrack(snap: SessionSnapshot? = _snapshot.value): Track? {
        val s = snap ?: return null
        val idx = s.currentIndex ?: return null
        return s.queue.getOrNull(idx)
    }

    fun updateConfig(next: SarauConfig) {
        val saved = configStore.save(next)
        _config.value = saved
        _snapshot.value = null
        _positionMs.value = 0L
        connect.start(saved)
    }

    fun setTint(tint: AccentTint) {
        val saved = configStore.save(_config.value.copy(tint = tint))
        _config.value = saved
    }

    fun setShowMomentCard(enabled: Boolean) {
        val saved = configStore.save(_config.value.copy(showMomentCard = enabled))
        _config.value = saved
    }

    fun setAutoCacheSettings(enabled: Boolean, maxGb: Int) {
        val saved = configStore.save(
            _config.value.copy(autoCacheEnabled = enabled, maxCacheGb = maxGb.coerceIn(1, 20)),
        )
        _config.value = saved
    }

    fun refreshPartyStatus() {
        scope.launch {
            runCatching { api.getPartyStatus(_config.value) }
                .onSuccess { _partyStatus.value = it }
        }
    }

    fun setPartyStatus(status: PartyStatus?) {
        _partyStatus.value = status
    }

    fun toggleRadio() {
        val curr = _snapshot.value?.radioEnabled ?: false
        sendCommand(ClientCommand.SetRadio(!curr))
    }

    fun setSleepTimer(timer: SleepTimer?) {
        sendCommand(ClientCommand.SetSleepTimer(timer))
    }

    fun refreshWeather(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastWeatherFetchMs < 15 * 60 * 1000L && _weather.value != null) {
            return
        }
        scope.launch {
            runCatching { api.getCurrentWeather(_config.value) }
                .onSuccess {
                    lastWeatherFetchMs = System.currentTimeMillis()
                    _weather.value = it
                }
        }
    }

    fun clearError() {
        _errorMessage.value = null
    }

    fun refreshPlaylists() {
        scope.launch {
            runCatching { api.getPlaylists(_config.value) }
                .onSuccess { _playlists.value = it }
        }
    }

    fun sendCommand(command: ClientCommand) {
        val ok = connect.send(ClientMessage.Command(command))
        if (!ok) {
            _errorMessage.value = "Sem conexão com o Hub."
        }
    }

    fun buildTrackMediaItem(track: Track, cfg: SarauConfig = _config.value): MediaItem {
        val artworkUri = SarauArtworkProvider.uriFor(track.coverArtId, 512)
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setAlbumArtist(track.artist)
            .setTrackNumber(track.trackNumber)
            .setArtworkUri(artworkUri)
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .build()
        val localFile = offlineStore.localFileFor(track.id)
        val uri = if (localFile != null) Uri.fromFile(localFile) else Uri.parse(api.streamUrl(cfg, track.id))
        return MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(uri)
            .setMediaMetadata(metadata)
            .build()
    }

    /**
     * Pre-queues the upcoming track into ExoPlayer for true zero-gap lossless FLAC playback.
     */
    private fun syncGaplessNextTrack(snap: SessionSnapshot? = _snapshot.value) {
        val p = player ?: return
        if (!isThisDeviceActive()) return
        val s = snap ?: return
        if (s.queue.isEmpty() || s.currentIndex == null) return
        val curr = activeTrack ?: currentTrack(s) ?: return
        if (p.mediaItemCount == 0) return

        val idx = s.currentIndex
        val nextTrack: Track? = when {
            s.repeat == RepeatMode.ONE -> null
            idx + 1 < s.queue.size -> s.queue[idx + 1]
            s.repeat == RepeatMode.ALL && s.queue.size > 1 -> s.queue[0]
            else -> null
        }

        if (nextTrack == null || nextTrack.id == curr.id) {
            if (p.mediaItemCount > 1) {
                p.removeMediaItems(p.currentMediaItemIndex + 1, p.mediaItemCount)
            }
            gaplessNextTrackId = null
            return
        }

        val nextIdxInPlayer = p.currentMediaItemIndex + 1
        if (nextIdxInPlayer < p.mediaItemCount && p.getMediaItemAt(nextIdxInPlayer).mediaId == nextTrack.id) {
            gaplessNextTrackId = nextTrack.id
            return
        }

        if (nextIdxInPlayer < p.mediaItemCount) {
            p.removeMediaItems(nextIdxInPlayer, p.mediaItemCount)
        }
        p.addMediaItem(buildTrackMediaItem(nextTrack, _config.value))
        gaplessNextTrackId = nextTrack.id
    }

    fun handleGaplessAutoTransition(newMediaId: String) {
        if (!isThisDeviceActive()) return
        val snap = _snapshot.value ?: return
        val nextTrack = snap.queue.firstOrNull { it.id == newMediaId } ?: return
        if (activeTrack?.id == newMediaId) return

        Log.i("SarauPlayer", "gapless auto-transition -> ${nextTrack.title} ($newMediaId)")
        val p = player
        if (p != null && p.currentMediaItemIndex > 0) {
            p.removeMediaItems(0, p.currentMediaItemIndex)
        }
        activeTrack = nextTrack
        _currentTrackStarred.value = nextTrack.starred
        scrobbledTrackId = null
        nowPlayingTrackId = newMediaId
        maybeExtractDynamicAccent(nextTrack.coverArtId)
        scope.launch { api.scrobble(_config.value, newMediaId, submission = false) }
        sendCommand(ClientCommand.Next(autoAdvance = true))
        notifyWidgetIfChanged(snap)
    }

    private fun notifyWidgetIfChanged(snap: SessionSnapshot) {
        val track = currentTrack(snap)
        val key = "${track?.id}|${snap.status}|${snap.activeDeviceId}|${snap.devices.size}"
        if (key != lastWidgetKey) {
            lastWidgetKey = key
            SarauWidgetProvider.refreshAll(appContext)
        }
    }

    fun playTracks(tracks: List<Track>, startIndex: Int) {
        if (tracks.isEmpty()) return
        val target = _snapshot.value?.activeDeviceId ?: _config.value.deviceId
        sendCommand(ClientCommand.SetQueueAndPlay(tracks, startIndex, target))
    }

    fun playTracksOnThisDevice(
        tracks: List<Track>,
        startIndex: Int,
        disableShuffle: Boolean = false,
        preloadedInPlayer: Boolean = false,
    ) {
        if (tracks.isEmpty()) return
        val idx = startIndex.coerceIn(0, tracks.lastIndex)
        val targetTrack = tracks[idx]
        localQueue = tracks
        localIndex = idx

        if (preloadedInPlayer) {
            activeTrack = targetTrack
            _currentTrackStarred.value = targetTrack.starred
            scrobbledTrackId = null
            nowPlayingTrackId = null
            maybeExtractDynamicAccent(targetTrack.coverArtId)
            if (connect.state.value == ConnectionState.CONNECTED) {
                scope.launch { api.scrobble(_config.value, targetTrack.id, submission = false) }
            }
        }

        if (disableShuffle) {
            connect.send(ClientMessage.Command(ClientCommand.SetShuffle(false)))
        }
        val sent = connect.send(
            ClientMessage.Command(
                ClientCommand.SetQueueAndPlay(tracks, idx, _config.value.deviceId),
            ),
        )
        if (!sent && !preloadedInPlayer) {
            applyDirective(
                DeviceDirective.Activate(
                    track = targetTrack,
                    positionMs = 0L,
                    playing = true,
                    volume = _snapshot.value?.volume ?: 80,
                ),
            )
        }
    }

    fun playOrHandoffHere() {
        val snap = _snapshot.value
        val hasQueueTrack = snap?.currentIndex != null
        if (connect.state.value == ConnectionState.CONNECTED && hasQueueTrack) {
            if (!isThisDeviceActive()) {
                connect.send(ClientMessage.Command(ClientCommand.Handoff(_config.value.deviceId)))
            }
            connect.send(ClientMessage.Command(ClientCommand.Play))
            return
        }
        val p = player
        if (p != null && p.mediaItemCount > 0) {
            p.playWhenReady = true
            p.play()
        }
    }

    fun pausePlayback() {
        if (isThisDeviceActive()) {
            player?.let { p ->
                p.playWhenReady = false
                p.pause()
            }
        }
        if (connect.state.value == ConnectionState.CONNECTED) {
            connect.send(ClientMessage.Command(ClientCommand.Pause))
        }
    }

    fun handleTrackEnded() {
        if (isThisDeviceActive() && connect.state.value == ConnectionState.CONNECTED) {
            sendCommand(ClientCommand.Next(autoAdvance = true))
        } else if (localQueue.isNotEmpty() && localIndex + 1 < localQueue.size) {
            localIndex += 1
            val next = localQueue[localIndex]
            applyDirective(
                DeviceDirective.Activate(
                    track = next,
                    positionMs = 0L,
                    playing = true,
                    volume = _snapshot.value?.volume ?: 80,
                ),
            )
        }
    }

    fun toggleFavoriteCurrentTrack() {
        val track = activeTrack ?: currentTrack() ?: return
        val next = !_currentTrackStarred.value
        _currentTrackStarred.value = next
        scope.launch {
            runCatching { api.setStarred(_config.value, track.id, next) }
                .onFailure { _currentTrackStarred.value = !next }
        }
    }

    fun togglePlayPause() = sendCommand(ClientCommand.TogglePlayPause)
    fun nextTrack() = sendCommand(ClientCommand.Next(autoAdvance = false))
    fun previousTrack() = sendCommand(ClientCommand.Previous)

    fun seekTo(positionMs: Long) {
        _positionMs.value = positionMs.coerceAtLeast(0L)
        sendCommand(ClientCommand.Seek(positionMs.coerceAtLeast(0L)))
    }

    fun setVolume(volume: Int) {
        val clamped = volume.coerceIn(0, 100)
        _snapshot.value = _snapshot.value?.copy(volume = clamped)
        sendCommand(ClientCommand.SetVolume(clamped))
    }

    fun activeRemoteVolumeDevice(): DeviceInfo? {
        val snap = _snapshot.value ?: return null
        val myId = _config.value.deviceId
        val activeId = snap.activeDeviceId ?: return null
        if (activeId == myId) return null
        return snap.devices.firstOrNull { it.id == activeId && it.capabilities.canControlVolume }
    }

    fun stepRemoteVolume(delta: Int): Boolean {
        val remote = activeRemoteVolumeDevice() ?: return false
        val base = _remoteVolumeHud.value?.second ?: (_snapshot.value?.volume ?: 80)
        val next = (base + delta).coerceIn(0, 100)
        setVolume(next)
        showRemoteVolumeHud(remote.name, next)
        return true
    }

    fun showRemoteVolumeHud(deviceName: String, volume: Int) {
        _remoteVolumeHud.value = deviceName to volume.coerceIn(0, 100)
        remoteVolumeHudJob?.cancel()
        remoteVolumeHudJob = scope.launch {
            delay(1_800)
            _remoteVolumeHud.value = null
        }
    }

    fun cycleRepeat() {
        val next = when (_snapshot.value?.repeat ?: RepeatMode.OFF) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        sendCommand(ClientCommand.SetRepeat(next))
    }

    fun toggleShuffle() {
        val curr = _snapshot.value?.shuffle ?: false
        sendCommand(ClientCommand.SetShuffle(!curr))
    }

    fun handoffTo(deviceId: String) {
        sendCommand(ClientCommand.Handoff(deviceId))
    }

    fun handoffHere() {
        sendCommand(ClientCommand.Handoff(_config.value.deviceId))
    }

    private fun handleServerMessage(msg: ServerMessage) {
        when (msg) {
            is ServerMessage.Welcome -> {
                applySnapshot(msg.snapshot, force = true)
                val track = currentTrack(msg.snapshot)
                if (
                    msg.snapshot.activeDeviceId == _config.value.deviceId &&
                    msg.snapshot.status == PlaybackStatus.PLAYING &&
                    track != null &&
                    activeTrack?.id != track.id
                ) {
                    applyDirective(
                        DeviceDirective.Activate(
                            track = track,
                            positionMs = _positionMs.value,
                            playing = true,
                            volume = msg.snapshot.volume,
                        )
                    )
                }
            }
            is ServerMessage.State -> applySnapshot(msg.snapshot, force = false)
            is ServerMessage.Directive -> applyDirective(msg.directive)
            is ServerMessage.Error -> _errorMessage.value = msg.message
            is ServerMessage.Pong -> Unit
        }
    }

    private fun applySnapshot(snap: SessionSnapshot, force: Boolean) {
        val prev = _snapshot.value
        if (!force && prev != null && snap.revision < prev.revision) return
        _snapshot.value = snap
        val elapsed = if (snap.status == PlaybackStatus.PLAYING) {
            (System.currentTimeMillis() - snap.updatedAtMs).coerceAtLeast(0L)
        } else {
            0L
        }
        val track = currentTrack(snap)
        if (snap.queue.isNotEmpty()) {
            localQueue = snap.queue
            localIndex = (snap.currentIndex ?: 0).coerceIn(0, snap.queue.lastIndex)
        }
        _currentTrackStarred.value = track?.starred ?: activeTrack?.starred ?: false
        val maxDur = track?.durationMs?.takeIf { it > 0 } ?: Long.MAX_VALUE
        _positionMs.value = (snap.positionMs + elapsed).coerceAtMost(maxDur)
        maybeExtractDynamicAccent(track?.coverArtId)
        if (isThisDeviceActive()) {
            syncGaplessNextTrack(snap)
        }
        offlineStore.prefetchQueueAhead(_config.value, snap)
        notifyWidgetIfChanged(snap)
    }

    private fun maybeExtractDynamicAccent(coverId: String?) {
        if (coverId == lastExtractedCoverId) return
        lastExtractedCoverId = coverId
        if (coverId.isNullOrBlank()) {
            _dynamicAccent.value = null
            return
        }
        val url = api.coverUrl(_config.value, coverId, 160) ?: return
        scope.launch {
            val extracted = DynamicTintExtractor.extractAccent(appContext, url)
            if (lastExtractedCoverId == coverId) {
                _dynamicAccent.value = extracted
            }
        }
    }

    private fun applyDirective(directive: DeviceDirective) {
        scope.launch(Dispatchers.Main.immediate) {
            val p = player
            if (p == null) {
                Log.i("SarauPlayer", "player not ready yet; queueing directive $directive")
                pendingDirective = directive
                return@launch
            }
            val cfg = _config.value

            when (directive) {
                is DeviceDirective.Activate -> {
                    Log.i("SarauPlayer", "activate track=${directive.track.id} pos=${directive.positionMs} playing=${directive.playing}")
                    val sameTrack = activeTrack?.id == directive.track.id
                    activeTrack = directive.track
                    _currentTrackStarred.value = directive.track.starred
                    p.volume = (directive.volume / 100f).coerceIn(0f, 1f)

                    if (!sameTrack) {
                        scrobbledTrackId = null
                        nowPlayingTrackId = null
                        gaplessNextTrackId = null
                        p.setMediaItem(buildTrackMediaItem(directive.track, cfg), directive.positionMs)
                        p.prepare()
                        syncGaplessNextTrack()
                    } else if (kotlin.math.abs(p.currentPosition - directive.positionMs) > 1500L) {
                        p.seekTo(directive.positionMs)
                    }

                    p.playWhenReady = directive.playing
                    if (directive.playing) {
                        p.play()
                    } else {
                        p.pause()
                    }
                    if (directive.playing && nowPlayingTrackId != directive.track.id) {
                        nowPlayingTrackId = directive.track.id
                        scope.launch { api.scrobble(cfg, directive.track.id, submission = false) }
                    }
                    maybeExtractDynamicAccent(directive.track.coverArtId)
                }

                is DeviceDirective.Deactivate -> {
                    p.playWhenReady = false
                    p.pause()
                }

                is DeviceDirective.Play -> {
                    if (kotlin.math.abs(p.currentPosition - directive.positionMs) > 1500L) {
                        p.seekTo(directive.positionMs)
                    }
                    p.playWhenReady = true
                    p.play()
                }

                is DeviceDirective.Pause -> {
                    p.playWhenReady = false
                    p.pause()
                    if (kotlin.math.abs(p.currentPosition - directive.positionMs) > 1500L) {
                        p.seekTo(directive.positionMs)
                    }
                }

                is DeviceDirective.Seek -> {
                    p.seekTo(directive.positionMs)
                }

                is DeviceDirective.SetVolume -> {
                    p.volume = (directive.volume / 100f).coerceIn(0f, 1f)
                }
            }
        }
    }
}
