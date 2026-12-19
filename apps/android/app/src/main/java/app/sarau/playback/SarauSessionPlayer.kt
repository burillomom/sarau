package app.sarau.playback

import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import app.sarau.model.ClientCommand
import app.sarau.model.RepeatMode
import java.util.concurrent.CopyOnWriteArraySet

/**
 * ForwardingPlayer exposed exclusively to MediaLibrarySession (Android Auto,
 * Bluetooth/steering-wheel controls, lock screen).
 *
 * Raw ExoPlayer remains attached directly to [SarauAppContainer] so local
 * playback directives never recurse back through this wrapper.
 */
@OptIn(UnstableApi::class)
class SarauSessionPlayer(
    exo: ExoPlayer,
    private val container: SarauAppContainer,
) : ForwardingPlayer(exo) {
    private val sessionListeners = CopyOnWriteArraySet<Player.Listener>()
    private var lastShuffle: Boolean = container.snapshot.value?.shuffle ?: false
    private var lastRepeat: RepeatMode = container.snapshot.value?.repeat ?: RepeatMode.OFF

    override fun addListener(listener: Player.Listener) {
        sessionListeners.add(listener)
        super.addListener(listener)
    }

    override fun removeListener(listener: Player.Listener) {
        sessionListeners.remove(listener)
        super.removeListener(listener)
    }

    override fun getAvailableCommands(): Player.Commands =
        super.getAvailableCommands()
            .buildUpon()
            .addAll(
                Player.COMMAND_PLAY_PAUSE,
                Player.COMMAND_STOP,
                Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                Player.COMMAND_SEEK_BACK,
                Player.COMMAND_SEEK_FORWARD,
                Player.COMMAND_SET_SHUFFLE_MODE,
                Player.COMMAND_SET_REPEAT_MODE,
                Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                Player.COMMAND_GET_METADATA,
                Player.COMMAND_SET_MEDIA_ITEM,
                Player.COMMAND_CHANGE_MEDIA_ITEMS,
            )
            .build()

    override fun isCommandAvailable(command: Int): Boolean =
        availableCommands.contains(command)

    override fun hasNextMediaItem(): Boolean =
        (container.snapshot.value?.queue?.isNotEmpty() == true) || super.hasNextMediaItem()

    override fun hasPreviousMediaItem(): Boolean =
        (container.snapshot.value?.queue?.isNotEmpty() == true) || super.hasPreviousMediaItem()

    override fun play() {
        container.playOrHandoffHere()
    }

    override fun pause() {
        container.pausePlayback()
    }

    override fun setPlayWhenReady(playWhenReady: Boolean) {
        if (playWhenReady) {
            container.playOrHandoffHere()
        } else {
            container.pausePlayback()
        }
    }

    override fun seekToNext() {
        container.nextTrack()
    }

    override fun seekToNextMediaItem() {
        container.nextTrack()
    }

    override fun seekToPrevious() {
        container.previousTrack()
    }

    override fun seekToPreviousMediaItem() {
        container.previousTrack()
    }

    override fun seekTo(positionMs: Long) {
        val target = positionMs.coerceAtLeast(0L)
        if (container.isThisDeviceActive()) {
            super.seekTo(target)
        }
        container.seekTo(target)
    }

    override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
        seekTo(positionMs)
    }

    override fun seekForward() {
        val maxDur = duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        seekTo((currentPosition + 15_000L).coerceAtMost(maxDur))
    }

    override fun seekBack() {
        seekTo((currentPosition - 15_000L).coerceAtLeast(0L))
    }

    override fun getShuffleModeEnabled(): Boolean =
        container.snapshot.value?.shuffle ?: false

    override fun setShuffleModeEnabled(shuffleModeEnabled: Boolean) {
        container.sendCommand(ClientCommand.SetShuffle(shuffleModeEnabled))
    }

    override fun getRepeatMode(): Int = when (container.snapshot.value?.repeat ?: RepeatMode.OFF) {
        RepeatMode.OFF -> Player.REPEAT_MODE_OFF
        RepeatMode.ALL -> Player.REPEAT_MODE_ALL
        RepeatMode.ONE -> Player.REPEAT_MODE_ONE
    }

    override fun setRepeatMode(repeatMode: Int) {
        val target = when (repeatMode) {
            Player.REPEAT_MODE_ONE -> RepeatMode.ONE
            Player.REPEAT_MODE_ALL -> RepeatMode.ALL
            else -> RepeatMode.OFF
        }
        container.sendCommand(ClientCommand.SetRepeat(target))
    }

    fun notifySessionStateChanged(shuffle: Boolean, repeat: RepeatMode) {
        val shuffleChanged = shuffle != lastShuffle
        val repeatChanged = repeat != lastRepeat
        if (!shuffleChanged && !repeatChanged) return

        lastShuffle = shuffle
        lastRepeat = repeat
        val mappedRepeat = when (repeat) {
            RepeatMode.OFF -> Player.REPEAT_MODE_OFF
            RepeatMode.ALL -> Player.REPEAT_MODE_ALL
            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
        }
        val commands = availableCommands
        for (listener in sessionListeners) {
            if (shuffleChanged) listener.onShuffleModeEnabledChanged(shuffle)
            if (repeatChanged) listener.onRepeatModeChanged(mappedRepeat)
            listener.onAvailableCommandsChanged(commands)
        }
    }
}
