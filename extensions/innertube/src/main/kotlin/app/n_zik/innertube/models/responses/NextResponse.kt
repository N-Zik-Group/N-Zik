package app.n_zik.innertube.models.responses

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames
import kotlinx.serialization.json.JsonObject

import app.n_zik.innertube.models.common.Continuation
import app.n_zik.innertube.models.common.Runs
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.models.renderers.Badges
import app.n_zik.innertube.models.renderers.MusicShelfRenderer
import app.n_zik.innertube.models.renderers.Thumbnail
import app.n_zik.innertube.models.renderers.ThumbnailRenderer
import app.n_zik.innertube.models.renderers.Thumbnails

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class NextResponse(
    val contents: Contents? = null,
    val continuationContents: ContinuationContents? = null,
    val playlistPanelContinuation: MusicQueueRenderer.Content.PlaylistPanelRenderer? = null,
) {
    @Serializable
    data class ContinuationContents(
        val playlistPanelContinuation: MusicQueueRenderer.Content.PlaylistPanelRenderer? = null,
    )

    @Serializable
    data class MusicQueueRenderer(
        val content: Content?,
        val subHeaderChipCloud: JsonObject? = null,
    ) {
        @Serializable
        data class Content(
            @JsonNames("playlistPanelContinuation")
            val playlistPanelRenderer: PlaylistPanelRenderer?
        ) {
            @Serializable
            data class PlaylistPanelRenderer(
                val contents: List<Content>? = null,
                val continuations: List<Continuation>? = null,
                val playlistId: String? = null,
            ) {
                @Serializable
                data class Content(
                    val playlistPanelVideoRenderer: PlaylistPanelVideoRenderer? = null,
                    val playlistPanelVideoWrapperRenderer: Wrapper? = null,
                    val automixPreviewVideoRenderer: AutomixPreviewVideoRenderer?,
                    val continuationItemRenderer: MusicShelfRenderer.Content.ContinuationItemRenderer? = null,
                ) {

                    val video: PlaylistPanelVideoRenderer?
                        get() = playlistPanelVideoRenderer ?: playlistPanelVideoWrapperRenderer?.primaryRenderer?.playlistPanelVideoRenderer

                    @Serializable
                    data class Wrapper(val primaryRenderer: Primary? = null) {
                        @Serializable
                        data class Primary(val playlistPanelVideoRenderer: PlaylistPanelVideoRenderer? = null)
                    }

                    @Serializable
                    data class AutomixPreviewVideoRenderer(
                        val content: Content?
                    ) {
                        @Serializable
                        data class Content(
                            val automixPlaylistVideoRenderer: AutomixPlaylistVideoRenderer?
                        ) {
                            @Serializable
                            data class AutomixPlaylistVideoRenderer(
                                val navigationEndpoint: NavigationEndpoint?
                            )
                        }
                    }
                }
            }
        }
    }

    @Serializable
    data class Contents(
        val singleColumnMusicWatchNextResultsRenderer: SingleColumnMusicWatchNextResultsRenderer? = null,
        val twoColumnWatchNextResults: TwoColumnWatchNextResults? = null
    ) {
        @Serializable
        data class SingleColumnMusicWatchNextResultsRenderer(
            val tabbedRenderer: TabbedRenderer?
        ) {
            @Serializable
            data class TabbedRenderer(
                val watchNextTabbedResultsRenderer: WatchNextTabbedResultsRenderer?
            ) {
                @Serializable
                data class WatchNextTabbedResultsRenderer(
                    val tabs: List<Tab>?
                ) {
                    @Serializable
                    data class Tab(
                        val tabRenderer: TabRenderer?
                    ) {
                        @Serializable
                        data class TabRenderer(
                            val content: Content?,
                            val endpoint: NavigationEndpoint?,
                            val title: String?
                        ) {
                            @Serializable
                            data class Content(
                                val musicQueueRenderer: MusicQueueRenderer?
                            )
                        }
                    }
                }
            }
        }

        @Serializable
        data class TwoColumnWatchNextResults(
            val results: Results?
        ) {
            @Serializable
            data class Results(
                val results: InnerResults?
            ) {
                @Serializable
                data class InnerResults(
                    val content: List<ContentItem>?
                ) {
                    @Serializable
                    data class ContentItem(
                        val videoSecondaryInfoRenderer: VideoSecondaryInfoRenderer?,
                        val videoPrimaryInfoRenderer: VideoPrimaryInfoRenderer?
                    ) {
                        @Serializable
                        data class VideoSecondaryInfoRenderer(
                            val owner: Owner?,
                            val attributedDescription: AttributedDescription?
                        ) {
                            @Serializable
                            data class Owner(
                                val videoOwnerRenderer: VideoOwnerRenderer?
                            ) {
                                @Serializable
                                data class VideoOwnerRenderer(
                                    val title: Runs?,
                                    val navigationEndpoint: NavigationEndpoint?,
                                    val thumbnail: Thumbnails?,
                                    val subscriberCountText: Runs?
                                )
                            }
                            @Serializable
                            data class AttributedDescription(
                                val content: String?
                            )
                        }

                        @Serializable
                        data class VideoPrimaryInfoRenderer(
                            val title: Runs?,
                            val dateText: Runs?,
                            val viewCount: ViewCount?,
                            val videoActions: VideoActions?
                        ) {
                            @Serializable
                            data class ViewCount(
                                val videoViewCountRenderer: VideoViewCountRenderer?
                            ) {
                                @Serializable
                                data class VideoViewCountRenderer(
                                    val viewCount: Runs?,
                                    val shortViewCount: Runs?
                                )
                            }

                            @Serializable
                            data class VideoActions(
                                val menuRenderer: MenuRenderer?
                            ) {
                                @Serializable
                                data class MenuRenderer(
                                    val topLevelButtons: List<TopLevelButton>?
                                ) {
                                    @Serializable
                                    data class TopLevelButton(
                                        val segmentedLikeDislikeButtonRenderer: SegmentedLikeDislikeButtonRenderer?,
                                        val toggleButtonRenderer: ToggleButtonRenderer?
                                    ) {
                                        @Serializable
                                        data class SegmentedLikeDislikeButtonRenderer(
                                            val likeButton: LikeButton?,
                                            val dislikeButton: DislikeButton?
                                        ) {
                                            @Serializable
                                            data class LikeButton(
                                                val toggleButtonRenderer: ToggleButtonRenderer?
                                            )
                                            @Serializable
                                            data class DislikeButton(
                                                val toggleButtonRenderer: ToggleButtonRenderer?
                                            )
                                        }
                                        @Serializable
                                        data class ToggleButtonRenderer(
                                            val defaultText: Runs?
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Serializable
data class GetQueueResponse(
    val queueDatas: List<QueueData>?,
) {
    @Serializable
    data class QueueData(
        val content: NextResponse.MusicQueueRenderer.Content.PlaylistPanelRenderer.Content?
    )
}

@Serializable
data class PlaylistPanelVideoRenderer(
    val title: Runs?,
    val longBylineText: Runs?,
    val shortBylineText: Runs?,
    val lengthText: Runs?,
    val badges: List<Badges> = emptyList(),
    val navigationEndpoint: NavigationEndpoint?,
    val thumbnail: ThumbnailRenderer.MusicThumbnailRenderer.Thumbnail?,
    val videoId: String? = null,
)
