package app.n_zik.innertube

import app.n_zik.innertube.browse.InnertubeBrowseExecution
import app.n_zik.innertube.browse.fetchLibrary
import app.n_zik.innertube.browse.fetchLibraryContinuation
import app.n_zik.innertube.browse.isOfficialMusicVideo
import app.n_zik.innertube.browse.isUserGeneratedContent
import app.n_zik.innertube.browse.parseChip
import app.n_zik.innertube.browse.parseMood
import app.n_zik.innertube.browse.parseQueueSong
import app.n_zik.innertube.browse.rendererTitle
import app.n_zik.innertube.browse.requiredBrowseId
import app.n_zik.innertube.browse.requiredWatchId
import app.n_zik.innertube.browse.songWatchId
import app.n_zik.innertube.commands.InnertubeMutationCommands

import java.net.Proxy
import kotlin.concurrent.Volatile

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import io.ktor.client.HttpClient
import io.ktor.client.statement.HttpResponse
import kotlinx.serialization.Serializable
import okhttp3.Authenticator
import okhttp3.Cache

import app.n_zik.innertube.clients.YouTubeLocale
import app.n_zik.innertube.models.renderers.MusicNavigationButtonRenderer
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.models.responses.PlaylistPanelVideoRenderer
import app.n_zik.innertube.models.common.Runs
import app.n_zik.innertube.models.renderers.SectionListRenderer
import app.n_zik.innertube.models.renderers.Thumbnail
import app.n_zik.innertube.browse.PlaylistBrowseRequest
import app.n_zik.innertube.session.YouTubeAccountDetails
import app.n_zik.innertube.session.YouTubeChannel
import app.n_zik.innertube.session.YouTubeSession
import app.n_zik.innertube.transport.InnertubeDirectRequests
import app.n_zik.innertube.transport.InnertubeTransport

object Innertube {

    const val DEFAULT_VISITOR_DATA = "CgtMN0FkbDFaWERfdyi8t4u7BjIKCgJWThIEGgAgWQ%3D%3D"

    internal val transport = InnertubeTransport(this)
    internal val directRequests = InnertubeDirectRequests(this)
    internal val browseExecution = InnertubeBrowseExecution(this)
    internal val mutations = InnertubeMutationCommands(this)

    /** Gates outbound transport requests when the app is offline. */
    var offlineGate: (() -> Boolean)? by transport::offlineGate

    /** Called under the session lock after an authenticated account check confirms sign-out. */
    @Volatile
    var onYouTubeSessionExpired: ((YouTubeSession) -> Unit)? = null

    /** The host owns the proxy and cache for the current profile. */
    @Synchronized
    fun configureTransport(proxy: Proxy?, proxyAuthenticator: Authenticator, cache: Cache?) =
        transport.configureTransport(proxy, proxyAuthenticator, cache)

    val client: HttpClient
        get() = transport.client

    var regionOverrideActive: Boolean by transport::regionOverrideActive

    var regionOverride: String by transport::regionOverride

    /** Changes when playlist browse credentials or the authenticated browse mode change. */
    val browseSessionGeneration = transport.browseSessionGeneration

    var useLoginForBrowse: Boolean by transport::useLoginForBrowse

    val searchSessionGeneration = transport.searchSessionGeneration

    /** Sends searches as a guest when disabled, even with an active account. */
    var useLoginForSearch: Boolean by transport::useLoginForSearch

    class ExtractionTransport internal constructor(
        val innerTube: InnerTube,
        val httpClient: HttpClient,
        val generation: Long,
    )

    @Synchronized
    fun extractionTransport(): ExtractionTransport = transport.extractionTransport()

    var locale: YouTubeLocale by transport::locale

    var visitorData: String? by transport::visitorData

    var dataSyncId: String? by transport::dataSyncId

    var cookie: String? by transport::cookie

    var cookieMap: Map<String, String> by transport::cookieMap

    @Synchronized
    fun youtubeSessionSnapshot(): YouTubeSession = transport.youtubeSessionSnapshot()

    @Synchronized
    fun replaceYouTubeSession(session: YouTubeSession) = transport.replaceYouTubeSession(session)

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
            /** Converts a home filter chip when it has a title. */
            fun fromChipCloudChipRenderer(renderer: SectionListRenderer.Header.ChipCloudRenderer.Chip): Chip? =
                parseChip(renderer)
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
        override val key get() = songWatchId(info)
        override val title get() = rendererTitle(info)

        val isOfficialMusicVideo: Boolean
            get() = isOfficialMusicVideo(info)

        val isUserGeneratedContent: Boolean
            get() = isUserGeneratedContent(info)

        companion object {

            /** Converts a queue renderer, which must identify a playable video. */
            fun parse(plRenderer: PlaylistPanelVideoRenderer): SongItem = parseQueueSong(plRenderer)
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
        override val key get() = requiredWatchId(info)
        override val title get() = rendererTitle(info)

        val isOfficialMusicVideo: Boolean
            get() = isOfficialMusicVideo(info)

        val isUserGeneratedContent: Boolean
            get() = isUserGeneratedContent(info)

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
        override val key get() = requiredBrowseId(info)
        override val title get() = rendererTitle(info)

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
        override val key get() = requiredBrowseId(info)
        override val title get() = rendererTitle(info)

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
        override val key get() = requiredBrowseId(info)
        override val title get() = rendererTitle(info)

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
        val otherInfo: String?,
        val browseRequest: PlaylistBrowseRequest? = null,
    )

    data class NextPage(
        val itemsPage: ItemsPage<SongItem>?,
        val playlistId: String?,
        val params: String? = null,
        val playlistSetVideoId: String? = null,
        val radioFilters: List<RadioFilter> = emptyList(),
        val followedAutomix: Boolean = false,
    )

    data class RadioFilter(
        val id: String,
        val title: String,
        val playlistId: String,
        val params: String?,
        val selected: Boolean,
    )

    @Serializable
    data class RelatedPage(
        val songs: List<SongItem>? = null,
        val playlists: List<PlaylistItem>? = null,
        val albums: List<AlbumItem>? = null,
        val artists: List<ArtistItem>? = null,
    )
    data class RelatedSongs(val songs: List<SongItem>? = null)

    @Serializable
    data class DiscoverPage(val newReleaseAlbums: List<AlbumItem>, val moods: List<Mood.Item>)

    data class DiscoverPageAlbums(
        val newReleaseAlbums: List<AlbumItem>

    )

    @Serializable
    data class Mood(val title: String, val items: List<Item>) {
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

    /** Converts an Explore mood button that has a title, stripe and browse target. */
    fun MusicNavigationButtonRenderer.toMood(): Mood.Item? = parseMood(this)

    fun List<Thumbnail>.getBestQuality() =
        maxByOrNull { (it.width ?: 0) * (it.height ?: 0) }

    suspend fun next(
        videoId: String?,
        playlistId: String? = null,
        playlistSetVideoId: String? = null,
        index: Int? = null,
        params: String? = null,
        continuation: String? = null,
        hl: String? = null,
        setLogin: Boolean = hl == null,
    ): HttpResponse =
        transport.executeNext(videoId, playlistId, playlistSetVideoId, index, params, continuation, hl, setLogin)

    suspend fun search(query: String? = null, params: String? = null, continuation: String? = null) =
        directRequests.search(query, params, continuation)

    suspend fun getQueue(videoIds: List<String>? = null, playlistId: String? = null) =
        directRequests.getQueue(videoIds, playlistId)

    suspend fun getSearchSuggestions(input: String) = directRequests.getSearchSuggestions(input)

    suspend fun createPlaylist(
        client: YouTubeClient = YouTubeClient.WEB_REMIX,
        title: String,
    ) = mutations.createPlaylist(client, title)

    suspend fun deletePlaylist(
        client: YouTubeClient = YouTubeClient.WEB_REMIX,
        playlistId: String,
    ) = mutations.deletePlaylist(client, playlistId)

    suspend fun renamePlaylist(
        client: YouTubeClient = YouTubeClient.WEB_REMIX,
        playlistId: String,
        name: String,
    ) = mutations.renamePlaylist(client, playlistId, name)

    suspend fun addToPlaylist(
        client: YouTubeClient = YouTubeClient.WEB_REMIX,
        playlistId: String,
        videoId: String,
    ) = addToPlaylist(client, playlistId, listOf(videoId))

    suspend fun addToPlaylist(
        client: YouTubeClient = YouTubeClient.WEB_REMIX,
        playlistId: String,
        videoIds: List<String>,
    ) = mutations.addToPlaylist(client, playlistId, videoIds)

    suspend fun removeFromPlaylist(
        client: YouTubeClient = YouTubeClient.WEB_REMIX,
        playlistId: String,
        videoId: String,
        setVideoId: String? = null,
    ) = removeFromPlaylist(client, playlistId, videoId, listOf(setVideoId))

    suspend fun removeFromPlaylist(
        client: YouTubeClient = YouTubeClient.WEB_REMIX,
        playlistId: String,
        videoId: String,
        setVideoIds: List<String?>,
    ) = mutations.removeFromPlaylist(client, playlistId, videoId, setVideoIds)

    suspend fun addPlaylistToPlaylist(
        client: YouTubeClient = YouTubeClient.WEB_REMIX,
        playlistId: String,
        addPlaylistId: String,
    ) = mutations.addPlaylistToPlaylist(client, playlistId, addPlaylistId)

    suspend fun subscribeChannel(channelId: String) = mutations.subscribeChannel(channelId)

    suspend fun unsubscribeChannel(channelId: String) = mutations.unsubscribeChannel(channelId)

    suspend fun likePlaylistOrAlbum(playlistId: String) = mutations.likePlaylistOrAlbum(playlistId)

    suspend fun removelikePlaylistOrAlbum(playlistId: String) = mutations.removelikePlaylistOrAlbum(playlistId)

    suspend fun likeVideoOrSong(videoId: String) = mutations.likeVideoOrSong(videoId)

    suspend fun removelikeVideoOrSong(videoId: String) = mutations.removelikeVideoOrSong(videoId)

    suspend fun browse(
        client: YouTubeClient = YouTubeClient.WEB_REMIX,
        browseId: String? = null,
        params: String? = null,
        continuation: String? = null,
        setLogin: Boolean = false,
        hl: String? = null,
    ): HttpResponse = browseExecution.browse(client, browseId, params, continuation, setLogin, hl)

    suspend fun library(browseId: String, tabIndex: Int = 0, requireLibraryRenderer: Boolean = false) =
        fetchLibrary(browseId, tabIndex, requireLibraryRenderer)

    suspend fun libraryContinuation(continuation: String, requireLibraryRenderer: Boolean = false) =
        fetchLibraryContinuation(continuation, requireLibraryRenderer)

    suspend fun registerPlayback(
        url: String,
        cpn: String,
        playlistId: String? = null,
        clientName: String = "WEB_REMIX",
    ): HttpResponse = directRequests.registerPlayback(url, playlistId)

    suspend fun feedback(tokens: List<String>) = directRequests.feedback(tokens)

    suspend fun accountsList() = directRequests.accountsList()

    suspend fun moveSongPlaylist(playlistId: String, setVideoId: String, successorSetVideoId: String) =
        mutations.moveSongPlaylist(playlistId, setVideoId, successorSetVideoId)

    suspend fun setPlaylistThumbnail(playlistId: String, image: ByteArray) =
        mutations.setPlaylistThumbnail(playlistId, image)

    suspend fun removePlaylistThumbnail(playlistId: String) = mutations.removePlaylistThumbnail(playlistId)

    suspend fun player(
        client: YouTubeClient = YouTubeClient.WEB_REMIX,
        videoId: String,
        playlistId: String? = null,
        signatureTimestamp: Int? = null,
        poToken: String? = null,
    ) = directRequests.player(client, videoId, playlistId, signatureTimestamp, poToken)
}
