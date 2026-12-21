package app.n_zik.android.feature.listentogether.session.playback.guest

import androidx.media3.common.Player
import kotlinx.coroutines.delay
import timber.log.Timber
import app.n_zik.android.feature.listentogether.session.playback.ListenTogetherPlayerBridge
import app.n_zik.android.feature.listentogether.session.transport.TrackInfo

internal enum class GuestTrackPreparation {
    Ready,
    TimedOut,
    Abandoned,
}

internal suspend fun prepareGuestTrack(
    track: TrackInfo,
    tag: String,
    isCurrentGeneration: () -> Boolean,
): GuestTrackPreparation {
    val mediaItem = ListenTogetherPlayerBridge.trackToMediaItem(track)
    ListenTogetherPlayerBridge.setMediaItemsForSync(listOf(mediaItem), 0, 0L)
    ListenTogetherPlayerBridge.seekTo(0L)

    // Wait for player to be ready - up to 2 seconds (40 * 50ms)
    var waitCount = 0
    while (waitCount < 40) {
        // Check generation again while waiting
        if (!isCurrentGeneration()) {
            Timber
                .tag(
                    tag,
                ).d("Generation changed while waiting for player ready - aborting sync for ${track.id}")
            return GuestTrackPreparation.Abandoned
        }
        val player = ListenTogetherPlayerBridge.player
        if (player == null) return GuestTrackPreparation.Abandoned
        if (player.playbackState == Player.STATE_READY) {
            Timber.tag(tag).d("Player ready after ${waitCount * 50}ms")
            return GuestTrackPreparation.Ready
        }
        delay(50)
        waitCount++
    }
    return GuestTrackPreparation.TimedOut
}
