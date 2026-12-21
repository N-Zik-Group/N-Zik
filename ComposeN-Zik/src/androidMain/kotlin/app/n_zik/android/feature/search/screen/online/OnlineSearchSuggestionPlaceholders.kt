package app.n_zik.android.feature.search.screen.online

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.app.navigation.header.HeaderNativeActionIconSize
import app.n_zik.android.feature.search.components.suggestions.SearchSuggestionEditAction
import app.n_zik.android.feature.search.components.suggestions.hasContent
import app.n_zik.android.design.loading.LazyShimmer
import app.n_zik.android.design.loading.ShimmerRows
import app.n_zik.android.data.database.mappings.artistEntryNames
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.design.loading.ItemTextPlaceholder
import app.n_zik.android.design.header.TitleMiniSection
import app.n_zik.android.design.items.AlbumItemPlaceholder
import app.n_zik.android.design.items.ArtistItemPlaceholder
import app.n_zik.android.design.items.PlaylistItemPlaceholder
import app.n_zik.android.design.items.SongItemPlaceholder
import app.n_zik.android.design.items.VideoItemPlaceholder
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.asSong
import app.n_zik.android.design.helpers.ui.secondary
import app.n_zik.innertube.Innertube

internal fun LazyListScope.onlineSuggestionPlaceholders(
    rowFade: ShimmerRows,
    suggestions: Innertube.SearchSuggestions?,
    suggestionsPending: Boolean,
    songThumbnailSizeDp: Dp,
) {
    if (suggestionsPending || suggestions?.hasContent() == true) {
        item(key = "search_suggestions_title", contentType = "section_title") {
            TitleMiniSection(
                title = stringResource(R.string.search_suggestions_title),
                modifier = Modifier.padding(start = 24.dp),
            )
        }
        suggestions?.recommendedSong?.let { song ->
            item(key = "search_recommended_song:${song.key}", contentType = "song") {
                val model = song.asMediaItem.asSong
                SongItemPlaceholder(title = model.cleanTitle(), artist = model.cleanArtistsText())
            }
        }
        suggestions?.recommendedAlbum?.let { album ->
            item(key = "search_recommended_album:${album.key}", contentType = "album") {
                val metadata = buildList {
                    album.authors?.let { add(cleanPrefix(it.artistEntryNames().joinToString(", "))) }
                    album.year?.let(::add)
                }
                AlbumItemPlaceholder(
                    thumbnailSizeDp = songThumbnailSizeDp,
                    title = cleanPrefix(album.title.orEmpty()),
                    metadata = metadata,
                    metadataLines = metadata.size,
                )
            }
        }
        suggestions?.recommendedArtist?.let { artist ->
            item(key = "search_recommended_artist:${artist.key}", contentType = "artist") {
                ArtistItemPlaceholder(
                    thumbnailSizeDp = songThumbnailSizeDp,
                    title = artist.title,
                    subscribers = artist.subscribersCountText,
                    showSubscribers = artist.subscribersCountText != null,
                )
            }
        }
        suggestions?.recommendedPlaylist?.let { playlist ->
            item(key = "search_recommended_playlist:${playlist.key}", contentType = "playlist") {
                PlaylistItemPlaceholder(songThumbnailSizeDp,
                    showTitle = playlist.info?.name != null, showChannel = playlist.channel?.name != null,
                    title = playlist.title, channel = playlist.channel?.name)
            }
        }
        suggestions?.recommendedVideo?.let { video ->
            item(key = "search_recommended_video:${video.key}", contentType = "video") {
                VideoItemPlaceholder(songThumbnailSizeDp, songThumbnailSizeDp, video = video)
            }
        }
        val queries = suggestions?.queries.orEmpty().distinct()
        items(
            if (suggestionsPending) 4 else queries.size,
            key = { index -> queries.getOrNull(index)?.let { "search_query:$it" } ?: "suggestion-loading-$index" },
            contentType = { "search_query" },
        ) { index ->
            LazyShimmer(rowFade) { SearchQuerySuggestionPlaceholder(queries.getOrNull(index)) }
        }
    }
}

@Composable
private fun SearchQuerySuggestionPlaceholder(query: String?) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(16.dp),
    ) {
        Spacer(Modifier.padding(horizontal = 8.dp).size(20.dp))
        Box(Modifier.padding(horizontal = 8.dp).weight(1f)) {
            ItemTextPlaceholder(query, typography().s.secondary, maxLines = Int.MAX_VALUE)
        }
        SearchSuggestionEditAction(onClick = {}, enabled = false) {
            Image(
                painter = painterResource(R.drawable.pencil),
                contentDescription = null,
                colorFilter = ColorFilter.tint(colorPalette().textDisabled),
                modifier = Modifier.size(HeaderNativeActionIconSize),
            )
        }
    }
}
