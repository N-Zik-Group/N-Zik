package app.n_zik.android.feature.settings.components.appearance.preview.downloads

import android.content.Context
import app.n_zik.android.BuildConfig
import app.n_zik.android.core.coroutines.NzikDispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.components.settings.appearance.preview.archive.bindRestoredStoreThemes
import app.n_zik.android.feature.settings.components.appearance.preview.archive.validateThemeArchivePreview
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalog
import app.n_zik.android.components.settings.appearance.preview.catalog.readThemeBytes
import app.n_zik.android.feature.settings.components.appearance.preview.gallery.withPreviewWrites
import app.n_zik.android.components.settings.appearance.preview.store.SavedTheme
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreAppearance
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreSupport
import app.n_zik.android.components.settings.appearance.preview.store.ThemeStoreLibrary
import app.n_zik.android.components.settings.appearance.preview.store.ThemeUpdateMode
import app.n_zik.android.feature.settings.components.appearance.preview.store.supportAt
import app.n_zik.android.components.settings.appearance.preview.submissions.SubmissionPreviewLimit

private val automaticDownloadLock = Mutex()

/** Restored Store downloads regain update eligibility only after verifying their original revision. */
internal suspend fun ThemeStoreCatalog.bindRestoredDownloads(
    library: ThemeStoreLibrary,
    themes: List<StoreTheme>,
    mayBind: () -> Boolean,
): Boolean {
    val indexed = themes.associateBy { it.themeId }
    val olderRevisions = mutableListOf<StoreTheme>()
    var successful = true
    for (origin in library.restoredStoreOrigins()) {
        if (!mayBind()) return successful
        val latest = indexed[origin.themeId] ?: continue
        if (origin.revision >= latest.revision) continue
        try {
            olderRevisions += publishedRevision(latest, origin.revision)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("ThemeStore").w(error, "Could not verify restored theme revision")
            successful = false
        }
    }
    withContext(NzikDispatchers.DATA) {
        if (mayBind()) bindRestoredStoreThemes(library, themes + olderRevisions)
    }
    return successful
}

/** Shares update downloads between the Store screen and scheduled checks. */
internal suspend fun ThemeStoreCatalog.downloadAutomaticUpdates(
    context: Context,
    library: ThemeStoreLibrary,
    themes: List<StoreTheme>,
    profileId: String,
    mayDownload: () -> Boolean,
): Boolean = automaticDownloadLock.withLock {
    var successful = true
    for (theme in library.downloadedThemeUpdates(themes, ThemeUpdateMode.AutoDownload)) {
        if (!mayDownload()) break
        try {
            withPreviewWrites {
                val appearance = downloadForOffline(theme)
                if (mayDownload() && library.downloadedThemeUpdates(listOf(theme), ThemeUpdateMode.AutoDownload).isNotEmpty()) {
                    library.save(SavedTheme(theme.title, appearance.document, theme))
                    ThemeDownloadNotification(context.applicationContext, theme, profileId).show(result = true)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("ThemeStore").w(error, "Could not automatically download theme update")
            successful = false
        }
    }
    successful
}

internal suspend fun ThemeStoreCatalog.downloadForOffline(
    theme: StoreTheme,
    cachedAppearance: StoreAppearance? = null,
): StoreAppearance {
    require(theme.supportAt(BuildConfig.VERSION_CODE) == StoreSupport.Supported)
    val verified = cachedAppearance ?: appearance(theme, null)
    for (preview in theme.previews) {
        val file = requirePreview(theme, preview)
        kotlinx.coroutines.withContext(app.n_zik.android.core.coroutines.NzikDispatchers.DATA) {
            val bytes = file.inputStream().use { it.readThemeBytes(SubmissionPreviewLimit) }
            validateThemeArchivePreview(preview, bytes)
        }
    }
    return verified
}
