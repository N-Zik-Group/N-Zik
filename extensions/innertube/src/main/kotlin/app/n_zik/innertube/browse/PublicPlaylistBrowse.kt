package app.n_zik.innertube.browse

import com.metrolist.innertubex.models.YouTubeClient
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.models.renderers.Thumbnail
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.transport.innertubeBody

private val ordinaryPlaylistId = Regex("PL[A-Za-z0-9_-]+")
private val videoIdPattern = Regex("[A-Za-z0-9_-]{11}")
private val videoDuration = Regex("\\d{1,3}(?::\\d{2}){1,2}")

data class PublicPlaylistPage(
    val songs: List<Innertube.SongItem>,
    val loadedEntries: Int,
    val continuation: String?,
    val visitorData: String?,
)

internal fun publicYouTubePlaylistId(browseId: String): String? =
    browseId.removePrefix("VL").takeIf(ordinaryPlaylistId::matches)

/** Reads the ordinary YouTube catalogue from an isolated guest session. */
suspend fun YtMusic.getPublicPlaylistPage(
    browseId: String,
    continuation: String? = null,
    visitorData: String? = null,
): Result<PublicPlaylistPage> = runCatching {
    val id = requireNotNull(publicYouTubePlaylistId(browseId)) { "Invalid public playlist ID" }
    val source = Innertube.extractionTransport().innerTube
    val session = source.sessionSnapshot()
    check(!session.useLoginForBrowse || session.cookie.isNullOrBlank()) { "Public playlist fallback requires guest scope" }
    val guest = source.createIsolatedSession(includeAccount = false)
    try {
        guest.visitorData = null
        val response = guest.browse(
            client = YouTubeClient.WEB,
            browseId = "VL$id".takeIf { continuation == null },
            continuation = continuation,
            requestVisitorData = visitorData,
        )
        check(response.status.isSuccess()) { "Public playlist browse failed with HTTP ${response.status.value}" }
        parsePublicPlaylistPage(response.innertubeBody(), id, continuation != null)
    } finally {
        guest.close()
    }
}.onFailure { error ->
    if (error is CancellationException) throw error
}

internal fun parsePublicPlaylistPage(payload: JsonObject, playlistId: String, isContinuation: Boolean): PublicPlaylistPage {
    val list = if (isContinuation) continuationRows(payload, playlistId) else initialRows(payload, playlistId)
    val rows = list.map { requireNotNull(it as? JsonObject) { "Malformed public playlist row" } }
    val tokens = rows.mapNotNull { item ->
        val endpoint = item.obj("continuationItemRenderer", "continuationEndpoint")
            ?: item.obj("continuationItemViewModel", "continuationCommand", "innertubeCommand")
        endpoint?.let {
            requireNotNull(it.obj("continuationCommand")?.text("token")?.takeIf(String::isNotBlank)) {
                "Missing public playlist continuation token"
            }
        } ?: run {
            require("continuationItemRenderer" !in item && "continuationItemViewModel" !in item) {
                "Malformed public playlist continuation"
            }
            null
        }
    }.distinct()
    require(tokens.size <= 1) { "Conflicting public playlist continuation tokens" }
    val tracks = rows.filter { "continuationItemRenderer" !in it && "continuationItemViewModel" !in it }
    val songs = tracks.mapNotNull { item ->
        when {
            "lockupViewModel" in item -> requireNotNull(item.obj("lockupViewModel")).toLockupSong(playlistId)
            "playlistVideoRenderer" in item -> requireNotNull(item.obj("playlistVideoRenderer")).toLegacySong(playlistId)
            else -> error("Unrecognized public playlist row")
        }
    }
    return PublicPlaylistPage(songs, tracks.size, tokens.singleOrNull(), payload.obj("responseContext")?.text("visitorData"))
}

private fun initialRows(payload: JsonObject, playlistId: String): JsonArray {
    val browse = payload.obj("contents", "twoColumnBrowseResultsRenderer")
        ?: payload.obj("contents", "singleColumnBrowseResultsRenderer")
    val shelves = browse.array("tabs").flatMap { tab ->
        tab.obj("tabRenderer", "content", "sectionListRenderer").array("contents").mapNotNull {
            it.obj("itemSectionRenderer")
        }
    }
    val shelf = shelves.firstOrNull { it.text("targetId") == playlistId }
        ?: shelves.singleOrNull { section ->
            section.array("contents").any { it.obj("playlistVideoListRenderer")?.text("playlistId") == playlistId }
        }
    val modernOrLegacy = requireNotNull(shelf?.get("contents") as? JsonArray) { "Missing public playlist shelf" }
    return modernOrLegacy.mapNotNull { it.obj("playlistVideoListRenderer") }.singleOrNull()
        ?.let { requireNotNull(it["contents"] as? JsonArray) { "Missing public playlist rows" } }
        ?: modernOrLegacy
}

private fun continuationRows(payload: JsonObject, playlistId: String): JsonArray {
    val batches = listOf("onResponseReceivedActions", "onResponseReceivedCommands", "onResponseReceivedEndpoints")
        .flatMap { payload.array(it) }
        .mapNotNull { it.obj("appendContinuationItemsAction") ?: it.obj("reloadContinuationItemsCommand") }
        .filter { it.text("targetId") == playlistId }
    if (batches.isNotEmpty()) {
        return JsonArray(batches.flatMap { requireNotNull(it["continuationItems"] as? JsonArray) })
    }
    return requireNotNull(payload.obj("continuationContents", "playlistVideoListContinuation")?.get("contents") as? JsonArray) {
        "Missing public playlist continuation shelf"
    }
}

private fun JsonObject.toLockupSong(playlistId: String): Innertube.SongItem? {
    require(text("contentType") == "LOCKUP_CONTENT_TYPE_VIDEO") { "Public playlist lockup is not a video" }
    val id = text("contentId")?.takeIf(videoIdPattern::matches) ?: return null
    val watch = obj("rendererContext", "commandContext", "onTap", "innertubeCommand", "watchEndpoint")
    if (!matchesPlaylistWatch(watch, id, playlistId)) return null
    val meta = obj("metadata", "lockupMetadataViewModel")
    val title = meta?.obj("title")?.text("content")?.takeIf(String::isNotBlank) ?: return null
    val artist = meta.obj("metadata", "contentMetadataViewModel").array("metadataRows")
        .firstOrNull().array("metadataParts").firstOrNull().obj("text")
    val artistId = artist.array("commandRuns").firstOrNull()
        .obj("onTap", "innertubeCommand", "browseEndpoint")?.text("browseId")
    val image = obj("contentImage", "thumbnailViewModel")
    val duration = image.array("overlays")
        .flatMap { it.obj("thumbnailBottomOverlayViewModel").array("badges") }
        .firstNotNullOfOrNull { it.obj("thumbnailBadgeViewModel")?.text("text")?.takeIf(videoDuration::matches) }
    return song(id, title, artist?.text("content"), artistId, duration, image.obj("image").array("sources"))
}

private fun JsonObject.toLegacySong(playlistId: String): Innertube.SongItem? {
    if ((get("isPlayable") as? JsonPrimitive)?.contentOrNull == "false") return null
    val id = text("videoId")?.takeIf(videoIdPattern::matches) ?: return null
    if (!matchesPlaylistWatch(obj("navigationEndpoint", "watchEndpoint"), id, playlistId)) return null
    val title = obj("title")?.displayText()?.takeIf(String::isNotBlank) ?: return null
    val author = obj("shortBylineText").array("runs").firstOrNull() as? JsonObject
    return song(
        id, title, author?.text("text"), author?.obj("navigationEndpoint", "browseEndpoint")?.text("browseId"),
        obj("lengthText")?.displayText(), obj("thumbnail").array("thumbnails"),
    )
}

private fun matchesPlaylistWatch(watch: JsonObject?, id: String, playlistId: String): Boolean =
    watch != null && watch.text("videoId") == id && watch.text("playlistId")?.let { it == playlistId } != false

private fun song(id: String, title: String, artist: String?, artistId: String?, duration: String?, images: List<JsonElement>) =
    Innertube.SongItem(
        info = Innertube.Info(title, NavigationEndpoint.Endpoint.Watch(videoId = id)),
        authors = artist?.takeIf(String::isNotBlank)?.let {
            listOf(Innertube.Info(it, artistId?.let { channel -> NavigationEndpoint.Endpoint.Browse(browseId = channel) }))
        },
        album = null,
        durationText = duration,
        thumbnail = images.mapNotNull { row ->
            val image = row as? JsonObject ?: return@mapNotNull null
            val url = image.text("url")?.takeIf { it.startsWith("https://") } ?: return@mapNotNull null
            Thumbnail(url, (image["height"] as? JsonPrimitive)?.intOrNull, (image["width"] as? JsonPrimitive)?.intOrNull)
        }.maxByOrNull { it.width ?: 0 },
    )

private fun JsonElement?.obj(vararg keys: String): JsonObject? =
    keys.fold(this as? JsonObject) { value, key -> value?.get(key) as? JsonObject }

private fun JsonElement?.array(key: String): List<JsonElement> = ((this as? JsonObject)?.get(key) as? JsonArray).orEmpty()

private fun JsonObject.text(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

private fun JsonObject.displayText(): String? = text("simpleText") ?: array("runs").joinToString("") {
    (it as? JsonObject)?.text("text").orEmpty()
}.takeIf(String::isNotBlank)
