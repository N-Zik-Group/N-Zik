package app.n_zik.android.playback.services.artwork

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.playback.services.automotive.mapping.SessionMediaItemMapper.ORIGINAL_ARTWORK_SOURCE_EXTRA

/** Redacts only the public copy. The playback queue retains its original sources for restoration. */
@UnstableApi
internal fun MediaMetadata.visibleSessionMetadata(): MediaMetadata =
    if (MediaVisibility.hidden) redactedSessionMetadata() else this

/** Only a trusted, app-owned navigation symbol may be restored by the automotive browser. */
@UnstableApi
internal fun MediaMetadata.redactedSessionMetadata(icon: Uri? = null): MediaMetadata {
    val publicExtras = extras?.let { source ->
        Bundle(source).apply {
            remove(ORIGINAL_ARTWORK_SOURCE_EXTRA)
            remove("thumbnailUrl")
            remove("android.media.metadata.ART")
            remove("android.media.metadata.ART_URI")
            remove("android.media.metadata.ALBUM_ART")
            remove("android.media.metadata.ALBUM_ART_URI")
            remove("android.media.metadata.DISPLAY_ICON")
            remove("android.media.metadata.DISPLAY_ICON_URI")
        }
    }
    return buildUpon().setArtworkUri(icon).setArtworkData(null, null).setExtras(publicExtras).build()
}

@UnstableApi
internal fun MediaItem.visibleSessionItem(): MediaItem {
    val safe = mediaMetadata.visibleSessionMetadata()
    return if (safe === mediaMetadata) this else buildUpon().setMediaMetadata(safe).build()
}

@UnstableApi
internal fun Player.PositionInfo.visibleSessionPosition(): Player.PositionInfo {
    val safe = mediaItem?.visibleSessionItem()
    if (safe === mediaItem) return this
    return Player.PositionInfo(
        windowUid, mediaItemIndex, safe, periodUid, periodIndex, positionMs, contentPositionMs,
        adGroupIndex, adIndexInAdGroup,
    )
}
