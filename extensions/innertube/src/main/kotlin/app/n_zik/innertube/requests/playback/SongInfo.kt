package app.n_zik.innertube.requests.playback

import com.metrolist.innertubex.models.YouTubeClient
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.Protocol
import okhttp3.Response

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.transport.innertubeBody
import app.n_zik.innertube.models.common.VideoOrSongInfo
import app.n_zik.innertube.utils.InnertubeLogger
import app.n_zik.innertube.utils.runCatchingNonCancellable
import app.n_zik.innertube.requests.clips.field
import app.n_zik.innertube.requests.clips.items
import app.n_zik.innertube.requests.clips.label

@Serializable
data class ReturnYouTubeDislikeResponse(
    val viewCount: Int? = null,
    val likes: Int? = null,
    val dislikes: Int? = null,
)

@Serializable
internal data class YouTubeNextResponse(
    @SerialName("contents") val contents: Contents? = null,
) {
    @Serializable
    data class Contents(
        @SerialName("twoColumnWatchNextResults") val twoColumnWatchNextResults: TwoColumnWatchNextResults? = null,
    ) {
        @Serializable
        data class TwoColumnWatchNextResults(
            @SerialName("results") val results: Results? = null,
        ) {
            @Serializable
            data class Results(
                @SerialName("results") val results: InnerResults? = null,
            ) {
                @Serializable
                data class InnerResults(
                    @SerialName("contents") val contents: List<ContentItem?>? = null,
                ) {
                    @Serializable
                    data class ContentItem(
                        val itemSectionRenderer: JsonObject? = null,
                        @SerialName("videoPrimaryInfoRenderer") val videoPrimaryInfoRenderer: VideoPrimaryInfoRenderer? = null,
                        @SerialName("videoSecondaryInfoRenderer") val videoSecondaryInfoRenderer: VideoSecondaryInfoRenderer? = null,
                    ) {
                        @Serializable
                        data class VideoPrimaryInfoRenderer(
                            @SerialName("title") val title: Title? = null,
                            @SerialName("viewCount") val viewCount: ViewCount? = null,
                            @SerialName("dateText") val dateText: DateText? = null,
                        ) {
                            @Serializable
                            data class Title(
                                @SerialName("runs") val runs: List<Run>? = null,
                            ) {
                                @Serializable
                                data class Run(@SerialName("text") val text: String? = null)
                            }

                            @Serializable
                            data class ViewCount(
                                @SerialName("videoViewCountRenderer") val videoViewCountRenderer: VideoViewCountRenderer? = null,
                            ) {
                                @Serializable
                                data class VideoViewCountRenderer(
                                    @SerialName("viewCount") val viewCount: ViewCountText? = null,
                                    @SerialName("shortViewCount") val shortViewCount: ViewCountText? = null,
                                ) {
                                    @Serializable
                                    data class ViewCountText(@SerialName("simpleText") val simpleText: String? = null)
                                }
                            }

                            @Serializable
                            data class DateText(@SerialName("simpleText") val simpleText: String? = null)
                        }

                        @Serializable
                        data class VideoSecondaryInfoRenderer(
                            @SerialName("owner") val owner: Owner? = null,
                            @SerialName("attributedDescription") val attributedDescription: AttributedDescription? = null,
                        ) {
                            @Serializable
                            data class AttributedDescription(@SerialName("content") val content: String? = null)

                            @Serializable
                            data class Owner(
                                @SerialName("videoOwnerRenderer") val videoOwnerRenderer: VideoOwnerRenderer? = null,
                            ) {
                                @Serializable
                                data class VideoOwnerRenderer(
                                    @SerialName("title") val title: Title? = null,
                                    @SerialName("navigationEndpoint") val navigationEndpoint: NavigationEndpoint? = null,
                                    @SerialName("thumbnail") val thumbnail: Thumbnail? = null,
                                    @SerialName("subscriberCountText") val subscriberCountText: SubscriberCountText? = null,
                                ) {
                                    @Serializable
                                    data class Title(
                                        @SerialName("runs") val runs: List<Run>? = null,
                                    ) {
                                        @Serializable
                                        data class Run(@SerialName("text") val text: String? = null)
                                    }

                                    @Serializable
                                    data class NavigationEndpoint(
                                        @SerialName("browseEndpoint") val browseEndpoint: BrowseEndpoint? = null,
                                    ) {
                                        @Serializable
                                        data class BrowseEndpoint(@SerialName("browseId") val browseId: String? = null)
                                    }

                                    @Serializable
                                    data class Thumbnail(
                                        @SerialName("thumbnails") val thumbnails: List<ThumbnailItem>? = null,
                                    ) {
                                        @Serializable
                                        data class ThumbnailItem(
                                            @SerialName("url") val url: String? = null,
                                            @SerialName("width") val width: Int? = null,
                                            @SerialName("height") val height: Int? = null,
                                        )
                                    }

                                    @Serializable
                                    data class SubscriberCountText(@SerialName("simpleText") val simpleText: String? = null)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val dislikeApiClient by lazy {
    HttpClient(OkHttp) {
        expectSuccess = true
        install(ContentNegotiation) {
            json(Json {
                ignoreUnknownKeys = true
                explicitNulls = false
                encodeDefaults = true
            })
        }
        engine {
            config {
                addInterceptor { chain ->
                    val gate = Innertube.offlineGate
                    if (gate != null && !gate()) {
                        val request = chain.request()
                        InnertubeLogger.d("SongInfo", "offline: short-circuited ${request.method} ${request.url.encodedPath}")
                        return@addInterceptor Response.Builder()
                            .request(request)
                            .protocol(Protocol.HTTP_1_1)
                            .code(503)
                            .message("No network connection")
                            .build()
                    }
                    chain.proceed(chain.request())
                }
                addInterceptor { chain ->
                    val request = chain.request()
                    val url = request.url
                    val method = request.method
                    val startTime = System.currentTimeMillis()
                    InnertubeLogger.d("SongInfo", "→ $method ${url.encodedPath}")
                    val response = chain.proceed(request)
                    val elapsed = System.currentTimeMillis() - startTime
                    InnertubeLogger.d("SongInfo", "← $method ${url.encodedPath} ${response.code} (${elapsed}ms)")
                    response
                }
            }
        }
    }
}

/** Reads public video details and optional community ratings. */
suspend fun Innertube.songInfo(videoId: String): Result<VideoOrSongInfo>? = runCatchingNonCancellable {
    val guest = extractionTransport().innerTube.createIsolatedSession(includeAccount = false)
    val response = try {
        val next = guest.next(client = YouTubeClient.WEB, videoId = videoId)
        check(next.status.isSuccess()) { "Video information request failed with HTTP ${next.status.value}" }
        next.innertubeBody<YouTubeNextResponse>()
    } finally {
        guest.close()
    }

    val dislikeResponse = runCatching {
        dislikeApiClient.get("https://returnyoutubedislikeapi.com/Votes?videoId=$videoId")
            .body<ReturnYouTubeDislikeResponse>()
    }.getOrNull()
    parseSongInfo(videoId, response, dislikeResponse)
}

internal fun parseSongInfo(
    videoId: String,
    response: YouTubeNextResponse,
    dislikeResponse: ReturnYouTubeDislikeResponse?,
): VideoOrSongInfo {
    val contentList = response.contents?.twoColumnWatchNextResults?.results?.results?.contents
    val videoSecondary = contentList?.firstNotNullOfOrNull { it?.videoSecondaryInfoRenderer }
    val videoPrimary = contentList?.firstNotNullOfOrNull { it?.videoPrimaryInfoRenderer }

    return VideoOrSongInfo(
        videoId = videoId,
        title = videoPrimary?.title?.runs?.firstOrNull()?.text,
        author = videoSecondary?.owner?.videoOwnerRenderer?.title?.runs?.firstOrNull()?.text,
        authorId = videoSecondary?.owner?.videoOwnerRenderer?.navigationEndpoint?.browseEndpoint?.browseId,
        authorThumbnail = videoSecondary?.owner?.videoOwnerRenderer?.thumbnail?.thumbnails
            ?.find { it.height == 48 }?.url?.replace("s48", "s960"),
        description = videoSecondary?.attributedDescription?.content,
        subscribers = videoSecondary?.owner?.videoOwnerRenderer?.subscriberCountText?.simpleText
            ?.split(" ")?.firstOrNull(),
        uploadDate = videoPrimary?.dateText?.simpleText,
        viewCount = dislikeResponse?.viewCount?.toString()
            ?: videoPrimary?.viewCount?.videoViewCountRenderer?.shortViewCount?.simpleText
            ?: videoPrimary?.viewCount?.videoViewCountRenderer?.viewCount?.simpleText,
        like = dislikeResponse?.likes?.toString(),
        dislike = dislikeResponse?.dislikes?.toString(),
        commentCount = contentList?.firstNotNullOfOrNull { item ->
            item?.itemSectionRenderer.items("contents").firstNotNullOfOrNull {
                it.field("commentsEntryPointHeaderRenderer", "commentCount").label()?.take(64)
            }
        },
    )
}
