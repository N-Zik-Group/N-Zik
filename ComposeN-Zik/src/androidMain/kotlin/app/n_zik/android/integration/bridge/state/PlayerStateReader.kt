package app.n_zik.android.integration.bridge.state

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.playback.services.session.sessionArtistTrackId
import app.n_zik.android.core.media.EXPLICIT_BUNDLE_TAG
import app.n_zik.android.bridge.state.RepeatModeDto

/** Queue item as read from the player, before its `isLiked` / `isDownloaded` flags are resolved. */
internal data class RawItem(
    val mediaId: String,
    val trackId: String,
    val title: CharSequence?,
    val artist: CharSequence?,
    val hasArtwork: Boolean,
    val durationText: String?,
    /** Duration the player knows for this item (current item once loaded), the fallback of [durationText]. */
    val playerDurationMs: Long? = null,
    /** Explicit flag carried by the item's extras (the title prefix is read by [TrackMapping]). */
    val isExplicitExtra: Boolean = false,
    /** The item's artwork url (since 1.7.2: the custom-artwork flag of [TrackMapping]). */
    val artworkUrl: String? = null,
)

/** One read of the player: its queue items and a [PlayerSample] whose queue is still empty. */
internal data class PlayerRead(val items: List<RawItem>, val sample: PlayerSample)

/** Reads a [Player] into the bridge's shape; call it on the player's (main) thread. */
@UnstableApi
internal object PlayerStateReader {
    private const val DURATION_TEXT_EXTRA = "durationText"

    // Same extras as the phone's `MediaItem.isExplicit` (rim/utils/Utils.kt:405-412)
    private const val STANDARD_EXPLICIT_EXTRA = "androidx.media3.session.EXTRAS_KEY_IS_EXPLICIT"

    fun read(player: Player, sampledAtMs: Long): PlayerRead {
        val shuffle = player.shuffleModeEnabled
        val repeatMode = when (player.repeatMode) {
            Player.REPEAT_MODE_ONE -> RepeatModeDto.ONE
            Player.REPEAT_MODE_ALL -> RepeatModeDto.ALL
            else -> RepeatModeDto.OFF
        }
        val order = playOrder(player)
        val currentWindow = player.currentMediaItemIndex
        // Only the current item is loaded: its real duration covers a track whose metadata has none
        val currentDurationMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0 }
        val items = order.map { index ->
            val item = player.getMediaItemAt(index)
            val metadata = item.mediaMetadata
            RawItem(
                mediaId = item.mediaId,
                trackId = item.sessionArtistTrackId(),
                title = metadata.title,
                artist = metadata.artist,
                hasArtwork = metadata.artworkUri != null,
                durationText = metadata.extras?.getString(DURATION_TEXT_EXTRA),
                playerDurationMs = currentDurationMs.takeIf { index == currentWindow },
                isExplicitExtra = metadata.extras?.let {
                    it.getBoolean(EXPLICIT_BUNDLE_TAG) || it.getBoolean(STANDARD_EXPLICIT_EXTRA)
                } == true,
                artworkUrl = metadata.artworkUri?.toString(),
            )
        }
        val currentIndex = order.indexOf(player.currentMediaItemIndex)
        val sample = PlayerSample(
            queue = emptyList(),
            currentIndex = currentIndex,
            currentTrackId = items.getOrNull(currentIndex)?.trackId,
            isPlaying = items.isNotEmpty() && player.isPlaying,
            // Same expression as the phone's player UI (`MiniPlayer.kt` 255, `Player.kt` 710)
            isBuffering = player.playbackState == Player.STATE_BUFFERING,
            // The player's live duration (contract 1.5): the phone's bar shows `--:--` until it is known
            durationMs = player.duration,
            speed = player.playbackParameters.speed,
            positionMs = if (items.isEmpty()) 0L else player.currentPosition.coerceAtLeast(0L),
            sampledAtMs = sampledAtMs,
            repeatMode = repeatMode,
            shuffle = shuffle,
            // Since 1.10.0: the phone's buffering ring is `isBuffering && playWhenReady` (`MiniPlayer.kt` 727)
            playWhenReady = items.isNotEmpty() && player.playWhenReady,
        )
        return PlayerRead(items, sample)
    }

    /** Window indexes of [player] in the effective play order (shuffle order when enabled): position `i` of the published queue is window `playOrder(player)[i]` (contract §7.1). */
    fun playOrder(player: Player): List<Int> {
        val shuffle = player.shuffleModeEnabled
        val timeline = player.currentTimeline
        val windowCount = timeline.windowCount
        return buildList {
            var index = if (windowCount == 0) C.INDEX_UNSET else timeline.getFirstWindowIndex(shuffle)
            while (index != C.INDEX_UNSET && size < windowCount) {
                add(index)
                index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, shuffle)
            }
        }
    }

    /** Window index of the item a client designates by its effective-order [index] and [trackId], read from [player] right now; `null` when [index] is out of bounds or the item there is another track (contract §9 `QUEUE_MISMATCH`). */
    fun windowIndexOf(player: Player, index: Int, trackId: String): Int? {
        val window = playOrder(player).getOrNull(index) ?: return null
        return window.takeIf { player.getMediaItemAt(it).sessionArtistTrackId() == trackId }
    }
}
