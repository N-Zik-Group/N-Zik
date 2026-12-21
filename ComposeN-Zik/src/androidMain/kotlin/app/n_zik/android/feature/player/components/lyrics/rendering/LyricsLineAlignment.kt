package app.n_zik.android.feature.player.components.lyrics.rendering

// The provider can flatten LF in pronunciations while retaining CR from CRLF.
internal fun buildRomanizationRequest(lines: List<String>): String = lines.joinToString("\r\n")

internal fun lyricsResponseMatchesSource(
    source: String,
    translated: String,
    romanizationOnly: Boolean,
): Boolean {
    if (!romanizationOnly) return source == translated
    return normalizeLyricsResponse(source) == normalizeLyricsResponse(translated)
}

internal fun normalizeLyricsResponse(response: String): String = response
    .replace("\\\"", "\"")
    .replace("\\r", "\r")
    .replace("\\n", "\n")
    .replace("\r\n", "\n")
    .replace('\r', '\n')

internal fun alignLyricsResponse(response: String?, expectedLineCount: Int): List<String>? {
    val rows = response?.let(::normalizeLyricsResponse)?.lines() ?: return null
    // A missing or extra boundary can shift every following row.
    return rows.takeIf { it.size == expectedLineCount }?.map(String::trim)
}

internal fun formatAlignedLyricsLine(
    original: String,
    replacement: String?,
    showSecondLine: Boolean,
    primary: String? = null,
): String {
    if (original.isBlank() || replacement.isNullOrBlank()) return original
    if (!showSecondLine) return replacement

    val firstLine = primary?.ifBlank { original } ?: original
    return "$firstLine\n[$replacement]"
}
