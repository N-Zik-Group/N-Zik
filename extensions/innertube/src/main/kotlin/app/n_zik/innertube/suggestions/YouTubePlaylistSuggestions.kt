package app.n_zik.innertube.suggestions

import com.metrolist.innertubex.models.YouTubeClient
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement

import app.n_zik.innertube.models.renderers.MusicResponsiveListItemRenderer
import app.n_zik.innertube.requests.artist.parseArtistSong
import app.n_zik.innertube.utils.from
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.commands.YouTubeAction
import app.n_zik.innertube.commands.checkedYouTubeResult
import app.n_zik.innertube.transport.innertubeResponseJson

/** A reload cursor belongs only to the channel and playlist that produced it. */
class YouTubePlaylistSuggestions(
    private val action: YouTubeAction,
    playlistId: String,
    private val allowed: () -> Boolean = { true },
) {
    private val browseId = "VL" + playlistId.removePrefix("VL").also {
        require(it.matches(Regex("[A-Za-z0-9_-]+")))
    }
    private var reload: String? = null

    suspend fun load(): List<Innertube.SongItem> {
        val token = reload
        reload = null
        val shelf = action.restricted { Innertube.useLoginForBrowse && allowed() }.execute { source ->
            suspend fun browse(cursor: String?) = source.browse(
                client = YouTubeClient.WEB_REMIX,
                browseId = browseId,
                continuation = cursor,
                setLogin = true,
            ).checkedYouTubeResult("playlistSuggestions")

            if (token != null) return@execute browse(token).continuedSuggestions(known = true)
            val root = browse(null).obj("contents") ?: return@execute null
            val sections = root.obj("sectionListRenderer")
                ?: root.obj("twoColumnBrowseResultsRenderer")
                ?.obj("secondaryContents")?.obj("sectionListRenderer")
                ?: root.obj("singleColumnBrowseResultsRenderer")?.rows("tabs")
                    ?.firstNotNullOfOrNull { it.obj("tabRenderer")?.obj("content")?.obj("sectionListRenderer") }
                ?: return@execute null
            val inline = sections.shelves().firstOrNull { it.isSuggestions() }
            if (inline != null && inline.tracks().isNotEmpty()) return@execute inline
            val branch = inline?.cursor("nextContinuationData") ?: inline?.cursor("reloadContinuationData")
            val next = branch ?: sections.cursor("nextContinuationData") ?: return@execute null
            browse(next).continuedSuggestions(known = branch != null)
        } ?: return emptyList()
        // A manual reload can reuse the previous cursor.
        reload = shelf.cursor("reloadContinuationData")
        return shelf.tracks().mapNotNull { item ->
            val raw = item.obj("musicResponsiveListItemRenderer") ?: return@mapNotNull null
            val renderer = try {
                innertubeResponseJson.decodeFromJsonElement<MusicResponsiveListItemRenderer>(raw)
            } catch (_: SerializationException) {
                return@mapNotNull null
            }
            Innertube.SongItem.from(renderer) ?: parseArtistSong(renderer)?.takeIf {
                !it.info?.endpoint?.videoId.isNullOrBlank()
            }
        }
    }
}

private fun JsonObject.obj(key: String) = this[key] as? JsonObject
private fun JsonObject.rows(key: String) = (this[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
private fun JsonObject.tracks() = rows("contents").ifEmpty { rows("items") }
private fun JsonObject.shelves() = rows("contents").mapNotNull { it.obj("musicShelfRenderer") }
private fun JsonObject.cursor(kind: String) = rows("continuations").firstNotNullOfOrNull {
    (it.obj(kind)?.get("continuation") as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)
}

private fun JsonObject.isSuggestions() = cursor("reloadContinuationData") != null ||
    obj("title")?.rows("runs").orEmpty().any {
        (it["text"] as? JsonPrimitive)?.contentOrNull?.contains("suggest", ignoreCase = true) == true
    }

private fun JsonObject.continuedSuggestions(known: Boolean): JsonObject? {
    val page = obj("continuationContents") ?: return null
    val shelves = listOfNotNull(page.obj("musicShelfContinuation")) +
        page.obj("sectionListContinuation")?.shelves().orEmpty()
    return shelves.firstOrNull { it.isSuggestions() } ?: shelves.singleOrNull()?.takeIf {
        known && it.obj("title") == null
    }
}
