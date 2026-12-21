package app.n_zik.android.feature.library.playlists.screen.tracks

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.util.fastFilter
import app.n_zik.android.design.loading.LazyShimmer
import app.n_zik.android.design.loading.ShimmerRows
import app.n_zik.android.design.items.FullSongListPlaceholderCount
import app.n_zik.android.design.items.SongItemPlaceholder
import app.n_zik.android.core.media.asSong
import app.n_zik.innertube.Innertube

internal fun LazyListScope.playlistSongPlaceholders(
    rowFade: ShimmerRows,
    isInitialLoading: Boolean,
    initialSongs: List<Innertube.SongItem>?,
    parentalControlEnabled: Boolean,
    filter: String?,
    filteredPageSongs: List<Innertube.SongItem>?,
) {
    val knownSongs = if (isInitialLoading) {
        initialSongs
            ?.fastFilter { !parentalControlEnabled || !it.explicit }
            .applyFilter(filter)
    } else filteredPageSongs
    items(
        count = if (isInitialLoading && knownSongs.isNullOrEmpty()) FullSongListPlaceholderCount
            else knownSongs?.size ?: FullSongListPlaceholderCount,
        key = { index -> "playlist-song-loading-$index" },
        contentType = { "song-placeholder" },
    ) { index ->
        val song = knownSongs?.getOrNull(index)?.asSong
        LazyShimmer(rowFade) { SongItemPlaceholder(title = song?.cleanTitle(), artist = song?.cleanArtistsText()) }
    }
}
