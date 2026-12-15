package app.n_zik.lrclib

import kotlin.math.abs
import kotlin.time.Duration

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.BrowserUserAgent
import io.ktor.client.plugins.compression.ContentEncoding
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.serialization.kotlinx.json.json
import app.n_zik.lrclib.models.Track
import app.n_zik.lrclib.utils.runCatchingCancellable
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import okhttp3.Protocol
import okhttp3.Response

object LrcLib {

    /** App-wired offline gate, read on each outbound request. Null permits standalone use. */
    @Volatile
    var offlineGate: (() -> Boolean)? = null

    @OptIn(ExperimentalSerializationApi::class)
    private val client by lazy {
        HttpClient(OkHttp) {
            BrowserUserAgent()

            expectSuccess = true

            install(ContentNegotiation) {
                val feature = Json {
                    ignoreUnknownKeys = true
                    explicitNulls = false
                    encodeDefaults = true
                }

                json(feature)
            }

            install(ContentEncoding) {
                gzip()
                deflate()
            }

            // Root-level offline gate (app-wired): fast-fail synthetic 503 while offline.
            engine {
                config {
                    addInterceptor { chain ->
                        val gate = offlineGate
                        if (gate != null && !gate()) {
                            val request = chain.request()
                            return@addInterceptor Response.Builder()
                                .request(request)
                                .protocol(Protocol.HTTP_1_1)
                                .code(503)
                                .message("No network connection")
                                .build()
                        }
                        chain.proceed(chain.request())
                    }
                }
            }

            defaultRequest {
                url("https://lrclib.net")
            }
        }
    }


    private suspend fun queryLyrics(artist: String, title: String, album: String?) =
        client.get("/api/search") {
            parameter("track_name", title)
            parameter("artist_name", artist)
            if (album != null) parameter("album_name", album)
        }.body<List<Track>>()

    data class LyricsVariants(val synced: Lyrics?, val plain: Lyrics?)

    /** Prefer the closest cut within two seconds, retaining provider order for ties. */
    fun selectTrack(tracks: List<Track>, duration: Duration): Track? {
        val usable = tracks.filter { !it.syncedLyrics.isNullOrBlank() || !it.plainLyrics.isNullOrBlank() }
        if (!duration.isFinite() || duration <= Duration.ZERO) return usable.firstOrNull()
        val seconds = duration.inWholeMilliseconds / 1_000.0
        val closest = usable.filter { it.duration > 0 }.minByOrNull { abs(it.duration - seconds) }
        return closest?.takeIf { abs(it.duration - seconds) <= 2.0 } ?: usable.firstOrNull { it.duration <= 0 }
    }

    /** Keeps both lyric variants on the same recording. */
    suspend fun searchLyrics(
        artist: String,
        title: String,
        album: String?,
        duration: Duration = Duration.ZERO,
    ): Result<LyricsVariants>? = runCatchingCancellable {
        val track = selectTrack(queryLyrics(artist, title, album), duration)
        LyricsVariants(track?.syncedLyrics?.let(::Lyrics), track?.plainLyrics?.let(::Lyrics))
    }

    suspend fun lyrics(
        artist: String,
        title: String,
        duration: Duration,
        album: String? = null
    ) = searchLyrics(artist, title, album, duration)?.map { it.synced }

    suspend fun lyricsUnsynced(
        artist: String,
        title: String,
        duration: Duration,
        album: String? = null
    ) = searchLyrics(artist, title, album, duration)?.map { it.plain }

    suspend fun lyrics(artist: String, title: String) = runCatchingCancellable {
        queryLyrics(artist = artist, title = title, album = null)
    }

    @JvmInline
    value class Lyrics(val text: String) {

        val sentences: List<Pair<Long, String>>
            get() = mutableListOf(0L to "").apply {
                for (line in text.trim().lines()) {
                    try {
                        val position = line.take(10).run {
                            get(8).digitToInt() * 10L +
                                    get(7).digitToInt() * 100 +
                                    get(5).digitToInt() * 1000 +
                                    get(4).digitToInt() * 10000 +
                                    get(2).digitToInt() * 60 * 1000 +
                                    get(1).digitToInt() * 600 * 1000
                        }

                        add(position to line.substring(10))
                    } catch (_: Throwable) {
                    }
                }
            }

        val plainText: String
            get() = sentences.map { it.second }.filter { it.isNotBlank() }.joinToString("\n")

    }

}
