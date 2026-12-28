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
    val explicitSelection = trackId != null || translation != null
    var failure: Exception? = null
    for (client in listOf(YouTubeClient.WEB, YouTubeClient.IOS)) {
        try {
            val response = loadPlayer(client)
            check(response.string("videoDetails", "videoId")?.let { it == videoId } != false)
            val renderer = response.field("captions", "playerCaptionsTracklistRenderer")
            val tracks = renderer.captionSources()
            val selected = tracks.selectSource(language, trackId) ?: continue
            val translations = renderer.availableTranslations(selected)
            if (translation != null && translation !in translations) continue
            val body = loadText(captionUrl(selected.url, translation))
            if (body.isNotBlank()) {
                val cues = parseTimedText(Json.parseToJsonElement(body))
                if (cues.isNotEmpty()) return ClipCaptions(cues, tracks.map { it.track }, selected.track.id, translations)
            }
            if (explicitSelection) failure = IllegalStateException("Empty caption response")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            failure = error
            InnertubeLogger.d("ClipDetails", "Caption track unavailable")
        }
    }
    if (explicitSelection) throw failure ?: CaptionSelectionUnavailable()
    val cues = loadTranscript(YouTubeClient.WEB)
    if (cues.isEmpty() && failure != null) throw failure
    return ClipCaptions(cues.sortedBy(ClipCue::startMs))
}

private class CaptionSource(
    val track: ClipCaptionTrack,
    val url: String,
    val automatic: Boolean,
    val translatable: Boolean,
)

private fun JsonElement?.captionSources(): List<CaptionSource> =
    items("captionTracks").mapNotNull { item ->
        val code = item.string("languageCode") ?: return@mapNotNull null
        val kind = item.string("kind")
        val id = item.string("vssId") ?: "${kind.orEmpty()}:$code"
        val url = item.string("baseUrl") ?: return@mapNotNull null
        CaptionSource(
            track = ClipCaptionTrack(id, item.field("name").label() ?: code, code),
            url = url,
            automatic = kind == "asr",
            translatable = item.string("isTranslatable") == "true",
        )
    }.distinctBy { it.track.id }

private fun List<CaptionSource>.selectSource(language: String, trackId: String?): CaptionSource? {
    if (trackId != null) return firstOrNull { it.track.id == trackId }
    val baseLanguage = language.substringBefore('-')
    return firstOrNull { it.track.code.equals(language, true) }
        ?: firstOrNull { it.track.code.substringBefore('-').equals(baseLanguage, true) }
        ?: firstOrNull { !it.automatic }
        ?: firstOrNull()
}

private fun JsonElement?.availableTranslations(selected: CaptionSource): Map<String, String> {
    if (!selected.translatable) return emptyMap()
    return items("translationLanguages").mapNotNull { target ->
        val code = target.string("languageCode") ?: return@mapNotNull null
        if (code.equals(selected.track.code, true) || !code.matches(Regex("[a-zA-Z0-9-]+"))) return@mapNotNull null
        code to (target.field("languageName").label() ?: code)
    }.toMap()
}

private fun captionUrl(url: String, translation: String?): String {
    val format = Regex("([?&])fmt=[^&]*")
    val jsonUrl = if (format.containsMatchIn(url)) {
        format.replace(url) { it.groupValues[1] + "fmt=json3" }
    } else {
        url + (if ('?' in url) "&" else "?") + "fmt=json3"
    }
    if (translation == null) return jsonUrl
    val parameter = Regex("([?&])tlang=[^&]*")
    return if (parameter.containsMatchIn(jsonUrl)) {
        parameter.replace(jsonUrl) { it.groupValues[1] + "tlang=" + translation }
    } else {
        "$jsonUrl&tlang=$translation"
    }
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
