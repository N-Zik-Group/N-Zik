package app.n_zik.android.feature.home.screen.online

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp

import app.n_zik.android.data.database.mappings.artistEntryNames
import app.n_zik.android.design.items.AlbumItemPlaceholder
import app.n_zik.android.design.items.ArtistItemPlaceholder
import app.n_zik.android.design.items.PlaylistItemPlaceholder
import app.n_zik.android.design.items.VideoItemPlaceholder
import app.n_zik.innertube.Innertube

/** Selects the loading card layout for a shelf item. */
enum class YtmShelfPlaceholderKind { Album, Artist, Playlist, Video, Song }

internal data class YtmShelfCard(
    val kind: YtmShelfPlaceholderKind,
    val metadataLines: Int = 0,
    val showTitle: Boolean = true,
)

internal fun ytmShelfCards(
    items: List<Innertube.Item?>,
    videosAsAlbums: Boolean = false,
): List<YtmShelfCard> = items.mapNotNull { item ->
    when (item) {
        is Innertube.ArtistItem -> YtmShelfCard(YtmShelfPlaceholderKind.Artist, visibleLineCount(item.subscribersCountText))
        is Innertube.PlaylistItem -> YtmShelfCard(
            YtmShelfPlaceholderKind.Playlist, visibleLineCount(item.channel?.name), showTitle = !item.title.isNullOrBlank(),
        )
        is Innertube.VideoItem -> if (videosAsAlbums) {
            YtmShelfCard(YtmShelfPlaceholderKind.Album, visibleLineCount(item.authors.artistEntryNames().joinToString(", ")))
        } else {
            YtmShelfCard(YtmShelfPlaceholderKind.Video, visibleLineCount(item.authors.artistEntryNames().joinToString(", "), item.viewsText))
        }
        is Innertube.AlbumItem -> YtmShelfCard(YtmShelfPlaceholderKind.Album, visibleLineCount(item.year))
        is Innertube.SongItem -> YtmShelfCard(YtmShelfPlaceholderKind.Album, visibleLineCount(item.authors.artistEntryNames().joinToString(", ")))
        else -> null
    }
}.ifEmpty { listOf(YtmShelfCard(YtmShelfPlaceholderKind.Album)) }

private fun visibleLineCount(vararg metadata: String?): Int = metadata.count { !it.isNullOrBlank() }

@Composable
internal fun YtmShelfCardPlaceholder(
    card: YtmShelfCard,
    albumSize: Dp,
    playlistSize: Dp,
    modifier: Modifier = Modifier,
    item: Innertube.Item? = null,
) {
    when (card.kind) {
        YtmShelfPlaceholderKind.Artist -> ArtistItemPlaceholder(
            albumSize, modifier, alternative = true, showSubscribers = card.metadataLines > 0,
            title = item?.title, subscribers = (item as? Innertube.ArtistItem)?.subscribersCountText,
        )
        YtmShelfPlaceholderKind.Playlist -> PlaylistItemPlaceholder(
            playlistSize, modifier, alternative = true, showChannel = card.metadataLines > 0,
            showTitle = card.showTitle, title = item?.title, channel = (item as? Innertube.PlaylistItem)?.channel?.name,
        )
        YtmShelfPlaceholderKind.Video -> {
            val video = item as? Innertube.VideoItem
            VideoItemPlaceholder(albumSize, albumSize * 16 / 9, modifier, alternative = true,
                metadataLines = card.metadataLines, title = video?.title,
                uploader = video?.authors.artistEntryNames().joinToString(", ").takeIf { video != null },
                views = video?.viewsText)
        }
        YtmShelfPlaceholderKind.Album, YtmShelfPlaceholderKind.Song -> {
            val secondary = when (item) {
                is Innertube.AlbumItem -> item.year
                is Innertube.SongItem -> item.authors.artistEntryNames().joinToString(", ")
                is Innertube.VideoItem -> item.authors.artistEntryNames().joinToString(", ")
                else -> null
            }
            AlbumItemPlaceholder(albumSize, modifier, alternative = true, metadataLines = card.metadataLines,
                title = item?.title, metadata = secondary?.let(::listOf),
                finalMetadataIsYear = item !is Innertube.SongItem && item !is Innertube.VideoItem)
        }
    }
}
