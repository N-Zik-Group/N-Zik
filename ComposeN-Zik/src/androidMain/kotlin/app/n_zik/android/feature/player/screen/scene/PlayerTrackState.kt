package app.n_zik.android.feature.player.screen.scene

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi

import app.n_zik.android.feature.player.components.background.PlayerM3EOccurrences
import app.n_zik.android.playback.controls.DisposableListener
import app.n_zik.android.playback.controls.mediaItems
import app.n_zik.android.playback.controls.playbackStateState
import app.n_zik.android.playback.controls.positionAndDurationState
import app.n_zik.android.playback.controls.shouldBePlaying

internal class PlayerTrackState(
    val mediaItemState: MutableState<MediaItem?>,
    val shouldBePlayingState: MutableState<Boolean>,
    val isActuallyPlayingState: MutableState<Boolean>,
)

@UnstableApi
@Composable
internal fun rememberPlayerTrackState(
    player: Player,
    playerUpdateTrigger: Int,
): PlayerTrackState {
    val nullableMediaItemState = remember {
        mutableStateOf(player.currentMediaItem, neverEqualPolicy())
    }
    remember(playerUpdateTrigger) {
        nullableMediaItemState.value = player.currentMediaItem
        true
    }
    val shouldBePlayingState = remember(playerUpdateTrigger) {
        mutableStateOf(player.shouldBePlaying)
    }
    val isActuallyPlayingState = remember(playerUpdateTrigger) {
        mutableStateOf(player.isPlaying)
    }
    return PlayerTrackState(nullableMediaItemState, shouldBePlayingState, isActuallyPlayingState)
}

internal class PlayerQueueObservation(
    val mediaItemsState: MutableState<List<MediaItem>>,
    val timelineState: MutableState<Timeline>,
    val errorState: MutableState<PlaybackException?>,
    val m3eOccurrences: PlayerM3EOccurrences,
)

@UnstableApi
@Composable
internal fun observePlayerQueue(
    player: Player,
    playerUpdateTrigger: Int,
    track: PlayerTrackState,
): PlayerQueueObservation {
    var nullableMediaItem by track.mediaItemState
    var shouldBePlaying by track.shouldBePlayingState
    var isActuallyPlaying by track.isActuallyPlayingState

    val mediaItemsState = remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    remember(playerUpdateTrigger) {
        mediaItemsState.value = if (player.currentTimeline.windowCount > 0) {
            val items = mutableListOf<MediaItem>()
            for (i in 0 until player.currentTimeline.windowCount) {
                items.add(player.getMediaItemAt(i))
            }
            items
        } else {
            emptyList()
        }
        true
    }
    var mediaItems by mediaItemsState
    val queueTimelineState = remember(playerUpdateTrigger) {
        mutableStateOf(player.currentTimeline, referentialEqualityPolicy())
    }
    val playerErrorState = remember(playerUpdateTrigger) {
        mutableStateOf<PlaybackException?>(player.playerError)
    }
    var queueTimeline by queueTimelineState
    var playerError by playerErrorState
    val m3eOccurrences = remember(player, playerUpdateTrigger) { PlayerM3EOccurrences() }

    player.DisposableListener(playerUpdateTrigger) {
        object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                isActuallyPlaying = isPlaying
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                m3eOccurrences.advance()
                nullableMediaItem = mediaItem
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                shouldBePlaying = playerError == null && player.shouldBePlaying
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                playerError = player.playerError
                shouldBePlaying = playerError == null && player.shouldBePlaying
            }
            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                mediaItems = timeline.mediaItems
                queueTimeline = timeline
                val current = player.currentMediaItem
                if (current != null && current !== nullableMediaItem && current.mediaId == nullableMediaItem?.mediaId) {
                    nullableMediaItem = current
                }
            }
            override fun onPlayerError(playbackException: PlaybackException) {
                playerError = playbackException
            }
        }
    }

    return PlayerQueueObservation(mediaItemsState, queueTimelineState, playerErrorState, m3eOccurrences)
}

internal class PlayerTransportState(
    val positionAndDuration: State<Pair<Long, Long>>,
    val playbackState: State<Int>,
    val duration: State<Long>,
) {
    val isBuffering: Boolean get() = playbackState.value == Player.STATE_BUFFERING
}

@UnstableApi
@Composable
internal fun rememberPlayerTransportState(
    player: Player,
    playerUpdateTrigger: Int,
): PlayerTransportState {
    // Issue #881 (gh-881), Phase 3.3: polling stays active because a mismatched visibility gate froze the bar.

    // See positionAndDurationState KDoc in PlayerState.kt.
    val positionAndDurationState = player.positionAndDurationState(playerUpdateTrigger)
    val playbackState = player.playbackStateState(playerUpdateTrigger)

    val durationState = remember(positionAndDurationState) {
        derivedStateOf { positionAndDurationState.value.second }
    }

    return PlayerTransportState(positionAndDurationState, playbackState, durationState)
}
