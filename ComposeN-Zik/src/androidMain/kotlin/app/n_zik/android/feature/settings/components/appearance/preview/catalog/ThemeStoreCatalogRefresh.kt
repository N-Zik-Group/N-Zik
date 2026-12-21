package app.n_zik.android.feature.settings.components.appearance.preview.catalog

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalog
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.feature.settings.components.appearance.preview.downloads.bindRestoredDownloads
import app.n_zik.android.feature.settings.components.appearance.preview.downloads.downloadAutomaticUpdates
import app.n_zik.android.feature.settings.components.appearance.preview.store.ThemeStoreLibrary
import app.n_zik.android.feature.settings.components.appearance.preview.submissions.notifyThemeStoreAlerts

@Stable
internal data class ThemeStoreCatalogRefresh(
    val loading: MutableState<Boolean>,
    val themes: MutableState<List<StoreTheme>?>,
    val lastSync: MutableState<Long?>,
)

@Composable
internal fun rememberThemeStoreCatalogRefresh(catalog: ThemeStoreCatalog): ThemeStoreCatalogRefresh {
    val loading = remember { mutableStateOf(true) }
    val themes = remember { mutableStateOf<List<StoreTheme>?>(null) }
    val lastSync = remember(catalog) { mutableStateOf<Long?>(null) }
    return ThemeStoreCatalogRefresh(loading, themes, lastSync)
}

@Composable
internal fun ObserveThemeStoreCatalogRefresh(
    state: ThemeStoreCatalogRefresh,
    context: Context,
    profileId: String,
    owner: ProfileStorageIdentity?,
    library: ThemeStoreLibrary,
    catalog: ThemeStoreCatalog,
    retry: Int,
    offline: Boolean,
) {
    var loading by state.loading
    var themes by state.themes
    var lastSync by state.lastSync

    LaunchedEffect(catalog, retry, library, owner, offline) {
        loading = true
        if (themes == null) catalog.cachedState()?.let {
            themes = it.themes
            lastSync = it.syncedAt
        }
        if (offline) {
            loading = false
            return@LaunchedEffect
        }
        try {
            val current = catalog.refreshState()
            themes = current.themes
            lastSync = current.syncedAt
            catalog.bindRestoredDownloads(library, current.themes) {
                owner != null && ProfileWorkOwner.isBound(context, owner) && !OfflineMode.enabled(context)
            }
            if (getActiveProfile(context) == profileId) notifyThemeStoreAlerts(context, library, current.themes, profileId)
            launch {
                catalog.downloadAutomaticUpdates(context, library, current.themes, profileId) {
                    owner != null && ProfileWorkOwner.isBound(context, owner) && !OfflineMode.enabled(context)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("ThemeStore").w(error, "Could not refresh theme catalog")
            Toaster.e(R.string.theme_store_catalog_unavailable)
        } finally {
            loading = false
        }
    }
}
