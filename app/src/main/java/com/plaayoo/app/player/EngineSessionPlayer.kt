package com.plaayoo.app.player

import android.os.Looper
import androidx.annotation.OptIn
import androidx.compose.runtime.snapshotFlow
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Presents whichever engine is active (ExoPlayer or VLC) as a Media3 [Player], so one media
 * session drives the notification, lock screen, Bluetooth and headset buttons for both.
 */
@OptIn(UnstableApi::class, kotlinx.coroutines.FlowPreview::class)
class EngineSessionPlayer(private val controller: PlayerController) : SimpleBasePlayer(Looper.getMainLooper()) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    init {
        scope.launch {
            snapshotFlow { Triple(controller.engine, controller.item, controller.playlist) }.collectLatest { (e, _, _) ->
                invalidateState()
                // Only what the notification/lock screen shows; buffering flickers and track
                // changes would otherwise re-post the notification many times a second.
                e?.state
                    ?.map { s -> listOf(s.playWhenReady, s.ended, s.durationMs <= 0, s.durationMs, s.speed) }
                    ?.distinctUntilChanged()
                    ?.debounce(150)
                    ?.collect { invalidateState() }
            }
        }
    }

    override fun getState(): State {
        val e = controller.engine
        val st = e?.state?.value
        val list = controller.playlist
        val items = list.mapIndexed { i, p ->
            val isCurrent = i == controller.index
            MediaItemData.Builder("${i}:${p.uri}")
                .setMediaItem(
                    MediaItem.Builder()
                        .setUri(p.uri)
                        .setMediaId(p.uri.toString())
                        .setMediaMetadata(
                            MediaMetadata.Builder()
                                .setTitle(p.title.substringBeforeLast('.'))
                                .setArtist("plaayoo")
                                .build()
                        )
                        .build()
                )
                .setDurationUs(if (isCurrent && st != null && st.durationMs > 0) st.durationMs * 1000 else C.TIME_UNSET)
                .setIsSeekable(true)
                .build()
        }
        val commands = Player.Commands.Builder().addAll(
            COMMAND_PLAY_PAUSE, COMMAND_STOP, COMMAND_RELEASE,
            COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, COMMAND_SEEK_BACK, COMMAND_SEEK_FORWARD,
            COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_PREVIOUS, COMMAND_SEEK_TO_MEDIA_ITEM,
            COMMAND_GET_CURRENT_MEDIA_ITEM, COMMAND_GET_TIMELINE, COMMAND_GET_METADATA,
            COMMAND_SET_SPEED_AND_PITCH,
        ).build()
        val builder = State.Builder()
            .setAvailableCommands(commands)
            .setPlaylist(items)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
        if (items.isEmpty() || st == null || e == null) {
            return builder.setPlaybackState(STATE_IDLE).setPlayWhenReady(false, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST).build()
        }
        // Brief rebuffers aren't shown: they'd only make the notification flicker.
        val playbackState = when {
            st.ended -> STATE_ENDED
            st.durationMs <= 0 -> STATE_BUFFERING
            else -> STATE_READY
        }
        return builder
            .setCurrentMediaItemIndex(controller.index.coerceIn(0, items.lastIndex))
            .setPlayWhenReady(st.playWhenReady, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackState(playbackState)
            .setPlaybackParameters(PlaybackParameters(st.speed))
            .setContentPositionMs { controller.engine?.currentPosition() ?: 0L }
            .build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        controller.engine?.let { if (playWhenReady) it.play() else it.pause() }
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        when {
            seekCommand == COMMAND_SEEK_TO_NEXT || seekCommand == COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> controller.next()
            seekCommand == COMMAND_SEEK_TO_PREVIOUS || seekCommand == COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> controller.prev()
            mediaItemIndex != controller.index && mediaItemIndex in controller.playlist.indices -> controller.playIndex(mediaItemIndex)
            else -> controller.engine?.seekTo(positionMs.coerceAtLeast(0), exact = true)
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        controller.engine?.pause()
        controller.saveProgress(grabFrame = true)
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlaybackParameters(playbackParameters: PlaybackParameters): ListenableFuture<*> {
        controller.setSpeed(playbackParameters.speed)
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> {
        scope.cancel()
        return Futures.immediateVoidFuture()
    }
}
