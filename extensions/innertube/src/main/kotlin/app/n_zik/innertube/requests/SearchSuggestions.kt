package app.n_zik.innertube.requests

import com.metrolist.innertubex.models.YouTubeClient
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YouTubeAction
import app.n_zik.innertube.checkedYouTubeResult
import app.n_zik.innertube.innertubeBody
import app.n_zik.innertube.models.GetSearchSuggestionsResponse
import app.n_zik.innertube.submitHistoryFeedback
import app.n_zik.innertube.utils.runCatchingNonCancellable

/** Typed suggestions are distinct from the private empty-query endpoint. */
suspend fun Innertube.searchSuggestionsWithItems(input: String) = runCatchingNonCancellable {
    require(input.isNotBlank())
    val response = getSearchSuggestions(input = input).innertubeBody<GetSearchSuggestionsResponse>()

    parseTypedSuggestions(response)
}

internal fun parseTypedSuggestions(response: GetSearchSuggestionsResponse): Innertube.SearchSuggestions {
    val rows = response.contents.orEmpty().flatMap { it.searchSuggestionsSectionRenderer.contents }
    val queries = rows.mapNotNull { content ->
        content.searchSuggestionRenderer?.suggestion?.runs?.joinToString("") { it.text.orEmpty() }?.takeIf(String::isNotBlank)
    }.distinct()
    val recommendedItems = rows.mapNotNull { it.musicResponsiveListItemRenderer?.toCategoryItem() }

    return Innertube.SearchSuggestions(
        queries = queries,
        recommendedSong = recommendedItems.filterIsInstance<Innertube.SongItem>().firstOrNull(),
        recommendedPlaylist = recommendedItems.filterIsInstance<Innertube.PlaylistItem>().firstOrNull(),
        recommendedAlbum = recommendedItems.filterIsInstance<Innertube.AlbumItem>().firstOrNull(),
        recommendedArtist = recommendedItems.filterIsInstance<Innertube.ArtistItem>().firstOrNull(),
        recommendedVideo = recommendedItems.filterIsInstance<Innertube.VideoItem>().firstOrNull(),
    )
}

/** Reads one snapshot with Search consent held through the last network call. */
suspend fun YouTubeAction.searchHistory(allowed: () -> Boolean): YouTubeSearchHistory {
    val generation = Innertube.searchSessionGeneration.value
    val current = {
        Innertube.useLoginForSearch && generation == Innertube.searchSessionGeneration.value && allowed()
    }
    val action = restricted(current)
    return loadSearchHistory(
        current = action::isCurrent,
        read = {
            action.execute { client ->
                client.getSearchSuggestions(YouTubeClient.WEB_REMIX, input = "", setLogin = true)
                    .checkedYouTubeResult("searchHistory")
            }
        },
        remove = { token -> action.submitHistoryFeedback(token, current) },
    )
}

// Renderer variants verified against Metrolist e6d3deda, YouTubeSearchOperations (GPL-3.0).
private fun JsonElement.descendants(key: String, depth: Int = 0): Sequence<JsonObject> = sequence {
    if (depth >= 32) return@sequence
    when (val node = this@descendants) {
        is JsonObject -> {
            (node[key] as? JsonObject)?.let { yield(it) }
            for (child in node.values) yieldAll(child.descendants(key, depth + 1))
        }
        is JsonArray -> for (child in node) yieldAll(child.descendants(key, depth + 1))
        is JsonPrimitive -> Unit
    }
}

internal fun parseSearchHistory(response: JsonObject): Map<String, String?> {
    val rows = linkedMapOf<String, String?>()
    val seen = mutableSetOf<String>()
    for (renderer in listOf("historySuggestionRenderer", "searchSuggestionRenderer")) {
        for (row in response.descendants(renderer)) {
            val tokens = row.descendants("feedbackEndpoint")
                .mapNotNull { (it["feedbackToken"] as? JsonPrimitive)?.takeIf { value -> value.isString }?.content }
                .filter { it.isNotBlank() && it.length <= 16_384 }
                .distinct().toList()
            val icon = row.string("icon", "iconType")
            if (renderer == "searchSuggestionRenderer" && icon != "HISTORY" && icon != "SEARCH_HISTORY" && tokens.isEmpty()) continue
            val query = (row.field("suggestion").label() ?: row.string("navigationEndpoint", "searchEndpoint", "query"))
                ?.trim()?.takeIf(String::isNotEmpty) ?: continue
            if (seen.add(query.lowercase())) rows[query] = tokens.singleOrNull()
        }
    }
    return rows
}
