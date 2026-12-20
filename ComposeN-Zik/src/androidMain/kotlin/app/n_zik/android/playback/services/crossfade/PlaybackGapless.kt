package app.n_zik.android.playback.services.crossfade

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

@UnstableApi
internal fun Player.isNextItemGapless(): Boolean {
    val current = currentMediaItem ?: return false
    val nextIndex = nextMediaItemIndex
    if (nextIndex == C.INDEX_UNSET) return false
    val next = getMediaItemAt(nextIndex)

    val currentMeta = current.mediaMetadata
    val nextMeta = next.mediaMetadata

    // 1. Check explicitly set albumId in extras
    val currentAlbumId = currentMeta.extras?.getString("albumId")
    val nextAlbumId = nextMeta.extras?.getString("albumId")
    if (!currentAlbumId.isNullOrBlank() && currentAlbumId == nextAlbumId) return true

    // 2. Check explicitly set albumTitle
    val currentAlbumTitle = currentMeta.albumTitle?.toString()
    val nextAlbumTitle = nextMeta.albumTitle?.toString()
    if (!currentAlbumTitle.isNullOrBlank() && currentAlbumTitle == nextAlbumTitle) return true

    // 3. Fallback: YouTube Music albums often lack album metadata but share the exact same artwork URL
    val currentArtwork = currentMeta.artworkUri?.toString()
    val nextArtwork = nextMeta.artworkUri?.toString()
    if (!currentArtwork.isNullOrBlank() && !currentArtwork.startsWith("android.resource")) {
        val baseCurrent = currentArtwork.substringBefore("=").substringBefore("?")
        val baseNext = nextArtwork?.substringBefore("=")?.substringBefore("?")
        if (baseCurrent == baseNext) return true
    }

    return false
}
