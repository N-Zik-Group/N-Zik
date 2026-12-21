package app.n_zik.android.components.ui.screens.home.songs

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import app.n_zik.android.enums.library.BuiltInPlaylist
import app.n_zik.android.enums.library.SongSortBy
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
