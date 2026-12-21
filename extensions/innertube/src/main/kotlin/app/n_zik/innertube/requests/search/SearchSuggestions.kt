package app.n_zik.innertube.requests.search

import com.metrolist.innertubex.models.YouTubeClient
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.commands.YouTubeAction
import app.n_zik.innertube.commands.checkedYouTubeResult
import app.n_zik.innertube.transport.innertubeBody
import app.n_zik.innertube.transport.innertubeResponseJson
import app.n_zik.innertube.models.responses.GetSearchSuggestionsResponse
import app.n_zik.innertube.models.responses.SearchSuggestionsSectionRenderer
import app.n_zik.innertube.commands.submitHistoryFeedback
import app.n_zik.innertube.utils.runCatchingNonCancellable
import app.n_zik.innertube.requests.catalogue.toCategoryItem
import app.n_zik.innertube.requests.clips.field
import app.n_zik.innertube.requests.clips.items
import app.n_zik.innertube.requests.clips.string

/** Typed suggestions are distinct from the private empty-query endpoint. */
suspend fun Innertube.searchSuggestionsWithItems(input: String) = runCatchingNonCancellable {
    require(input.isNotBlank())
    val response = getSearchSuggestions(input = input).innertubeBody<JsonObject>()
    parseTypedSuggestions(GetSearchSuggestionsResponse(suggestionSections(response, allowUnknownPeers = true).map {
        GetSearchSuggestionsResponse.Content(innertubeResponseJson.decodeFromJsonElement<SearchSuggestionsSectionRenderer>(it))
    }))
}

/** WEB_REMIX also returns suggestions inside a section list of music shelves. */
private fun suggestionSections(response: JsonObject, allowUnknownPeers: Boolean = false): List<JsonObject> {
    val contents = checkNotNull(response["contents"] as? JsonArray)
    val sections = contents.flatMap { section ->
        val shelves = section.field("sectionListRenderer", "contents") as? JsonArray ?: listOf(section)
        shelves.mapNotNull { shelf ->
            val renderer = shelf.field("searchSuggestionsSectionRenderer") ?: shelf.field("musicShelfRenderer")
            if (renderer == null && allowUnknownPeers) null
            else checkNotNull(renderer as? JsonObject) { "Unknown suggestion section" }
        }
    }
    check(!allowUnknownPeers || contents.isEmpty() || sections.isNotEmpty()) { "No recognized suggestion section" }
    return sections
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
            node[key]?.let { yield(checkNotNull(it as? JsonObject)) }
            for (child in node.values) yieldAll(child.descendants(key, depth + 1))
        }
        is JsonArray -> for (child in node) yieldAll(child.descendants(key, depth + 1))
        is JsonPrimitive -> Unit
    }
}

private fun JsonElement?.text(): String? =
    (this as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.takeIf(String::isNotEmpty)

private fun JsonElement?.suggestionText(): String? =
    field("simpleText").text() ?: items("runs").joinToString("") {
        checkNotNull((it.field("text") as? JsonPrimitive)?.takeIf { value -> value.isString }?.content)
    }.trim().takeIf(String::isNotEmpty)

internal fun parseSearchHistory(response: JsonObject): Map<String, String?> {
    val suggestions = suggestionSections(response).flatMap { checkNotNull(it["contents"] as? JsonArray) }
    val spelling = sortedMapOf<String, String>(String.CASE_INSENSITIVE_ORDER)
    val rows = linkedMapOf<String, MutableSet<String>>()
    // Prefer explicit history entries over duplicate legacy search suggestions.
    for (entry in suggestions.sortedBy { it.field("historySuggestionRenderer") == null }) {
        val history = entry.field("historySuggestionRenderer")
        val search = entry.field("searchSuggestionRenderer")
        if (history == null && search == null) {
            val item = entry.field("musicResponsiveListItemRenderer")
            val title = item.items("flexColumns").firstOrNull()
                .field("musicResponsiveListItemFlexColumnRenderer", "text").suggestionText()
            check(!title.isNullOrBlank()) { "Unknown suggestion row" }
            continue
        }
        check(history == null || search == null)
        val row = checkNotNull((history ?: search) as? JsonObject)
        val query = checkNotNull(
            row.field("suggestion").suggestionText() ?: row.field("navigationEndpoint", "searchEndpoint", "query").text()
        ) { "Unreadable search suggestion" }
        val tokens = row.descendants("feedbackEndpoint").map { endpoint ->
            val token = endpoint["feedbackToken"] as? JsonPrimitive
            check(token != null && token.isString && token.content.isNotBlank() && token.content.length <= 16_384) {
                "Invalid search feedback token"
            }
            token.content
        }.distinct().toList()
        val icon = row.string("icon", "iconType")
        if (history == null && icon != "HISTORY" && icon != "SEARCH_HISTORY" && tokens.isEmpty()) continue
        val display = spelling.getOrPut(query) { query }
        rows.getOrPut(display) { mutableSetOf() }.addAll(tokens)
    }
    val occurrences = rows.values.flatten().groupingBy { it }.eachCount()
    return rows.mapValues { (_, tokens) -> tokens.singleOrNull()?.takeIf { occurrences[it] == 1 } }
}
