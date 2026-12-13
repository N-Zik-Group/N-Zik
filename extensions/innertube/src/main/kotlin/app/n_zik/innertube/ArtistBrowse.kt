package app.n_zik.innertube

import java.util.UUID

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json

import app.n_zik.innertube.models.BrowseEndpoint
import app.n_zik.innertube.models.BrowseResponse
import app.n_zik.innertube.models.MusicCarouselShelfRenderer
import app.n_zik.innertube.models.MusicShelfRenderer
import app.n_zik.innertube.models.NavigationEndpoint
import app.n_zik.innertube.models.SectionListRenderer
import app.n_zik.innertube.models.Tabs
import app.n_zik.innertube.requests.ArtistItemsContinuationPage
import app.n_zik.innertube.requests.ArtistItemsPage
import app.n_zik.innertube.requests.ArtistPage
import app.n_zik.innertube.utils.InnertubeLogger

internal object ArtistBrowse {
    private class CatalogueScope(val source: InnerTube, val generation: Long, val login: Boolean) {
        val id: String = UUID.randomUUID().toString()

        fun cursor(token: String?): String? = cursor(listOfNotNull(token))

        fun cursor(tokens: List<String>): String? = tokens.distinct().takeIf { it.isNotEmpty() }?.let {
            "$id:${Json.encodeToString(it)}"
        }

        fun isCurrent(): Boolean = Innertube.innerTubeX === source &&
            Innertube.browseSessionGeneration.value == generation
    }

    // Both login variants belong to the same current transport and account generation.
    private val scopes = mutableMapOf<Boolean, CatalogueScope>()

    suspend fun getArtistPage(browseId: String, setLogin: Boolean): Result<ArtistPage> = runCatching {
        val scope = catalogueScope(setLogin)
        val response = browseCatalogue(scope, browseId = browseId)
        val sections = response.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()
            ?.tabRenderer?.content?.sectionListRenderer?.contents
            ?.mapNotNull { row ->
                val section = ArtistPage.fromSectionListRendererContent(row) ?: return@mapNotNull null
                val tokens = row.musicCarouselShelfRenderer?.nextPageTokens() ?: listOfNotNull(section.continuation)
                section.copy(continuation = scope.cursor(tokens))
            }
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
        val scope = catalogueScope()
        var response = browseCatalogue(scope, browseId = endpoint.browseId, params = endpoint.params)

        var section = response.artistItemsSection(endpoint.params)
        if (section?.contents.isNullOrEmpty()) {
            val tabEndpoint = response.artistTabs().firstNotNullOfOrNull { it.endpoint?.browseEndpoint }
            if (tabEndpoint != null) {
                response = browseCatalogue(
                    scope,
                    browseId = tabEndpoint.browseId ?: endpoint.browseId,
                    params = tabEndpoint.params,
                )
                section = response.artistItemsSection(endpoint.params)
            }
        }
        val contents = section?.contents.orEmpty()

        val matchingCarousel = contents.firstNotNullOfOrNull { content ->
            content.matchingArtistCarousel(endpoint.params)
        }

        val gridRenderer = contents.firstNotNullOfOrNull { it.gridRenderer }
        val musicShelfRenderer = contents.firstNotNullOfOrNull { it.musicShelfRenderer }
        val musicPlaylistShelfRenderer = contents.firstNotNullOfOrNull { it.musicPlaylistShelfRenderer }

        if (matchingCarousel != null && gridRenderer == null) {
            return@runCatching ArtistItemsPage(
                title = matchingCarousel.header?.musicCarouselShelfBasicHeaderRenderer?.title?.runs?.firstOrNull()?.text.orEmpty(),
                items = matchingCarousel.artistItems(),
                continuation = scope.cursor(
                    matchingCarousel.nextPageTokens() + if (contents.size == 1) {
                        section?.continuations.orEmpty().mapNotNull { it.nextContinuationData?.continuation?.takeIf(String::isNotBlank) }
                    } else emptyList(),
                ),
            )
        }

        val outerToken = if (contents.count {
                it.gridRenderer != null || it.musicShelfRenderer != null || it.musicPlaylistShelfRenderer != null
            } == 1
        ) PlaylistBrowseParsing.playlistContinuationToken(section?.continuations) else null
        when {
            gridRenderer != null -> {
                ArtistItemsPage(
                    title = gridRenderer.header?.gridHeaderRenderer?.title?.runs?.firstOrNull()?.text.orEmpty(),
                    items = requireNotNull(gridRenderer.items).mapNotNull {
                        it.musicTwoRowItemRenderer?.let { renderer ->
                            ArtistItemsPage.fromMusicTwoRowItemRenderer(renderer)
                        }
                    },
                    continuation = scope.cursor(gridRenderer.nextPageTokens() + listOfNotNull(outerToken)),
                )
            }
            musicShelfRenderer != null -> {
                val headerTitle = response.header?.musicHeaderRenderer?.title?.runs?.firstOrNull()?.text
                val page = ArtistItemsPage.fromMusicShelfRenderer(musicShelfRenderer, headerTitle)
                page.copy(continuation = scope.cursor(page.continuation ?: outerToken))
            }
            musicPlaylistShelfRenderer != null -> {
                ArtistItemsPage(
                    title = response.header?.musicHeaderRenderer?.title?.runs?.firstOrNull()?.text.orEmpty(),
                    items = requireNotNull(musicPlaylistShelfRenderer.contents).artistItems(),
                    continuation = scope.cursor(PlaylistBrowseParsing.playlistContinuationToken(
                        musicPlaylistShelfRenderer.continuations,
                        musicPlaylistShelfRenderer.contents,
                    ) ?: outerToken),
                )
            }
            else -> {
                val emptySection = requireNotNull(section) { "Missing artist catalogue section" }
                require(emptySection.contents?.isEmpty() == true) { "Missing artist catalogue contents" }
                ArtistItemsPage(
                    title = response.header?.musicHeaderRenderer?.title?.runs?.firstOrNull()?.text.orEmpty(),
                    items = emptyList(),
                    continuation = scope.cursor(PlaylistBrowseParsing.playlistContinuationToken(emptySection.continuations)),
                )
            }
        }
    }.onFailure {
        InnertubeLogger.e("YtMusic", "getArtistItemsPage() error", it)
    }

    suspend fun getArtistItemsContinuation(continuation: String): Result<ArtistItemsContinuationPage?> = runCatching {
        val scope = cursorScope(continuation)
            ?: throw CancellationException("Artist catalogue browse scope changed")
        val pending = Json.decodeFromString<List<String>>(continuation.substringAfter(':'))
        val response = browseCatalogue(scope, continuation = pending.first())
        parseArtistItemsContinuation(response)?.let { page ->
            val tokens = pending.drop(1) + listOfNotNull(page.continuation) + page.siblings
            page.copy(continuation = scope.cursor(tokens), siblings = emptyList())
        }
    }.onFailure {
        InnertubeLogger.e("YtMusic", "getArtistItemsContinuation error", it)
    }

    suspend fun loadArtistCatalogue(
        load: suspend (suspend (String?, String?) -> BrowseResponse) -> ArtistItemsPage,
    ): ArtistItemsPage {
        val scope = catalogueScope()
        val page = load { id, params -> browseCatalogue(scope, browseId = id, params = params) }
        return page.copy(continuation = scope.cursor(listOfNotNull(page.continuation) + page.siblings), siblings = emptyList())
    }

    fun isCursorCurrent(continuation: String): Boolean = cursorScope(continuation) != null

    fun parseArtistItemsContinuation(response: BrowseResponse): ArtistItemsContinuationPage? {
        val continuation = response.continuationContents
        continuation?.musicCarouselShelfContinuation?.let { carousel ->
            val tokens = carousel.nextPageTokens()
            return ArtistItemsContinuationPage(carousel.artistItems(), tokens.firstOrNull(), tokens.drop(1))
        }
        val grid = continuation?.gridContinuation
        if (grid != null) {
            val tokens = grid.nextPageTokens()
            return ArtistItemsContinuationPage(
                items = requireNotNull(grid.items).mapNotNull { item ->
                    item.musicTwoRowItemRenderer?.let(ArtistItemsPage.Companion::fromMusicTwoRowItemRenderer)
                },
                continuation = tokens.firstOrNull(),
                siblings = tokens.drop(1),
            )
        }

        val playlistShelf = continuation?.musicPlaylistShelfContinuation
        val shelf = continuation?.musicShelfContinuation
        if (playlistShelf != null) {
            val rows = requireNotNull(playlistShelf.contents)
            return ArtistItemsContinuationPage(
                rows.artistItems(),
                PlaylistBrowseParsing.playlistContinuationToken(playlistShelf.continuations, rows),
            )
        }
        if (shelf != null) {
            requireNotNull(shelf.contents)
            val page = ArtistItemsPage.fromMusicShelfRenderer(shelf)
            return ArtistItemsContinuationPage(page.items, page.continuation)
        }

        val section = continuation?.sectionListContinuation
        if (section != null) {
            val rows = requireNotNull(section.contents)
            require(rows.isEmpty() || rows.any {
                it.gridRenderer != null || it.musicCarouselShelfRenderer != null ||
                    it.musicPlaylistShelfRenderer?.contents != null || it.musicShelfRenderer?.contents != null
            }) { "Unknown artist continuation section" }
            val items = rows.flatMap { row ->
                row.musicCarouselShelfRenderer?.artistItems().orEmpty() + row.gridRenderer?.items.orEmpty().mapNotNull { item ->
                    item.musicTwoRowItemRenderer?.let(ArtistItemsPage.Companion::fromMusicTwoRowItemRenderer)
                } + (row.musicPlaylistShelfRenderer?.contents ?: row.musicShelfRenderer?.contents).orEmpty().artistItems()
            }
            val tokens = (
                listOfNotNull(PlaylistBrowseParsing.playlistContinuationToken(section.continuations)) +
                    rows.flatMap { row ->
                        row.musicCarouselShelfRenderer?.nextPageTokens()
                            ?: row.gridRenderer?.nextPageTokens()
                            ?: listOfNotNull(PlaylistBrowseParsing.playlistContinuationToken(
                                row.musicPlaylistShelfRenderer?.continuations ?: row.musicShelfRenderer?.continuations,
                                row.musicPlaylistShelfRenderer?.contents ?: row.musicShelfRenderer?.contents,
                            ))
                    }
            ).distinct()
            return ArtistItemsContinuationPage(items, tokens.firstOrNull(), tokens.drop(1))
        }

        val appended = (response.onResponseReceivedActions.orEmpty() + response.onResponseReceivedCommands.orEmpty())
            .mapNotNull { it.appendContinuationItemsAction?.continuationItems }
            .distinct()
        if (appended.isEmpty()) return null
        val rows = appended.flatten()
        require(rows.all {
            it.musicTwoRowItemRenderer != null || it.musicResponsiveListItemRenderer != null ||
                it.continuationItemRenderer != null
        }) { "Unknown artist continuation row" }
        val tokens = rows.mapNotNull { it.continuationItemRenderer }.map {
            requireNotNull(it.continuationEndpoint?.continuationCommand?.token?.takeIf(String::isNotBlank))
        }.distinct()
        return ArtistItemsContinuationPage(
            items = rows.mapNotNull { row ->
                row.musicTwoRowItemRenderer?.let(ArtistItemsPage.Companion::fromMusicTwoRowItemRenderer)
                    ?: row.musicResponsiveListItemRenderer?.let(ArtistItemsPage.Companion::fromMusicResponsiveArtistItem)
            },
            continuation = tokens.firstOrNull(),
            siblings = tokens.drop(1),
        )
    }

    private suspend fun catalogueScope(setLogin: Boolean = false): CatalogueScope {
        val generation = Innertube.browseSessionGeneration.value
        Innertube.ensureVisitorData()
        return synchronized(Innertube) {
            check(generation == Innertube.browseSessionGeneration.value) { "Artist session changed" }
            scopes.values.removeAll { !it.isCurrent() }
            val login = setLogin || Innertube.useLoginForBrowse
            scopes.getOrPut(login) {
                CatalogueScope(Innertube.innerTubeX, Innertube.browseSessionGeneration.value, login)
            }
        }
    }

    private fun cursorScope(cursor: String): CatalogueScope? = synchronized(Innertube) {
        val id = cursor.substringBefore(':')
        scopes.values.firstOrNull { it.id == id && it.isCurrent() }
    }

    private suspend fun browseCatalogue(
        scope: CatalogueScope,
        browseId: String? = null,
        params: String? = null,
        continuation: String? = null,
    ): BrowseResponse {
        return Innertube.readCatalogueSession(login = { scope.login }, permitted = scope::isCurrent) { source, login ->
            source.browse(YouTubeClient.WEB_REMIX, browseId, params, continuation, setLogin = login)
                .requireSuccess("artist").innertubeBody<BrowseResponse>()
        }
    }

    private fun BrowseResponse.artistTabs(): List<Tabs.Tab.TabRenderer> =
        (contents?.singleColumnBrowseResultsRenderer?.tabs.orEmpty() +
            contents?.twoColumnBrowseResultsRenderer?.tabs.orEmpty()).mapNotNull { it.tabRenderer }

    private fun BrowseResponse.artistItemsSection(params: String?): SectionListRenderer? {
        val sections = listOfNotNull(contents?.twoColumnBrowseResultsRenderer?.secondaryContents?.sectionListRenderer) +
            artistTabs().mapNotNull { it.content?.sectionListRenderer } + listOfNotNull(contents?.sectionListRenderer)
        return sections.firstOrNull { section ->
            section.contents.orEmpty().any { row ->
                row.gridRenderer != null || row.musicShelfRenderer != null || row.musicPlaylistShelfRenderer != null ||
                    row.matchingArtistCarousel(params) != null
            }
        } ?: sections.firstOrNull { it.contents?.isEmpty() == true || !it.continuations.isNullOrEmpty() }
            ?: sections.firstOrNull()
    }

    private fun SectionListRenderer.Content.matchingArtistCarousel(params: String?) =
        musicCarouselShelfRenderer?.takeIf { carousel ->
            val moreParams = carousel.header?.musicCarouselShelfBasicHeaderRenderer?.moreContentButton
                ?.buttonRenderer?.navigationEndpoint?.browseEndpoint?.params
            moreParams != null && params != null && (moreParams == params ||
                (moreParams.length > 50 && params.length > 50 && moreParams.takeLast(50) == params.takeLast(50)))
        }

    private fun MusicCarouselShelfRenderer.artistItems() = contents.mapNotNull { row ->
        row.musicTwoRowItemRenderer?.let(ArtistItemsPage.Companion::fromMusicTwoRowItemRenderer)
            ?: row.musicResponsiveListItemRenderer?.let(ArtistItemsPage.Companion::fromMusicResponsiveArtistItem)
    }

    private fun List<MusicShelfRenderer.Content>.artistItems(): List<Innertube.Item> = mapNotNull { row ->
        row.musicResponsiveListItemRenderer?.let(ArtistItemsPage.Companion::fromMusicResponsiveArtistItem)
    }
}
