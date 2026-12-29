package app.n_zik.android.feature.settings.components.appearance.preview.store

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalog
import app.n_zik.android.components.settings.appearance.preview.store.SavedTheme
import app.n_zik.android.design.toast.Toaster

internal class ThemeDetailLoad(
    private val catalog: ThemeStoreCatalog,
    private val themeId: String,
    private val revision: Int,
    private val library: ThemeStoreLibrary,
    loading: MutableState<Boolean>,
    lastSync: MutableState<Long?>,
    theme: MutableState<StoreTheme?>,
) {
    private var loading by loading
    private var lastSync by lastSync
    private var theme by theme

    suspend fun load(localPackage: Boolean, builtIn: SavedTheme?, offline: () -> Boolean, retry: () -> Int) {
        loading = true
        val id = "$themeId:$revision"
        if (localPackage) {
            theme = builtIn?.theme ?: library.download(id)?.theme
            loading = false
            return
        }
        val catalogState = catalog.cachedState()
        catalogState?.syncedAt?.let { lastSync = it }
        val cachedLatest = catalogState?.themes?.firstOrNull { it.themeId == themeId }
        val cached = cachedLatest?.takeIf { it.revision == revision }
        val saved = library.download(id)?.theme
        if (offline()) {
            theme = saved
            loading = false
            return
        }
        if (theme == null) theme = cached ?: saved
        try {
            if ((cached == null && saved == null) || retry() > 0) {
                theme = refreshRevision(cachedLatest, saved, cached)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("ThemeStore").w(error, "Could not load theme detail")
            Toaster.e(R.string.theme_store_catalog_unavailable)
        } finally {
            loading = false
        }
    }

    private suspend fun refreshRevision(cachedLatest: StoreTheme?, saved: StoreTheme?, cached: StoreTheme?): StoreTheme? {
        val updated = loadDetail("catalog for theme detail") { catalog.refreshState() }
        if (updated != null) lastSync = updated.syncedAt
        val latest = if (updated == null) cachedLatest else updated.themes.firstOrNull { it.themeId == themeId }
        return latest?.takeIf { it.revision == revision } ?: saved ?: cached
            ?: latest?.takeIf { revision in 1 until it.revision }?.let { catalog.publishedRevision(it, revision) }
    }
}
