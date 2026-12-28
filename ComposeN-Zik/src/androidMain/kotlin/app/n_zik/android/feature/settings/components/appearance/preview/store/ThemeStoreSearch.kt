package app.n_zik.android.feature.settings.components.appearance.preview.store

import java.text.Normalizer
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.creators.CreatorProfile

private val tagMarks = Regex("\\p{M}+")
private val tagPunctuation = Regex("[^\\p{L}\\p{N}]+")
private val tagSeparators = Regex("[\\s_-]+")

internal fun canonicalStoreTag(tag: String): String {
    val normalized = java.text.Normalizer.normalize(tag.trim(), java.text.Normalizer.Form.NFKD)
        .replace(tagMarks, "").lowercase(java.util.Locale.ROOT)
        .replace(tagSeparators, "-").trim('-')
    return when (normalized.replace(tagPunctuation, "")) {
        "stock" -> "stock"
        "builtin" -> "built-in"
        "audiowaves" -> "audio-waves"
        "animatedgradient" -> "animated-gradient"
        "darkmode" -> "dark"
        "glasseffect" -> "glass"
        "minimalistic" -> "minimal"
        else -> normalized
    }
}

internal val reservedStoreTags = setOf("stock", "built-in")

internal fun Iterable<String>.canonicalStoreTags(): List<String> =
    map(::canonicalStoreTag).filter(String::isNotEmpty).distinct()

/** The index appends newly published or revised entries, breaking ties within a publication day. */
internal fun List<StoreTheme>.mostRecentlyPublishedFirst(): List<StoreTheme> =
    asReversed().sortedByDescending(StoreTheme::publishedOn)

internal fun storeSearchTerm(query: String): String = Normalizer.normalize(query.trim(), Normalizer.Form.NFC)

internal fun storeAuthorSearchTerm(query: String): String = storeSearchTerm(query).removePrefix("@")

internal fun storeExploreSearchTerm(query: String): String = storeSearchTerm(query).takeUnless { it == "@" }.orEmpty()

internal fun String.matchesStoreSearchTerm(term: String): Boolean =
    Normalizer.normalize(this, Normalizer.Form.NFC).contains(term, ignoreCase = true)

internal fun List<StoreTheme>.filterStoreThemes(
    query: String,
    tag: String?,
    selectedTags: List<String> = emptyList(),
): List<StoreTheme> {
    val requiredTags = selectedTags + listOfNotNull(tag?.let(::canonicalStoreTag))
    val term = storeExploreSearchTerm(query)
    val authorTerm = storeAuthorSearchTerm(term)
    return filter { theme ->
        (requiredTags.isEmpty() || theme.tags.canonicalStoreTags().containsAll(requiredTags)) &&
            (theme.title.matchesStoreSearchTerm(term) ||
                (authorTerm.isNotEmpty() && theme.author.login.matchesStoreSearchTerm(authorTerm)))
    }
}

internal fun matchingCreatorIds(
    term: String,
    section: ThemeStoreSection?,
    ids: List<Long>,
    profiles: Map<Long, CreatorProfile>,
    themes: Map<Long, List<StoreTheme>>,
): List<Long> {
    if (term.isBlank() || (section != null && section != ThemeStoreSection.Authors)) return emptyList()
    return ids.filter { id ->
        val profile = profiles[id]
        val login = profile?.login ?: themes[id]?.firstOrNull()?.author?.login
        profile?.displayName?.matchesStoreSearchTerm(term) == true || login?.matchesStoreSearchTerm(term) == true
    }
}
