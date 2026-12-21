package app.n_zik.android.feature.home.screen.songs.overlays

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable

import app.n_zik.android.feature.library.options.BuiltInPlaylist
import app.n_zik.android.feature.library.options.SongSortBy
import app.n_zik.android.models.Song

internal class HomeSongOverlaySlots(
    song: Song,
    index: Int,
    builtInPlaylist: BuiltInPlaylist,
    sortBy: () -> SongSortBy,
    showUnmatchedWarning: () -> Boolean,
    reserveDragHandle: () -> Boolean,
) {
    val trailing: @Composable RowScope.() -> Unit = {
        HomeSongTrailingOverlay(showUnmatchedWarning, reserveDragHandle)
    }

    val thumbnail: @Composable BoxScope.() -> Unit = {
        HomeSongThumbnailOverlay(song, index, builtInPlaylist, sortBy)
    }
}
