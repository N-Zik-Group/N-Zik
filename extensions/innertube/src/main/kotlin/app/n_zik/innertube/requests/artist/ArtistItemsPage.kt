package app.n_zik.innertube.requests.artist

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.browse.PlaylistBrowseParsing
import app.n_zik.innertube.models.renderers.MusicResponsiveListItemRenderer
import app.n_zik.innertube.models.renderers.MusicShelfRenderer
import app.n_zik.innertube.models.renderers.MusicTwoRowItemRenderer
import app.n_zik.innertube.utils.from
import app.n_zik.innertube.requests.clips.items

data class ArtistItemsPage(
    val title: String,
    val items: List<Innertube.Item>,
    val continuation: String?,
    private val completedContinuations: Set<String> = emptySet(),
    internal val siblings: List<String> = emptyList(),
) {
    val canResume: Boolean get() = !continuation.isNullOrBlank() && continuation !in completedContinuations

    internal fun continuationHistory(): MutableSet<String> = completedContinuations.toMutableSet()

    companion object {
        fun fromMusicResponsiveListItemRenderer(renderer: MusicResponsiveListItemRenderer): Innertube.SongItem? =
            parseArtistSong(renderer)

        internal fun fromMusicResponsiveArtistItem(renderer: MusicResponsiveListItemRenderer): Innertube.Item? {
            val endpoint = renderer.navigationEndpoint?.browseEndpoint ?: return fromMusicResponsiveListItemRenderer(renderer)
            val browseId = endpoint.browseId?.takeIf(String::isNotBlank)
                ?: return fromMusicResponsiveListItemRenderer(renderer)
            val title = renderer.flexColumns.firstOrNull()?.musicResponsiveListItemFlexColumnRenderer?.text?.runs
                ?.firstOrNull()?.text
            val thumbnail = renderer.thumbnail?.musicThumbnailRenderer?.thumbnail?.thumbnails?.lastOrNull()
            return when {
                endpoint.type == "MUSIC_PAGE_TYPE_ALBUM" || browseId.startsWith("MPRE") -> Innertube.AlbumItem(
                    info = Innertube.Info(title, endpoint),
                    authors = null,
                    year = null,
                    thumbnail = thumbnail,
                )
                endpoint.type == "MUSIC_PAGE_TYPE_PLAYLIST" || browseId.startsWith("VL") -> Innertube.PlaylistItem(
                    info = Innertube.Info(title, endpoint),
                    songCount = null,
                    thumbnail = thumbnail,
                    channel = null,
                    isEditable = false,
                )
                else -> fromMusicResponsiveListItemRenderer(renderer)
            }
        }

        fun fromMusicTwoRowItemRenderer(renderer: MusicTwoRowItemRenderer): Innertube.Item? {
            val explicit = renderer.subtitleBadges.orEmpty().any {
                it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
            }
            return when {
                renderer.isAlbum || renderer.navigationEndpoint?.browseEndpoint?.browseId?.startsWith("MPRE") == true ->
                    Innertube.AlbumItem(
                        info = Innertube.Info(
                            renderer.title?.runs?.firstOrNull()?.text,
                            renderer.navigationEndpoint?.browseEndpoint
                        ),
                        authors = null,
                        year = renderer.subtitle?.runs?.lastOrNull()?.text,
                        thumbnail = renderer.thumbnailRenderer?.musicThumbnailRenderer?.thumbnail?.thumbnails?.lastOrNull(),
                    )
                renderer.isSong -> {
                    val subtitleParts = renderer.subtitle?.splitBySeparator() ?: emptyList()
                    Innertube.VideoItem(
                        explicit = explicit,
                        info = Innertube.Info(
                            renderer.title?.runs?.firstOrNull()?.text,
                            renderer.navigationEndpoint?.watchEndpoint
                        ),
                        authors = subtitleParts.getOrNull(0)?.map {
                            Innertube.Info(
                                name = it.text,
                                endpoint = it.navigationEndpoint?.browseEndpoint
                            )
                        },
                        durationText = subtitleParts.getOrNull(
                            if (subtitleParts.size >= 3) subtitleParts.lastIndex else -1
                        )?.firstOrNull()?.text,
                        thumbnail = renderer.thumbnailRenderer?.musicThumbnailRenderer?.thumbnail?.thumbnails?.lastOrNull(),
                        viewsText = subtitleParts.getOrNull(
                            if (subtitleParts.size >= 3) subtitleParts.lastIndex - 1
                            else if (subtitleParts.size == 2) 1
                            else -1
                        )?.firstOrNull()?.text,
                    )
                }
                renderer.isVideo -> {
                    val subtitleParts = renderer.subtitle?.splitBySeparator() ?: emptyList()
                    Innertube.VideoItem(
                        explicit = explicit,
                        info = Innertube.Info(
                            renderer.title?.runs?.firstOrNull()?.text,
                            renderer.navigationEndpoint?.watchEndpoint
                        ),
                        authors = listOfNotNull(
                            subtitleParts.getOrNull(0)?.firstOrNull()?.let {
                                Innertube.Info(it.text, it.navigationEndpoint?.browseEndpoint)
                            }
                        ),
                        viewsText = subtitleParts.getOrNull(1)?.firstOrNull()?.text,
                        thumbnail = renderer.thumbnailRenderer?.musicThumbnailRenderer?.thumbnail?.thumbnails?.lastOrNull(),
                        durationText = null,
                    )
                }
                renderer.isArtist -> Innertube.ArtistItem(
                    info = Innertube.Info(
                        renderer.title?.runs?.firstOrNull()?.text,
                        renderer.navigationEndpoint?.browseEndpoint
                    ),
                    subscribersCountText = renderer.subtitle?.runs?.firstOrNull()?.text,
                    thumbnail = renderer.thumbnailRenderer?.musicThumbnailRenderer?.thumbnail?.thumbnails?.lastOrNull()
                )
                renderer.isPlaylist -> {
                    val subtitleParts = renderer.subtitle?.splitBySeparator() ?: emptyList()
                    val authorName = subtitleParts.getOrNull(1)?.firstOrNull()?.text
                    val viewsText = subtitleParts.getOrNull(2)?.firstOrNull()?.text
                    val isSongCount = viewsText?.contains("song", ignoreCase = true) == true
                    val channelName = if (!isSongCount) {
                        listOfNotNull(authorName, viewsText).joinToString(" • ").takeIf { it.isNotBlank() }
                    } else {
                        authorName
                    }
                    Innertube.PlaylistItem(
                        info = Innertube.Info(
                            renderer.title?.runs?.firstOrNull()?.text,
                            renderer.navigationEndpoint?.browseEndpoint
                        ),
                        songCount = if (isSongCount) viewsText?.filter { it.isDigit() }?.toIntOrNull() else null,
                        thumbnail = renderer.thumbnailRenderer?.musicThumbnailRenderer?.thumbnail?.thumbnails?.lastOrNull(),
                        channel = channelName?.let { Innertube.Info(it, null) },
                        isEditable = false
                    )
                }
                else -> null
            }?.takeIf {
                try {
                    it.key // Test if key getter crashes
                    true
                } catch (e: Exception) {
                    false
                }
            }
        }

        fun fromMusicShelfRenderer(renderer: MusicShelfRenderer, headerTitle: String? = null): ArtistItemsPage {
            return ArtistItemsPage(
                title = renderer.title?.runs?.firstOrNull()?.text ?: headerTitle.orEmpty(),
                items = renderer.contents?.mapNotNull { content ->
                    val item = content.musicResponsiveListItemRenderer?.let(::fromMusicResponsiveArtistItem)
                    if (item == null || item is Innertube.SongItem && item.album == null) {
                        Innertube.VideoItem.from(content) ?: item
                    } else item
                }.orEmpty(),
                continuation = PlaylistBrowseParsing.playlistContinuationToken(renderer.continuations, renderer.contents)
            )
        }
    }
}

data class ArtistItemsContinuationPage(
    val items: List<Innertube.Item>,
    val continuation: String?,
    internal val siblings: List<String> = emptyList(),
)
