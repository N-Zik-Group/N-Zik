package app.n_zik.android.feature.listentogether.session.playback.sync

import android.os.Bundle
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.app.runtime.appTextResources
import app.n_zik.android.feature.listentogether.session.playback.ListenTogetherPlayerBridge
import app.n_zik.android.feature.listentogether.session.transport.TrackInfo

/** Video ID of a media item. Media IDs may carry a path prefix, as in `MediaItem.asSong`. */
internal fun listenTogetherRawVideoId(mediaId: String): String = mediaId.split("/").lastOrNull() ?: mediaId

/** Builds a playable item using the raw video ID as its media ID and URI. */
@UnstableApi
internal fun toListenTogetherMediaItem(track: TrackInfo, logTag: String): MediaItem {
    val metadataBuilder = MediaMetadata.Builder()
        .setTitle(track.title.ifBlank { appTextResources().getString(R.string.metadata_unknown_title) })
        .setArtist(track.artist.ifBlank { appTextResources().getString(R.string.metadata_unknown_artist) })
        .setIsPlayable(true)
        .setIsBrowsable(false)
        .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
    if (track.album.isNotEmpty()) metadataBuilder.setAlbumTitle(track.album)
    if (track.thumbnail.isNotEmpty()) {
        try {
            metadataBuilder.setArtworkUri(track.thumbnail.toUri())
        } catch (_: Exception) {
            Timber.tag(logTag).e("Invalid thumbnail URI")
        }
    }
    val extras = Bundle()
    // Mark the item as a Listen Together item so the playback pipeline skips
    // library writes for it (the host app's metadata must not reach the DB).
    extras.putBoolean(ListenTogetherPlayerBridge.LISTEN_TOGETHER_EXTRA, true)
    val durationMs = track.duration
    if (durationMs > 0) {
        val seconds = durationMs / 1000
        extras.putString("durationText", "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}")
    }
    metadataBuilder.setExtras(extras)
    return MediaItem.Builder()
        .setMediaMetadata(metadataBuilder.build())
        .setMediaId(track.id)
        .setUri(track.id.toUri())
        .setCustomCacheKey(track.id)
        .build()
}

/** Converts one queue window to its sync metadata. */
internal fun Timeline.Window.toListenTogetherTrackInfo(): TrackInfo {
    val mediaItem = mediaItem ?: return TrackInfo("unknown", "", "", "", 0L, "")
    val metadata = mediaItem.mediaMetadata
    val durationMs = if (durationUs > 0) durationUs / 1000 else 0L
    return TrackInfo(
        id = listenTogetherRawVideoId(mediaItem.mediaId),
        title = metadata.title?.toString().orEmpty(),
        artist = metadata.artist?.toString().orEmpty(),
        album = metadata.albumTitle?.toString().orEmpty(),
        duration = durationMs,
        thumbnail = metadata.artworkUri?.toString().orEmpty(),
    )
}

internal fun hasListenTogetherMarker(item: MediaItem?): Boolean =
    item?.mediaMetadata?.extras?.getBoolean(ListenTogetherPlayerBridge.LISTEN_TOGETHER_EXTRA, false) == true

internal fun markedListenTogetherVideoId(item: MediaItem?): String? =
    item?.takeIf(::hasListenTogetherMarker)?.let { listenTogetherRawVideoId(it.mediaId) }

internal fun Player.currentListenTogetherTrackInfo(): TrackInfo? {
    val item = currentMediaItem ?: return null
    val metadata = item.mediaMetadata
    return TrackInfo(
        id = listenTogetherRawVideoId(item.mediaId),
        title = metadata.title?.toString().orEmpty(),
        artist = metadata.artist?.toString().orEmpty(),
        album = metadata.albumTitle?.toString().orEmpty(),
        duration = duration.takeIf { it > 0 } ?: 0L,
        thumbnail = metadata.artworkUri?.toString().orEmpty(),
    )
}

@OptIn(UnstableApi::class)
internal fun Player.upcomingListenTogetherTracks(): List<TrackInfo> {
    if (mediaItemCount == 0) return emptyList()
    val window = Timeline.Window()
    val timeline = currentTimeline
    return buildList {
        for (i in (currentMediaItemIndex + 1) until minOf(mediaItemCount, timeline.windowCount)) {
            val track = timeline.getWindow(i, window).toListenTogetherTrackInfo()
            if (track.id.isNotEmpty()) add(track)
        }
    }
}
