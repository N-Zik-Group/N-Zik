package app.n_zik.android.feature.home.screen.songs

import androidx.compose.runtime.Composable
import app.n_zik.android.models.Song
import app.n_zik.android.design.items.SongItemPlaceholder
import app.n_zik.android.design.items.SongItemPlaceholders
import androidx.compose.foundation.lazy.LazyListScope
import app.n_zik.android.feature.home.screen.HomePlaceholderCount

internal fun LazyListScope.initialHomeSongPlaceholders() {
    item(key = "song_loading") { SongItemPlaceholders(count = HomePlaceholderCount) }
}

@Composable
internal fun HomeSongRowPlaceholder(song: Song) {
    SongItemPlaceholder(title = song.cleanTitle(), artist = song.cleanArtistsText())
}
