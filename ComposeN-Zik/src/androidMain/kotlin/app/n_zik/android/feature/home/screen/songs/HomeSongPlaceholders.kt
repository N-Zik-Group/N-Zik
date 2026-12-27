package app.n_zik.android.feature.home.screen.songs

import androidx.compose.runtime.Composable
import androidx.compose.foundation.lazy.grid.LazyGridScope

import app.n_zik.android.design.theme.options.LibraryDisplay
import app.n_zik.android.models.Song
import app.n_zik.android.design.items.SongItemPlaceholder
import app.n_zik.android.feature.home.screen.HomePlaceholderCount

internal fun LazyGridScope.initialHomeSongPlaceholders(display: LibraryDisplay) {
    items(HomePlaceholderCount, key = { "song_loading_$it" }, contentType = { "loading" }) {
        SongItemPlaceholder(display = display)
    }
}

@Composable
internal fun HomeSongRowPlaceholder(song: Song, display: LibraryDisplay) {
    SongItemPlaceholder(title = song.cleanTitle(), artist = song.cleanArtistsText(), display = display)
}
