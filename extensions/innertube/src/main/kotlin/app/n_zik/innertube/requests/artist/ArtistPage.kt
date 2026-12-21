package app.n_zik.innertube.requests.artist

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.browse.PlaylistBrowseParsing
import app.n_zik.innertube.models.renderers.MusicCarouselShelfRenderer
import app.n_zik.innertube.models.renderers.MusicResponsiveListItemRenderer
import app.n_zik.innertube.models.renderers.MusicShelfRenderer
import app.n_zik.innertube.models.renderers.MusicTwoRowItemRenderer
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.models.renderers.SectionListRenderer
import app.n_zik.innertube.utils.completed
import app.n_zik.innertube.requests.clips.items

data class ArtistSection(
    val title: String,
    val items: List<Innertube.Item>,
    val moreEndpoint: NavigationEndpoint.Endpoint.Browse?,
    val continuation: String? = null,
    internal val completedContinuations: Set<String> = emptySet(),
) {
    /** Whether the inline catalogue can continue from its current cursor. */
    val canResumeInlineItems: Boolean
        get() = !continuation.isNullOrBlank() && moreEndpoint?.browseId.isNullOrBlank() &&
            continuation !in completedContinuations
}

suspend fun ArtistSection.completeInlineItems(
    canContinue: () -> Boolean,
    load: suspend (ArtistItemsPage) -> ArtistItemsPage = { source ->
        Result.success(source).completed(canContinue).getOrThrow()
    },
): ArtistSection {
    if (!canResumeInlineItems) return this
    val page = load(ArtistItemsPage(title, items, continuation, completedContinuations))
    return copy(
        items = page.items.distinctBy { it::class to it.key },
        continuation = page.continuation,
        completedContinuations = page.continuationHistory(),
    )
}

data class ArtistPage(
    val artist: Innertube.ArtistItem,
    val sections: List<ArtistSection>,
    val description: String?,
    val subscribers: String?,
    val listeners: String?,
    val shuffleEndpoint: NavigationEndpoint.Endpoint.Watch?,
    val radioEndpoint: NavigationEndpoint.Endpoint.Watch?,
) {
    fun withUpdatedVideoDurations(durations: Map<String, String?>): ArtistPage {
        return copy(
            sections = sections.map { section ->
                section.copy(
                    items = section.items.map { item ->
                        if (item is Innertube.VideoItem && durations.containsKey(item.key)) {
                            item.copy(durationText = durations[item.key] ?: item.durationText)
                        } else if (item is Innertube.SongItem && durations.containsKey(item.key)) {
                            item.copy(durationText = durations[item.key] ?: item.durationText)
                        } else {
                            item
                        }
                    }
                )
            }
        )
    }

    companion object {
        fun fromSectionListRendererContent(content: SectionListRenderer.Content): ArtistSection? {
            return when {
                content.musicShelfRenderer != null -> fromMusicShelfRenderer(content.musicShelfRenderer)
                content.musicCarouselShelfRenderer != null -> fromMusicCarouselShelfRenderer(content.musicCarouselShelfRenderer)
                else -> null
            }
        }

        private fun fromMusicShelfRenderer(renderer: MusicShelfRenderer): ArtistSection? {
            val continuation = runCatching {
                PlaylistBrowseParsing.playlistContinuationToken(renderer.continuations, renderer.contents)
            }.getOrNull()
            val items = renderer.contents.orEmpty().mapNotNull { item ->
                item.musicResponsiveListItemRenderer?.let(::fromMusicResponsiveListItemRenderer)
            }
            if (items.isEmpty() && continuation == null) return null
            return ArtistSection(
                title = renderer.title?.runs?.firstOrNull()?.text ?: "",
                items = items,
                moreEndpoint = renderer.title?.runs?.firstOrNull()?.navigationEndpoint?.browseEndpoint,
                continuation = continuation,
            )
        }

        private fun fromMusicCarouselShelfRenderer(renderer: MusicCarouselShelfRenderer): ArtistSection? {
            return ArtistSection(
                title = renderer.header?.musicCarouselShelfBasicHeaderRenderer?.title?.runs?.firstOrNull()?.text ?: return null,
                items = renderer.contents.mapNotNull {
                    it.musicTwoRowItemRenderer?.let { renderer ->
                        fromMusicTwoRowItemRenderer(renderer)
                    }
                }.ifEmpty { null } ?: return null,
                moreEndpoint = renderer.header.musicCarouselShelfBasicHeaderRenderer.moreContentButton?.buttonRenderer?.navigationEndpoint?.browseEndpoint
            )
        }

        private fun fromMusicResponsiveListItemRenderer(renderer: MusicResponsiveListItemRenderer): Innertube.SongItem? =
            parseArtistSong(renderer)

        private fun fromMusicTwoRowItemRenderer(renderer: MusicTwoRowItemRenderer): Innertube.Item? {
            fun hasExplicitBadge() = renderer.subtitleBadges.orEmpty().any {
                it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
            }
            return when {
                renderer.isSong -> {
                    Innertube.SongItem(
                        info = Innertube.Info(
                            renderer.title?.runs?.firstOrNull()?.text,
                            renderer.navigationEndpoint?.watchEndpoint
                        ),
                        authors = renderer.subtitle?.runs?.map {
                            Innertube.Info(
                                name = it.text,
                                endpoint = it.navigationEndpoint?.browseEndpoint
                            )
                        },
                        album = null,
                        durationText = null,
                        thumbnail = renderer.thumbnailRenderer?.musicThumbnailRenderer?.thumbnail?.thumbnails?.lastOrNull(),
                        explicit = hasExplicitBadge(),
                    )
                }

                renderer.isAlbum -> {
                    Innertube.AlbumItem(
                        info = Innertube.Info(
                            renderer.title?.runs?.firstOrNull()?.text,
                            renderer.navigationEndpoint?.browseEndpoint
                        ),
                        authors = null,
                        year = renderer.subtitle?.runs?.lastOrNull()?.text,
                        thumbnail = renderer.thumbnailRenderer?.musicThumbnailRenderer?.thumbnail?.thumbnails?.lastOrNull(),
//                        explicit = renderer.subtitleBadges?.find {
//                            it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
//                        } != null
                    )
                }

                renderer.isPlaylist -> {
                    // Playlist from YouTube Music
                    Innertube.PlaylistItem(
                        info = Innertube.Info(
                            renderer.title?.runs?.firstOrNull()?.text,
                            renderer.navigationEndpoint?.browseEndpoint
                        ),
                        songCount = null,
                        thumbnail = renderer.thumbnailRenderer?.musicThumbnailRenderer?.thumbnail?.thumbnails?.lastOrNull(),
                        channel = null,
                        isEditable = false
                    )
                }

                renderer.isVideo -> {
                    val subtitleParts = renderer.subtitle?.splitBySeparator() ?: emptyList()
                    Innertube.VideoItem(
                        explicit = hasExplicitBadge(),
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
                        )?.firstOrNull()?.text
                    )
                }

                renderer.isArtist -> {
                    Innertube.ArtistItem(
                        info = Innertube.Info(
                            renderer.title?.runs?.firstOrNull()?.text,
                            renderer.navigationEndpoint?.browseEndpoint
                        ),
                        thumbnail = renderer.thumbnailRenderer?.musicThumbnailRenderer?.thumbnail?.thumbnails?.lastOrNull(),
                        subscribersCountText = null,
                    )
                }

                else -> null
            }
        }
    }
}
