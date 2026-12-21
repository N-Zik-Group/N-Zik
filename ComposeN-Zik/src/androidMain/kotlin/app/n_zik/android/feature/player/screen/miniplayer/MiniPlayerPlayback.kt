package app.n_zik.android.feature.player.screen.miniplayer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

import app.n_zik.android.playback.controls.DisposableListener
import app.n_zik.android.playback.controls.shouldBePlaying

@Stable
internal class MiniPlayerPlayback(
    val mediaItem: State<MediaItem?>,
    val shouldBePlaying: State<Boolean>,
    val isBuffering: State<Boolean>,
)

@UnstableApi
@Composable
internal fun rememberMiniPlayerPlayback(player: Player, playerUpdateTrigger: Int): MiniPlayerPlayback {
    val nullableMediaItem = remember(playerUpdateTrigger) {
        mutableStateOf(
            player.currentMediaItem,
            neverEqualPolicy()
        )
    }
    val shouldBePlaying = remember(playerUpdateTrigger) { mutableStateOf(player.shouldBePlaying) }

    var playerError by remember(playerUpdateTrigger) {
        mutableStateOf<PlaybackException?>(player.playerError)
    }
    val isBuffering = remember(playerUpdateTrigger) {
        mutableStateOf(player.playbackState == Player.STATE_BUFFERING)
    }

    player.DisposableListener(playerUpdateTrigger) {
        object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                nullableMediaItem.value = mediaItem
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                shouldBePlaying.value = if (playerError == null) player.shouldBePlaying else false
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                playerError = player.playerError
                shouldBePlaying.value = if (playerError == null) player.shouldBePlaying else false
                isBuffering.value = playbackState == Player.STATE_BUFFERING
            }

            override fun onPlayerError(playbackException: PlaybackException) {
                playerError = playbackException
            }
        }
    }

    return remember(nullableMediaItem, shouldBePlaying, isBuffering) {
        MiniPlayerPlayback(nullableMediaItem, shouldBePlaying, isBuffering)
    }
}
