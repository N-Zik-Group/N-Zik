// Adapted from RiPlay (GPL-3.0, license checked at upstream revision f69d6760bd09b29e18591cdc1339d3dd8b6bdf55).
package app.n_zik.android.feature.library.albums.screen.selection

import androidx.media3.common.MediaItem
import app.n_zik.android.models.Song

internal fun albumPlaybackSelection(
    songs: List<Song>,
    albumMediaItem: (Song) -> MediaItem,
    selectionActive: () -> Boolean,
    mix: (List<MediaItem>) -> List<MediaItem>,
) = songs.map(albumMediaItem).let {
    if (selectionActive()) it else mix(it)
}
