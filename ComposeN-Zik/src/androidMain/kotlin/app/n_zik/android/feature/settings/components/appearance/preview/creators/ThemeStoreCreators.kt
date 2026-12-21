package app.n_zik.android.feature.settings.components.appearance.preview.creators

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalog
import app.n_zik.android.components.settings.appearance.preview.creators.CreatorProfile

internal data class ThemeStoreCreators(
    val profiles: List<CreatorProfile>,
    val pending: Boolean,
    val failed: Boolean,
)

@Composable
internal fun rememberThemeStoreCreators(catalog: ThemeStoreCatalog, retry: Int, offline: Boolean): ThemeStoreCreators {
    var loadedCreators by remember(catalog) { mutableStateOf<List<CreatorProfile>?>(null) }
    var creatorsLoading by remember(catalog) { mutableStateOf(!offline) }
    var creatorsFailed by remember(catalog) { mutableStateOf(false) }
    val creators = loadedCreators.orEmpty()
    LaunchedEffect(catalog, retry, offline) {
        if (offline) {
            creatorsLoading = false
            return@LaunchedEffect
        }
        creatorsLoading = true
        creatorsFailed = false
        try {
            loadedCreators = catalog.creators()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            creatorsFailed = true
            Timber.tag("ThemeStore").w(error, "Could not load creators")
        } finally {
            creatorsLoading = false
        }
    }
    return ThemeStoreCreators(creators, creatorsLoading && loadedCreators == null, creatorsFailed)
}
