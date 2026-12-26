package app.n_zik.innertube.utils.conversions

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.common.oddElements
import app.n_zik.innertube.models.renderers.MusicResponsiveListItemRenderer
import app.n_zik.innertube.models.renderers.MusicTwoRowItemRenderer

internal fun MusicResponsiveListItemRenderer.songAuthors() =
    flexColumns.getOrNull(1)?.musicResponsiveListItemFlexColumnRenderer?.text?.runs?.oddElements()
        ?.map { Innertube.Info(name = it.text, endpoint = it.navigationEndpoint?.browseEndpoint) }

internal fun MusicResponsiveListItemRenderer.songAlbum(column: Int) =
    flexColumns.getOrNull(column)?.musicResponsiveListItemFlexColumnRenderer?.text?.runs?.firstOrNull()
        ?.let { Innertube.Info(name = it.text, endpoint = it.navigationEndpoint?.browseEndpoint) }

internal fun MusicResponsiveListItemRenderer.songDuration() =
    fixedColumns?.firstOrNull()?.musicResponsiveListItemFlexColumnRenderer?.text?.runs?.firstOrNull()?.text

internal fun MusicResponsiveListItemRenderer.isExplicitSong() =
    badges?.any { it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE" } == true

internal fun MusicTwoRowItemRenderer.browsePlaylistItem() =
    Innertube.PlaylistItem(
        info = Innertube.Info(
            title?.runs?.firstOrNull()?.text,
            navigationEndpoint?.browseEndpoint
        ),
        songCount = null,
        thumbnail = thumbnailRenderer?.musicThumbnailRenderer?.thumbnail?.thumbnails?.lastOrNull(),
        channel = null,
        isEditable = false
    )

internal fun MusicTwoRowItemRenderer.browseArtistItem() =
    Innertube.ArtistItem(
        info = Innertube.Info(
            title?.runs?.firstOrNull()?.text,
            navigationEndpoint?.browseEndpoint
        ),
        thumbnail = thumbnailRenderer?.musicThumbnailRenderer?.thumbnail?.thumbnails?.lastOrNull(),
        subscribersCountText = null,
    )

internal fun MusicTwoRowItemRenderer.browseAlbumItem() =
    Innertube.AlbumItem(
        info = Innertube.Info(
            title?.runs?.firstOrNull()?.text,
            navigationEndpoint?.browseEndpoint
        ),
        authors = null,
        year = subtitle?.runs?.lastOrNull()?.text,
        thumbnail = thumbnailRenderer?.musicThumbnailRenderer?.thumbnail?.thumbnails?.lastOrNull(),
    )

internal fun MusicTwoRowItemRenderer.browseVideoItem(
    explicit: Boolean,
    linkedAuthorsOnly: Boolean = false,
): Innertube.VideoItem {
    val parts = subtitle?.splitBySeparator().orEmpty()
    val authorRuns = parts.firstOrNull()
    val authors = if (linkedAuthorsOnly) authorRuns?.filter { it.navigationEndpoint?.browseEndpoint != null } else authorRuns
    return Innertube.VideoItem(
        explicit = explicit,
        info = Innertube.Info(title?.runs?.firstOrNull()?.text, navigationEndpoint?.watchEndpoint),
        authors = authors?.map { Innertube.Info(it.text, it.navigationEndpoint?.browseEndpoint) },
        durationText = if (parts.size >= 3) parts.last().firstOrNull()?.text else null,
        thumbnail = thumbnailRenderer?.musicThumbnailRenderer?.thumbnail?.thumbnails?.lastOrNull(),
        viewsText = when {
            parts.size >= 3 -> parts[parts.lastIndex - 1]
            parts.size == 2 -> parts[1]
            else -> null
        }?.firstOrNull()?.text,
    )
}
