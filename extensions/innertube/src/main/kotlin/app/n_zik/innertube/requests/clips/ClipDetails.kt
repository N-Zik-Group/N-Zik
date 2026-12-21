package app.n_zik.innertube.requests.clips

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

private suspend fun <T> Innertube.readClip(videoId: String, read: suspend InnerTube.() -> T): T {
    require(videoId.matches(Regex("[A-Za-z0-9_-]{11}")))
    val guest = extractionTransport().innerTube.createIsolatedSession(includeAccount = false)
    return try {
        guest.read()
    } finally {
        guest.close()
    }
}

internal suspend fun HttpResponse.clipJson(): JsonObject {
    check(status.isSuccess()) { "Clip request failed" }
    return bodyAsJsonObjectLimited(4 * 1024 * 1024)
}

internal fun JsonElement?.field(vararg path: String): JsonElement? =
    path.fold(this) { current, key -> (current as? JsonObject)?.get(key) }

internal fun JsonElement?.string(vararg path: String): String? =
    (field(*path) as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)

internal fun JsonElement?.items(vararg path: String): List<JsonElement> =
    (field(*path) as? JsonArray).orEmpty()

internal fun JsonElement?.label(): String? = string("simpleText")
    ?: items("runs").joinToString("") { it.string("text").orEmpty() }.takeIf(String::isNotBlank)

/** The provider did not offer the requested track or translation on any client. */
class CaptionSelectionUnavailable : IllegalStateException("Caption selection unavailable")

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
            if (trackId != null || translation != null) failure = IllegalStateException("Empty caption response")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            failure = error
            InnertubeLogger.d("ClipDetails", "Caption track unavailable")
        }
    }
    if (trackId != null || translation != null) throw failure ?: CaptionSelectionUnavailable()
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
