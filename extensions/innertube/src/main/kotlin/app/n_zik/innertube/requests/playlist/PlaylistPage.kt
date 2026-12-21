package app.n_zik.innertube.requests.playlist

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.Innertube.getBestQuality
import app.n_zik.innertube.browse.PlaylistBrowseParsing
import app.n_zik.innertube.browse.PlaylistBrowseRequest
import app.n_zik.innertube.browse.browsePlaylist
import app.n_zik.innertube.browse.capturePlaylistBrowseRequest
import app.n_zik.innertube.clients.YouTubeLocale
import app.n_zik.innertube.models.responses.BrowseResponse
import app.n_zik.innertube.models.renderers.MusicCarouselShelfRenderer
import app.n_zik.innertube.models.renderers.MusicResponsiveListItemRenderer
import app.n_zik.innertube.models.renderers.MusicShelfRenderer
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.models.renderers.SectionListRenderer
import app.n_zik.innertube.models.common.oddElements
import app.n_zik.innertube.utils.from
import app.n_zik.innertube.utils.runCatchingCancellable
import kotlinx.coroutines.CancellationException

import app.n_zik.innertube.requests.clips.items

data class PlaylistPage(
    val playlist: Innertube.PlaylistItem,
    val description: String?,
    var songs: List<Innertube.SongItem>,
    val songsContinuation: String?,
    val continuation: String?,
    val isEditable: Boolean? = false,
    val explicitlyEmpty: Boolean = false,
    val guestBrowseLocale: YouTubeLocale? = null,
    val declaredSongCount: Int? = null,
    val loadedEntries: Int = songs.size,
    val publicFallbackEligible: Boolean = false,
    val songsRatingUnknownIds: Set<String> = emptySet(),
    val browseRequest: PlaylistBrowseRequest? = null,
) {
    companion object {
        fun fromMusicResponsiveListItemRenderer(renderer: MusicResponsiveListItemRenderer): Innertube.SongItem {
            return Innertube.SongItem(
                info = Innertube.Info(
                    name = renderer.flexColumns.firstOrNull()
                        ?.musicResponsiveListItemFlexColumnRenderer?.text
                        ?.runs?.firstOrNull()?.text,
                    endpoint = NavigationEndpoint.Endpoint.Watch(
                        videoId = renderer.playlistItemData?.videoId
                    )
                ),
                authors = renderer.flexColumns.getOrNull(1)?.musicResponsiveListItemFlexColumnRenderer?.text?.runs?.oddElements()
                    ?.map {
                    Innertube.Info(
                        name = it.text,
                        endpoint = it.navigationEndpoint?.browseEndpoint
                    )
                },
                album = renderer.flexColumns.getOrNull(2)?.musicResponsiveListItemFlexColumnRenderer?.text?.runs?.firstOrNull()
                    ?.let {
                        Innertube.Info(
                            name = it.text,
                            endpoint = it.navigationEndpoint?.browseEndpoint
                        )
                    },
                durationText = renderer.fixedColumns?.firstOrNull()?.musicResponsiveListItemFlexColumnRenderer?.text?.runs?.firstOrNull()?.text,
                thumbnail = renderer.thumbnail?.musicThumbnailRenderer?.thumbnail?.thumbnails?.getBestQuality(),
                explicit = renderer.badges?.find {
                    it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
                } != null,
                setVideoId = renderer.playlistItemData?.playlistSetVideoId,

            )
        }
    }
}

suspend fun Innertube.playlistPage(
    browseId: String,
    params: String? = null,
    browseRequest: PlaylistBrowseRequest? = null,
) = runCatchingCancellable {
    val request = browseRequest ?: capturePlaylistBrowseRequest()
    val response = browsePlaylist(request, browseId = browseId, params = params)
    parsePlaylistOrAlbumPage(browseId, response).copy(browseRequest = request)
}

internal fun parsePlaylistOrAlbumPage(browseId: String, response: BrowseResponse): Innertube.PlaylistOrAlbumPage {
    return if (response.contents?.twoColumnBrowseResultsRenderer == null) {
        /* OLD */
        val header = response
            .header
            ?.musicDetailHeaderRenderer

        val section = response.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()
            ?.tabRenderer?.content?.sectionListRenderer
        val contents = section?.contents

        val musicCarouselShelfRenderer = contents
            ?.getOrNull(1)
            ?.musicCarouselShelfRenderer

        Innertube.PlaylistOrAlbumPage(
            title = header
                ?.title
                ?.text,
            description = header
                ?.description
                ?.text,
            thumbnail = header
                ?.thumbnail
                ?.musicThumbnailRenderer
                ?.thumbnail
                ?.thumbnails
                ?.getBestQuality(),
            authors = header
                ?.subtitle
                ?.splitBySeparator()
                ?.getOrNull(1)
                ?.map(Innertube::Info),
            year = header
                ?.subtitle
                ?.splitBySeparator()
                ?.getOrNull(2)
                ?.firstOrNull()
                ?.text,
            url = response
                .microformat
                ?.microformatDataRenderer
                ?.urlCanonical,
            songsPage = parsePlaylistOrAlbumTrackPage(browseId, section),
            otherVersions = musicCarouselShelfRenderer
                ?.contents
                ?.mapNotNull(MusicCarouselShelfRenderer.Content::musicTwoRowItemRenderer)
                ?.mapNotNull(Innertube.AlbumItem::from),
            otherInfo = header
                ?.secondSubtitle
                ?.text
        )
    } else {
        /* NEW */
        val header = response
            .contents
            .twoColumnBrowseResultsRenderer
            .tabs
            ?.firstOrNull()
            ?.tabRenderer
            ?.content
            ?.sectionListRenderer
            ?.contents
            ?.firstOrNull()
            ?.musicResponsiveHeaderRenderer

        val section = response.contents.twoColumnBrowseResultsRenderer.secondaryContents?.sectionListRenderer
        val contents = section?.contents

        val musicCarouselShelfRenderer = contents
            ?.getOrNull(1)
            ?.musicCarouselShelfRenderer

        Innertube.PlaylistOrAlbumPage(
            title = header
                ?.title
                ?.text,
            description = null,
            thumbnail = header
                ?.thumbnail
                ?.musicThumbnailRenderer
                ?.thumbnail
                ?.thumbnails
                ?.getBestQuality(),
            authors = header
                ?.straplineTextOne
                ?.splitBySeparator()
                ?.getOrNull(0)
                ?.map(Innertube::Info),
            year = header
                ?.subtitle
                ?.runs
                ?.getOrNull(2)
                ?.text,
            url = response
                .microformat
                ?.microformatDataRenderer
                ?.urlCanonical,
            songsPage = parsePlaylistOrAlbumTrackPage(browseId, section),
            otherVersions = musicCarouselShelfRenderer
                ?.contents
                ?.mapNotNull(MusicCarouselShelfRenderer.Content::musicTwoRowItemRenderer)
                ?.mapNotNull(Innertube.AlbumItem::from),
            otherInfo = response.contents.twoColumnBrowseResultsRenderer.tabs?.firstOrNull()
                ?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()
                ?.musicResponsiveHeaderRenderer?.secondSubtitle?.runs?.joinToString("") { it.text.toString() }
        )
    }

}

private fun parsePlaylistOrAlbumTrackPage(
    browseId: String,
    section: SectionListRenderer?,
): Innertube.ItemsPage<Innertube.SongItem> {
    val shelves = section?.contents.orEmpty()
    val playlistShelf = shelves.firstNotNullOfOrNull { it.musicPlaylistShelfRenderer }
    val albumShelf = if (playlistShelf == null) shelves.firstNotNullOfOrNull { it.musicShelfRenderer } else null
    val rows = playlistShelf?.contents ?: albumShelf?.contents
    val shelfToken = PlaylistBrowseParsing.playlistContinuationToken(
        playlistShelf?.continuations ?: albumShelf?.continuations,
        rows,
    )
    val sectionToken = PlaylistBrowseParsing.playlistSectionContinuation(browseId, section, playlistShelf)
    require(shelfToken == null || sectionToken == null || shelfToken == sectionToken) {
        "Conflicting album track continuation tokens"
    }
    return Innertube.ItemsPage(
        items = rows?.mapNotNull { it.musicResponsiveListItemRenderer?.let { row -> Innertube.SongItem.from(row) } },
        continuation = shelfToken ?: sectionToken,
    )
}

suspend fun Innertube.playlistPageContinuation(
    continuation: String,
    browseRequest: PlaylistBrowseRequest? = null,
) = runCatching {
    val request = browseRequest ?: capturePlaylistBrowseRequest()
    val response = browsePlaylist(request, continuation = continuation)

    response
        .continuationContents
        ?.musicShelfContinuation
        ?.toSongsPage()
}.onFailure { if (it is CancellationException) throw it }

private fun MusicShelfRenderer?.toSongsPage() = Innertube.ItemsPage(
    items = this
        ?.contents
        ?.mapNotNull(MusicShelfRenderer.Content::musicResponsiveListItemRenderer)
        ?.mapNotNull(Innertube.SongItem::from),
    continuation = this
        ?.continuations
        ?.firstOrNull()
        ?.nextContinuationData
        ?.continuation
)
private fun BrowseResponse.ContinuationContents.MusicPlaylistShelfContinuation?.toSongsPage() = Innertube.ItemsPage(
    items = this
        ?.contents
        ?.mapNotNull(MusicShelfRenderer.Content::musicResponsiveListItemRenderer)
        ?.mapNotNull(Innertube.SongItem::from),
    continuation = this
        ?.continuations
        ?.firstOrNull()
        ?.nextContinuationData
        ?.continuation
)

data class PlaylistContinuationPage(
    val songs: List<Innertube.SongItem>,
    val continuation: String?,
    val loadedEntries: Int = songs.size,
)
