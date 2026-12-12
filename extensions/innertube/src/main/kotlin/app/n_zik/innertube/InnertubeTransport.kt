package app.n_zik.innertube

import java.io.IOException
import java.net.Proxy
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.concurrent.Volatile

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import com.metrolist.innertubex.models.YouTubeLocale as InnerTubeLocale
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.compression.ContentEncoding
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.Authenticator
import okhttp3.Cache
import okhttp3.ConnectionPool
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Response
import okio.Buffer

import app.n_zik.innertube.clients.YouTubeLocale
import app.n_zik.innertube.utils.InnertubeLogger
import app.n_zik.innertube.utils.parseCookieString
import app.n_zik.innertube.utils.sha1

private const val YOUTUBE_MUSIC_HOST = "music.youtube.com"


@PublishedApi
internal val innertubeResponseJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}

/** Decodes an InnerTubeX response with N-Zik's response model settings. */
suspend inline fun <reified T> HttpResponse.innertubeBody(): T =
    innertubeResponseJson.decodeFromString(bodyAsText())

// InnerTubeX shares the OkHttp engine with its anonymous client, which has its own Ktor plugins.
internal val WebRemixBrowseContinuation = Interceptor { chain ->
    val request = chain.request()
    val url = request.url
    if (request.method != "POST" ||
        request.header("X-YouTube-Client-Name") != YouTubeClient.WEB_REMIX.clientId ||
        url.host != YOUTUBE_MUSIC_HOST ||
        url.encodedPath != "/youtubei/v1/browse" ||
        "continuation" in url.queryParameterNames
    ) return@Interceptor chain.proceed(request)

    val body = request.body
    if (body == null || body.isDuplex() || body.isOneShot() || body.contentType()?.subtype != "json") {
        return@Interceptor chain.proceed(request)
    }

    val content = Buffer().also(body::writeTo).readUtf8()
    val payload = runCatching { Json.parseToJsonElement(content) }.getOrNull() as? JsonObject
    val token = (payload?.get("continuation") as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
    // WEB_REMIX can return metadata alone when the continuation is only in the body.
    val outgoing = if (token.isNullOrBlank()) request else {
        request.newBuilder().url(url.newBuilder().addQueryParameter("continuation", token).build()).build()
    }
    chain.proceed(outgoing)
}

/** Owns the live provider transport and account state under the Innertube monitor. */
internal class InnertubeTransport(private val lock: Any) {
    /** Read for every request so the host can change the gate without rebuilding the client. */
    @Volatile
    var offlineGate: (() -> Boolean)? = null

    private var transportCache: Cache? = null
    private var transportProxy: Proxy? = null
    private var transportProxyAuthenticator: Authenticator = Authenticator.NONE

    /** The host owns the proxy and cache for the current profile. */
    fun configureTransport(proxy: Proxy?, proxyAuthenticator: Authenticator, cache: Cache?) {
        if (transportProxy == proxy && transportProxyAuthenticator == proxyAuthenticator && transportCache === cache) return
        transportProxy = proxy
        transportProxyAuthenticator = proxyAuthenticator
        transportCache = cache
        recreateTransport()
    }

    private fun createClient(
        allowed: (() -> Boolean)? = null,
        mutation: Boolean = false,
        route: YouTubeRoute? = null,
    ) = HttpClient(OkHttp) {
        expectSuccess = false
        followRedirects = !mutation
        install(ContentNegotiation) {
            json(innertubeResponseJson)
        }

        install(ContentEncoding) {
            gzip(0.9F)
            deflate(0.8F)
        }

        install(HttpTimeout) {
            requestTimeoutMillis = 60_000
            connectTimeoutMillis = 30_000
            socketTimeoutMillis = 60_000
        }

        engine {
            proxy = transportProxy
            config {
                proxyAuthenticator(transportProxyAuthenticator)
                // Enable HTTP/2 for better compatibility with YouTube servers
                protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
                retryOnConnectionFailure(!mutation)
                if (route != null) addInterceptor(route)
                if (allowed != null) {
                    addNetworkInterceptor { chain ->
                        if (!allowed()) throw IOException("YouTube request expired")
                        chain.proceed(chain.request())
                    }
                }
                // Connection pool for better performance (like Metrolist)
                connectionPool(ConnectionPool(10, 5, TimeUnit.MINUTES))
                if (allowed == null) cache(transportCache)
                // OkHttp-level timeouts (like Metrolist)
                connectTimeout(30, TimeUnit.SECONDS)
                readTimeout(60, TimeUnit.SECONDS)
                writeTimeout(60, TimeUnit.SECONDS)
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
                addInterceptor(WebRemixBrowseContinuation)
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

    fun guardedClient(allowed: () -> Boolean, mutation: Boolean, route: YouTubeRoute?) =
        createClient(allowed, mutation, route)

    var client = createClient()
        private set

    var innerTubeX = InnerTube(client)
    private var transportGeneration = 0L

    var regionOverrideActive: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            // Keep the override local because the upstream flag strips required visitor data.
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
            synchronized(lock) {
                if (innerTubeX.useLoginForBrowse != value) {
                    innerTubeX.useLoginForBrowse = value
                    mutableBrowseSessionGeneration.value++
                }
            }
        }

    private fun recreateTransport() {
        val session = innerTubeX.sessionSnapshot()
        innerTubeX.close()
        client.close()
        client = createClient()
        innerTubeX = InnerTube(client).also { replacement ->
            replacement.locale = session.locale
            replacement.replaceSession(
                cookie = session.cookie,
                visitorData = session.visitorData,
                dataSyncId = session.dataSyncId,
                authUser = session.authUser,
                delegatedSessionId = session.delegatedSessionId,
                useLoginForBrowse = session.useLoginForBrowse,
            )
            replacement.regionOverrideActive = session.regionOverrideActive
        }
        transportGeneration++
    }

    /** Executes next with the current transport or a request-scoped locale. */
    suspend fun executeNext(
        videoId: String?,
        playlistId: String?,
        playlistSetVideoId: String?,
        index: Int?,
        params: String?,
        continuation: String?,
        hl: String?,
        setLogin: Boolean,
    ): HttpResponse {
        suspend fun request(source: InnerTube) = source.next(
            client = YouTubeClient.WEB_REMIX,
            videoId = videoId,
            playlistId = playlistId,
            playlistSetVideoId = playlistSetVideoId,
            index = index,
            params = params,
            continuation = continuation,
        )
        val generation = browseSessionGeneration.value
        val source = innerTubeX
        val session = source.sessionSnapshot()
        val login = setLogin && session.useLoginForBrowse
        if (session.delegatedSessionId != null) {
            return readYouTubeSession(session, login && source.hasSapCookieAuth(session), hl ?: session.locale.hl, {
                generation == browseSessionGeneration.value && source === innerTubeX && source.sessionSnapshot() == session
            }, ::request)
        }
        if (hl == null && (setLogin || !session.useLoginForBrowse)) return request(source)
        val isolated = source.createIsolatedSession(includeAccount = login)
        return try {
            if (hl != null) isolated.locale = InnerTubeLocale(gl = source.locale.gl, hl = hl)
            request(isolated)
        } finally {
            isolated.close()
        }
    }

    fun extractionTransport(): Innertube.ExtractionTransport =
        Innertube.ExtractionTransport(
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
            synchronized(lock) {
                if (innerTubeX.dataSyncId != value) {
                    innerTubeX.dataSyncId = value
                    mutableBrowseSessionGeneration.value++
                }
            }
        }

    var cookie: String?
        get() = innerTubeX.cookie
        set(value) {
            synchronized(lock) {
                if (innerTubeX.cookie != value) {
                    innerTubeX.cookie = value
                    cookieMap = value?.let(::parseCookieString).orEmpty()
                    mutableBrowseSessionGeneration.value++
                }
            }
        }

    var cookieMap = emptyMap<String, String>()

    fun youtubeSessionSnapshot(): YouTubeSession = innerTubeX.sessionSnapshot().let { session ->
        YouTubeSession(session.cookie, session.visitorData, session.dataSyncId, session.authUser, session.delegatedSessionId != null)
    }

    fun replaceYouTubeSession(session: YouTubeSession) {
        innerTubeX.replaceSession(
            cookie = session.cookie,
            visitorData = session.visitorData,
            dataSyncId = session.dataSyncId,
            authUser = session.authUser ?: "0",
            delegatedSessionId = session.dataSyncId.takeIf { session.delegated },
            useLoginForBrowse = innerTubeX.useLoginForBrowse,
        )
        cookieMap = session.cookie?.let(::parseCookieString).orEmpty()
        mutableBrowseSessionGeneration.value++
    }

    fun isolatedPlaylistBrowseSession(generation: Long, forceAccount: Boolean): InnerTube? {
        if (browseSessionGeneration.value != generation) return null
        return innerTubeX.createIsolatedSession(includeAccount = forceAccount || innerTubeX.useLoginForBrowse)
    }

    fun playlistBrowseVisitorData(generation: Long, candidate: String?): String? {
        if (browseSessionGeneration.value != generation) return candidate
        return innerTubeX.visitorData?.takeIf(String::isNotBlank)
            ?: candidate?.also { innerTubeX.visitorData = it }
    }

    fun isolatedYouTubeSession(session: YouTubeSession): InnerTube = synchronized(lock) {
        innerTubeX.createIsolatedSession(includeAccount = false).apply {
            replaceSession(
                cookie = session.cookie,
                visitorData = session.visitorData,
                dataSyncId = session.dataSyncId,
                authUser = session.authUser ?: "0",
                delegatedSessionId = session.dataSyncId.takeIf { session.delegated },
                useLoginForBrowse = true,
            )
        }
    }

    suspend fun discoverYouTubeChannels(session: YouTubeSession): List<YouTubeChannel> {
        val candidate = isolatedYouTubeSession(session)
        try {
            val response = candidate.accountsList(YouTubeClient.WEB)
            val body = response.bodyAsText()
            if (!response.status.isSuccess()) throw InnertubeHttpException("accountsList", response.status)
            return parseYouTubeChannels(body)
        } finally {
            candidate.close()
        }
    }

    suspend fun verifyYouTubeSession(session: YouTubeSession): YouTubeAccountDetails? {
        val client = guardedClient({ true }, mutation = false, route = session.route())
        val candidate = InnerTube(client)
        try {
            candidate.locale = innerTubeX.locale
            candidate.bindAccount(session)
            if (!candidate.hasSapCookieAuth(candidate.sessionSnapshot())) return null
            val response = candidate.accountMenu(YouTubeClient.WEB_REMIX)
            val body = response.bodyAsText()
            if (!response.status.isSuccess()) return null
            return parseYouTubeAccountDetails(body)?.takeIf {
                session.dataSyncId == null || it.dataSyncId == null || it.dataSyncId == session.dataSyncId
            }
        } finally {
            candidate.close()
            client.close()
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
        if (!visitorData.isNullOrBlank()) return
        val generation = browseSessionGeneration.value
        val source = innerTubeX
        val candidate = try {
            source.fetchFreshVisitorData()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            InnertubeLogger.w("Innertube", "Visitor refresh unavailable")
            return
        }
        synchronized(lock) {
            if (source === innerTubeX && generation == browseSessionGeneration.value && visitorData.isNullOrBlank()) {
                visitorData = candidate
            }
        }
    }
}

internal var Innertube.innerTubeX: InnerTube
        get() = transport.innerTubeX
        set(value) { transport.innerTubeX = value }

internal fun Innertube.isolatedPlaylistBrowseSession(generation: Long, forceAccount: Boolean = false): InnerTube? =
    synchronized(this) { transport.isolatedPlaylistBrowseSession(generation, forceAccount) }

internal fun Innertube.playlistBrowseVisitorData(generation: Long, candidate: String?): String? =
    synchronized(this) { transport.playlistBrowseVisitorData(generation, candidate) }

internal fun Innertube.isolatedYouTubeSession(session: YouTubeSession): InnerTube =
    synchronized(this) { transport.isolatedYouTubeSession(session) }
