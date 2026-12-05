package app.n_zik.innertube

import java.net.Proxy
import kotlin.concurrent.Volatile

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.statement.HttpResponse
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable
import okhttp3.Authenticator
import okhttp3.Cache

import app.n_zik.innertube.clients.YouTubeLocale
import app.n_zik.innertube.models.AccountInfo
import app.n_zik.innertube.models.AccountMenuResponse
import app.n_zik.innertube.models.BrowseResponse
import app.n_zik.innertube.models.MusicNavigationButtonRenderer
import app.n_zik.innertube.models.NavigationEndpoint
import app.n_zik.innertube.models.PlaylistPanelVideoRenderer
import app.n_zik.innertube.models.Runs
import app.n_zik.innertube.models.SectionListRenderer
import app.n_zik.innertube.models.Thumbnail

object Innertube {

    const val DEFAULT_VISITOR_DATA = "CgtMN0FkbDFaWERfdyi8t4u7BjIKCgJWThIEGgAgWQ%3D%3D"

    private val transport = InnertubeTransport(this)

    /** Gates outbound transport requests when the app is offline. */
    var offlineGate: (() -> Boolean)?
        get() = transport.offlineGate
        set(value) { transport.offlineGate = value }

    /** The host owns the proxy and cache for the current profile. */
    @Synchronized
    fun configureTransport(proxy: Proxy?, proxyAuthenticator: Authenticator, cache: Cache?) =
        transport.configureTransport(proxy, proxyAuthenticator, cache)

    val client: HttpClient
        get() = transport.client

    internal var innerTubeX: InnerTube
        get() = transport.innerTubeX
        set(value) { transport.innerTubeX = value }

    var regionOverrideActive: Boolean
        get() = transport.regionOverrideActive
        set(value) { transport.regionOverrideActive = value }

    var regionOverride: String
        get() = transport.regionOverride
        set(value) { transport.regionOverride = value }

    /** Changes when playlist browse credentials or the authenticated browse mode change. */
    val browseSessionGeneration = transport.browseSessionGeneration

    var useLoginForBrowse: Boolean
        get() = transport.useLoginForBrowse
        set(value) { transport.useLoginForBrowse = value }

    /** Sends searches as a guest when disabled, even with an active account. */
    @Volatile
    var useLoginForSearch: Boolean = true

    class ExtractionTransport internal constructor(
        val innerTube: InnerTube,
        val httpClient: HttpClient,
        val generation: Long,
    )

    @Synchronized
    fun extractionTransport(): ExtractionTransport = transport.extractionTransport()

    var locale: YouTubeLocale
        get() = transport.locale
        set(value) { transport.locale = value }

    var visitorData: String?
        get() = transport.visitorData
        set(value) { transport.visitorData = value }

    var dataSyncId: String?
        get() = transport.dataSyncId
        set(value) { transport.dataSyncId = value }

    var cookie: String?
        get() = transport.cookie
        set(value) { transport.cookie = value }

    var cookieMap: Map<String, String>
        get() = transport.cookieMap
        set(value) { transport.cookieMap = value }

    @Synchronized
    fun youtubeSessionSnapshot(): YouTubeSession = transport.youtubeSessionSnapshot()

    @Synchronized
    fun replaceYouTubeSession(session: YouTubeSession) = transport.replaceYouTubeSession(session)

    @Synchronized
    internal fun isolatedPlaylistBrowseSession(generation: Long): InnerTube? =
        transport.isolatedPlaylistBrowseSession(generation)

    @Synchronized
    internal fun playlistBrowseVisitorData(generation: Long, candidate: String?): String? =
        transport.playlistBrowseVisitorData(generation, candidate)

    @Synchronized
    internal fun isolatedYouTubeSession(session: YouTubeSession): InnerTube =
        transport.isolatedYouTubeSession(session)

    suspend fun discoverYouTubeChannels(session: YouTubeSession): List<YouTubeChannel> =
        transport.discoverYouTubeChannels(session)

    suspend fun verifyYouTubeSession(session: YouTubeSession): YouTubeAccountDetails? =
        transport.verifyYouTubeSession(session)

    suspend fun fetchYouTubeChannelEmail(session: YouTubeSession, account: YouTubeAccountDetails): String? =
        transport.fetchYouTubeChannelEmail(session, account)

    suspend fun fetchYouTubeChannelEmails(session: YouTubeSession, channels: List<YouTubeChannel>): List<YouTubeChannel> =
        transport.fetchYouTubeChannelEmails(session, channels)

    suspend fun ensureVisitorData() = transport.ensureVisitorData()

    @Serializable
    data class Info<T : NavigationEndpoint.Endpoint>(
        val name: String?,
        val endpoint: T?
    ) {
        @Suppress("UNCHECKED_CAST")
        constructor(run: Runs.Run) : this(
            name = run.text,
            endpoint = run.navigationEndpoint?.endpoint as T?
        )
    }

    @JvmInline
    value class SearchFilter(val value: String) {
        companion object {
            val Song = SearchFilter("EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D")
            val Video = SearchFilter("EgWKAQIQAWoKEAkQChAFEAMQBA%3D%3D")
            val Album = SearchFilter("EgWKAQIYAWoKEAkQChAFEAMQBA%3D%3D")
            val Artist = SearchFilter("EgWKAQIgAWoKEAkQChAFEAMQBA%3D%3D")
            val CommunityPlaylist = SearchFilter("EgeKAQQoAEABagoQAxAEEAoQCRAF")
            val FeaturedPlaylist = SearchFilter("EgeKAQQoADgBagwQDhAKEAMQBRAJEAQ%3D")
            val Podcast = SearchFilter("EgWKAQJQAWoIEBAQERADEBU%3D")
        }
    }

    @Serializable
    sealed class Item {
        abstract val thumbnail: Thumbnail?
        abstract val key: String
        abstract val title: String?
    }

    @Serializable
    data class Chip(
        val title: String,
        val endpoint: NavigationEndpoint.Endpoint.Browse?,
        val deselectEndpoint: NavigationEndpoint.Endpoint.Browse?,
    ) {
        companion object {
            fun fromChipCloudChipRenderer(renderer: SectionListRenderer.Header.ChipCloudRenderer.Chip): Chip? {
                return Chip(
                    title = renderer.chipCloudChipRenderer.text?.runs?.firstOrNull()?.text ?: return null,
                    endpoint = renderer.chipCloudChipRenderer.navigationEndpoint?.browseEndpoint,
                    deselectEndpoint = renderer.chipCloudChipRenderer.onDeselectedCommand?.browseEndpoint,
                )
            }
        }
    }

    @Serializable
    data class SongItem(
        val info: Info<NavigationEndpoint.Endpoint.Watch>?,
        val authors: List<Info<NavigationEndpoint.Endpoint.Browse>>?,
        val album: Info<NavigationEndpoint.Endpoint.Browse>?,
        val durationText: String?,
        override val thumbnail: Thumbnail?,
        val explicit: Boolean = false,
        val setVideoId: String? = null
    ) : Item() {
        override val key get() = info?.endpoint?.videoId ?: ""
        override val title get() = info?.name

        val isOfficialMusicVideo: Boolean
            get() = info
                ?.endpoint
                ?.watchEndpointMusicSupportedConfigs
                ?.watchEndpointMusicConfig
                ?.musicVideoType == "MUSIC_VIDEO_TYPE_OMV"

        val isUserGeneratedContent: Boolean
            get() = info
                ?.endpoint
                ?.watchEndpointMusicSupportedConfigs
                ?.watchEndpointMusicConfig
                ?.musicVideoType == "MUSIC_VIDEO_TYPE_UGC"

        companion object {

            fun parse( plRenderer: PlaylistPanelVideoRenderer ): SongItem {
                val watchEndpoint = plRenderer.navigationEndpoint?.watchEndpoint
                requireNotNull( watchEndpoint?.videoId )

                //<editor-fold defaultstate="collapsed" desc="Author & album parser">
                val authors = mutableListOf<Info<NavigationEndpoint.Endpoint.Browse>>()
                var album: Info<NavigationEndpoint.Endpoint.Browse>? = null
                plRenderer.longBylineText
                          ?.runs
                          ?.groupBy { run ->
                              run.navigationEndpoint
                                  ?.browseEndpoint
                                  ?.browseEndpointContextSupportedConfigs
                                  ?.browseEndpointContextMusicConfig
                                  ?.pageType
                          }
                          ?.mapNotNull { (pageType, runs) ->
                              when (pageType) {
                                  "MUSIC_PAGE_TYPE_ARTIST" -> authors.addAll( runs.map( ::Info ) )
                                  "MUSIC_PAGE_TYPE_ALBUM"  -> album = runs.firstOrNull()?.let( ::Info )
                                  else -> return@mapNotNull
                              }
                          }
                //</editor-fold>
                
                return SongItem(
                    info = Info(
                        // Mustn't add [EXPLICIT_KEY_PREFIX] here
                        name = plRenderer.title?.text.orEmpty(),
                        endpoint = watchEndpoint
                    ),
                    authors = authors,
                    album = album,
                    durationText = plRenderer.lengthText?.text,
                    thumbnail = plRenderer.thumbnail
                                          ?.thumbnails
                                          ?.maxByOrNull {
                                              it.height ?: 0
                                          },
                    explicit = plRenderer.badges
                                         .any {
                                             it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
                                         }
                )
            }
        }
    }

    @Serializable
    data class VideoItem(
        val info: Info<NavigationEndpoint.Endpoint.Watch>?,
        val authors: List<Info<NavigationEndpoint.Endpoint.Browse>>?,
        val viewsText: String?,
        val durationText: String?,
        override val thumbnail: Thumbnail?,
        val explicit: Boolean = false,
    ) : Item() {
        override val key get() = info!!.endpoint!!.videoId!!
        override val title get() = info?.name

        val isOfficialMusicVideo: Boolean
            get() = info
                ?.endpoint
                ?.watchEndpointMusicSupportedConfigs
                ?.watchEndpointMusicConfig
                ?.musicVideoType == "MUSIC_VIDEO_TYPE_OMV"

        val isUserGeneratedContent: Boolean
            get() = info
                ?.endpoint
                ?.watchEndpointMusicSupportedConfigs
                ?.watchEndpointMusicConfig
                ?.musicVideoType == "MUSIC_VIDEO_TYPE_UGC"

        companion object
    }

    @Serializable
    data class AlbumItem(
        val info: Info<NavigationEndpoint.Endpoint.Browse>?,
        val authors: List<Info<NavigationEndpoint.Endpoint.Browse>>?,
        val year: String?,
        val songCount: Int? = null,
        val playlistId: String? = null,
        val description: String? = null,
        override val thumbnail: Thumbnail?
    ) : Item() {
        override val key get() = info!!.endpoint!!.browseId!!
        override val title get() = info?.name

        companion object
    }

    @Serializable
    data class ArtistItem(
        val info: Info<NavigationEndpoint.Endpoint.Browse>?,
        val subscribersCountText: String?,
        val songCount: Int? = null,
        val channelId: String? = null,
        val description: String? = null,
        override val thumbnail: Thumbnail?
    ) : Item() {
        override val key get() = info!!.endpoint!!.browseId!!
        override val title get() = info?.name

        companion object
    }

    @Serializable
    data class PlaylistItem(
        val info: Info<NavigationEndpoint.Endpoint.Browse>?,
        val channel: Info<NavigationEndpoint.Endpoint.Browse>?,
        val songCount: Int?,
        val isEditable: Boolean?,
        val description: String? = null,
        override val thumbnail: Thumbnail?
    ) : Item() {
        override val key get() = info!!.endpoint!!.browseId!!
        override val title get() = info?.name

        companion object
    }

    data class ArtistInfoPage(
        val name: String?,
        val description: String?,
        val subscriberCountText: String?,
        val thumbnail: Thumbnail?,
        val shuffleEndpoint: NavigationEndpoint.Endpoint.Watch?,
        val radioEndpoint: NavigationEndpoint.Endpoint.Watch?,
        val songs: List<SongItem>?,
        val songsEndpoint: NavigationEndpoint.Endpoint.Browse?,
        val albums: List<AlbumItem>?,
        val albumsEndpoint: NavigationEndpoint.Endpoint.Browse?,
        val singles: List<AlbumItem>?,
        val singlesEndpoint: NavigationEndpoint.Endpoint.Browse?,
        val playlists: List<PlaylistItem>?,
    )

    data class PlaylistOrAlbumPage(
        val title: String?,
        val authors: List<Info<NavigationEndpoint.Endpoint.Browse>>?,
        val year: String?,
        val thumbnail: Thumbnail?,
        val url: String?,
        val songsPage: ItemsPage<SongItem>?,
        val otherVersions: List<AlbumItem>?,
        val description: String?,
        val otherInfo: String?
    )

    data class NextPage(
        val itemsPage: ItemsPage<SongItem>?,
        val playlistId: String?,
        val params: String? = null,
        val playlistSetVideoId: String? = null
    )

    @Serializable
    data class RelatedPage(
        val songs: List<SongItem>? = null,
        val playlists: List<PlaylistItem>? = null,
        val albums: List<AlbumItem>? = null,
        val artists: List<ArtistItem>? = null,
    )
    data class RelatedSongs(
        val songs: List<SongItem>? = null
    )

    @Serializable
    data class DiscoverPage(
        val newReleaseAlbums: List<AlbumItem>,
        val moods: List<Mood.Item>
    )

    data class DiscoverPageAlbums(
        val newReleaseAlbums: List<AlbumItem>

    )

    @Serializable
    data class Mood(
        val title: String,
        val items: List<Item>
    ) {
        @Serializable
        data class Item(
            val title: String,
            val stripeColor: Long,
            val endpoint: NavigationEndpoint.Endpoint.Browse
        )
    }

    data class ItemsPage<T : Item>(
        var items: List<T>?,
        val continuation: String?,
        var title: String? = null
    )

    @Serializable
    data class ChartsPage(
        val playlists: List<PlaylistItem>? = null,
        val artists: List<ArtistItem>? = null,
        val videos: List<VideoItem>? = null,
        val songs: List<SongItem>? = null,
        val trending: List<SongItem>? = null
    )

    data class Podcast(
        val title: String,
        val author: String?,
        val authorThumbnail: String?,
        val thumbnail: List<Thumbnail>,
        val description: String?,
        val listEpisode: List<EpisodeItem>,
        val authorBrowseId: String? = null,
    ) {
        val owner: Info<NavigationEndpoint.Endpoint.Browse>?
            get() = author?.takeIf(String::isNotBlank)?.let { name ->
                Info(name, authorBrowseId?.let { NavigationEndpoint.Endpoint.Browse(browseId = it) })
            }

        data class EpisodeItem(
            val title: String,
            val author: String?,
            val description: String?,
            val thumbnail: List<Thumbnail>,
            val createdDay: String?,
            val durationString: String?,
            val videoId: String
        )
    }

    data class SearchSuggestions(
        val queries: List<String>,
        val recommendedSong: SongItem?,
        val recommendedAlbum: AlbumItem?,
        val recommendedArtist: ArtistItem?,
        val recommendedPlaylist: PlaylistItem?,
        val recommendedVideo: VideoItem?,
    )

    fun MusicNavigationButtonRenderer.toMood(): Mood.Item? {
        return Mood.Item(
            title = buttonText.runs.firstOrNull()?.text ?: return null,
            stripeColor = solid?.leftStripeColor ?: return null,
            endpoint = clickCommand.browseEndpoint ?: return null
        )
    }

    fun List<Thumbnail>.getBestQuality() =
        maxByOrNull { (it.width ?: 0) * (it.height ?: 0) }

    suspend fun accountInfo(): Result<AccountInfo?> = runCatching {
        accountMenu()
            .body<AccountMenuResponse>()
            .actions?.get(0)?.openPopupAction?.popup?.multiPageMenuRenderer
            ?.header?.activeAccountHeaderRenderer
            ?.toAccountInfo()
    }

    suspend fun accountMenu(): HttpResponse {
        return innerTubeX.accountMenu(com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX).requireSuccess("accountMenu")
    }

    suspend fun next(
        videoId: String?,
        playlistId: String? = null,
        playlistSetVideoId: String? = null,
        index: Int? = null,
        params: String? = null,
        continuation: String? = null,
        hl: String? = null,
        setLogin: Boolean = false,
    ): HttpResponse {
        if (hl != null) {
            val isolated = innerTubeX.createIsolatedSession(includeAccount = setLogin)
            isolated.locale = com.metrolist.innertubex.models.YouTubeLocale(
                gl = innerTubeX.locale.gl, hl = hl
            )
            return try {
                isolated.next(
                    client = com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX,
                    videoId = videoId,
                    playlistId = playlistId,
                    playlistSetVideoId = playlistSetVideoId,
                    index = index,
                    params = params,
                    continuation = continuation,
                )
            } finally {
                isolated.close()
            }
        }
        return innerTubeX.next(
            client = com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX,
            videoId = videoId,
            playlistId = playlistId,
            playlistSetVideoId = playlistSetVideoId,
            index = index,
            params = params,
            continuation = continuation,
        )
    }

    suspend fun search(
        query: String? = null,
        params: String? = null,
        continuation: String? = null,
    ) = innerTubeX.search(
        client = com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX,
        query = query,
        params = params,
        continuation = continuation,
        setLogin = searchSetLogin(useLoginForSearch),
    )

    suspend fun getQueue(
        videoIds: List<String>? = null,
        playlistId: String? = null,
    ) = innerTubeX.getQueue(
        client = com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX,
        videoIds = videoIds,
        playlistId = playlistId,
    )

    suspend fun getSearchSuggestions(
        input: String,
    ) = innerTubeX.getSearchSuggestions(
        client = com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX,
        input = input,
    )

    private suspend fun HttpResponse.requireSuccess(operation: String): HttpResponse {
        if (!status.isSuccess()) {
            // Consume and discard response body to prevent resource leak (like Metrolist)
            runCatching { body<String>() }
            throw InnertubeHttpException(operation, status)
        }
        return this
    }

    suspend fun createPlaylist(
        client: com.metrolist.innertubex.models.YouTubeClient = com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX,
        title: String,
    ) = innerTubeX.createPlaylist(client, title).requireSuccess("createPlaylist")

    internal suspend fun createPlaylistForPublication(source: InnerTube, title: String) =
        source.createPlaylist(com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX, title).requireSuccess("createPlaylist")

    internal suspend fun appendPlaylistForPublication(source: InnerTube, playlistId: String, videoId: String) =
        source.addToPlaylist(com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX, playlistId, videoId)
            .requireSuccess("addToPlaylist")

    suspend fun deletePlaylist(
        client: com.metrolist.innertubex.models.YouTubeClient = com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX,
        playlistId: String,
    ) = innerTubeX.deletePlaylist(client, playlistId).requireSuccess("deletePlaylist")

    suspend fun renamePlaylist(
        client: com.metrolist.innertubex.models.YouTubeClient = com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX,
        playlistId: String,
        name: String,
    ) = innerTubeX.renamePlaylist(client, playlistId, name).requireSuccess("renamePlaylist")

    suspend fun addToPlaylist(
        client: com.metrolist.innertubex.models.YouTubeClient = com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX,
        playlistId: String,
        videoId: String,
    ) = addToPlaylist(client, playlistId, listOf(videoId))

    suspend fun addToPlaylist(
        client: com.metrolist.innertubex.models.YouTubeClient = com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX,
        playlistId: String,
        videoIds: List<String>,
    ) = videoIds.map { videoId ->
        innerTubeX.addToPlaylist(client, playlistId, videoId).requireSuccess("addToPlaylist")
    }.last()

    suspend fun removeFromPlaylist(
        client: com.metrolist.innertubex.models.YouTubeClient = com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX,
        playlistId: String,
        videoId: String,
        setVideoId: String? = null,
    ) = removeFromPlaylist(client, playlistId, videoId, listOf(setVideoId))

    suspend fun removeFromPlaylist(
        client: com.metrolist.innertubex.models.YouTubeClient = com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX,
        playlistId: String,
        videoId: String,
        setVideoIds: List<String?>,
    ) = setVideoIds.filterNotNull().map { setVideoId ->
        innerTubeX.removePlaylistSong(client, playlistId, setVideoId, videoId).requireSuccess("removeFromPlaylist")
    }.last()

    suspend fun addPlaylistToPlaylist(
        client: com.metrolist.innertubex.models.YouTubeClient = com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX,
        playlistId: String,
        addPlaylistId: String,
    ) = innerTubeX.addPlaylistToPlaylist(client, playlistId, addPlaylistId).requireSuccess("addPlaylistToPlaylist")

    suspend fun subscribeChannel(
        channelId: String,
    ) = innerTubeX.subscribeChannel(com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX, channelId).requireSuccess("subscribeChannel")

    suspend fun unsubscribeChannel(
        channelId: String,
    ) = innerTubeX.unsubscribeChannel(com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX, channelId).requireSuccess("unsubscribeChannel")


    suspend fun likePlaylistOrAlbum(
        playlistId: String,
    ) = innerTubeX.likePlaylist(com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX, playlistId).requireSuccess("likePlaylist")

    suspend fun removelikePlaylistOrAlbum(
        playlistId: String,
    ) = innerTubeX.unlikePlaylist(com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX, playlistId).requireSuccess("unlikePlaylist")

    internal suspend fun changeFavoriteSong(source: InnerTube, videoId: String, like: Boolean) {
        val client = com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX
        if (like) source.likeVideo(client, videoId).requireSuccess("likeVideo")
        else source.unlikeVideo(client, videoId).requireSuccess("unlikeVideo")
    }

    internal suspend fun changeFavoritePlaylist(source: InnerTube, playlistId: String, like: Boolean) {
        val client = com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX
        if (like) source.likePlaylist(client, playlistId).requireSuccess("likePlaylist")
        else source.unlikePlaylist(client, playlistId).requireSuccess("unlikePlaylist")
    }

    suspend fun likeVideoOrSong(
        videoId: String,
    ) = innerTubeX.likeVideo(com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX, videoId).requireSuccess("likeVideo")

    suspend fun removelikeVideoOrSong(
        videoId: String,
    ) = innerTubeX.unlikeVideo(com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX, videoId).requireSuccess("unlikeVideo")

    suspend fun browse(
        client: com.metrolist.innertubex.models.YouTubeClient = com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX,
        browseId: String? = null,
        params: String? = null,
        continuation: String? = null,
        setLogin: Boolean = false,
        hl: String? = null,
    ): HttpResponse {
        ensureVisitorData()
        if (hl != null) {
            // Use isolated session to avoid changing the shared session locale,
            // which would cancel all in-flight requests via publishSession()
            val isolated = innerTubeX.createIsolatedSession(includeAccount = setLogin)
            isolated.locale = com.metrolist.innertubex.models.YouTubeLocale(
                gl = innerTubeX.locale.gl, hl = hl
            )
            return try {
                isolated.browse(client, browseId, params, continuation, setLogin)
            } finally {
                isolated.close()
            }
        }
        return innerTubeX.browse(client, browseId, params, continuation, setLogin)
    }

    internal suspend fun browseGuestMix(
        locale: YouTubeLocale,
        browseId: String? = null,
        continuation: String? = null,
        transport: InnerTube = innerTubeX,
    ): BrowseResponse {
        val guest = transport.createIsolatedSession(includeAccount = false)
        try {
            guest.locale = com.metrolist.innertubex.models.YouTubeLocale(gl = locale.gl, hl = locale.hl)
            guest.visitorData = null
            return guest.browse(YouTubeClient.WEB_REMIX, browseId = browseId, continuation = continuation).body()
        } finally {
            guest.close()
        }
    }

    internal data class HomeBrowseScope(
        val transport: InnerTube,
        val session: InnerTube.SessionSnapshot,
        val setLogin: Boolean,
    )

    internal suspend fun homeBrowseScope(setLogin: Boolean): HomeBrowseScope {
        ensureVisitorData()
        val transport = extractionTransport().innerTube
        return HomeBrowseScope(transport, transport.sessionSnapshot(), setLogin)
    }

    internal suspend fun browseHome(scope: HomeBrowseScope, continuation: String? = null): BrowseResponse =
        browseYouTubeHomePage(scope, continuation) { extractionTransport().innerTube }

    suspend fun library(browseId: String, tabIndex: Int = 0, requireLibraryRenderer: Boolean = false) = runCatching {
        val response = browse(
            browseId = browseId,
            setLogin = true
        ).body<BrowseResponse>()

        parseLibraryFirstPage(response, tabIndex, requireLibraryRenderer)
    }

    suspend fun libraryContinuation(continuation: String, requireLibraryRenderer: Boolean = false) = runCatching {
        val response = browse(
            continuation = continuation,
            setLogin = true
        ).body<BrowseResponse>()

        parseLibraryContinuationPage(response, requireLibraryRenderer)
    }

    suspend fun registerPlayback(
        url: String,
        cpn: String,
        playlistId: String? = null,
        clientName: String = "WEB_REMIX",
    ): io.ktor.client.statement.HttpResponse {
        val freshCpn = (1..16).map {
            "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_".random()
        }.joinToString("")
        
        return innerTubeX.registerPlayback(
            client = com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX,
            url = url,
            cpn = freshCpn,
            playlistId = playlistId,
        )
    }

    suspend fun feedback(
        tokens: List<String>,
    ) = innerTubeX.feedback(
        client = com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX,
        tokens = tokens,
    )

    suspend fun getTranscript(
        videoId: String,
    ) = innerTubeX.getTranscript(
        client = com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX,
        videoId = videoId,
    )

    suspend fun accountsList() = innerTubeX.accountsList(
        client = com.metrolist.innertubex.models.YouTubeClient.WEB,
    )

    suspend fun moveSongPlaylist(
        playlistId: String,
        setVideoId: String,
        successorSetVideoId: String,
    ) = innerTubeX.movePlaylistSong(
        client = com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX,
        playlistId = playlistId,
        setVideoId = setVideoId,
        successorSetVideoId = successorSetVideoId,
    )

    suspend fun setPlaylistThumbnail(
        playlistId: String,
        image: ByteArray,
    ) = innerTubeX.setPlaylistThumbnail(
        client = com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX,
        playlistId = playlistId,
        image = image,
    )

    suspend fun removePlaylistThumbnail(
        playlistId: String,
    ) = innerTubeX.removePlaylistThumbnail(
        client = com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX,
        playlistId = playlistId,
    )

    suspend fun deletePrivatelyOwnedEntity(
        entityId: String,
    ) = innerTubeX.deletePrivatelyOwnedEntity(
        client = com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX,
        entityId = entityId,
    )

    suspend fun player(
        client: com.metrolist.innertubex.models.YouTubeClient = com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX,
        videoId: String,
        playlistId: String? = null,
        signatureTimestamp: Int? = null,
        poToken: String? = null,
    ) = innerTubeX.player(client, videoId, playlistId, signatureTimestamp, poToken)
}

/** Returns null to preserve the upstream login default, or false for an explicit guest search. */
internal fun searchSetLogin(useLoginForSearch: Boolean): Boolean? =
    if (useLoginForSearch) null else false
