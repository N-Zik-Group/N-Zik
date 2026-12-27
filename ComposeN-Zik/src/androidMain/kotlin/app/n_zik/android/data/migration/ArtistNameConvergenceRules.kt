package app.n_zik.android.data.migration

import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.core.media.usableTrackArtistName

internal const val CONVERGENCE_SEPARATOR = ", "

/** Rebuilds the credit from linked names when every token is supported. */
internal fun convergeSongArtistText(
    text: String,
    rowNames: List<String>,
    unknownArtist: String,
): String? {
    if (text.startsWith(MODIFIED_PREFIX, ignoreCase = true)) return null
    if (text.isBlank()) return null
    val placeholder = usableTrackArtistName(text, unknownArtist) == null
    val tokens = tokensOf(text)
    val cleanedRowNames = rowNames
        .mapNotNull { usableTrackArtistName(it, unknownArtist) }
    if (cleanedRowNames.isEmpty()) return null
    val known = sortedSetOf(String.CASE_INSENSITIVE_ORDER)
    val distinctNames = cleanedRowNames.filter { known.add(it) }
    if (!placeholder && tokens.any { !isCoveredByRowNames(it, known) }) return null
    val converged = distinctNames.joinToString(CONVERGENCE_SEPARATOR)
    // Comparing with the stored text also detects formatting repairs.
    return if (converged == text) null else converged
}

/** Accepts a full name or a duet whose parts all match linked names. */
private fun isCoveredByRowNames(token: String, cleanedRowNames: Set<String>): Boolean {
    if (token in cleanedRowNames) return true
    val parts = token.split(" & ").map { cleanPrefix(it.trim()).trim() }
    return parts.size > 1 &&
        parts.all { part ->
            part.isNotBlank() && part in cleanedRowNames
        }
}

/** Returns unsupported tokens for the sweep diagnostics. */
internal fun uncoveredSongArtistTokens(text: String, rowNames: List<String>): List<String> {
    if (text.startsWith(MODIFIED_PREFIX)) return emptyList()
    val tokens = tokensOf(text)
    if (tokens.isEmpty()) return emptyList()
    val cleanedRowNames = rowNames
        .map { cleanPrefix(it).trim() }
        .filter { it.isNotBlank() }
    if (cleanedRowNames.isEmpty()) return emptyList()
    val known = cleanedRowNames.toSortedSet(String.CASE_INSENSITIVE_ORDER)
    return tokens.filter { !isCoveredByRowNames(it, known) }
}

/** Cleans both the original credit and each comma-separated name. */
internal fun tokensOf(text: String): List<String> =
    cleanPrefix(text).split(",")
        .map { cleanPrefix(it.trim()).trim() }
        .filter { it.isNotBlank() }
