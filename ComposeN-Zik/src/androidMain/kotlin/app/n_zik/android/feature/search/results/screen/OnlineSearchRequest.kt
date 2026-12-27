package app.n_zik.android.feature.search.results.screen

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.themePreviewSearchPage
import app.n_zik.android.design.theme.options.DisplayPreset
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.renderers.MusicShelfRenderer
import app.n_zik.innertube.requests.search.searchPage
import app.n_zik.innertube.requests.search.searchPageContinuation
import app.n_zik.innertube.utils.from

internal fun searchTabName(tabIndex: Int): String = when (tabIndex) {
    0 -> "songs"
    1 -> "albums"
    2 -> "artists"
    3 -> "videos"
    4 -> "playlists"
    5 -> "featured"
    6 -> "podcasts"
    else -> ""
}

internal fun searchTabParams(tabIndex: Int): String = when (tabIndex) {
    0 -> Innertube.SearchFilter.Song.value
    1 -> Innertube.SearchFilter.Album.value
    2 -> Innertube.SearchFilter.Artist.value
    3 -> Innertube.SearchFilter.Video.value
    4 -> Innertube.SearchFilter.CommunityPlaylist.value
    5 -> Innertube.SearchFilter.FeaturedPlaylist.value
    6 -> Innertube.SearchFilter.Podcast.value
    else -> ""
}

private fun searchTabRenderer(tabIndex: Int): (MusicShelfRenderer.Content) -> Innertube.Item? = when (tabIndex) {
    0 -> Innertube.SongItem.Companion::from
    1 -> Innertube.AlbumItem.Companion::from
    2 -> Innertube.ArtistItem.Companion::from
    3 -> Innertube.VideoItem.Companion::from
    else -> Innertube.PlaylistItem.Companion::from
}

internal val DisplayPreset.searchVideoWidth: Dp
    get() = when (this) {
        DisplayPreset.LIST_COMPACT -> 88.dp
        DisplayPreset.LIST_STANDARD -> 128.dp
        DisplayPreset.LIST_DETAILED -> 160.dp
        else -> artworkSize - 8.dp
    }

internal suspend fun onlineSearchPage(
    query: String,
    tabIndex: Int,
    continuation: String?,
    preview: Boolean,
): Result<Innertube.ItemsPage<Innertube.Item>?>? = when {
    preview -> Result.success(themePreviewSearchPage(tabIndex, continuation))
    continuation == null -> Innertube.searchPage(
        query = query,
        params = searchTabParams(tabIndex),
        fromMusicShelfRendererContent = searchTabRenderer(tabIndex),
    )
    else -> Innertube.searchPageContinuation(
        continuation = continuation,
        fromMusicShelfRendererContent = searchTabRenderer(tabIndex),
    )
}
