package app.n_zik.innertube.requests.catalogue

import io.ktor.http.Url
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.browse.PlaylistBrowseRequest
import app.n_zik.innertube.transport.innerTubeX
import app.n_zik.innertube.Innertube.Info
import app.n_zik.innertube.Innertube.getBestQuality
import app.n_zik.innertube.models.responses.BrowseResponse
import app.n_zik.innertube.models.renderers.MusicResponsiveHeaderRenderer
import app.n_zik.innertube.models.renderers.MusicResponsiveListItemRenderer
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.utils.InnertubeLogger
import app.n_zik.innertube.utils.PageHelper
import app.n_zik.innertube.requests.clips.items
import app.n_zik.innertube.requests.playback.song
import app.n_zik.innertube.requests.playlist.playlistPage


class AlbumTrackCheckpoint internal constructor(
    internal val token: String,
    internal val completedTokens: Set<String>,
    internal val sourceRecognized: Boolean,
    internal val generation: Long?,
    internal val expectedTracks: Int? = null,
)

data class AlbumPage(
    val album: Innertube.AlbumItem,
    val songs: List<Innertube.SongItem>,
    val otherVersions: List<Innertube.AlbumItem>,
    val url: String?,
    val description: String?,
    val songsComplete: Boolean = false,
    val trackCheckpoint: AlbumTrackCheckpoint? = null,
) {
    companion object {
        fun getPlaylistId(response: BrowseResponse): String? {
            val canonical = response.microformat?.microformatDataRenderer?.urlCanonical
            val canonicalId = canonical?.let { runCatching { Url(it).parameters["list"] }.getOrNull() }
            val playButtons = getHeader(response)?.buttons.orEmpty().mapNotNull {
                it.musicPlayButtonRenderer?.playNavigationEndpoint
            }
            val legacyId = response.header?.musicDetailHeaderRenderer?.menu?.menuRenderer?.topLevelButtons
                ?.firstNotNullOfOrNull { it.buttonRenderer?.navigationEndpoint?.watchPlaylistEndpoint?.playlistId }
            return sequenceOf(
                canonicalId,
                playButtons.firstNotNullOfOrNull { it.watchPlaylistEndpoint?.playlistId },
                playButtons.firstNotNullOfOrNull { it.watchEndpoint?.playlistId?.takeIf { id -> id.startsWith("OLAK") } },
                legacyId,
            ).filterNotNull().firstOrNull(String::isNotBlank)?.removePrefix("VL")
        }

        fun getTitle(response: BrowseResponse): String? {
            val title = getHeader(response)?.title ?: response.header?.musicDetailHeaderRenderer?.title
            return title?.runs?.firstOrNull()?.text
        }

        fun getThumbnail(response: BrowseResponse): String? {
            return response.background?.musicThumbnailRenderer?.getThumbnailUrl() ?: response.header?.musicDetailHeaderRenderer?.thumbnail
                ?.croppedSquareThumbnailRenderer?.getThumbnailUrl()
        }

        private fun getHeader(response: BrowseResponse): MusicResponsiveHeaderRenderer? {
            val tabs = response.contents?.singleColumnBrowseResultsRenderer?.tabs
                ?: response.contents?.twoColumnBrowseResultsRenderer?.tabs
            val section =
                tabs?.firstOrNull()?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()
            val header = section?.musicResponsiveHeaderRenderer
            return header
        }

        fun getSongs(response: BrowseResponse, album: Innertube.AlbumItem): List<Innertube.SongItem> {
            val tabs = response.contents?.singleColumnBrowseResultsRenderer?.tabs ?: response.contents?.twoColumnBrowseResultsRenderer?.tabs
            val shelfRenderer = tabs?.firstOrNull()?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()?.musicShelfRenderer ?:
            response.contents?.twoColumnBrowseResultsRenderer?.secondaryContents?.sectionListRenderer?.contents?.firstOrNull()?.musicShelfRenderer

            val songs = shelfRenderer?.contents?.mapNotNull {
                it.musicResponsiveListItemRenderer?.let { it1 -> getSong(it1, album) }
            }
            return songs ?: emptyList()
        }

        fun getSong(renderer: MusicResponsiveListItemRenderer, album: Innertube.AlbumItem? = null): Innertube.SongItem {
            InnertubeLogger.d("AlbumPage", "getSong ${renderer.flexColumns.getOrNull(1)?.musicResponsiveListItemFlexColumnRenderer?.text?.runs}")
            return Innertube.SongItem(
                info = Info(
                    name = PageHelper.extractRuns(renderer.flexColumns, "MUSIC_VIDEO")
                        .firstOrNull()?.text ?: "",
                    endpoint = NavigationEndpoint.Endpoint.Watch(
                        videoId = renderer.playlistItemData?.videoId
                    )
                ),
                authors = renderer.flexColumns.getOrNull(1)?.musicResponsiveListItemFlexColumnRenderer?.text?.runs
                    ?.map {
                        Info(
                            name = it.text,
                            endpoint = it.navigationEndpoint?.browseEndpoint
                        )
                    },
                album = album?.info
                    ?: renderer.flexColumns.getOrNull(2)?.musicResponsiveListItemFlexColumnRenderer?.text?.runs
                        ?.firstOrNull()?.let {
                            Info(
                                name = it.text,
                                endpoint = it.navigationEndpoint?.browseEndpoint
                            )
                        },
                durationText = renderer.fixedColumns?.firstOrNull()
                    ?.musicResponsiveListItemFlexColumnRenderer?.text?.runs?.firstOrNull()
                    ?.text,
                thumbnail = renderer.thumbnail?.musicThumbnailRenderer?.thumbnail?.thumbnails?.getBestQuality()
                    ?: album?.thumbnail,
                explicit = renderer.badges?.find {
                    it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
                } != null
            )

        }
    }
}

suspend fun Innertube.albumPage(browseId: String, params: String? = null, guest: Boolean = false) = playlistPage(
    browseId = browseId,
    params = params,
    browseRequest = if (guest) PlaylistBrowseRequest(
        browseSessionGeneration.value, false, visitorData, true, innerTubeX.locale,
    ) else null,
)?.map { album ->
    album.url?.let { Url(it).parameters["list"] }?.let { playlistId ->
        playlistPage(browseId = "VL$playlistId", browseRequest = album.browseRequest)?.getOrNull()?.let { playlist ->
            album.copy(songsPage = playlist.songsPage)
        }
    } ?: album
    }

    ?.map { album ->

        val albumInfo = Innertube.Info(
            name = album.title,
            endpoint = NavigationEndpoint.Endpoint.Browse(
                browseId = browseId,
                params = params
            )
        )

        album.copy(
            songsPage = album.songsPage?.copy(
                items = album.songsPage.items?.map { song ->
                    song.copy(
                        authors = song.authors?.takeIf { it.isNotEmpty() } ?: album.authors,
                        album = albumInfo,
                        thumbnail = album.thumbnail
                    )
                }
            )
        )

    }
