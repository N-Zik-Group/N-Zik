package app.n_zik.innertube.browse

import java.util.UUID
import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.commands.requireSuccess
import app.n_zik.innertube.transport.innerTubeX
import app.n_zik.innertube.transport.innertubeBody
import app.n_zik.innertube.models.endpoints.BrowseEndpoint
import app.n_zik.innertube.models.responses.BrowseResponse
import app.n_zik.innertube.models.renderers.MusicCarouselShelfRenderer
import app.n_zik.innertube.models.renderers.MusicShelfRenderer
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.models.renderers.SectionListRenderer
import app.n_zik.innertube.models.renderers.Tabs
import app.n_zik.innertube.requests.artist.ArtistItemsContinuationPage
import app.n_zik.innertube.requests.artist.ArtistItemsPage
import app.n_zik.innertube.requests.artist.ArtistPage
import app.n_zik.innertube.utils.InnertubeLogger

internal object ArtistBrowse {
    @Serializable
    @SerialName("app.n_zik.innertube.ArtistBrowse.Position")
    private data class Position(val tokens: List<String>, val target: String?)

    private class CatalogueScope(val source: InnerTube, val generation: Long, val login: Boolean) {
        val id: String = UUID.randomUUID().toString()

        fun cursor(tokens: List<String>, target: String? = null): String? =
            tokens.distinct().takeIf { it.isNotEmpty() }?.let {
                "$id:${Json.encodeToString(Position(it, target))}"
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

        val singleShelf = contents.count {
            it.gridRenderer != null || it.musicShelfRenderer != null || it.musicPlaylistShelfRenderer != null ||
                it.musicCarouselShelfRenderer != null
        } == 1
        val outerToken = if (singleShelf) PlaylistBrowseParsing.playlistContinuationToken(section?.continuations) else null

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
            musicShelfRenderer != null || musicPlaylistShelfRenderer != null -> {
                val headerTitle = response.header?.musicHeaderRenderer?.title?.runs?.firstOrNull()?.text
                val outerTarget = section?.targetId?.takeIf(String::isNotBlank)
                val primary = contents.firstOrNull { outerTarget != null && it.shelfTarget() == outerTarget } ?: contents.first {
                    if (musicShelfRenderer != null) it.musicShelfRenderer != null else it.musicPlaylistShelfRenderer != null
                }
                val target = primary.shelfTarget()
                val matching = if (target == null) listOf(primary) else contents.filter { it.shelfTarget() == target }
                val pages = matching.map { it.shelfPage(headerTitle) }
                val inner = pages.mapNotNull { it.continuation }
                val outer = PlaylistBrowseParsing.playlistContinuationToken(section?.continuations)
                val tokens = artistShelfTokens(inner, target, outer, outerTarget, singleShelf)
                pages.first().copy(
                    items = pages.flatMap { it.items },
                    continuation = scope.cursor(tokens, target ?: outerTarget?.takeIf { inner.isEmpty() }),
                )
            }
            else -> {
                val emptySection = requireNotNull(section) { "Missing artist catalogue section" }
                require(emptySection.contents?.isEmpty() == true) { "Missing artist catalogue contents" }
                ArtistItemsPage(
                    title = response.header?.musicHeaderRenderer?.title?.runs?.firstOrNull()?.text.orEmpty(),
                    items = emptyList(),
                    continuation = scope.cursor(
                        listOfNotNull(PlaylistBrowseParsing.playlistContinuationToken(emptySection.continuations)),
                        emptySection.targetId?.takeIf(String::isNotBlank),
                    ),
                )
            }
        }
    }.onFailure {
        InnertubeLogger.e("YtMusic", "getArtistItemsPage() error", it)
    }

    suspend fun getArtistItemsContinuation(continuation: String): Result<ArtistItemsContinuationPage?> = runCatching {
        val scope = cursorScope(continuation)
            ?: throw CancellationException("Artist catalogue browse scope changed")
        val pending = Json.decodeFromString<Position>(continuation.substringAfter(':'))
        val response = browseCatalogue(scope, continuation = pending.tokens.first())
        val target = pending.target ?: response.continuationTarget()
        parseContinuation(response, target)?.let { page ->
            val tokens = pending.tokens.drop(1) + listOfNotNull(page.continuation) + page.siblings
            page.copy(continuation = scope.cursor(tokens, target), siblings = emptyList())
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

    private fun artistShelfTokens(
        inner: Collection<String>,
        target: String?,
        outer: String?,
        outerTarget: String?,
        singleShelf: Boolean,
    ): List<String> {
        val sameTarget = target != null && target == outerTarget
        val fallback = singleShelf && inner.isEmpty() && (target == null || outerTarget == null)
        return (inner + listOfNotNull(outer?.takeIf { sameTarget || fallback })).distinct()
    }

    private fun SectionListRenderer.Content.shelfPage(headerTitle: String? = null): ArtistItemsPage {
        musicShelfRenderer?.let { return ArtistItemsPage.fromMusicShelfRenderer(it, headerTitle) }
        val playlist = requireNotNull(musicPlaylistShelfRenderer)
        val entries = requireNotNull(playlist.contents)
        return ArtistItemsPage(
            title = headerTitle.orEmpty(),
            items = entries.artistItems(),
            continuation = PlaylistBrowseParsing.playlistContinuationToken(playlist.continuations, entries),
        )
    }

    private fun SectionListRenderer.Content.shelfTarget() =
        (musicPlaylistShelfRenderer?.targetId ?: musicShelfRenderer?.targetId)?.takeIf(String::isNotBlank)

    private fun BrowseResponse.continuationTarget(): String? {
        val continuation = continuationContents
        continuation?.musicPlaylistShelfContinuation?.targetId?.takeIf(String::isNotBlank)?.let { return it }
        continuation?.musicShelfContinuation?.targetId?.takeIf(String::isNotBlank)?.let { return it }
        val section = continuation?.sectionListContinuation
        section?.targetId?.takeIf(String::isNotBlank)?.let { return it }
        val targets = if (section != null) {
            section.contents.orEmpty().mapNotNull { it.shelfTarget() }
        } else {
            (onResponseReceivedActions.orEmpty() + onResponseReceivedCommands.orEmpty())
                .mapNotNull { it.appendContinuationItemsAction?.targetId?.takeIf(String::isNotBlank) }
        }.distinct()
        check(targets.size <= 1) { "Ambiguous artist continuation target" }
        return targets.singleOrNull()
    }

    fun parseArtistItemsContinuation(response: BrowseResponse, target: String? = null): ArtistItemsContinuationPage? =
        parseContinuation(response, target ?: response.continuationTarget())

    private fun parseContinuation(response: BrowseResponse, target: String?): ArtistItemsContinuationPage? {
        fun matches(id: String?) = target == null || id.isNullOrBlank() || id == target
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
            check(matches(playlistShelf.targetId)) { "Artist playlist target changed" }
            val rows = requireNotNull(playlistShelf.contents)
            return ArtistItemsContinuationPage(
                rows.artistItems(),
                PlaylistBrowseParsing.playlistContinuationToken(playlistShelf.continuations, rows),
            )
        }
        if (shelf != null) {
            check(matches(shelf.targetId)) { "Artist shelf target changed" }
            requireNotNull(shelf.contents)
            val page = ArtistItemsPage.fromMusicShelfRenderer(shelf)
            return ArtistItemsContinuationPage(page.items, page.continuation)
        }

        val section = continuation?.sectionListContinuation
        if (section != null) {
            check(matches(section.targetId)) { "Artist section target changed" }
            val contents = requireNotNull(section.contents)
            val rows = if (target == null || contents.size <= 1) contents else contents.filter {
                it.shelfTarget() == target
            }
            check(contents.isEmpty() || rows.isNotEmpty()) { "Missing artist shelf target" }
            val items = mutableListOf<Innertube.Item>()
            val tokens = linkedSetOf<String>()
            for (row in rows) {
                check(matches(row.shelfTarget())) { "Artist section shelf target changed" }
                val carousel = row.musicCarouselShelfRenderer
                val grid = row.gridRenderer
                val playlist = row.musicPlaylistShelfRenderer
                val shelf = row.musicShelfRenderer
                when {
                    carousel != null -> {
                        items += carousel.artistItems()
                        tokens += carousel.nextPageTokens()
                    }
                    grid != null -> {
                        items += requireNotNull(grid.items).mapNotNull {
                            it.musicTwoRowItemRenderer?.let(ArtistItemsPage.Companion::fromMusicTwoRowItemRenderer)
                        }
                        tokens += grid.nextPageTokens()
                    }
                    playlist != null || shelf != null -> {
                        requireNotNull(playlist?.contents ?: shelf?.contents)
                        val page = row.shelfPage()
                        items += page.items
                        page.continuation?.let(tokens::add)
                    }
                    else -> error("Unknown artist continuation section")
                }
            }
            val outer = PlaylistBrowseParsing.playlistContinuationToken(section.continuations)
            val outerTarget = section.targetId?.takeIf(String::isNotBlank)
            val single = rows.singleOrNull()
            val cursors = if (single?.gridRenderer != null || single?.musicCarouselShelfRenderer != null || rows.isEmpty()) {
                (tokens + listOfNotNull(outer)).toList()
            } else {
                artistShelfTokens(tokens, rows.first().shelfTarget(), outer, outerTarget, contents.size == 1)
            }
            return ArtistItemsContinuationPage(items, cursors.firstOrNull(), cursors.drop(1))
        }

        val appended = (response.onResponseReceivedActions.orEmpty() + response.onResponseReceivedCommands.orEmpty())
            .mapNotNull { it.appendContinuationItemsAction }
            .filter { matches(it.targetId) }
            .map { requireNotNull(it.continuationItems) }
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
