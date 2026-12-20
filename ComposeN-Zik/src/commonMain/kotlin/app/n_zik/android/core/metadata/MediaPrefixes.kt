package app.n_zik.android.core.metadata

const val PINNED_PREFIX = "pinned:"

const val MODIFIED_PREFIX = "modified:"
const val MONTHLY_PREFIX = "monthly:"

const val EXPLICIT_PREFIX = "e:"
private const val EXPLICIT_CLEAR_LABEL = "explicit-clear:"
// Legacy renames reject a title starting with a second modified prefix. The separator also avoids clashes with file tags.
internal const val EXPLICIT_CLEAR_PREFIX = MODIFIED_PREFIX + "\u001e" + EXPLICIT_CLEAR_LABEL
private const val MODIFIED_EXPLICIT_CLEAR_PREFIX = MODIFIED_PREFIX + EXPLICIT_CLEAR_PREFIX

internal fun String.hasExplicitClearPrefix(): Boolean =
    startsWith(MODIFIED_EXPLICIT_CLEAR_PREFIX)

internal fun String.withoutUntrustedExplicitClearPrefix(): String =
    if (hasExplicitClearPrefix()) EXPLICIT_CLEAR_LABEL + removePrefix(MODIFIED_EXPLICIT_CLEAR_PREFIX) else this

internal fun String.modifiedTitleMarker(): String? = when {
    hasExplicitClearPrefix() -> EXPLICIT_CLEAR_PREFIX
    startsWith(MODIFIED_PREFIX, ignoreCase = true) -> if (hasExplicitPrefix()) EXPLICIT_PREFIX else ""
    else -> null
}

internal fun renamedSongTitle(currentTitle: String, newTitle: String, explicitChoice: Boolean? = null): String {
    val marker = when (explicitChoice) {
        true -> EXPLICIT_PREFIX
        false -> EXPLICIT_CLEAR_PREFIX
        null -> currentTitle.modifiedTitleMarker() ?: if (currentTitle.hasExplicitPrefix()) EXPLICIT_PREFIX else ""
    }
    return encodeModifiedSongTitle(marker, cleanPrefix(newTitle.withoutUntrustedExplicitClearPrefix()))
}

internal fun encodeModifiedSongTitle(marker: String, title: String): String {
    val visibleTitle = if (marker.isEmpty() && title.startsWith(EXPLICIT_CLEAR_PREFIX)) {
        EXPLICIT_CLEAR_LABEL + title.removePrefix(EXPLICIT_CLEAR_PREFIX)
    } else {
        title
    }
    return MODIFIED_PREFIX + marker + visibleTitle
}
const val LOCAL_KEY_PREFIX = "local:"
const val YTP_PREFIX = "account:"


/**
 * Assumption: all prefixes end with ":" and have at least 1 (other) character.
 * Removes a "prefix of prefixes" including multiple times the same prefix (at different locations).
 */
fun cleanPrefix(text: String): String {
    val splitText = text.removePrefix(MODIFIED_EXPLICIT_CLEAR_PREFIX).split(":")
    var i = 0
    while (i < splitText.size-1) {
        if ("${splitText[i]}:" !in listOf(PINNED_PREFIX, MODIFIED_PREFIX, MONTHLY_PREFIX,
                EXPLICIT_PREFIX, LOCAL_KEY_PREFIX, YTP_PREFIX)) {
            break
        }
        i++
    }
    if(i >= splitText.size) return ""
    return splitText.subList(i, splitText.size).joinToString(":")
        .removePrefix("\uD83C\uDD74 ")
}

fun String.hasExplicitPrefix(): Boolean {
    if (hasExplicitClearPrefix()) return false
    val splitText = this.split(":")
    var i = 0
    while (i < splitText.size-1) {
        val prefix = "${splitText[i]}:"
        if (prefix == EXPLICIT_PREFIX) return true
        if (prefix !in listOf(PINNED_PREFIX, MODIFIED_PREFIX, MONTHLY_PREFIX,
                EXPLICIT_PREFIX, LOCAL_KEY_PREFIX, YTP_PREFIX)) {
            break
        }
        i++
    }
    return false
}

fun String.stripExplicitEmoji(): String {
    return this.replace("\uD83C\uDD74", "").trimStart()
}
