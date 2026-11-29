package app.n_zik.innertube

import app.n_zik.innertube.requests.LibraryContinuationPage
import app.n_zik.innertube.requests.LibraryPage
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.compression.ContentEncoding
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.api.SendingRequest
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.encodedPath
import io.ktor.http.isSuccess
import io.ktor.http.content.TextContent
import io.ktor.serialization.kotlinx.json.json
import app.n_zik.innertube.clients.YouTubeLocale
import app.n_zik.innertube.models.AccountInfo
import app.n_zik.innertube.models.AccountMenuResponse
import app.n_zik.innertube.models.BrowseResponse
import app.n_zik.innertube.models.GridRenderer
import app.n_zik.innertube.models.MusicNavigationButtonRenderer
import app.n_zik.innertube.models.MusicShelfRenderer
import app.n_zik.innertube.models.NavigationEndpoint
import app.n_zik.innertube.models.PlaylistPanelVideoRenderer
import app.n_zik.innertube.models.Runs
import app.n_zik.innertube.models.Thumbnail
import app.n_zik.innertube.utils.InnertubeLogger
import app.n_zik.innertube.utils.parseCookieString
import app.n_zik.innertube.utils.sha1
import kotlin.concurrent.Volatile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import app.n_zik.innertube.models.Continuation
import java.net.Proxy
import java.util.Locale
import app.n_zik.innertube.models.SectionListRenderer
import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import okhttp3.ConnectionPool
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.Cache


internal val WebRemixBrowseContinuation = createClientPlugin("WebRemixBrowseContinuation") {
    on(SendingRequest) { request, content ->
        if (content !is TextContent ||
            request.headers["X-YouTube-Client-Name"] != YouTubeClient.WEB_REMIX.clientId ||
            request.url.host != "music.youtube.com" ||
            request.url.encodedPath != "/youtubei/v1/browse" ||
            "continuation" in request.url.parameters
        ) return@on

        val payload = Json.parseToJsonElement(content.text) as? JsonObject ?: return@on
        val token = (payload["continuation"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
        // WEB_REMIX can return metadata alone when the continuation is only in the body.
        if (!token.isNullOrBlank()) request.url.parameters["continuation"] = token
    }
}

object Innertube {

    private const val YOUTUBE_MUSIC_HOST = "music.youtube.com"
    const val DEFAULT_VISITOR_DATA = "CgtMN0FkbDFaWERfdyi8t4u7BjIKCgJWThIEGgAgWQ%3D%3D"

    /**
     * Root-level offline gate, wired by the app at startup (MainApplication).
     * When non-null and it returns false, every outbound request short-circuits
     * with a synthetic 503 before leaving the process. Read live per request, so
     * no transport rebuild is needed when the app sets it. Null until wired keeps
     * the module self-contained for standalone/tests use.
     */
    @Volatile
    var offlineGate: (() -> Boolean)? = null

    private var transportCache: Cache? = null
    private var transportProxy: Proxy? = null
    private var transportProxyAuthenticator: okhttp3.Authenticator = okhttp3.Authenticator.NONE

    /** The host owns the proxy and cache for the current profile. */
    @Synchronized
    fun configureTransport(proxy: Proxy?, proxyAuthenticator: okhttp3.Authenticator, cache: Cache?) {
        if (transportProxy == proxy && transportProxyAuthenticator == proxyAuthenticator && transportCache === cache) return
        transportProxy = proxy
        transportProxyAuthenticator = proxyAuthenticator
        transportCache = cache
        recreateTransport()
    }

    private fun createClient() = HttpClient(OkHttp) {
        expectSuccess = false
        install(WebRemixBrowseContinuation)

        install(ContentNegotiation) {
            json(Json {
                ignoreUnknownKeys = true
                explicitNulls = false
                encodeDefaults = true
            })
        }

        install(ContentEncoding) {
            gzip(0.9F)
            deflate(0.8F)
        }

        install(io.ktor.client.plugins.HttpTimeout) {
            requestTimeoutMillis = 60_000
            connectTimeoutMillis = 30_000
            socketTimeoutMillis = 60_000
        }

        engine {
            proxy = transportProxy
            config {
                proxyAuthenticator(transportProxyAuthenticator)
                // Enable HTTP/2 for better compatibility with YouTube servers
                protocols(listOf(okhttp3.Protocol.HTTP_2, okhttp3.Protocol.HTTP_1_1))
                // Retry on connection failure (like Metrolist)
                retryOnConnectionFailure(true)
                // Connection pool for better performance (like Metrolist)
                connectionPool(okhttp3.ConnectionPool(10, 5, java.util.concurrent.TimeUnit.MINUTES))
                cache(transportCache)
                // OkHttp-level timeouts (like Metrolist)
                connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
                readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
                writeTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
                // Root-level offline gate (app-wired): short-circuits before the logging
                // interceptor so a blocked request produces exactly one log line.
                addInterceptor { chain ->
                    val gate = offlineGate
                    if (gate != null && !gate()) {
                        val request = chain.request()
                        InnertubeLogger.d("Innertube", "offline: short-circuited ${request.method} ${request.url.encodedPath}")
                        return@addInterceptor Response.Builder()
                            .request(request)
                            .protocol(Protocol.HTTP_1_1)
                            .code(503)
                            .message("No network connection")
                            .build()
                    }
                    chain.proceed(chain.request())
                }
                // Network logging interceptor
                addInterceptor { chain ->
                    val request = chain.request()
                    val url = request.url
                    val method = request.method
                    val startTime = System.currentTimeMillis()
                    InnertubeLogger.d("Innertube", "→ $method ${url.encodedPath}")
                    val response = chain.proceed(request)
                    val elapsed = System.currentTimeMillis() - startTime
                    InnertubeLogger.d("Innertube", "← $method ${url.encodedPath} ${response.code} (${elapsed}ms)")
                    response
                }
            }
        }

        defaultRequest {
            url("https://music.youtube.com/youtubei/v1/")
            header("Accept", "application/json")
            header("Cache-Control", "no-cache")
        }
    }

    var client = createClient()
        private set

    // internal (not private) so module-internal tests can inject an InnertubeX stub —
    // the app module cannot reach it, so the module's public API is unchanged
    internal var innerTubeX = com.metrolist.innertubex.InnerTube(client)
    private var transportGeneration = 0L

    var regionOverrideActive: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            // Don't propagate to innerTubeX.regionOverrideActive —
            // that flag strips visitor data from browse requests, causing 400 errors.
            // We only use it locally for locale override in applyLocale().
            if (value) applyLocale()
        }

    var regionOverride: String = ""
        set(value) {
            if (field == value) return
            field = value
            if (regionOverrideActive) applyLocale()
        }

    private val mutableBrowseSessionGeneration = MutableStateFlow(0L)

    /** Changes when playlist browse credentials or the authenticated browse mode change. */
    val browseSessionGeneration = mutableBrowseSessionGeneration.asStateFlow()

    var useLoginForBrowse: Boolean
        get() = innerTubeX.useLoginForBrowse
        set(value) {
            synchronized(this) {
                if (innerTubeX.useLoginForBrowse != value) {
                    innerTubeX.useLoginForBrowse = value
                    mutableBrowseSessionGeneration.value++
                }
            }
        }

    // When false, [search] sends guest requests (no account cookie/auth/dataSyncId)
    // even while an account session is loaded — keeps searches out of the account
    // history/suggestions. Restored from the app's settings at startup (MainApplication).
    // @Volatile: written on the main thread (startup restore, toggle click) and read by
    // [search] on a background dispatcher.
    @Volatile
    var useLoginForSearch: Boolean = true

    @Synchronized
    private fun recreateTransport() {
        val session = innerTubeX.sessionSnapshot()
        innerTubeX.close()
        client.close()
        client = createClient()
        innerTubeX = com.metrolist.innertubex.InnerTube(client).also { replacement ->
            replacement.locale = session.locale
            replacement.replaceSession(
                cookie = session.cookie,
                visitorData = session.visitorData,
                dataSyncId = session.dataSyncId,
                authUser = session.authUser,
                useLoginForBrowse = session.useLoginForBrowse,
            )
            replacement.regionOverrideActive = session.regionOverrideActive
        }
        transportGeneration++
    }

    class ExtractionTransport internal constructor(
        val innerTube: com.metrolist.innertubex.InnerTube,
        val httpClient: HttpClient,
        val generation: Long,
    )

    @Synchronized
    fun extractionTransport(): ExtractionTransport =
        ExtractionTransport(
            innerTube = innerTubeX,
            httpClient = client,
            generation = transportGeneration,
        )

    var locale: YouTubeLocale
        get() = YouTubeLocale(
            gl = innerTubeX.locale.gl,
            hl = innerTubeX.locale.hl
        )
        set(value) {
            innerTubeX.locale = com.metrolist.innertubex.models.YouTubeLocale(
                gl = value.gl,
                hl = value.hl
            )
        }

    var visitorData: String?
        get() = innerTubeX.visitorData
        set(value) { innerTubeX.visitorData = value }

    var dataSyncId: String?
        get() = innerTubeX.dataSyncId
        set(value) {
            synchronized(this) {
                if (innerTubeX.dataSyncId != value) {
                    innerTubeX.dataSyncId = value
                    mutableBrowseSessionGeneration.value++
                }
            }
        }

    var cookie: String?
        get() = innerTubeX.cookie
        set(value) {
            synchronized(this) {
                if (innerTubeX.cookie != value) {
                    innerTubeX.cookie = value
                    cookieMap = value?.let(::parseCookieString).orEmpty()
                    mutableBrowseSessionGeneration.value++
                }
            }
        }

    var cookieMap = emptyMap<String, String>()

    @Synchronized
    fun youtubeSessionSnapshot(): YouTubeSession = innerTubeX.sessionSnapshot().let { session ->
        YouTubeSession(session.cookie, session.visitorData, session.dataSyncId, session.authUser)
    }

    @Synchronized
    fun replaceYouTubeSession(session: YouTubeSession) {
        innerTubeX.replaceSession(
            cookie = session.cookie,
            visitorData = session.visitorData,
            dataSyncId = session.dataSyncId,
            authUser = session.authUser ?: "0",
            useLoginForBrowse = innerTubeX.useLoginForBrowse,
        )
        cookieMap = session.cookie?.let(::parseCookieString).orEmpty()
        mutableBrowseSessionGeneration.value++
    }

    @Synchronized
    internal fun isolatedPlaylistBrowseSession(generation: Long): InnerTube? {
        if (browseSessionGeneration.value != generation) return null
        return innerTubeX.createIsolatedSession(includeAccount = true)
    }

    @Synchronized
    internal fun playlistBrowseVisitorData(generation: Long, candidate: String?): String? {
        if (browseSessionGeneration.value != generation) return candidate
        return innerTubeX.visitorData?.takeIf(String::isNotBlank)
            ?: candidate?.also { innerTubeX.visitorData = it }
    }

    @Synchronized
    internal fun isolatedYouTubeSession(session: YouTubeSession) =
        innerTubeX.createIsolatedSession(includeAccount = false).apply {
            replaceSession(
                cookie = session.cookie,
                visitorData = session.visitorData,
                dataSyncId = session.dataSyncId,
                authUser = session.authUser ?: "0",
                useLoginForBrowse = true,
            )
        }

    suspend fun discoverYouTubeChannels(session: YouTubeSession): List<YouTubeChannel> {
        val candidate = isolatedYouTubeSession(session)
        try {
            val response = candidate.accountsList(com.metrolist.innertubex.models.YouTubeClient.WEB)
            val body = response.bodyAsText()
            if (!response.status.isSuccess()) throw InnertubeHttpException("accountsList", response.status)
            return parseYouTubeChannels(body)
        } finally {
            candidate.close()
        }
    }

    suspend fun verifyYouTubeSession(session: YouTubeSession): YouTubeAccountDetails? {
        val candidate = isolatedYouTubeSession(session)
        try {
            if (!candidate.hasSapCookieAuth(candidate.sessionSnapshot())) return null
            val response = candidate.accountMenu(com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX)
            val body = response.bodyAsText()
            if (!response.status.isSuccess()) return null
            return parseYouTubeAccountDetails(body)
        } finally {
            candidate.close()
        }
    }

    suspend fun fetchYouTubeChannelEmail(session: YouTubeSession, account: YouTubeAccountDetails): String? =
        fetchYouTubeAccountSwitcher(session)?.channelEmail(account.channelId, account.info.channelHandle)

    suspend fun fetchYouTubeChannelEmails(session: YouTubeSession, channels: List<YouTubeChannel>): List<YouTubeChannel> {
        if (channels.all { it.email != null }) return channels
        val accounts = fetchYouTubeAccountSwitcher(session) ?: return channels
        return fillYouTubeChannelEmails(channels, accounts)
    }

    private suspend fun fetchYouTubeAccountSwitcher(session: YouTubeSession): List<YouTubeChannel>? {
        val cookie = session.cookie ?: return null
        val cookieValues = parseCookieString(cookie)
        val sapisid = cookieValues["SAPISID"] ?: cookieValues["__Secure-3PAPISID"]
            ?: cookieValues["__Secure-1PAPISID"] ?: return null
        val origin = "https://$YOUTUBE_MUSIC_HOST"
        val seconds = System.currentTimeMillis() / 1000
        val hash = sha1("$seconds $sapisid $origin")
        val requestClient = client.config { followRedirects = false }
        try {
            val response = requestClient.get("$origin/getAccountSwitcherEndpoint") {
                header(HttpHeaders.Cookie, cookie)
                header(HttpHeaders.Authorization, "SAPISIDHASH ${seconds}_$hash")
                header(HttpHeaders.Origin, origin)
                header(HttpHeaders.CacheControl, "no-store")
                header("X-Goog-AuthUser", session.authUser ?: "0")
            }
            return if (response.status.isSuccess()) {
                parseYouTubeChannels(response.bodyAsText())
            } else null
        } finally {
            requestClient.close()
        }
    }

    // YouTube Music supported countries (same as Metrolist's CountryCodeToName)
    // ISO-valid but YT-unsupported regions (e.g. MM) cause 400 errors
    private val YOUTUBE_COUNTRIES = setOf(
        "DZ", "AR", "AU", "AT", "AZ", "BH", "BD", "BY", "BE", "BO", "BA", "BR", "BG",
        "KH", "CA", "CL", "HK", "CO", "CR", "HR", "CY", "CZ", "DK", "DO", "EC", "EG",
        "SV", "EE", "FI", "FR", "GE", "DE", "GH", "GR", "GT", "HN", "HU", "IS", "IN",
        "ID", "IQ", "IE", "IL", "IT", "JM", "JP", "JO", "KZ", "KE", "KR", "KW", "LA",
        "LV", "LB", "LY", "LI", "LT", "LU", "MK", "MY", "MT", "MX", "ME", "MA", "NP",
        "NL", "NZ", "NI", "NG", "NO", "OM", "PK", "PA", "PG", "PY", "PE", "PH", "PL",
        "PT", "PR", "QA", "RO", "RU", "SA", "SN", "RS", "SG", "SK", "SI", "ZA", "ES",
        "LK", "SE", "CH", "TW", "TZ", "TH", "TN", "TR", "UG", "UA", "AE", "GB", "US",
        "UY", "VE", "VN", "YE", "ZW"
    )

    init {
        applyLocale()
    }

    private fun applyLocale() {
        val gl = if (regionOverrideActive && regionOverride.isNotBlank()) {
            regionOverride.uppercase()
        } else {
            val rawGl = Locale.getDefault().country.takeIf { it.length == 2 } ?: "US"
            rawGl.takeIf { it in YOUTUBE_COUNTRIES } ?: "US"
        }
        val hl = Locale.getDefault().toLanguageTag()
            .takeIf { it.length >= 2 }?.substringBefore("-") ?: "en"
        innerTubeX.locale = com.metrolist.innertubex.models.YouTubeLocale(
            gl = gl,
            hl = hl
        )
    }

    suspend fun ensureVisitorData() {
        if (visitorData.isNullOrBlank()) {
            runCatching {
                visitorData = innerTubeX.fetchFreshVisitorData()
            }
        }
    }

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

    /*******************************************
     * NEW CODE
     */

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

    internal suspend fun browseHome(scope: HomeBrowseScope, continuation: String? = null): BrowseResponse {
        val (transport, session, setLogin) = scope
        fun checkSession() {
            check(extractionTransport().innerTube === transport && transport.sessionSnapshot() == session) {
                "YouTube Home browse session changed"
            }
        }

        checkSession()
        val isolated = transport.createIsolatedSession(includeAccount = false)
        return try {
            // Home's section names are matched in English. Bind the locale and credentials to the token's session.
            isolated.locale = session.locale.copy(hl = "en")
            isolated.regionOverrideActive = session.regionOverrideActive
            isolated.replaceSession(
                cookie = session.cookie.takeIf { setLogin },
                visitorData = session.visitorData,
                dataSyncId = session.dataSyncId.takeIf { setLogin },
                authUser = session.authUser.takeIf { setLogin } ?: "0",
                useLoginForBrowse = session.useLoginForBrowse && setLogin,
            )
            isolated.browse(
                client = com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX,
                browseId = "FEmusic_home".takeIf { continuation == null },
                continuation = continuation,
                setLogin = setLogin,
            ).body<BrowseResponse>().also { checkSession() }
        } finally {
            isolated.close()
        }
    }

    suspend fun library(browseId: String, tabIndex: Int = 0, requireLibraryRenderer: Boolean = false) = runCatching {
        val response = browse(
            browseId = browseId,
            setLogin = true
        ).body<BrowseResponse>()

        val tabs = response.contents?.singleColumnBrowseResultsRenderer?.tabs

        val contents = if (tabs != null && tabIndex in tabs.indices) {
            tabs[tabIndex].tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()
        }
        else {
            null
        }

        when {
            contents?.gridRenderer != null -> {
                contents.gridRenderer.items
                    ?.mapNotNull (GridRenderer.Item::musicTwoRowItemRenderer)
                    ?.mapNotNull { LibraryPage.fromMusicTwoRowItemRenderer(it) }?.let {
                        LibraryPage(
                            items = it,
                            continuation = libraryContinuationToken(contents.gridRenderer.continuations, strict = requireLibraryRenderer)
                        )
                    }
            }

            else -> {
                val shelf = contents?.musicShelfRenderer
                if (requireLibraryRenderer && shelf?.contents == null) return@runCatching null
                val shelfItems = shelf?.contents
                    ?.mapNotNull (MusicShelfRenderer.Content::musicResponsiveListItemRenderer)
                    ?.mapNotNull { LibraryPage.fromMusicResponsiveListItemRenderer(it) }
                    ?: emptyList()
                LibraryPage(
                    items = shelfItems,
                    continuation = libraryContinuationToken(shelf?.continuations, shelf?.contents, requireLibraryRenderer)
                )
            }
        }
    }

    suspend fun libraryContinuation(continuation: String, requireLibraryRenderer: Boolean = false) = runCatching {
        val response = browse(
            continuation = continuation,
            setLogin = true
        ).body<BrowseResponse>()

        val contents = response.continuationContents

        when {
            contents?.gridContinuation != null -> {
                contents.gridContinuation.items
                    ?.mapNotNull (GridRenderer.Item::musicTwoRowItemRenderer)
                    ?.mapNotNull { LibraryPage.fromMusicTwoRowItemRenderer(it) }?.let {
                        LibraryContinuationPage(
                            items = it,
                            continuation = libraryContinuationToken(contents.gridContinuation.continuations, strict = requireLibraryRenderer)
                        )
                    }
            }

            else -> {
                val shelf = requireNotNull(contents?.musicShelfContinuation) { "Missing library continuation renderer" }
                LibraryContinuationPage(
                    items = requireNotNull(shelf.contents) { "Missing library continuation items" }
                        .mapNotNull (MusicShelfRenderer.Content::musicResponsiveListItemRenderer)
                        .mapNotNull { LibraryPage.fromMusicResponsiveListItemRenderer(it) },
                    continuation = libraryContinuationToken(shelf.continuations, shelf.contents, requireLibraryRenderer)
                )
            }
        }
    }

    private fun libraryContinuationToken(
        continuations: List<Continuation>?,
        contents: List<MusicShelfRenderer.Content>? = null,
        strict: Boolean,
    ): String? {
        if (!strict) return continuations?.firstOrNull()?.nextContinuationData?.continuation
        val tokens = continuations.orEmpty().map { it.nextContinuationData?.continuation } +
            contents.orEmpty().mapNotNull { it.continuationItemRenderer }.map {
                it.continuationEndpoint?.continuationCommand?.token
            }
        require(tokens.none { it.isNullOrBlank() }) { "Missing library continuation token" }
        return tokens.distinct().let {
            require(it.size <= 1) { "Conflicting library continuation tokens" }
            it.singleOrNull()
        }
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

/**
 * Maps the [Innertube.useLoginForSearch] setting to the `setLogin` argument of
 * `InnerTube.search` (innertubex).
 *
 * `true` (setting ON) -> `null`: the library default, i.e. an authenticated request
 * when a session is loaded — the pre-existing behavior, kept exactly (including any
 * future upstream evolution of that default).
 * `false` (setting OFF) -> `false`: an explicit guest request — no account cookie,
 * no X-Goog-AuthUser/SAPISIDHASH and a null dataSyncId in the body context
 * (visitorData is still sent, as in any innertubex request).
 */
internal fun searchSetLogin(useLoginForSearch: Boolean): Boolean? =
    if (useLoginForSearch) null else false

