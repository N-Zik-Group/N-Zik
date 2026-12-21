package app.n_zik.innertube.requests.library

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.Innertube.getBestQuality
import app.n_zik.innertube.models.renderers.MusicResponsiveListItemRenderer
import app.n_zik.innertube.models.renderers.MusicTwoRowItemRenderer
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.models.common.oddElements
import app.n_zik.innertube.utils.InnertubeLogger
import app.n_zik.innertube.requests.clips.items

data class LibraryPage(
    val items: List<Innertube.Item>,
    val continuation: String?,
) {
    companion object {
        fun fromMusicTwoRowItemRenderer(renderer: MusicTwoRowItemRenderer): Innertube.Item? {
            if (renderer.isPlaylist)
                InnertubeLogger.d("LibraryPage", "renderer ${renderer.menu?.menuRenderer?.items?.map { it.menuServiceItemRenderer?.text }}")
            return when {
                renderer.isAlbum -> Innertube.AlbumItem(
                    info = Innertube.Info(
                        renderer.title?.runs?.firstOrNull()?.text,
                        renderer.navigationEndpoint?.browseEndpoint
                    ),
                    authors = renderer.subtitle?.runs?.oddElements()?.map {
                        Innertube.Info(
                            name = it.text,
                            endpoint = it.navigationEndpoint?.browseEndpoint
                        )
                    },
                    year = renderer.subtitle?.runs?.lastOrNull()?.text,
                    thumbnail = renderer.thumbnailRenderer?.musicThumbnailRenderer?.thumbnail?.thumbnails?.getBestQuality()
                )

                renderer.isPlaylist -> Innertube.PlaylistItem(
                    info = Innertube.Info(
                        renderer.title?.runs?.firstOrNull()?.text,
                        renderer.navigationEndpoint?.browseEndpoint
                    ),
                    songCount = null,
                    thumbnail = renderer.thumbnailRenderer?.musicThumbnailRenderer?.thumbnail?.thumbnails?.getBestQuality(),
                    channel = null,
                    isEditable = renderer.menu?.menuRenderer?.items?.find {
                        it.menuNavigationItemRenderer?.icon?.iconType == "EDIT"
                    } != null,

                )

                renderer.isArtist -> Innertube.ArtistItem(
                    info = Innertube.Info(
                        renderer.title?.runs?.firstOrNull()?.text,
                        renderer.navigationEndpoint?.browseEndpoint
                    ),
                    thumbnail = renderer.thumbnailRenderer?.musicThumbnailRenderer?.thumbnail?.thumbnails?.getBestQuality(),
                    subscribersCountText = null
                )

                else -> null
            }
        }

        fun fromMusicResponsiveListItemRenderer(renderer: MusicResponsiveListItemRenderer): Innertube.Item? {
            return when {
                renderer.isSong -> Innertube.SongItem(
                    info = Innertube.Info(
                        renderer.flexColumns.firstOrNull()
                            ?.musicResponsiveListItemFlexColumnRenderer?.text
                            ?.runs?.firstOrNull()?.text,
                        endpoint = NavigationEndpoint.Endpoint.Watch(
                            videoId = renderer.playlistItemData?.videoId?.takeIf(String::isNotBlank)
                                ?: renderer.navigationEndpoint?.watchEndpoint?.videoId?.takeIf(String::isNotBlank)
                        )
                    ),
                    // Plain byline fragments can be play counts or timestamps.
                    authors = renderer.flexColumns.getOrNull(1)?.musicResponsiveListItemFlexColumnRenderer?.text?.runs
                        ?.filter { it.navigationEndpoint?.browseEndpoint != null }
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
                    thumbnail = renderer.thumbnail?.musicThumbnailRenderer?.thumbnail?.thumbnails?.getBestQuality()
                        ?: return null,
                    explicit = renderer.badges?.find {
                        it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
                    } != null,
                )

                renderer.isArtist -> Innertube.ArtistItem(
                    info = Innertube.Info(
                        renderer.flexColumns.firstOrNull()?.musicResponsiveListItemFlexColumnRenderer?.text?.runs?.firstOrNull()?.text,
                        renderer.navigationEndpoint?.browseEndpoint
                    ),
                    thumbnail = renderer.thumbnail?.musicThumbnailRenderer?.thumbnail?.thumbnails?.getBestQuality(),
                    subscribersCountText = null
                )

                else -> null
            }
        }

    }
}

data class LibraryContinuationPage(
    val items: List<Innertube.Item>,
    val continuation: String?,
)
