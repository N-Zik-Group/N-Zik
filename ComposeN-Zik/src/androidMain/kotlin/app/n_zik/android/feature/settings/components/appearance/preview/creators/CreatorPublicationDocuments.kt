package app.n_zik.android.feature.settings.components.appearance.preview.creators

import org.json.JSONArray
import org.json.JSONObject
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme

/** Account handles can change while an OAuth token and an editor draft remain valid. */
internal fun authenticatedCreatorFiles(files: Map<String, ByteArray>, theme: StoreTheme?, id: Long, login: String): Map<String, ByteArray> {
    val path = theme?.let { it.directory + "manifest.json" } ?: "catalog/creators/$id/profile.json"
    val document = JSONObject(files.getValue(path).decodeToString())
    val author = if (theme == null) document else document.getJSONObject("author")
    if (author.getLong("githubId") != id || (theme != null && theme.author.githubId != id)) {
        throw CreatorPublicationAccountMismatch()
    }
    if (author.optString("login") == login) return files
    author.put("login", login)
    return files + (path to document.toString(2).encodeToByteArray())
}

internal fun supersededCreatorAssets(profile: JSONObject?, id: Long, submittedPaths: Set<String>): Set<String> {
    val validFilename = Regex("[a-z0-9][a-z0-9_-]{0,63}\\.(webp|png|jpg)")
    return listOf("avatar", "banner").mapNotNull { field ->
        profile?.optJSONObject(field)?.optJSONObject("asset")?.optString("path")
    }.filter(validFilename::matches).map { "catalog/creators/$id/$it" }.toSet() - submittedPaths
}

internal fun creatorProfilePullBody(before: JSONObject?, after: JSONObject): String? {
    fun media(profile: JSONObject?, field: String): Pair<String, String>? =
        profile?.optJSONObject(field)?.let { it.optString("source") to it.optJSONObject("asset")?.optString("sha256").orEmpty() }
    fun source(value: Pair<String, String>?) = when (value?.first) {
        "github" -> "GitHub photo"
        "generated" -> "generated banner"
        "custom" -> "custom image"
        else -> "none"
    }
    val changes = buildList {
        if (before != null && before.optString("login") != after.optString("login")) add("- GitHub username updated.")
        if (before?.optString("displayName") != after.getString("displayName")) add("- Public name updated.")
        if (before?.optString("bio").orEmpty() != after.getString("bio")) add("- Bio updated.")
        for ((field, label) in listOf("avatar" to "Profile photo", "banner" to "Banner")) {
            val previous = media(before, field)
            val next = media(after, field)
            if (previous != next) {
                add("- $label: ${source(previous)} → ${source(next)}" + if (previous?.first == "custom" && next?.first == "custom") " (replaced)." else ".")
            }
        }
    }
    if (changes.isEmpty()) return null
    return (listOf(if (before == null) "## New creator profile" else "## Creator profile update", "") + changes).joinToString("\n")
}

internal fun JSONObject.themeEntry(themeId: String): JSONObject? {
    val entries = getJSONArray("themes")
    return (0 until entries.length())
        .map(entries::getJSONObject)
        .filter { it.getString("themeId") == themeId }
        .also { check(it.size <= 1) }
        .singleOrNull()
}

internal fun JSONObject.themesWithout(themeId: String): JSONArray {
    val entries = getJSONArray("themes")
    val remaining = JSONArray()
    for (position in 0 until entries.length()) {
        val entry = entries.getJSONObject(position)
        if (entry.getString("themeId") != themeId) remaining.put(entry)
    }
    return remaining
}

internal fun JSONObject.toDocumentBytes(): ByteArray = (toString(2) + "\n").encodeToByteArray()
