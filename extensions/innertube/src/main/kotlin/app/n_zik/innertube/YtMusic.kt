package app.n_zik.innertube

import app.n_zik.innertube.clients.YouTubeLocale
import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import io.ktor.client.call.body
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import app.n_zik.innertube.Innertube.getBestQuality
import app.n_zik.innertube.utils.InnertubeLogger
import app.n_zik.innertube.utils.firstSongContinuation
import app.n_zik.innertube.utils.collectPlaylistSongs
import app.n_zik.innertube.models.BrowseEndpoint
import app.n_zik.innertube.models.BrowseResponse
import app.n_zik.innertube.models.CreatePlaylistResponse
import app.n_zik.innertube.models.MusicResponsiveHeaderRenderer
import app.n_zik.innertube.models.NavigationEndpoint
import app.n_zik.innertube.models.MusicPlaylistShelfRenderer
import app.n_zik.innertube.models.MusicShelfRenderer
import app.n_zik.innertube.models.Continuation
import app.n_zik.innertube.models.Runs
import app.n_zik.innertube.models.SectionListRenderer
import app.n_zik.innertube.models.getContinuation
import app.n_zik.innertube.models.oddElements
import app.n_zik.innertube.requests.AlbumPage
import app.n_zik.innertube.requests.ArtistItemsContinuationPage
import app.n_zik.innertube.requests.ArtistItemsPage
import app.n_zik.innertube.requests.ArtistPage
import app.n_zik.innertube.requests.HistoryPage
import app.n_zik.innertube.requests.HomePage
import app.n_zik.innertube.requests.NewReleaseAlbumPage
import app.n_zik.innertube.requests.PlaylistContinuationPage
import app.n_zik.innertube.requests.PlaylistPage


object YtMusic {

    const val PLAYLIST_SIZE_LIMIT = 5000

    suspend fun createPlaylist(title: String) = runCatching {
        Innertube.createPlaylist(title = title).body<CreatePlaylistResponse>().playlistId
    }.onFailure {
        InnertubeLogger.e("YtMusic", "createPlaylist error", it)
    }

    suspend fun deletePlaylist(playlistId: String) = runCatching {
        Innertube.deletePlaylist(playlistId = playlistId)
    }.onFailure {
        InnertubeLogger.e("YtMusic", "deletePlaylist error", it)
    }

    suspend fun renamePlaylist(playlistId: String, name: String) = runCatching {
        Innertube.renamePlaylist(playlistId = playlistId, name = name)
    }.onFailure {
        InnertubeLogger.e("YtMusic", "renamePlaylist error", it)
    }

    suspend fun addToPlaylist(playlistId: String, videoId: String) = runCatching {
        Innertube.addToPlaylist(playlistId = playlistId, videoId = videoId)
    }.onFailure {
        InnertubeLogger.e("YtMusic", "addToPlaylist(single) error", it)
    }

    suspend fun addPlaylistOccurrence(playlistId: String, videoId: String): Result<String?> = runCatching {
        val response = Innertube.addToPlaylist(playlistId = playlistId, videoId = videoId).body<JsonObject>()
        confirmedAddedOccurrence(response)
    }

    /** Keeps mutations on the account captured before the upload, even if the UI switches accounts. */
    suspend fun <T> withPlaylistPublisher(session: YouTubeSession, publish: suspend PlaylistPublisher.() -> T): T =
        withIsolatedSession(session) { source -> PlaylistPublisher(source).publish() }

    suspend fun <T> withFavoriteSession(session: YouTubeSession, change: suspend FavoriteSession.() -> T): T =
        withIsolatedSession(session) { source -> FavoriteSession(source).change() }

    private suspend fun <T> withIsolatedSession(session: YouTubeSession, action: suspend (InnerTube) -> T): T {
        val source = Innertube.isolatedYouTubeSession(session)
        return try {
            action(source)
        } finally {
            source.close()
        }
    }

    class FavoriteSession internal constructor(private val source: InnerTube) {
        suspend fun changeSong(videoId: String, like: Boolean): Result<Unit> =
            runCatching { Innertube.changeFavoriteSong(source, videoId, like) }

        suspend fun changePlaylist(playlistId: String, like: Boolean): Result<Unit> =
            runCatching { Innertube.changeFavoritePlaylist(source, playlistId, like) }
    }

    class PlaylistPublisher internal constructor(private val source: InnerTube) {
        suspend fun readComplete(playlistId: String): PlaylistPage {
            val browseId = if (playlistId.startsWith("VL")) playlistId else "VL$playlistId"
            val page = parsePlaylistFirstPage(
                browseId,
                source.browse(YouTubeClient.WEB_REMIX, browseId = browseId, setLogin = true).body(),
            )
            val songs = page.collectPlaylistSongs(maxPages = 1000) { token ->
                parsePlaylistContinuation(
                    source.browse(YouTubeClient.WEB_REMIX, continuation = token, setLogin = true).body(),
                )
            }
            return page.copy(songs = songs, songsContinuation = null, continuation = null)
        }

        suspend fun create(title: String): Result<String> = runCatching {
            Innertube.createPlaylistForPublication(source, title).body<CreatePlaylistResponse>().playlistId
        }

        suspend fun append(playlistId: String, videoId: String): Result<String?> = runCatching {
            confirmedAddedOccurrence(Innertube.appendPlaylistForPublication(source, playlistId, videoId).body())
        }
    }

    private fun confirmedAddedOccurrence(response: JsonObject): String? {
        validatePlaylistEdit(response)
        val results = response["playlistEditResults"] as? JsonArray
        val added = (results?.singleOrNull() as? JsonObject)?.get("playlistEditVideoAddedResult") as? JsonObject
        return added?.get("setVideoId")?.jsonPrimitive?.contentOrNull?.takeIf(String::isNotBlank)
    }

    suspend fun removePlaylistOccurrence(playlistId: String, videoId: String, occurrenceId: String): Result<Unit> = runCatching {
        validatePlaylistEdit(Innertube.removeFromPlaylist(
            playlistId = playlistId, videoId = videoId, setVideoId = occurrenceId,
        ).body())
    }

    private fun validatePlaylistEdit(response: JsonObject) {
        check(response["status"]?.jsonPrimitive?.contentOrNull == "STATUS_SUCCEEDED") {
            "YouTube did not confirm the playlist edit"
        }
    }

    suspend fun addToPlaylist(playlistId: String, videoIds: List<String>) = runCatching {
        val requestedVideoIds = videoIds.take(PLAYLIST_SIZE_LIMIT)
        val difference = videoIds.size - requestedVideoIds.size
        if (difference > 0) {
            InnertubeLogger.w("YtMusic", "addToPlaylist warning: only adding (at most) $PLAYLIST_SIZE_LIMIT ids, (surpassed limit by $difference)")
        }
        Innertube.addToPlaylist(playlistId = playlistId, videoIds = requestedVideoIds)
    }.onFailure {
        InnertubeLogger.e("YtMusic", "addToPlaylist (list of size ${videoIds.size}) error", it)
    }

    suspend fun removeFromPlaylist(playlistId: String, videoId: String, setVideoId: String? = null) = runCatching {
        InnertubeLogger.d("YtMusic", "removeFromPlaylist params: playlistId: $playlistId, videoId: $videoId, setVideoId: $setVideoId")
            Innertube.removeFromPlaylist(playlistId = playlistId, videoId = videoId, setVideoId = setVideoId)
        }.onFailure {
            InnertubeLogger.e("YtMusic", "removeFromPlaylist error", it)
        }

    suspend fun addPlaylistToPlaylist(playlistId: String, videoId: String) = runCatching {
        Innertube.addPlaylistToPlaylist(playlistId = playlistId, addPlaylistId = videoId)
    }.onFailure {
        InnertubeLogger.e("YtMusic", "addPlaylistToPlaylist error", it)
    }

    suspend fun removeFromPlaylist(playlistId: String, videoId: String, setVideoIds: List<String?>) = runCatching {
        Innertube.removeFromPlaylist(playlistId = playlistId, videoId = videoId, setVideoIds = setVideoIds)
    }.onFailure {
        InnertubeLogger.e("YtMusic", "removeFromPlaylist (list of size ${setVideoIds.size}) error", it)
    }

    suspend fun subscribeChannel(channelId: String) = runCatching {
        InnertubeLogger.d("YtMusic", "subscribeChannel channelId: $channelId")
        Innertube.subscribeChannel(channelId)
    }.onFailure {
        InnertubeLogger.e("YtMusic", "subscribeChannel error", it)
    }

    suspend fun unsubscribeChannel(channelId: String) = runCatching {
        InnertubeLogger.d("YtMusic", "unsubscribeChannel channelId: $channelId")
        Innertube.unsubscribeChannel(channelId)
    }.onFailure {
        InnertubeLogger.e("YtMusic", "unsubscribeChannel error", it)
    }

    suspend fun likePlaylistOrAlbum(playlistId: String) = runCatching {
        InnertubeLogger.d("YtMusic", "likePlaylistOrAlbum playlistId: $playlistId")
        Innertube.likePlaylistOrAlbum(playlistId)
    }.onFailure {
        InnertubeLogger.e("YtMusic", "likePlaylistOrAlbum error", it)
    }

    suspend fun removelikePlaylistOrAlbum(playlistId: String) = runCatching {
        InnertubeLogger.d("YtMusic", "removelikePlaylistOrAlbum playlistId: $playlistId")
        Innertube.removelikePlaylistOrAlbum(playlistId)
    }.onFailure {
        InnertubeLogger.e("YtMusic", "removelikePlaylistOrAlbum error", it)
    }

    suspend fun likeVideoOrSong(VideoId: String) = runCatching {
        InnertubeLogger.d("YtMusic", "likeVideoOrSong VideoId: $VideoId")
        Innertube.likeVideoOrSong(VideoId)
    }.onFailure {
        InnertubeLogger.e("YtMusic", "likeVideoOrSong error", it)
    }

    suspend fun removelikeVideoOrSong(VideoId: String) = runCatching {
        InnertubeLogger.d("YtMusic", "removelikeVideoOrSong playlistIdId: $VideoId")
        Innertube.removelikeVideoOrSong(VideoId)
    }.onFailure {
        InnertubeLogger.e("YtMusic", "removelikeVideoOrSong error", it)
    }

    class HomeFirstPage internal constructor(
        internal val scope: Innertube.HomeBrowseScope,
        internal val sections: List<HomePage.Section>?,
        internal val chips: List<Innertube.Chip>?,
        internal val continuation: String?,
    ) {
        val quickPicks: List<Innertube.SongItem>
            get() = sections?.firstOrNull { it.title.contains("Quick picks", ignoreCase = true) }
                ?.items?.filterIsInstance<Innertube.SongItem>().orEmpty()
    }

    private fun List<SectionListRenderer.Content>.homeSections(): List<HomePage.Section> =
        mapNotNull { it.musicCarouselShelfRenderer }.mapNotNull(HomePage.Section::fromMusicCarouselShelfRenderer)

    private suspend fun fetchHomeFirstPage(scope: Innertube.HomeBrowseScope): HomeFirstPage {
        val renderer = Innertube.browseHome(scope).contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()
            ?.tabRenderer?.content?.sectionListRenderer
        return HomeFirstPage(
            scope = scope,
            sections = renderer?.contents?.homeSections(),
            chips = renderer?.header?.chipCloudRenderer?.chips?.mapNotNull(Innertube.Chip::fromChipCloudChipRenderer),
            continuation = renderer?.continuations?.getContinuation(),
        )
    }

    suspend fun getHomeFirstPage(setLogin: Boolean = false): Result<HomeFirstPage> = runCatching {
        fetchHomeFirstPage(Innertube.homeBrowseScope(setLogin))
    }

    suspend fun getHomePage(setLogin: Boolean = false, firstPage: HomeFirstPage? = null): Result<HomePage> = runCatching {
        val scope = Innertube.homeBrowseScope(setLogin)
        val page = firstPage?.takeIf { it.scope == scope && it.sections != null } ?: fetchHomeFirstPage(scope)
        val sections = checkNotNull(page.sections) { "YouTube Home sections are missing" }.toMutableList()
        val seenContinuations = mutableSetOf<String>()
        var continuation = page.continuation
        while (continuation != null && seenContinuations.add(continuation)) {
            val next = Innertube.browseHome(scope, continuation).continuationContents?.sectionListContinuation
            continuation = next?.continuations?.getContinuation()
            sections += next?.contents?.homeSections().orEmpty()
        }
        HomePage(sections = sections, chips = page.chips)
    }

    suspend fun getQuickPicks(setLogin: Boolean = false): Result<List<Innertube.SongItem>> =
        getHomeFirstPage(setLogin).map { it.quickPicks }

    suspend fun getHistory(setLogin: Boolean = false): Result<HistoryPage> = runCatching {

        val response = Innertube.browse(browseId = "FEmusic_history", setLogin = setLogin)
            .body<BrowseResponse>()

        InnertubeLogger.d("YtMusic", "getHistory() response sections: ${response.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()
            ?.tabRenderer?.content?.sectionListRenderer?.contents}")

        HistoryPage(
            sections = response.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()
                ?.tabRenderer?.content?.sectionListRenderer?.contents
                ?.mapNotNull {
                    it.musicShelfRenderer?.let { musicShelfRenderer ->
                        HistoryPage.fromMusicShelfRenderer(musicShelfRenderer)
                    }
                }
        )

    }

    suspend fun getArtistPage(browseId: String, setLogin: Boolean = false): Result<ArtistPage> = runCatching {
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
                ArtistItemsPage.fromMusicShelfRenderer(musicShelfRenderer, headerTitle)!!
            }
            musicPlaylistShelfRenderer != null -> {
                ArtistItemsPage(
                    title = response.header?.musicHeaderRenderer?.title?.runs?.firstOrNull()?.text.orEmpty(),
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
                // Fallback or empty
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

    suspend fun getPlaylist(
        playlistId: String,
        allowGuestMixFallback: Boolean = false,
    ): Result<PlaylistPage> = runCatching {
        val playlistIdChecked = if (playlistId.startsWith("VL")) playlistId else "VL$playlistId"
        InnertubeLogger.d("YtMusic", "getPlaylist playlistId: $playlistId Checked: $playlistIdChecked")
        val response = Innertube.browse(
            browseId = playlistIdChecked,
            setLogin = true
        ).body<BrowseResponse>()


        if (allowGuestMixFallback) {
            parsePlaylistForViewing(playlistIdChecked, response, Innertube.locale) { locale ->
                Innertube.browseGuestMix(locale, browseId = playlistIdChecked)
            }
        } else {
            parsePlaylistFirstPage(playlistIdChecked, response)
        }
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

    internal fun parsePlaylistFirstPage(playlistId: String, response: BrowseResponse): PlaylistPage {
        val page = if (response.header != null) getPlaylistPreviousMode(playlistId, response)
        else getPlaylistNewMode(playlistId, response)
        val continuation = page.firstSongContinuation()
        return page.copy(songsContinuation = continuation, continuation = null, explicitlyEmpty = page.explicitlyEmpty && continuation == null)
    }

    private fun playlistContinuationToken(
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

    private fun playlistSectionContinuation(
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

    private fun getPlaylistPreviousMode(playlistId: String, response: BrowseResponse): PlaylistPage {
        val header = response.header?.musicDetailHeaderRenderer ?:
            response.header?.musicEditablePlaylistDetailHeaderRenderer?.header?.musicDetailHeaderRenderer


        val editable = response.header?.musicEditablePlaylistDetailHeaderRenderer != null

        val section = response.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()
            ?.tabRenderer?.content?.sectionListRenderer
        val shelf = requireNotNull(section?.contents?.firstOrNull()?.musicPlaylistShelfRenderer)
        val shelfContents = requireNotNull(shelf.contents)
        val songs = playlistSongItems(shelfContents)
        val songsContinuation = playlistContinuationToken(shelf.continuations, shelfContents)

        return PlaylistPage(
            playlist = Innertube.PlaylistItem(
                info = Innertube.Info(
                    name = header?.title?.runs?.firstOrNull()?.text!!,
                    endpoint = NavigationEndpoint.Endpoint.Browse(
                        browseId = playlistId,
                    )
                ),
                songCount = 0, //header.secondSubtitle.runs?.firstOrNull()?.text,
                thumbnail = header.thumbnail.croppedSquareThumbnailRenderer?.thumbnail?.thumbnails?.getBestQuality(),
                channel = playlistChannel(header.subtitle),
                isEditable = editable,
//                playEndpoint = response.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()
//                    ?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()
//                    ?.musicPlaylistShelfRenderer?.contents?.firstOrNull()?.musicResponsiveListItemRenderer
//                    ?.overlay?.musicItemThumbnailOverlayRenderer?.content?.musicPlayButtonRenderer?.playNavigationEndpoint?.watchEndpoint,
//                shuffleEndpoint = header.menu.menuRenderer.topLevelButtons?.firstOrNull()?.buttonRenderer?.navigationEndpoint?.watchPlaylistEndpoint!!,
//                radioEndpoint = header.menu.menuRenderer.items?.find {
//                    it.menuNavigationItemRenderer?.icon?.iconType == "MIX"
//                }?.menuNavigationItemRenderer?.navigationEndpoint?.watchPlaylistEndpoint!!,

            ),
            description = response.contents?.twoColumnBrowseResultsRenderer?.tabs?.firstOrNull()
                ?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()?.musicResponsiveHeaderRenderer
                ?.description?.musicDescriptionShelfRenderer?.description?.text,
            songs = songs,
            songsContinuation = songsContinuation,
            continuation = playlistSectionContinuation(playlistId, section, shelf),
            isEditable = editable,
            explicitlyEmpty = shelfContents.isEmpty(),
        )
    }

    private fun getPlaylistNewMode(playlistId: String, response: BrowseResponse): PlaylistPage {
        val header = response.contents?.twoColumnBrowseResultsRenderer?.tabs?.firstOrNull()
            ?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()?.musicResponsiveHeaderRenderer
            ?: response.contents?.twoColumnBrowseResultsRenderer?.tabs?.firstOrNull()
                ?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()
                ?.musicEditablePlaylistDetailHeaderRenderer?.header?.musicResponsiveHeaderRenderer

        val isEditable = response.contents?.twoColumnBrowseResultsRenderer?.tabs?.firstOrNull()
            ?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()
            ?.musicEditablePlaylistDetailHeaderRenderer != null

        InnertubeLogger.d("YtMusic", "getPlaylist new mode editable: $isEditable")

        val section = response.contents?.twoColumnBrowseResultsRenderer?.secondaryContents?.sectionListRenderer
        val sections = section?.contents.orEmpty()
        val playlistShelf = sections.firstNotNullOfOrNull { it.musicPlaylistShelfRenderer }
        val genericShelf = if (playlistShelf == null) sections.firstNotNullOfOrNull { it.musicShelfRenderer } else null
        val shelfContents = requireNotNull(playlistShelf?.contents ?: genericShelf?.contents) { "Missing playlist track shelf" }
        val songsContinuation = playlistContinuationToken(
            playlistShelf?.continuations ?: genericShelf?.continuations,
            shelfContents,
        )

        return PlaylistPage(
            playlist = Innertube.PlaylistItem(
                info = Innertube.Info(
                    name = header?.title?.runs?.firstOrNull()?.text!!,
                    endpoint = NavigationEndpoint.Endpoint.Browse(
                        browseId = playlistId,
                    )
                ),
                songCount = 0,//header.secondSubtitle?.runs?.firstOrNull()?.text,
                thumbnail = response.background?.musicThumbnailRenderer?.thumbnail?.thumbnails?.getBestQuality(),
                channel = playlistChannel(header),
                isEditable = isEditable,
//                playEndpoint = header.buttons.getOrNull(1)?.musicPlayButtonRenderer
//                    ?.playNavigationEndpoint?.watchEndpoint,
//                shuffleEndpoint = header.buttons.getOrNull(2)?.menuRenderer?.items?.find {
//                    it.menuNavigationItemRenderer?.icon?.iconType == "MUSIC_SHUFFLE"
//                }?.menuNavigationItemRenderer?.navigationEndpoint?.watchPlaylistEndpoint,
//                radioEndpoint = header.buttons.getOrNull(2)?.menuRenderer?.items?.find {
//                    it.menuNavigationItemRenderer?.icon?.iconType == "MIX"
//                }?.menuNavigationItemRenderer?.navigationEndpoint?.watchPlaylistEndpoint,
            ),
            description = response.contents?.twoColumnBrowseResultsRenderer?.tabs?.firstOrNull()
                ?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()?.musicResponsiveHeaderRenderer
                ?.description?.musicDescriptionShelfRenderer?.description?.text,
            songs = playlistSongItems(shelfContents),
            songsContinuation = songsContinuation,
            continuation = playlistSectionContinuation(playlistId, section, playlistShelf),
            isEditable = isEditable,
            explicitlyEmpty = shelfContents.isEmpty(),
        )
    }

    suspend fun getPlaylistContinuation(continuation: String, guestBrowseLocale: YouTubeLocale? = null) = runCatching {
        val response = if (guestBrowseLocale == null) {
            Innertube.browse(continuation = continuation, setLogin = true).body<BrowseResponse>()
        } else {
            Innertube.browseGuestMix(guestBrowseLocale, continuation = continuation)
        }

        InnertubeLogger.d("YtMusic", "getPlaylistContinuation fetching next page")
        parsePlaylistContinuation(response)
    }.onFailure {
        InnertubeLogger.e("YtMusic", "getPlaylistContinuation error", it)
    }

    internal fun parsePlaylistContinuation(response: BrowseResponse): PlaylistContinuationPage {
        val continuationContents = response.continuationContents
        val section = continuationContents?.sectionListContinuation
        val playlistShelf = continuationContents?.musicPlaylistShelfContinuation
        val musicShelf = continuationContents?.musicShelfContinuation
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

        val appendBatches = response.onResponseReceivedActions.orEmpty()
            .mapNotNull { it.appendContinuationItemsAction?.continuationItems }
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

    suspend fun getArtistItemsContinuation(continuation: String) = runCatching {
        val response = Innertube.browse(
            continuation = continuation,
            setLogin = true
        ).body<BrowseResponse>()

        parseArtistItemsContinuation(response)
    }.onFailure {
        InnertubeLogger.e("YtMusic", "getArtistItemsContinuation error", it)
    }

    internal fun parseArtistItemsContinuation(response: BrowseResponse): ArtistItemsContinuationPage? {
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

    suspend fun getAlbum(browseId: String, withSongs: Boolean = true, onProgress: ((loaded: Int) -> Unit)? = null): Result<AlbumPage> = runCatching {
        val response = Innertube.browse(browseId = browseId).body<BrowseResponse>()
        val playlistId = response.microformat?.microformatDataRenderer?.urlCanonical?.substringAfterLast('=')
            ?: throw IllegalStateException("AlbumPage: playlistId not found for browseId=$browseId")

        val headerContent = response.contents?.twoColumnBrowseResultsRenderer?.tabs?.firstOrNull()
            ?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()
            ?.musicResponsiveHeaderRenderer
            ?: throw IllegalStateException("AlbumPage: header not found for browseId=$browseId")

        val tracks = if (withSongs) fetchAlbumTracks(playlistId, onProgress) else null
        AlbumPage(
            album = Innertube.AlbumItem(
                playlistId = playlistId,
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

    suspend fun getAlbumSongs(playlistId: String, onProgress: ((loaded: Int) -> Unit)? = null): Result<List<Innertube.SongItem>> = runCatching {
        fetchAlbumTracks(playlistId, onProgress).songs
    }

    internal data class AlbumTracks(val songs: List<Innertube.SongItem>, val complete: Boolean)

    private suspend fun fetchAlbumTracks(playlistId: String, onProgress: ((Int) -> Unit)?): AlbumTracks {
        val response = Innertube.browse(browseId = "VL$playlistId").body<BrowseResponse>()
        return collectAlbumTracks(playlistId, response, onProgress) { getPlaylistContinuation(it) }
    }

    internal suspend fun collectAlbumTracks(
        playlistId: String,
        response: BrowseResponse,
        onProgress: ((Int) -> Unit)? = null,
        nextPage: suspend (String) -> Result<PlaylistContinuationPage>,
    ): AlbumTracks {
        val singleColumn = response.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()
            ?.tabRenderer?.content?.sectionListRenderer
        val section = singleColumn?.takeIf { !it.contents.isNullOrEmpty() }
            ?: response.contents?.twoColumnBrowseResultsRenderer?.secondaryContents?.sectionListRenderer
        val shelf = section?.contents?.firstOrNull()

        val contents = shelf?.musicPlaylistShelfRenderer?.contents
            ?: shelf?.musicShelfRenderer?.contents

        val songs = contents?.mapNotNull {
            it.musicResponsiveListItemRenderer?.let { it1 -> AlbumPage.getSong(it1) }
        }?.toMutableList() ?: mutableListOf()

        onProgress?.invoke(songs.size)

        // Extract continuation token (same pattern as PlaylistSongList)
        var continuation = shelf?.musicPlaylistShelfRenderer?.continuations?.getContinuation()
            ?: shelf?.musicShelfRenderer?.continuations?.getContinuation()
            ?: contents?.getContinuation()

        val playlistShelf = shelf?.musicPlaylistShelfRenderer
        val shelfTokens = playlistShelf?.continuations ?: shelf?.musicShelfRenderer?.continuations
        val singleTrackShelf = section?.contents.orEmpty().sumOf {
            listOfNotNull(it.musicPlaylistShelfRenderer, it.musicShelfRenderer).size
        } == 1
        val sourceMatches = playlistShelf?.playlistId?.removePrefix("VL")?.let { it == playlistId.removePrefix("VL") } ?: true
        var complete = singleTrackShelf && sourceMatches && contents != null && contents.all {
            it.musicResponsiveListItemRenderer != null || it.continuationItemRenderer != null
        } && songs.none { it.key.isBlank() } && runCatching {
            val outer = playlistSectionContinuation("VL$playlistId", section, playlistShelf)
            playlistContinuationToken(shelfTokens, contents) == continuation && (outer == null || outer == continuation)
        }.getOrDefault(false)
        val seenTokens = mutableSetOf<String>()
        // Load all continuation pages (max 50 to prevent infinite loops)
        var maxPages = 50
        while (continuation != null && maxPages-- > 0) {
            if (!seenTokens.add(continuation)) complete = false
            val page = nextPage(continuation).getOrNull()
            if (page != null) {
                songs += page.songs
                onProgress?.invoke(songs.size)
                continuation = page.continuation
            } else {
                complete = false
                break
            }
        }

        InnertubeLogger.d("YtMusic", "getAlbumSongs: Loaded ${songs.size} songs for playlist $playlistId")
        return AlbumTracks(songs, complete && continuation == null)
    }

}
