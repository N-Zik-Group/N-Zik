package app.n_zik.android.components.settings.appearance.preview.store

import kotlinx.serialization.Serializable

import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.sha256

@Serializable
internal data class ThemeStoreOrigin(val themeId: String, val revision: Int)

@Serializable
internal data class SavedTheme(
    val name: String,
    val document: String,
    val theme: StoreTheme? = null,
    val imported: Boolean = false,
    val storeOrigin: ThemeStoreOrigin? = null,
) {
    val id: String get() = theme?.let { "${it.themeId}:${it.revision}" }
        ?: document.encodeToByteArray().sha256()
}
