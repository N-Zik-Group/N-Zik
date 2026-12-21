package app.n_zik.android.musicbrainz.wikipedia

import io.ktor.http.encodeURLParameter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

import app.n_zik.android.musicbrainz.models.WikiInfoResult
import app.n_zik.android.musicbrainz.utils.cleanWikipediaText

private const val WIKI_API_URL = "https://en.wikipedia.org/w/api.php"

internal fun wikipediaExtractUrl(artistTerm: String): String {
    val cleanName = artistTerm
        .replace(Regex("(?i)VEVO$|- Topic$|Official"), "")
        .trim()
        .encodeURLParameter()

    return "$WIKI_API_URL?" +
            "action=query&titles=$cleanName&prop=extracts&exintro&explaintext&format=json&redirects=true"
}

internal fun parseWikipediaExtract(searchBody: String): WikiInfoResult? {
    val searchJson = Json.parseToJsonElement(searchBody).jsonObject

    val pages = searchJson["query"]?.jsonObject?.get("pages")?.jsonObject

    val pageEntry = pages?.entries?.firstOrNull()

    val isMissing = pageEntry?.value?.jsonObject?.containsKey("missing")

    if (isMissing == true) {
        return null
    }

    val pageData = pageEntry?.value?.jsonObject

    val bio = pageData?.get("extract")?.jsonPrimitive?.contentOrNull

    val title = pageData?.get("title")?.jsonPrimitive?.contentOrNull

    return if (bio != null && title != null) {
        val formattedTitle = title.replace(" ", "_")
        val wikiUrl = "https://en.wikipedia.org/wiki/${formattedTitle.encodeURLParameter()}"

        WikiInfoResult(
            info = bio.cleanWikipediaText(),
            url = wikiUrl
        )
    } else {
        null
    }
}
