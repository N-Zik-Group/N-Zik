package app.n_zik.innertube.requests

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.bodyAsJsonObjectLimited
import com.metrolist.innertubex.fetchCaptionText
import com.metrolist.innertubex.models.YouTubeClient
import com.metrolist.innertubex.transcriptCues
import io.ktor.client.statement.HttpResponse
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.utils.InnertubeLogger

/** One timed line on the clip clock. */
data class ClipCue(val startMs: Long, val durationMs: Long, val text: String)

/** A public top-level comment. */
data class ClipComment(val id: String, val author: String, val text: String, val avatarUrl: String? = null)

/** Continuations belong to one public video only. */
class ClipComments(
    val videoId: String,
    val entries: List<ClipComment>,
    val continuation: String?,
    val disabled: Boolean,
)

private suspend fun <T> Innertube.readClip(videoId: String, read: suspend InnerTube.() -> T): T {
    require(videoId.matches(Regex("[A-Za-z0-9_-]{11}")))
    val guest = extractionTransport().innerTube.createIsolatedSession(includeAccount = false)
    return try {
        guest.read()
    } finally {
        guest.close()
    }
}

private suspend fun HttpResponse.clipJson(): JsonObject {
    check(status.isSuccess()) { "Clip request failed" }
    return bodyAsJsonObjectLimited(4 * 1024 * 1024)
}

private fun JsonElement?.field(vararg path: String): JsonElement? =
    path.fold(this) { current, key -> (current as? JsonObject)?.get(key) }

private fun JsonElement?.string(vararg path: String): String? =
    (field(*path) as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)

private fun JsonElement?.items(vararg path: String): List<JsonElement> =
    (field(*path) as? JsonArray).orEmpty()

private fun JsonElement?.label(): String? = string("simpleText")
    ?: items("runs").joinToString("") { it.string("text").orEmpty() }.takeIf(String::isNotBlank)

data class ClipCaptionTrack(val id: String, val label: String, val code: String)
data class ClipCaptions(
    val cues: List<ClipCue>,
    val tracks: List<ClipCaptionTrack> = emptyList(),
    val selected: String? = null,
    val translations: Map<String, String> = emptyMap(),
)

/** Keep signed URLs inside the anonymous request. Only display metadata reaches the menu. */
suspend fun Innertube.clipCaptions(
    videoId: String,
    language: String,
    trackId: String?,
    translation: String?,
): ClipCaptions = readClip(videoId) {
    resolveClipCues(
        videoId, language, trackId = trackId, translation = translation,
        loadPlayer = { client -> player(client, videoId).clipJson() },
        loadText = { url -> fetchCaptionText(url) },
        loadTranscript = { client ->
            transcriptCues(client, videoId).map { ClipCue(it.startMs, it.durationMs, it.text) }
        },
    )
}

internal suspend fun resolveClipCues(
    videoId: String,
    language: String,
    loadPlayer: suspend (YouTubeClient) -> JsonObject,
    loadText: suspend (String) -> String,
    loadTranscript: suspend (YouTubeClient) -> List<ClipCue>,
    trackId: String? = null,
    translation: String? = null,
): ClipCaptions {
    var failure: Exception? = null
    for (client in listOf(YouTubeClient.WEB, YouTubeClient.IOS)) {
        try {
            val response = loadPlayer(client)
            check(response.string("videoDetails", "videoId")?.let { it == videoId } != false)
            val renderer = response.field("captions", "playerCaptionsTracklistRenderer")
            val tracks = renderer.items("captionTracks").mapNotNull { item ->
                val code = item.string("languageCode") ?: return@mapNotNull null
                val id = item.string("vssId") ?: "${item.string("kind").orEmpty()}:$code"
                if (item.string("baseUrl") == null) return@mapNotNull null
                ClipCaptionTrack(id, item.field("name").label() ?: code, code) to item
            }.distinctBy { it.first.id }
            val chosen = if (trackId != null) tracks.firstOrNull { it.first.id == trackId }
            else tracks.firstOrNull { it.first.code.equals(language, true) }
                ?: tracks.firstOrNull { it.first.code.substringBefore('-').equals(language.substringBefore('-'), true) }
                ?: tracks.firstOrNull { it.second.string("kind") != "asr" } ?: tracks.firstOrNull()
            val (track, item) = chosen ?: continue
            val translations = if (item.string("isTranslatable") == "true") {
                renderer.items("translationLanguages").mapNotNull { target ->
                    val code = target.string("languageCode") ?: return@mapNotNull null
                    if (code.equals(track.code, true) || !code.matches(Regex("[a-zA-Z0-9-]+"))) return@mapNotNull null
                    code to (target.field("languageName").label() ?: code)
                }.toMap()
            } else emptyMap()
            if (translation != null && translation !in translations) continue
            val url = item.string("baseUrl") ?: continue
            val format = Regex("([?&])fmt=[^&]*")
            val jsonUrl = if (format.containsMatchIn(url)) format.replace(url) { it.groupValues[1] + "fmt=json3" }
                else url + (if ('?' in url) "&" else "?") + "fmt=json3"
            val targetUrl = if (translation == null) jsonUrl else {
                val parameter = Regex("([?&])tlang=[^&]*")
                if (parameter.containsMatchIn(jsonUrl)) parameter.replace(jsonUrl) { it.groupValues[1] + "tlang=" + translation }
                else "$jsonUrl&tlang=$translation"
            }
            val body = loadText(targetUrl)
            if (body.isNotBlank()) {
                val cues = parseTimedText(Json.parseToJsonElement(body))
                if (cues.isNotEmpty()) return ClipCaptions(cues, tracks.map { it.first }, track.id, translations)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            failure = error
            InnertubeLogger.d("ClipDetails", "Caption track unavailable")
        }
    }
    if (trackId != null || translation != null) throw failure ?: IllegalStateException("Caption selection unavailable")
    val cues = loadTranscript(YouTubeClient.WEB)
    if (cues.isEmpty() && failure != null) throw failure
    return ClipCaptions(cues.sortedBy(ClipCue::startMs))
}

internal fun parseTimedText(json: JsonElement): List<ClipCue> =
    json.items("events").asSequence().mapNotNull { event ->
        val start = (event.field("tStartMs") as? JsonPrimitive)?.longOrNull ?: return@mapNotNull null
        val duration = (event.field("dDurationMs") as? JsonPrimitive)?.longOrNull ?: 0L
        if (start < 0 || duration < 0 || start > Long.MAX_VALUE - duration) return@mapNotNull null
        val text = event.items("segs").joinToString("") {
            (it.field("utf8") as? JsonPrimitive)?.contentOrNull.orEmpty()
        }.trim()
        if (text.isEmpty() || text.length > 16_384) null else ClipCue(start, duration, text)
    }.sortedBy(ClipCue::startMs).toList()

/** Reads the discussion continuation, never a recommendation or reply continuation. */
suspend fun <T> Innertube.readDiscussion(videoId: String, block: suspend ClipDiscussion.() -> T): T =
    readClip(videoId) { ClipDiscussion(this, videoId).block() }

/** Keeps continuation and visitor identity inside one anonymous session. */
class ClipDiscussion internal constructor(private val guest: InnerTube, private val videoId: String) {
    /** Loads the first page or continues the current thread. */
    suspend fun load(previous: ClipComments?): ClipComments = with(guest) {
        require(previous == null || previous.videoId == videoId && previous.continuation != null)
        val token = if (previous != null) previous.continuation else {
            val watch = next(YouTubeClient.WEB, videoId = videoId).clipJson()
            watch.string("responseContext", "visitorData")?.let { visitorData = it }
            check(watch.string("currentVideoEndpoint", "watchEndpoint", "videoId")?.let { it == videoId } != false)
            val first = parseClipWatch(videoId, watch)
            first.continuation ?: return@with first
        }
        val page = next(YouTubeClient.WEB, continuation = token).clipJson()
        page.string("responseContext", "visitorData")?.let { visitorData = it }
        parseClipComments(videoId, page)
    }
}

internal fun parseClipWatch(videoId: String, watch: JsonObject): ClipComments {
    val section = watch.items("contents", "twoColumnWatchNextResults", "results", "results", "contents")
        .mapNotNull { it.field("itemSectionRenderer") }
        .firstOrNull {
            it.string("sectionIdentifier") == "comment-item-section" || it.string("targetId") == "comments-section"
        }
    val contents = checkNotNull(section.field("contents") as? JsonArray) { "Missing comments section" }
    return commentPage(videoId, contents, emptyList())
}

private fun List<JsonElement>.nextToken(): String? = firstNotNullOfOrNull {
    it.string("continuationItemRenderer", "continuationEndpoint", "continuationCommand", "token")
}?.takeIf { it.length <= 16_384 }

internal fun parseClipComments(videoId: String, page: JsonObject): ClipComments {
    val sections = (page.items("onResponseReceivedEndpoints") + page.items("onResponseReceivedActions"))
        .mapNotNull { action ->
            val update = action.field("reloadContinuationItemsCommand") ?: action.field("appendContinuationItemsAction")
            if (update.string("targetId")?.let { it != "comments-section" } == true) return@mapNotNull null
            update.field("continuationItems") as? JsonArray
        }
    check(sections.isNotEmpty()) { "Missing comments continuation" }
    val items = sections.flatten()
    val entities = page.items("frameworkUpdates", "entityBatchUpdate", "mutations")
        .mapNotNull { it.field("payload", "commentEntityPayload") }
        .associateBy { it.string("properties", "commentId") }
    val entries = items.mapNotNull { item ->
        val thread = item.field("commentThreadRenderer") ?: return@mapNotNull null
        val old = thread.field("comment", "commentRenderer")
        val id = thread.string("commentViewModel", "commentViewModel", "commentId")
            ?: old.string("commentId") ?: return@mapNotNull null
        val entity = entities[id]
        val author = entity.string("author", "displayName") ?: old.field("authorText").label()
        val text = entity.string("properties", "content", "content")
            ?: old.field("contentText").label() ?: return@mapNotNull null
        val avatar = sequenceOf(
            entity.string("author", "avatarThumbnailUrl"),
            entity.items("author", "avatar", "image", "sources").lastOrNull().string("url"),
            old.items("authorThumbnail", "thumbnails").lastOrNull().string("url"),
        ).filterNotNull().firstOrNull { it.startsWith("https://") }
        ClipComment(id, author.orEmpty().take(256), text.take(16_384), avatar)
    }.distinctBy(ClipComment::id)
    check(entries.isNotEmpty() || items.none { it.field("commentThreadRenderer") != null })
    return commentPage(videoId, items, entries)
}

private fun commentPage(videoId: String, items: List<JsonElement>, entries: List<ClipComment>): ClipComments {
    val token = items.nextToken()
    if (items.isEmpty() || entries.isNotEmpty() || token != null) {
        return ClipComments(videoId, entries, token, false)
    }
    val message = items.firstNotNullOfOrNull { it.field("messageRenderer", "text").label() }
        ?.trim()?.trimEnd('.')?.lowercase()
    val disabled = when (message) {
        "comments are turned off", "comments have been disabled for this video",
        "les commentaires sont désactivés", "les commentaires ont été désactivés pour cette vidéo" -> true
        "no comments", "no comments yet", "aucun commentaire", "aucun commentaire pour le moment" -> false
        else -> error("Unrecognized comments response")
    }
    return ClipComments(videoId, entries, null, disabled)
}
