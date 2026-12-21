package app.n_zik.android.feature.library.artists.screen.playback

import android.os.Bundle
import androidx.compose.runtime.Immutable
import androidx.media3.common.MediaItem

import app.n_zik.android.core.media.withHistorySource

@Immutable
internal data class ArtistPlaybackSource(
    val id: String?,
    val name: String?,
    val thumbnail: String?,
) {
    fun tag(item: MediaItem): MediaItem = item.withHistorySource("artist", id, name, thumbnail)

    // The video shelf endpoint may differ from the artist who owns it.
    fun videoOrigin(endpoint: String) = Bundle().apply {
        putString("endpoint", endpoint)
        putString("artistId", id)
        putString("artistName", name)
        putString("artistThumbnail", thumbnail)
    }

    companion object {
        const val VIDEO_ORIGIN = "artistVideoOrigin"

        fun fromVideoOrigin(bundle: Bundle?, endpoint: String): ArtistPlaybackSource? {
            if (bundle == null || bundle.getString("endpoint") != endpoint) return null
            return ArtistPlaybackSource(
                bundle.getString("artistId"),
                bundle.getString("artistName"),
                bundle.getString("artistThumbnail"),
            )
        }
    }
}
