package app.n_zik.innertube

import app.n_zik.innertube.browse.ArtistBrowse
import app.n_zik.innertube.browse.HomeBrowseScope
import app.n_zik.innertube.browse.PlaylistBrowseParsing
import app.n_zik.innertube.browse.browseGuestMix
import app.n_zik.innertube.browse.continueAlbumTrackPages
import app.n_zik.innertube.browse.declaredAlbumTracks
import app.n_zik.innertube.browse.fetchAlbumTracks
import app.n_zik.innertube.browse.readAlbumTrackPages
import app.n_zik.innertube.browse.requestAlbumTrackPage
import app.n_zik.innertube.commands.YouTubePublicationCommands

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import kotlinx.coroutines.CancellationException

import app.n_zik.innertube.clients.YouTubeLocale
import app.n_zik.innertube.models.endpoints.BrowseEndpoint
import app.n_zik.innertube.models.responses.BrowseResponse
import app.n_zik.innertube.models.common.Continuation
import app.n_zik.innertube.models.renderers.MusicResponsiveHeaderRenderer
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.models.common.oddElements
import app.n_zik.innertube.models.common.Runs
import app.n_zik.innertube.models.renderers.SectionListRenderer
import app.n_zik.innertube.requests.catalogue.AlbumPage
import app.n_zik.innertube.requests.catalogue.AlbumTrackCheckpoint
import app.n_zik.innertube.requests.artist.ArtistItemsContinuationPage
import app.n_zik.innertube.requests.artist.ArtistItemsPage
import app.n_zik.innertube.requests.artist.ArtistPage
import app.n_zik.innertube.requests.library.collectHistory
import app.n_zik.innertube.requests.library.HistoryPage
import app.n_zik.innertube.requests.discovery.HomePage
import app.n_zik.innertube.requests.discovery.NewReleaseAlbumPage
import app.n_zik.innertube.requests.playlist.PlaylistContinuationPage
import app.n_zik.innertube.requests.playlist.PlaylistPage
import app.n_zik.innertube.utils.InnertubeLogger
import app.n_zik.innertube.browse.PlaylistBrowseRequest
import app.n_zik.innertube.browse.browsePlaylist
import app.n_zik.innertube.browse.capturePlaylistBrowseRequest
import app.n_zik.innertube.browse.publicYouTubePlaylistId
import app.n_zik.innertube.commands.YouTubeAction
import app.n_zik.innertube.commands.YouTubePlaylistEditor
import app.n_zik.innertube.commands.checkedYouTubeResult
import app.n_zik.innertube.commands.submitHistoryFeedback
import app.n_zik.innertube.session.YouTubeSession
import app.n_zik.innertube.transport.innertubeBody

object YtMusic {

    const val PLAYLIST_SIZE_LIMIT = 5000

    /** Reads the complete server order for a deliberate edit, independently of automatic sync. */
    suspend fun openPlaylistEditor(action: YouTubeAction, playlistId: String): YouTubePlaylistEditor =
        YouTubePublicationCommands.openEditor(action, playlistId)

    suspend fun createPlaylist(title: String) =
        YouTubePublicationCommands.createPlaylist(title)

    suspend fun deletePlaylist(playlistId: String) =
        YouTubePublicationCommands.deletePlaylist(playlistId)

    suspend fun renamePlaylist(playlistId: String, name: String) =
        YouTubePublicationCommands.renamePlaylist(playlistId, name)

    suspend fun addToPlaylist(playlistId: String, videoId: String) =
        YouTubePublicationCommands.addToPlaylist(playlistId, videoId)

    suspend fun addPlaylistOccurrence(playlistId: String, videoId: String): Result<String?> =
        YouTubePublicationCommands.addPlaylistOccurrence(playlistId, videoId)

    /** Keeps mutations on the account captured before the upload, even if the UI switches accounts. */
    suspend fun <T> withPlaylistPublisher(session: YouTubeSession, publish: suspend PlaylistPublisher.() -> T): T =
        YouTubePublicationCommands.withIsolatedSession(session) { source -> PlaylistPublisher(source).publish() }

    suspend fun <T> withFavoriteSession(session: YouTubeSession, change: suspend FavoriteSession.() -> T): T =
        YouTubePublicationCommands.withIsolatedSession(session) { source -> FavoriteSession(source).change() }

    class FavoriteSession internal constructor(private val source: InnerTube) {
        suspend fun changeSong(videoId: String, like: Boolean): Result<Unit> =
            YouTubePublicationCommands.changeSong(source, videoId, like)

        suspend fun changePlaylist(playlistId: String, like: Boolean): Result<Unit> =
            YouTubePublicationCommands.changePlaylist(source, playlistId, like)
    }

    class PlaylistPublisher internal constructor(private val source: InnerTube) {
        suspend fun readComplete(playlistId: String): PlaylistPage =
            YouTubePublicationCommands.readComplete(source, playlistId)

        suspend fun create(title: String): Result<String> =
            YouTubePublicationCommands.create(source, title)

        suspend fun append(playlistId: String, videoId: String): Result<String?> =
            YouTubePublicationCommands.append(source, playlistId, videoId)
    }

    suspend fun removePlaylistOccurrence(playlistId: String, videoId: String, occurrenceId: String): Result<Unit> =
        YouTubePublicationCommands.removePlaylistOccurrence(playlistId, videoId, occurrenceId)

    suspend fun addToPlaylist(playlistId: String, videoIds: List<String>) =
        YouTubePublicationCommands.addToPlaylist(playlistId, videoIds)

    suspend fun removeFromPlaylist(playlistId: String, videoId: String, setVideoId: String? = null) =
        YouTubePublicationCommands.removeFromPlaylist(playlistId, videoId, setVideoId)

    suspend fun addPlaylistToPlaylist(playlistId: String, videoId: String) =
        YouTubePublicationCommands.addPlaylistToPlaylist(playlistId, videoId)

    suspend fun removeFromPlaylist(playlistId: String, videoId: String, setVideoIds: List<String?>) =
        YouTubePublicationCommands.removeFromPlaylist(playlistId, videoId, setVideoIds)

    suspend fun subscribeChannel(channelId: String) =
        YouTubePublicationCommands.subscribeChannel(channelId)

    suspend fun unsubscribeChannel(channelId: String) =
        YouTubePublicationCommands.unsubscribeChannel(channelId)

    suspend fun likePlaylistOrAlbum(playlistId: String) =
        YouTubePublicationCommands.likePlaylistOrAlbum(playlistId)

    suspend fun removelikePlaylistOrAlbum(playlistId: String) =
        YouTubePublicationCommands.removelikePlaylistOrAlbum(playlistId)

    suspend fun likeVideoOrSong(VideoId: String) =
        YouTubePublicationCommands.likeVideoOrSong(VideoId)

    suspend fun removelikeVideoOrSong(VideoId: String) =
        YouTubePublicationCommands.removelikeVideoOrSong(VideoId)

    class HomeFirstPage internal constructor(
        internal val scope: HomeBrowseScope,
        internal val sections: List<HomePage.Section>?,
        internal val chips: List<Innertube.Chip>?,
        internal val continuations: List<String>,
    ) {
        val quickPicks: List<Innertube.SongItem>
            get() = sections.orEmpty().quickPickSongs()
    }

    private fun List<HomePage.Section>.quickPickSongs() = filter { it.title.contains("Quick picks", ignoreCase = true) }
        .flatMap { it.items.filterIsInstance<Innertube.SongItem>() }
        .filter { it.key.isNotBlank() }

    private fun List<SectionListRenderer.Content>.homeSections(): List<HomePage.Section> =
        mapNotNull { it.musicCarouselShelfRenderer }.mapNotNull(HomePage.Section::fromMusicCarouselShelfRenderer)

    private fun List<Continuation>?.homeTokens(): List<String> {
        val tokens = orEmpty().mapNotNull { it.nextContinuationData?.continuation?.takeIf(String::isNotBlank) }
        check(isNullOrEmpty() || tokens.isNotEmpty()) { "Missing Home continuation" }
        return tokens.distinct()
    }

    private suspend fun fetchHomeFirstPage(scope: HomeBrowseScope): HomeFirstPage {
        val renderer = Innertube.browseExecution.browseHome(scope).contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()
            ?.tabRenderer?.content?.sectionListRenderer
        return HomeFirstPage(
            scope = scope,
            sections = renderer?.contents?.homeSections(),
            chips = renderer?.header?.chipCloudRenderer?.chips?.mapNotNull(Innertube.Chip::fromChipCloudChipRenderer),
            continuations = renderer?.continuations.homeTokens(),
        )
    }

    suspend fun getHomeFirstPage(setLogin: Boolean = false): Result<HomeFirstPage> = runCatching {
        fetchHomeFirstPage(Innertube.browseExecution.homeBrowseScope(setLogin))
    }

    /** Emits immutable snapshots before waiting for each continuation. Only the result can be complete. */
    suspend fun getHomePage(
        setLogin: Boolean = false,
        firstPage: HomeFirstPage? = null,
        onProgress: (HomePage) -> Unit = {},
    ): Result<HomePage> = runCatching {
        val scope = Innertube.browseExecution.homeBrowseScope(setLogin)
        val page = firstPage?.takeIf { it.scope == scope && it.sections != null } ?: fetchHomeFirstPage(scope)
        val sections = checkNotNull(page.sections) { "YouTube Home sections are missing" }.toMutableList()
        val seenContinuations = mutableSetOf<String>()
        val pending = ArrayDeque(page.continuations)
        while (pending.isNotEmpty()) {
            val continuation = pending.removeFirst()
            if (!seenContinuations.add(continuation)) {
                return@runCatching HomePage(sections, page.chips, isComplete = false)
            }
            onProgress(HomePage(sections.toList(), page.chips, isComplete = false))
            val next = Innertube.browseExecution.browseHome(scope, continuation).continuationContents?.sectionListContinuation
                ?: return@runCatching HomePage(sections, page.chips, isComplete = false)
            val contents = next.contents ?: return@runCatching HomePage(sections, page.chips, isComplete = false)
            next.continuations.homeTokens().asReversed().forEach { pending.addFirst(it) }
            sections += contents.homeSections()
        }
        HomePage(sections = sections, chips = page.chips)
    }

    /** Stops at the first page with playable Quick Picks in the original Home session. */
    suspend fun getQuickPicks(
        setLogin: Boolean = false,
        canContinue: () -> Boolean = { true },
    ): Result<List<Innertube.SongItem>> = runCatching {
        val first = getHomeFirstPage(setLogin).getOrThrow()
        val pending = ArrayDeque(first.continuations)
        val seen = mutableSetOf<String>()
        var songs = first.quickPicks
        while (songs.isEmpty() && pending.isNotEmpty()) {
            if (!canContinue()) throw CancellationException("Home access changed")
            val token = pending.removeFirst()
            if (!seen.add(token)) continue
            val next = Innertube.browseExecution.browseHome(first.scope, token)
                .continuationContents?.sectionListContinuation ?: continue
            songs = next.contents.orEmpty().homeSections().quickPickSongs()
            pending.addAll(next.continuations.homeTokens())
        }
        if (!canContinue()) throw CancellationException("Home access changed")
        songs
    }

    /** Loads the listening history under the original channel and current history consent. */
    suspend fun getHistory(action: YouTubeAction, allowed: () -> Boolean): HistoryPage {
        val history = action.restricted(allowed)
        return history.execute { client ->
            collectHistory(
                current = history::isCurrent,
                remove = { token -> history.submitHistoryFeedback(token, allowed) },
            ) { continuation ->
                client.browse(
                    YouTubeClient.WEB_REMIX,
                    browseId = "FEmusic_history".takeIf { continuation == null },
                    continuation = continuation,
                    setLogin = true,
                ).checkedYouTubeResult("history")
            }
        }
    }

    /** Loads the artist overview using the requested login mode. */
    suspend fun getArtistPage(browseId: String, setLogin: Boolean = false): Result<ArtistPage> =
        ArtistBrowse.getArtistPage(browseId, setLogin)

    /** Loads the items for an artist section. */
    suspend fun getArtistItemsPage(endpoint: BrowseEndpoint): Result<ArtistItemsPage> =
        ArtistBrowse.getArtistItemsPage(endpoint)

    /** Loads a custom artist section parser under the same browse scope as its continuation. */
    suspend fun loadArtistCatalogue(
        load: suspend (suspend (String?, String?) -> BrowseResponse) -> ArtistItemsPage,
    ): ArtistItemsPage = ArtistBrowse.loadArtistCatalogue(load)

    /** Checks whether the artist catalogue can still use a cursor retained by the caller. */
    fun isArtistItemsCursorCurrent(continuation: String): Boolean = ArtistBrowse.isCursorCurrent(continuation)

    suspend fun getPlaylist(
        playlistId: String,
        allowGuestMixFallback: Boolean = false,
        forceAccount: Boolean = false,
        browseParams: String? = null,
    ): Result<PlaylistPage> = runCatching {
        val explicitEndpoint = browseParams?.takeUnless { it.isBlank() || it == "null" }
        val playlistIdChecked = if (explicitEndpoint != null || playlistId.startsWith("VL")) playlistId else "VL$playlistId"
        InnertubeLogger.d("YtMusic", "getPlaylist playlistId: $playlistId Checked: $playlistIdChecked")
        val request = Innertube.capturePlaylistBrowseRequest(forceAccount, playlistIdChecked)
        val response = Innertube.browsePlaylist(request, browseId = playlistIdChecked, params = explicitEndpoint)

        val page = if (allowGuestMixFallback && !forceAccount) {
            parsePlaylistForViewing(playlistIdChecked, response, Innertube.locale) { locale ->
                request.checkCurrent()
                Innertube.browseGuestMix(locale, browseId = playlistIdChecked).also { request.checkCurrent() }
            }
        } else {
            val trackShelf = if (explicitEndpoint != null && !playlistIdChecked.startsWith("VL")) {
                PlaylistBrowseParsing.parseTrackShelf(playlistIdChecked, explicitEndpoint, response)
            } else null
            trackShelf ?: parsePlaylistFirstPage(playlistIdChecked, response)
        }
        page.copy(
            publicFallbackEligible = request.guest && publicYouTubePlaylistId(playlistIdChecked) != null,
            browseRequest = request,
        )
    }.onFailure {
        InnertubeLogger.e("YtMusic", "getPlaylist error", it)
    }

    internal suspend fun parsePlaylistForViewing(
        playlistId: String,
        response: BrowseResponse,
        preferredLocale: YouTubeLocale,
        browseAsGuest: suspend (YouTubeLocale) -> BrowseResponse,
    ): PlaylistPage {
        if (playlistId.removePrefix("VL").startsWith("RD") &&
            response.contents == null && response.header == null && response.microformat != null
        ) {
            // Generated mixes sometimes return only metadata for a visitor or region.
            val guestLocales = listOf(preferredLocale, YouTubeLocale("FR", "fr"), YouTubeLocale("GB", "en")).distinct()
            for (locale in guestLocales) {
                try {
                    val guest = browseAsGuest(locale)
                    if (guest.contents != null) {
                        val page = parsePlaylistFirstPage(playlistId, guest)
                        if (page.songs.isNotEmpty()) return page.copy(guestBrowseLocale = locale)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    InnertubeLogger.d("YtMusic", "Guest mix browse failed (${error.javaClass.simpleName})")
                }
            }
        }
        return parsePlaylistFirstPage(playlistId, response)
    }

    internal fun parsePlaylistFirstPage(playlistId: String, response: BrowseResponse): PlaylistPage =
        PlaylistBrowseParsing.parsePlaylistFirstPage(playlistId, response)

    internal fun playlistChannel(header: Runs?): Innertube.Info<NavigationEndpoint.Endpoint.Browse>? =
        PlaylistBrowseParsing.playlistChannel(header)

    internal fun playlistChannel(header: MusicResponsiveHeaderRenderer): Innertube.Info<NavigationEndpoint.Endpoint.Browse>? =
        PlaylistBrowseParsing.playlistChannel(header)

    suspend fun getPlaylistContinuation(
        continuation: String,
        guestBrowseLocale: YouTubeLocale? = null,
        browseRequest: PlaylistBrowseRequest? = null,
    ) = runCatching {
        val request = browseRequest ?: Innertube.capturePlaylistBrowseRequest()
        val response = if (guestBrowseLocale == null) {
            Innertube.browsePlaylist(request, continuation = continuation)
        } else {
            request.checkCurrent()
            Innertube.browseGuestMix(guestBrowseLocale, continuation = continuation).also { request.checkCurrent() }
        }

        InnertubeLogger.d("YtMusic", "getPlaylistContinuation fetching next page")
        PlaylistBrowseParsing.parsePlaylistContinuation(response, request.playlistId)
    }.onFailure {
        InnertubeLogger.e("YtMusic", "getPlaylistContinuation error", it)
    }

    internal fun parsePlaylistContinuation(response: BrowseResponse): PlaylistContinuationPage =
        PlaylistBrowseParsing.parsePlaylistContinuation(response)

    /** Loads the next page of an artist section. */
    suspend fun getArtistItemsContinuation(continuation: String): Result<ArtistItemsContinuationPage?> =
        ArtistBrowse.getArtistItemsContinuation(continuation)

    internal fun parseArtistItemsContinuation(response: BrowseResponse): ArtistItemsContinuationPage? =
        ArtistBrowse.parseArtistItemsContinuation(response)

    suspend fun getAlbum(
        browseId: String,
        withSongs: Boolean = true,
        onProgress: ((loaded: Int) -> Unit)? = null,
        canContinue: () -> Boolean = { true },
    ): Result<AlbumPage> = runCatching {
        val generation = Innertube.browseSessionGeneration.value
        val ownsBrowse = { canContinue() && Innertube.browseSessionGeneration.value == generation }
        if (!ownsBrowse()) throw CancellationException("Album browse access changed")
        val response = Innertube.browse(browseId = browseId).innertubeBody<BrowseResponse>()
        val playlistId = AlbumPage.getPlaylistId(response)
            ?: throw IllegalStateException("AlbumPage: playlistId not found for browseId=$browseId")

        val headerContent = response.contents?.twoColumnBrowseResultsRenderer?.tabs?.firstOrNull()
            ?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()
            ?.musicResponsiveHeaderRenderer
            ?: throw IllegalStateException("AlbumPage: header not found for browseId=$browseId")

        if (!ownsBrowse()) throw CancellationException("Album browse access changed")
        val trackCount = declaredAlbumTracks(headerContent.secondSubtitle)
        val tracks = if (withSongs) fetchAlbumTracks(playlistId, generation, trackCount, ownsBrowse, onProgress) else null
        if (!ownsBrowse()) throw CancellationException("Album browse access changed")
        AlbumPage(
            album = Innertube.AlbumItem(
                playlistId = playlistId,
                songCount = trackCount,
                info = Innertube.Info(
                    name = headerContent.title?.runs?.firstOrNull()?.text
                        ?: throw IllegalStateException("AlbumPage: album title not found for browseId=$browseId"),
                    endpoint = NavigationEndpoint.Endpoint.Browse(
                        browseId = browseId,
                    )
                ),
                authors = headerContent.straplineTextOne?.runs?.oddElements()
                    ?.map {
                        Innertube.Info(
                            name = it.text,
                            endpoint = it.navigationEndpoint?.browseEndpoint,
                        )
                    }.orEmpty(),
                year = headerContent.subtitle?.runs?.lastOrNull()?.text,
                thumbnail = headerContent.thumbnail?.musicThumbnailRenderer?.thumbnail?.thumbnails?.lastOrNull(),
            ),
            songs = tracks?.songs.orEmpty(),
            songsComplete = tracks?.complete == true,
            trackCheckpoint = tracks?.checkpoint,
            otherVersions = response.contents?.twoColumnBrowseResultsRenderer?.secondaryContents?.sectionListRenderer?.contents?.getOrNull(
                1
            )?.musicCarouselShelfRenderer?.contents
                ?.mapNotNull { it.musicTwoRowItemRenderer }
                ?.map(NewReleaseAlbumPage::fromMusicTwoRowItemRenderer)
                .orEmpty(),
            url = response.microformat?.microformatDataRenderer?.urlCanonical,
            description = response.contents?.twoColumnBrowseResultsRenderer?.tabs
                ?.firstOrNull()
                ?.tabRenderer
                ?.content
                ?.sectionListRenderer
                ?.contents
                ?.firstOrNull()
                ?.musicResponsiveHeaderRenderer
                ?.description
                ?.musicDescriptionShelfRenderer
                ?.description?.text,
        )
    }

    suspend fun resumeAlbumTracks(
        page: AlbumPage,
        onProgress: ((Int) -> Unit)? = null,
        canContinue: () -> Boolean = { true },
    ): Result<AlbumPage> = runCatching {
        val checkpoint = requireNotNull(page.trackCheckpoint)
        val ownsBrowse = { canContinue() && checkpoint.generation == Innertube.browseSessionGeneration.value }
        if (!ownsBrowse()) throw CancellationException("Album browse access changed")
        val result = continueAlbumTrackPages(page.songs, checkpoint, onProgress, ownsBrowse) {
            requestAlbumTrackPage(it, page.album.playlistId)
        }
        page.copy(songs = result.songs, songsComplete = result.complete, trackCheckpoint = result.checkpoint)
    }

    internal data class AlbumTracks(
        val songs: List<Innertube.SongItem>,
        val complete: Boolean,
        val checkpoint: AlbumTrackCheckpoint? = null,
    )

    internal suspend fun collectAlbumTracks(
        playlistId: String,
        response: BrowseResponse,
        onProgress: ((Int) -> Unit)? = null,
        nextPage: suspend (String) -> Result<PlaylistContinuationPage>,
    ): AlbumTracks = readAlbumTrackPages(playlistId, response, onProgress, nextPage = nextPage)
}
