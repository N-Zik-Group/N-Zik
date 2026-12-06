package app.n_zik.innertube

import io.ktor.client.call.body

import app.n_zik.innertube.models.BrowseEndpoint
import app.n_zik.innertube.models.BrowseResponse
import app.n_zik.innertube.models.NavigationEndpoint
import app.n_zik.innertube.requests.ArtistItemsContinuationPage
import app.n_zik.innertube.requests.ArtistItemsPage
import app.n_zik.innertube.requests.ArtistPage
import app.n_zik.innertube.utils.InnertubeLogger

internal object ArtistBrowse {
    suspend fun getArtistPage(browseId: String, setLogin: Boolean): Result<ArtistPage> = runCatching {
        val response = Innertube.browse(browseId = browseId, setLogin = setLogin).body<BrowseResponse>()
        val sections = response.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()
            ?.tabRenderer?.content?.sectionListRenderer?.contents
            ?.mapNotNull(ArtistPage::fromSectionListRendererContent)
            ?: throw IllegalStateException("ArtistPage: sections not found for browseId=$browseId")

        val artistName = response.header?.musicImmersiveHeaderRenderer?.title?.runs?.firstOrNull()?.text
            ?: response.header?.musicVisualHeaderRenderer?.title?.runs?.firstOrNull()?.text
            ?: response.header?.musicHeaderRenderer?.title?.runs?.firstOrNull()?.text
            ?: throw IllegalStateException("ArtistPage: artist name not found for browseId=$browseId")

        ArtistPage(
            artist = Innertube.ArtistItem(
                info = Innertube.Info(
                    name = artistName,
                    endpoint = NavigationEndpoint.Endpoint.Browse(
                        browseId = browseId,
                        params = response.header?.musicImmersiveHeaderRenderer?.title?.runs?.firstOrNull()?.navigationEndpoint?.browseEndpoint?.params
                    )
                ),
                thumbnail = response.header?.musicImmersiveHeaderRenderer?.thumbnail?.musicThumbnailRenderer?.thumbnail?.thumbnails?.lastOrNull()
                    ?: response.header?.musicVisualHeaderRenderer?.foregroundThumbnail?.musicThumbnailRenderer?.thumbnail?.thumbnails?.lastOrNull()
                    ?: response.header?.musicDetailHeaderRenderer?.thumbnail?.musicThumbnailRenderer?.thumbnail?.thumbnails?.lastOrNull(),
                channelId = response.header?.musicImmersiveHeaderRenderer?.subscriptionButton?.subscribeButtonRenderer?.channelId,
                subscribersCountText = response.header?.musicImmersiveHeaderRenderer?.subscriptionButton?.subscribeButtonRenderer?.subscriberCountText?.runs?.firstOrNull()?.text,
            ),
            sections = sections,
            description = response.header?.musicImmersiveHeaderRenderer?.description?.runs?.firstOrNull()?.text,
            subscribers = response.header?.musicImmersiveHeaderRenderer?.subscriptionButton?.subscribeButtonRenderer?.longSubscriberCountText?.text,
            listeners = response.header?.musicImmersiveHeaderRenderer?.monthlyListenerCount?.runs?.firstOrNull()?.text
                ?: response.header?.musicVisualHeaderRenderer?.monthlyListenerCount?.runs?.firstOrNull()?.text,
            shuffleEndpoint = response.header?.musicImmersiveHeaderRenderer?.playButton?.buttonRenderer?.navigationEndpoint?.watchEndpoint,
            radioEndpoint = response.header?.musicImmersiveHeaderRenderer?.startRadioButton?.buttonRenderer?.navigationEndpoint?.watchEndpoint,
        )
    }

    suspend fun getArtistItemsPage(endpoint: BrowseEndpoint): Result<ArtistItemsPage> = runCatching {
        var response = Innertube.browse(browseId = endpoint.browseId, params = endpoint.params).body<BrowseResponse>()

        var contents = (response.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()
            ?.tabRenderer?.content?.sectionListRenderer?.contents
            ?: response.contents?.sectionListRenderer?.contents
            ?: emptyList())

        if (contents.isEmpty()) {
            val tabEndpoint = response.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()?.tabRenderer?.endpoint?.browseEndpoint
            if (tabEndpoint != null) {
                response = Innertube.browse(browseId = tabEndpoint.browseId ?: endpoint.browseId, params = tabEndpoint.params).body<BrowseResponse>()
                contents = (response.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()
                    ?.tabRenderer?.content?.sectionListRenderer?.contents
                    ?: response.contents?.sectionListRenderer?.contents
                    ?: emptyList())
            }
        }

        val matchingCarousel = contents.firstNotNullOfOrNull { content ->
            content.musicCarouselShelfRenderer?.takeIf { carousel ->
                val moreParams = carousel.header?.musicCarouselShelfBasicHeaderRenderer?.moreContentButton?.buttonRenderer?.navigationEndpoint?.browseEndpoint?.params
                val requestedParams = endpoint.params
                moreParams != null && requestedParams != null && (
                    moreParams == requestedParams ||
                    (moreParams.length > 50 && requestedParams.length > 50 && moreParams.takeLast(50) == requestedParams.takeLast(50))
                )
            }
        }

        if (matchingCarousel != null) {
            return@runCatching ArtistItemsPage(
                title = matchingCarousel.header?.musicCarouselShelfBasicHeaderRenderer?.title?.runs?.firstOrNull()?.text.orEmpty(),
                items = matchingCarousel.contents.mapNotNull {
                    it.musicTwoRowItemRenderer?.let { renderer ->
                        ArtistItemsPage.fromMusicTwoRowItemRenderer(renderer)
                    } ?: it.musicResponsiveListItemRenderer?.let { renderer ->
                        ArtistItemsPage.fromMusicResponsiveListItemRenderer(renderer)
                    }
                },
                continuation = null
            )
        }

        val gridRenderer = contents.firstNotNullOfOrNull { it.gridRenderer }
        val musicShelfRenderer = contents.firstNotNullOfOrNull { it.musicShelfRenderer }
        val musicPlaylistShelfRenderer = contents.firstNotNullOfOrNull { it.musicPlaylistShelfRenderer }

        when {
            gridRenderer != null -> {
                ArtistItemsPage(
                    title = gridRenderer.header?.gridHeaderRenderer?.title?.runs?.firstOrNull()?.text.orEmpty(),
                    // Missing grid rows must still fail through Result.
                    items = gridRenderer.items!!.mapNotNull {
                        it.musicTwoRowItemRenderer?.let { renderer ->
                            ArtistItemsPage.fromMusicTwoRowItemRenderer(renderer)
                        }
                    },
                    continuation = gridRenderer.nextPageToken()
                )
            }
            musicShelfRenderer != null -> {
                val headerTitle = response.header?.musicHeaderRenderer?.title?.runs?.firstOrNull()?.text
                ArtistItemsPage.fromMusicShelfRenderer(musicShelfRenderer, headerTitle)
            }
            musicPlaylistShelfRenderer != null -> {
                ArtistItemsPage(
                    title = response.header?.musicHeaderRenderer?.title?.runs?.firstOrNull()?.text.orEmpty(),
                    // Missing playlist shelf rows must still fail through Result.
                    items = musicPlaylistShelfRenderer.contents?.mapNotNull {
                        it.musicResponsiveListItemRenderer?.let { it1 ->
                            ArtistItemsPage.fromMusicResponsiveListItemRenderer(it1)
                        }
                    }!!,
                    continuation = musicPlaylistShelfRenderer.contents?.lastOrNull()
                        ?.continuationItemRenderer?.continuationEndpoint?.continuationCommand?.token
                )
            }
            else -> {
                ArtistItemsPage(
                    title = response.header?.musicHeaderRenderer?.title?.runs?.firstOrNull()?.text.orEmpty(),
                    items = emptyList(),
                    continuation = null
                )
            }
        }
    }.onFailure {
        InnertubeLogger.e("YtMusic", "getArtistItemsPage() error", it)
    }

    suspend fun getArtistItemsContinuation(continuation: String): Result<ArtistItemsContinuationPage?> = runCatching {
        val response = Innertube.browse(
            continuation = continuation,
            setLogin = true
        ).body<BrowseResponse>()

        parseArtistItemsContinuation(response)
    }.onFailure {
        InnertubeLogger.e("YtMusic", "getArtistItemsContinuation error", it)
    }

    fun parseArtistItemsContinuation(response: BrowseResponse): ArtistItemsContinuationPage? {
        val grid = response.continuationContents?.gridContinuation
        val appended = response.onResponseReceivedActions.orEmpty()
            .mapNotNull { it.appendContinuationItemsAction?.continuationItems }
        return when {
            grid != null -> ArtistItemsContinuationPage(
                items = grid.items.orEmpty().mapNotNull { item ->
                    item.musicTwoRowItemRenderer?.let(ArtistItemsPage.Companion::fromMusicTwoRowItemRenderer)
                },
                continuation = grid.nextPageToken(),
            )
            appended.isNotEmpty() -> {
                val rows = appended.flatten()
                ArtistItemsContinuationPage(
                    items = rows.mapNotNull { row ->
                        row.musicTwoRowItemRenderer?.let(ArtistItemsPage.Companion::fromMusicTwoRowItemRenderer)
                            ?: row.musicResponsiveListItemRenderer?.let(ArtistItemsPage.Companion::fromMusicResponsiveListItemRenderer)
                    },
                    continuation = rows.asReversed().firstNotNullOfOrNull { row ->
                        row.continuationItemRenderer?.continuationEndpoint?.continuationCommand?.token
                    },
                )
            }
            else -> null
        }
    }
}
