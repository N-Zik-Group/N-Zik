package app.n_zik.android.data.metadata

private const val ExplicitSymbol = "\uD83C\uDD74"

internal data class DisplayTitle(val text: String, val explicit: Boolean) {
    val plainLabel: String get() = if (explicit) "$ExplicitSymbol $text" else text
}

/** Decode the stored markers for presentation only. Keep colons and symbols inside the title. */
internal fun String.displayTitle(): DisplayTitle {
    val upperMarker = startsWith(EXPLICIT_PREFIX, ignoreCase = true)
    val normalized = if (upperMarker) EXPLICIT_PREFIX + drop(EXPLICIT_PREFIX.length) else this
    var text = cleanPrefix(normalized)
    val prefix = normalized.dropLast(text.length)
    var marked = upperMarker || hasExplicitPrefix() || prefix.contains(ExplicitSymbol)
    while (text.startsWith(ExplicitSymbol)) {
        marked = true
        text = text.removePrefix(ExplicitSymbol).removePrefix("\uFE0F").trimStart()
    }
    return DisplayTitle(text, marked && !hasExplicitClearPrefix())
}
