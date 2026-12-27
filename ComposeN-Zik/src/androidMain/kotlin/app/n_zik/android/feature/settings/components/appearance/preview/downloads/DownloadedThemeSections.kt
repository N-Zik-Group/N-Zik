package app.n_zik.android.feature.settings.components.appearance.preview.downloads

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.store.SavedTheme
import app.n_zik.android.feature.settings.components.appearance.preview.store.ThemeStoreLibrary
import app.n_zik.android.feature.settings.components.appearance.preview.store.ThemeStoreSection
import app.n_zik.android.feature.settings.components.appearance.preview.store.canonicalStoreTags
import app.n_zik.android.feature.settings.components.appearance.preview.store.storeSearchTerm
import java.text.Normalizer

internal class DownloadedThemeSections(
    val tags: List<String> = emptyList(),
    val tag: String? = null,
    val selectedTags: List<String> = emptyList(),
    val groups: Map<ThemeStoreSection, List<SavedTheme>> = emptyMap(),
)

private class IndexedDownload(val saved: SavedTheme) {
    val name: String = Normalizer.normalize(saved.name, Normalizer.Form.NFC)
    val tags = saved.theme?.tags.orEmpty().canonicalStoreTags()
}

@Composable
internal fun rememberDownloadedThemeSections(
    library: ThemeStoreLibrary,
    builtIn: SavedTheme,
    downloads: List<SavedTheme>,
    catalog: List<StoreTheme>,
    verifiedIds: Set<Long>?,
    section: ThemeStoreSection?,
    query: String,
    tag: String?,
    selectedTags: List<String>,
    savedOrderVersion: Int,
): DownloadedThemeSections {
    val index = remember(library, builtIn, downloads) { (listOf(builtIn) + downloads).map(::IndexedDownload) }
    val tags = remember(index) { index.flatMap(IndexedDownload::tags).distinct() }
    val term = remember(query) { storeSearchTerm(query) }
    return remember(index, catalog, verifiedIds, section, term, tag, selectedTags, savedOrderVersion) {
        val active = tag?.takeIf { it in tags }
        val required = selectedTags.filter { it in tags }
        val matches = linkedMapOf<ThemeStoreSection, MutableList<SavedTheme>>()
        for (entry in index) {
            if (!entry.name.contains(term, ignoreCase = true)) continue
            if (active != null && active !in entry.tags) continue
            if (!entry.tags.containsAll(required)) continue
            val saved = entry.saved
            val category = when {
                saved.id == builtIn.id -> ThemeStoreSection.Stock
                saved.imported || saved.theme == null -> ThemeStoreSection.Imported
                saved.theme.author.githubId in verifiedIds.orEmpty() -> ThemeStoreSection.DownloadedOfficial
                else -> ThemeStoreSection.DownloadedStore
            }
            if (section == null || section == category) matches.getOrPut(category) { mutableListOf() }.add(saved)
        }
        val groups = matches.mapValues { (_, rows) -> library.recentlySavedFirst(rows.distinctBy { it.id }, catalog) }
        DownloadedThemeSections(tags, active, required, groups)
    }
}
