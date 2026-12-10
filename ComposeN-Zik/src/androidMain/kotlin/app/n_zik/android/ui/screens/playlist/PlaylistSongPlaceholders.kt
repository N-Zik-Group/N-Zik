package app.n_zik.android.ui.screens.playlist

import androidx.compose.ui.util.fastDistinctBy
import androidx.compose.ui.util.fastFilter
import app.n_zik.android.ui.items.FullSongListPlaceholderCount
import app.n_zik.android.ui.items.SongItemPlaceholder
import app.n_zik.android.utils.asSong
import app.n_zik.innertube.Innertube
import androidx.compose.foundation.lazy.LazyListScope

internal fun LazyListScope.playlistSongPlaceholders(
    isInitialLoading: Boolean,
    initialSongs: List<Innertube.SongItem>?,
    parentalControlEnabled: Boolean,
    filter: String?,
    filteredPageSongs: List<Innertube.SongItem>?,
) {
    val knownSongs = if (isInitialLoading) {
        initialSongs
            ?.fastFilter { !parentalControlEnabled || !it.explicit }
            ?.fastDistinctBy(Innertube.SongItem::key)
            .applyFilter(filter)
    } else filteredPageSongs
    items(
        count = if (isInitialLoading && knownSongs.isNullOrEmpty()) FullSongListPlaceholderCount
            else knownSongs?.size ?: FullSongListPlaceholderCount,
        key = { index -> knownSongs?.getOrNull(index)?.key ?: "playlist-song-loading-$index" },
        contentType = { "song-placeholder" },
    ) { index ->
        val song = knownSongs?.getOrNull(index)?.asSong
        SongItemPlaceholder(title = song?.cleanTitle(), artist = song?.cleanArtistsText())
    }
}
