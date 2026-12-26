package app.n_zik.kugou

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.BrowserUserAgent
import io.ktor.client.plugins.compression.ContentEncoding
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.http.ContentType
import io.ktor.http.encodeURLParameter
import io.ktor.serialization.kotlinx.json.json
import io.ktor.util.decodeBase64String
import app.n_zik.kugou.models.DownloadLyricsResponse
import app.n_zik.kugou.models.SearchLyricsResponse
import app.n_zik.kugou.models.SearchSongResponse
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import okhttp3.Protocol
import okhttp3.Response

import app.n_zik.kugou.models.recoverIfCancelled

object KuGou {

    /** The app supplies a live network check. Offline requests return a synthetic 503. */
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
                json(feature, ContentType.Text.Html)
                json(feature, ContentType.Text.Plain)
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
                url("https://krcs.kugou.com")
            }
        }
    }

    /** Searches by duration and hash before falling back to the original keyword. */
    suspend fun lyrics(artist: String, title: String, duration: Long): Result<Lyrics?>? {
        val context = currentCoroutineContext()
        context.ensureActive()
        val result =
            runCatching {
                val keyword = keyword(artist, title)
                val candidate =
                    findCandidate(
                        duration = duration,
                        songs = searchSong(keyword).map { it.duration to it.hash },
                        byHash = { searchLyricsByHash(it).firstOrNull() },
                        byKeyword = { searchLyricsByKeyword(keyword).firstOrNull() },
                    ) ?: return@runCatching null
                context.ensureActive()
                downloadLyrics(candidate.id, candidate.accessKey).normalize()
            }
        context.ensureActive()
        return result.recoverIfCancelled()
    }

    /** Resolves duration/hash pairs in stable tolerance order, probing each hash once per lookup. */
    suspend fun <T : Any> findCandidate(
        duration: Long,
        songs: List<Pair<Long, String>>,
        byHash: suspend (String) -> T?,
        byKeyword: suspend () -> T?,
    ): T? {
        val ranked =
            songs
                .mapNotNull { (seconds, hash) ->
                    val gap = maxOf(seconds, duration) - minOf(seconds, duration)
                    if (gap in 0L..5L) gap to hash else null
                }.sortedBy { it.first }
                .distinctBy { it.second }
        val context = currentCoroutineContext()
        for ((_, hash) in ranked) {
            context.ensureActive()
            byHash(hash)?.let { return it }
        }
        context.ensureActive()
        return byKeyword()
    }

    private suspend fun downloadLyrics(id: Long, accessKey: String): Lyrics {
        return client.get("/download") {
            parameter("ver", 1)
            parameter("man", "yes")
            parameter("client", "pc")
            parameter("fmt", "lrc")
            parameter("id", id)
            parameter("accesskey", accessKey)
        }.body<DownloadLyricsResponse>().content.decodeBase64String().let(::Lyrics)
    }

    private suspend fun searchLyricsByHash(hash: String): List<SearchLyricsResponse.Candidate> {
        return client.get("/search") {
            parameter("ver", 1)
            parameter("man", "yes")
            parameter("client", "mobi")
            parameter("hash", hash)
        }.body<SearchLyricsResponse>().candidates
    }

    private suspend fun searchLyricsByKeyword(keyword: String): List<SearchLyricsResponse.Candidate> {
        return client.get("/search") {
            parameter("ver", 1)
            parameter("man", "yes")
            parameter("client", "mobi")
            url.encodedParameters.append("keyword", keyword.encodeURLParameter(spaceToPlus = false))
        }.body<SearchLyricsResponse>().candidates
    }

    private suspend fun searchSong(keyword: String): List<SearchSongResponse.Data.Info> {
        return client.get("https://mobileservice.kugou.com/api/v3/search/song") {
            parameter("version", 9108)
            parameter("plat", 0)
            parameter("pagesize", 8)
            parameter("showtype", 0)
            url.encodedParameters.append("keyword", keyword.encodeURLParameter(spaceToPlus = false))
        }.body<SearchSongResponse>().data.info
    }

    private fun keyword(artist: String, title: String): String {
        val (newTitle, featuring) = title.extract(" (feat. ", ')')

        val newArtist = (if (featuring.isEmpty()) artist else "$artist, $featuring")
            .replace(", ", "、")
            .replace(" & ", "、")
            .replace(".", "")

        return "$newArtist - $newTitle"
    }

    private fun String.extract(startDelimiter: String, endDelimiter: Char): Pair<String, String> {
        val startIndex = indexOf(startDelimiter)

        if (startIndex == -1) return this to ""

        val endIndex = indexOf(endDelimiter, startIndex)

        if (endIndex == -1) return this to ""

        return removeRange(
            startIndex,
            endIndex + 1
        ) to substring(startIndex + startDelimiter.length, endIndex)
    }

    @JvmInline
    value class Lyrics(val value: String) : CharSequence by value {
        val sentences: List<Pair<Long, String>>
            get() = mutableListOf(0L to "").apply {
                for (line in value.trim().lines()) {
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

        fun normalize(): Lyrics {
            var toDrop = 0
            var maybeToDrop = 0

            val text = value.replace("\r\n", "\n").trim()

            for (line in text.lineSequence()) {
                if (line.startsWith("[ti:") ||
                    line.startsWith("[ar:") ||
                    line.startsWith("[al:") ||
                    line.startsWith("[by:") ||
                    line.startsWith("[hash:") ||
                    line.startsWith("[sign:") ||
                    line.startsWith("[qq:") ||
                    line.startsWith("[total:") ||
                    line.startsWith("[offset:") ||
                    line.startsWith("[id:") ||
                    line.containsAt("]Written by：", 9) ||
                    line.containsAt("]Lyrics by：", 9) ||
                    line.containsAt("]Composed by：", 9) ||
                    line.containsAt("]Producer：", 9) ||
                    line.containsAt("]作曲 : ", 9) ||
                    line.containsAt("]作词 : ", 9)
                ) {
                    toDrop += line.length + 1 + maybeToDrop
                    maybeToDrop = 0
                } else {
                    if (maybeToDrop == 0) {
                        maybeToDrop = line.length + 1
                    } else {
                        maybeToDrop = 0
                        break
                    }
                }
            }

            return Lyrics(text.drop(toDrop + maybeToDrop).removeHtmlEntities())
        }

        private fun String.containsAt(charSequence: CharSequence, startIndex: Int): Boolean =
            regionMatches(startIndex, charSequence, 0, charSequence.length)

        private fun String.removeHtmlEntities(): String =
            replace("&apos;", "'")
    }
}
