package app.n_zik.innertube.browse

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.Innertube.getBestQuality
import app.n_zik.innertube.models.common.Continuation
import app.n_zik.innertube.models.common.Runs
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.models.renderers.MusicPlaylistShelfRenderer
import app.n_zik.innertube.models.renderers.MusicResponsiveHeaderRenderer
import app.n_zik.innertube.models.renderers.MusicShelfRenderer
import app.n_zik.innertube.models.renderers.SectionListRenderer
import app.n_zik.innertube.models.responses.BrowseResponse
import app.n_zik.innertube.requests.playlist.PlaylistContinuationPage
import app.n_zik.innertube.requests.playlist.PlaylistPage
import app.n_zik.innertube.utils.InnertubeLogger
import app.n_zik.innertube.utils.pagination.firstSongContinuation

internal object PlaylistBrowseParsing {
    private val playlistHeaderSeparator = Regex("\\s*[·•]\\s*")
    private val groupedCount = Regex("^([\\p{Nd}]+(?:[\\p{Zs},.][\\p{Nd}]{3})*)\\p{Zs}+\\p{L}.*$")

    /** The three header fields are views, entries and duration. Compact counts stay unknown. */
    internal fun declaredPlaylistEntries(subtitle: Runs?): Int? {
        val fields = subtitle?.runs?.joinToString("") { it.text.orEmpty() }
            ?.split(playlistHeaderSeparator).orEmpty()
        if (fields.size != 3) return null
        val count = groupedCount.matchEntire(fields[1].trim())?.groupValues?.get(1) ?: return null
        return count.filter(Char::isDigit).mapNotNull { it.digitToIntOrNull() }.joinToString("").toIntOrNull()
    }

    internal fun parsePlaylistFirstPage(playlistId: String, response: BrowseResponse): PlaylistPage {
        val page = if (response.header != null) getPlaylistPreviousMode(playlistId, response)
        else getPlaylistNewMode(playlistId, response)
        val continuation = page.firstSongContinuation()
        return page.copy(songsContinuation = continuation, continuation = null, explicitlyEmpty = page.explicitlyEmpty && continuation == null)
    }

    internal fun parseTrackShelf(browseId: String, params: String, response: BrowseResponse): PlaylistPage? {
        val section = response.contents?.singleColumnBrowseResultsRenderer?.tabs.orEmpty()
            .firstNotNullOfOrNull { tab ->
                tab.tabRenderer?.content?.sectionListRenderer?.takeIf { list ->
                    list.contents.orEmpty().any { it.musicShelfRenderer != null }
                }
            } ?: return null
        val shelf = section.contents.orEmpty().firstNotNullOf { it.musicShelfRenderer }
        val contents = shelf.contents ?: return null
        val songs = playlistSongItems(contents)
        val title = shelf.title?.runs?.firstOrNull()?.text
            ?: response.header?.musicHeaderRenderer?.title?.runs?.firstOrNull()?.text
        return PlaylistPage(
            playlist = Innertube.PlaylistItem(
                info = Innertube.Info(title, NavigationEndpoint.Endpoint.Browse(browseId = browseId, params = params)),
                channel = null,
                songCount = songs.size,
                isEditable = false,
                thumbnail = null,
            ),
            description = null,
            songs = songs,
            songsContinuation = playlistContinuationToken(shelf.continuations, contents)
                ?: playlistContinuationToken(section.continuations),
            continuation = null,
            explicitlyEmpty = contents.isEmpty(),
        )
    }

    fun playlistContinuationToken(
        continuations: List<Continuation>?,
        contents: List<MusicShelfRenderer.Content>? = null,
    ): String? {
        val metadataTokens = continuations.orEmpty().map { it.nextContinuationData?.continuation }
        val inlineTokens = contents.orEmpty().mapNotNull { it.continuationItemRenderer }.map {
            it.continuationEndpoint?.continuationCommand?.token
        }
        val tokens = (metadataTokens + inlineTokens).distinct()
        require(tokens.none { it.isNullOrBlank() }) { "Missing playlist continuation token" }
        require(tokens.size <= 1) { "Conflicting playlist continuation tokens" }
        return tokens.singleOrNull()
    }

    fun playlistSectionContinuation(
        playlistId: String,
        section: SectionListRenderer?,
        shelf: MusicPlaylistShelfRenderer?,
    ): String? {
        // The canonical playlist shelf owns song pagination; its outer section loads recommendations.
        if (section?.targetId == playlistId && shelf?.targetId == playlistId.removePrefix("VL")) return null
        return playlistContinuationToken(section?.continuations)
    }

    internal fun playlistChannel(header: Runs?): Innertube.Info<NavigationEndpoint.Endpoint.Browse>? =
        header?.runs.orEmpty().mapNotNull { run ->
            val endpoint = run.navigationEndpoint?.browseEndpoint ?: return@mapNotNull null
            val browseId = endpoint.browseId?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            val pageType = endpoint.type
            val name = run.text?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            if (pageType == "MUSIC_PAGE_TYPE_ARTIST" ||
                browseId.startsWith("UC") && (pageType == null || pageType == "MUSIC_PAGE_TYPE_USER_CHANNEL")
            ) Innertube.Info(name, endpoint) else null
        }.distinctBy { it.endpoint?.browseId }.singleOrNull()

    internal fun playlistChannel(header: MusicResponsiveHeaderRenderer): Innertube.Info<NavigationEndpoint.Endpoint.Browse>? {
        val owner = header.facepile?.avatarStackViewModel
        val endpoint = owner?.rendererContext?.commandContext?.onTap?.innertubeCommand
        val ownerRun = Runs.Run(text = owner?.text?.content, navigationEndpoint = endpoint)
        return playlistChannel(Runs(listOf(ownerRun)))
            ?: playlistChannel(header.straplineTextOne)
            ?: playlistChannel(header.subtitle)
    }

    internal fun checkPlaylistIdentity(request: String?, actual: String?) {
        val id = request?.removePrefix("VL") ?: return
        if (!id.startsWith("PL") && !id.startsWith("OLAK")) return
        require(actual.isNullOrBlank() || actual.removePrefix("VL") == id) { "Unexpected playlist identity" }
    }

    private fun getPlaylistPreviousMode(playlistId: String, response: BrowseResponse): PlaylistPage {
        val header = requireNotNull(
            response.header?.musicDetailHeaderRenderer
                ?: response.header?.musicEditablePlaylistDetailHeaderRenderer?.header?.musicDetailHeaderRenderer,
        )

        val editable = response.header?.musicEditablePlaylistDetailHeaderRenderer != null

        val section = response.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()
            ?.tabRenderer?.content?.sectionListRenderer
        val shelf = requireNotNull(section?.contents?.mapNotNull { it.musicPlaylistShelfRenderer }?.singleOrNull())
        checkPlaylistIdentity(playlistId, shelf.playlistId)
        val shelfContents = requireNotNull(shelf.contents)
        val songs = playlistSongItems(shelfContents)
        val songsContinuation = playlistContinuationToken(shelf.continuations, shelfContents)

        return PlaylistPage(
            playlist = Innertube.PlaylistItem(
                info = Innertube.Info(
                    name = requireNotNull(header.title.runs.firstOrNull()?.text),
                    endpoint = NavigationEndpoint.Endpoint.Browse(
                        browseId = playlistId,
                    )
                ),
                songCount = 0,
                thumbnail = header.thumbnail.croppedSquareThumbnailRenderer?.thumbnail?.thumbnails?.getBestQuality(),
                channel = playlistChannel(header.subtitle),
                isEditable = editable,
            ),
            description = header.description?.text,
            songs = songs,
            songsContinuation = songsContinuation,
            continuation = playlistSectionContinuation(playlistId, section, shelf),
            isEditable = editable,
            explicitlyEmpty = shelfContents.isEmpty(),
            declaredSongCount = declaredPlaylistEntries(header.secondSubtitle),
        )
    }

    private fun getPlaylistNewMode(playlistId: String, response: BrowseResponse): PlaylistPage {
        val header = response.contents?.twoColumnBrowseResultsRenderer?.tabs?.firstOrNull()
            ?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()?.musicResponsiveHeaderRenderer
            ?: response.contents?.twoColumnBrowseResultsRenderer?.tabs?.firstOrNull()
                ?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()
                ?.musicEditablePlaylistDetailHeaderRenderer?.header?.musicResponsiveHeaderRenderer

        requireNotNull(header) { "Missing playlist header" }
        val isEditable = response.contents?.twoColumnBrowseResultsRenderer?.tabs?.firstOrNull()
            ?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()
            ?.musicEditablePlaylistDetailHeaderRenderer != null

        InnertubeLogger.d("YtMusic", "getPlaylist new mode editable: $isEditable")

        val section = response.contents?.twoColumnBrowseResultsRenderer?.secondaryContents?.sectionListRenderer
        val sections = section?.contents.orEmpty()
        require(sections.count { it.musicPlaylistShelfRenderer != null } <= 1) { "Ambiguous playlist shelves" }
        val playlistShelf = sections.firstNotNullOfOrNull { it.musicPlaylistShelfRenderer }
        require(playlistShelf != null || sections.count { it.musicShelfRenderer != null } <= 1) {
            "Ambiguous track shelves"
        }
        checkPlaylistIdentity(playlistId, playlistShelf?.playlistId)
        val genericShelf = if (playlistShelf == null) sections.firstNotNullOfOrNull { it.musicShelfRenderer } else null
        val shelfContents = requireNotNull(playlistShelf?.contents ?: genericShelf?.contents) { "Missing playlist track shelf" }
        val songsContinuation = playlistContinuationToken(
            playlistShelf?.continuations ?: genericShelf?.continuations,
            shelfContents,
        )

        return PlaylistPage(
            playlist = Innertube.PlaylistItem(
                info = Innertube.Info(
                    name = requireNotNull(header.title.runs.firstOrNull()?.text),
                    endpoint = NavigationEndpoint.Endpoint.Browse(
                        browseId = playlistId,
                    )
                ),
                songCount = 0,
                thumbnail = response.background?.musicThumbnailRenderer?.thumbnail?.thumbnails?.getBestQuality(),
                channel = playlistChannel(header),
                isEditable = isEditable,
            ),
            description = header.description?.musicDescriptionShelfRenderer?.description?.text,
            songs = playlistSongItems(shelfContents),
            songsContinuation = songsContinuation,
            continuation = playlistSectionContinuation(playlistId, section, playlistShelf),
            isEditable = isEditable,
            explicitlyEmpty = shelfContents.isEmpty(),
            declaredSongCount = declaredPlaylistEntries(header.secondSubtitle),
        )
    }

    internal fun parsePlaylistContinuation(response: BrowseResponse, expectedId: String? = null): PlaylistContinuationPage {
        val continuationContents = response.continuationContents
        val section = continuationContents?.sectionListContinuation
        val playlistShelf = continuationContents?.musicPlaylistShelfContinuation
        val musicShelf = continuationContents?.musicShelfContinuation
        checkPlaylistIdentity(expectedId, playlistShelf?.playlistId)
        section?.contents.orEmpty().forEach { checkPlaylistIdentity(expectedId, it.musicPlaylistShelfRenderer?.playlistId) }
        val targets = (response.onResponseReceivedActions.orEmpty() + response.onResponseReceivedCommands.orEmpty())
            .mapNotNull { it.appendContinuationItemsAction?.targetId?.removePrefix("VL") }
        targets.filter { it.startsWith("PL") || it.startsWith("OLAK") }.forEach {
            checkPlaylistIdentity(expectedId, it)
        }
        require(section?.contents.orEmpty().all {
            (it.musicPlaylistShelfRenderer?.contents != null) xor (it.musicShelfRenderer?.contents != null)
        }) { "Unrecognized playlist continuation shelf" }
        val nestedShelfContinuations = section?.contents.orEmpty().mapNotNull { content ->
            playlistContinuationToken(
                content.musicPlaylistShelfRenderer?.continuations ?: content.musicShelfRenderer?.continuations,
                content.musicPlaylistShelfRenderer?.contents ?: content.musicShelfRenderer?.contents,
            )
        }
        val mainContents: List<MusicShelfRenderer.Content> = section?.contents
            ?.mapNotNull { content ->
                content.musicPlaylistShelfRenderer?.contents
                    ?: content.musicShelfRenderer?.contents
            }?.flatten().orEmpty()

        val allShelfContents = mainContents + playlistShelf?.contents.orEmpty() + musicShelf?.contents.orEmpty()

        val songs = playlistSongItems(allShelfContents).toMutableList()

        fun List<BrowseResponse.OnResponseReceivedAction>?.batches() = orEmpty().mapNotNull { action ->
            action.appendContinuationItemsAction?.let { requireNotNull(it.continuationItems) { "Missing playlist append rows" } }
        }
        val actions = response.onResponseReceivedActions.batches()
        val commands = response.onResponseReceivedCommands.batches()
        // The same append sequence can be mirrored in both envelopes. Repeated entries inside one are meaningful.
        val appendBatches = if (actions == commands) actions else actions + commands
        val appendedItems = appendBatches.flatten()
        require(appendedItems.all { it.musicResponsiveListItemRenderer != null || it.continuationItemRenderer != null }) {
            "Unrecognized playlist continuation row"
        }
        songs += appendedItems.mapNotNull { it.musicResponsiveListItemRenderer }
            .map { renderer -> PlaylistPage.fromMusicResponsiveListItemRenderer(renderer) }
        require(songs.none { it.key.isBlank() }) { "Playlist row has no video ID" }

        val appendContinuations = appendedItems.mapNotNull { item ->
            item.continuationItemRenderer?.let {
                requireNotNull(it.continuationEndpoint?.continuationCommand?.token?.takeIf(String::isNotBlank)) {
                    "Missing playlist continuation token"
                }
            }
        }
        val tokens = (listOfNotNull(
            playlistContinuationToken(section?.continuations),
            playlistContinuationToken(playlistShelf?.continuations, playlistShelf?.contents),
            playlistContinuationToken(musicShelf?.continuations, musicShelf?.contents),
        ) + nestedShelfContinuations + appendContinuations).distinct()
        require(tokens.size <= 1) { "Conflicting playlist continuation tokens" }
        val nextContinuation = tokens.singleOrNull()
        require(
            nextContinuation != null || songs.isNotEmpty() || section?.contents?.isEmpty() == true ||
                playlistShelf?.contents?.isEmpty() == true || musicShelf?.contents?.isEmpty() == true ||
                section?.contents.orEmpty().any {
                    it.musicPlaylistShelfRenderer?.contents?.isEmpty() == true ||
                        it.musicShelfRenderer?.contents?.isEmpty() == true
                } || appendBatches.any { it.isEmpty() }
        ) { "Missing playlist continuation contents" }

        return PlaylistContinuationPage(
            songs = songs,
            continuation = nextContinuation
        )
    }

    private fun playlistSongItems(contents: List<MusicShelfRenderer.Content>): List<Innertube.SongItem> =
        contents.mapNotNull { item ->
            val renderer = item.musicResponsiveListItemRenderer
            if (renderer == null) {
                require(item.continuationItemRenderer != null) { "Unrecognized playlist shelf row" }
                null
            } else PlaylistPage.fromMusicResponsiveListItemRenderer(renderer).also {
                require(it.key.isNotBlank()) { "Playlist row has no video ID" }
            }
        }
}
