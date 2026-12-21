package app.n_zik.android.data.profiles.cleanup

import java.io.File

import android.content.Context
import kotlinx.serialization.json.Json
import timber.log.Timber

import app.n_zik.android.components.settings.appearance.preview.archive.StockPreviewIndex
import app.n_zik.android.components.settings.appearance.preview.archive.StockPreviewIndexFileName
import app.n_zik.android.components.settings.appearance.preview.catalog.StorePreview
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeMetadataLimit
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalogDirectory
import app.n_zik.android.components.settings.appearance.preview.catalog.readThemeBytes
import app.n_zik.android.components.settings.appearance.preview.catalog.themeCatalogMetadataFiles
import app.n_zik.android.components.settings.appearance.preview.catalog.themeStoreSha256Pattern
import app.n_zik.android.components.settings.appearance.preview.catalog.withThemeCatalogMetadata
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.preferences.PROFILE_NAMES_FILE_NAME
import app.n_zik.android.data.profiles.preferences.parseProfileEntries
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.feature.settings.components.appearance.preview.store.ThemeStoreLibrary

private var previewWriters = 0

// A writer can suspend between publishing the first image and saving the library entry.
internal inline fun <T> withPreviewWrites(action: () -> T): T {
    withThemeCatalogMetadata { previewWriters++ }
    return try {
        action()
    } finally {
        withThemeCatalogMetadata { previewWriters-- }
    }
}

internal val previewName = Regex("[0-9a-f]{64}[.](webp|jpg|png)")

internal fun reclaimableThemeFiles(context: Context): Set<String> = withThemeCatalogMetadata {
    val directory = File(context.filesDir, ThemeStoreCatalogDirectory)
    val stockFiles = themeCatalogMetadataFiles.filter { it.startsWith(StockPreviewIndexFileName) }
    val metadata = themeCatalogMetadataFiles - stockFiles.toSet()
    if (previewWriters != 0) return@withThemeCatalogMetadata emptySet()
    if (!directory.isDirectory) return@withThemeCatalogMetadata metadata
    try {
        check(directory.canonicalFile == directory.absoluteFile)
        val names = checkNotNull(directory.list()).toSet()
        val candidates = names.filter { previewName.matches(it) && "$it.bak" !in names && "$it.new" !in names }
        if (candidates.isEmpty()) return@withThemeCatalogMetadata metadata
        val protected = context.assets.open("theme-store-default/previews.json").bufferedReader().use {
            Json.decodeFromString<List<StorePreview>>(it.readText()).also { previews -> check(previews.isNotEmpty()) }
                .mapTo(mutableSetOf()) { preview -> preview.sha256 }
        }
        for (name in stockFiles.filter { it in names }) {
            val file = File(directory, name)
            check(file.canonicalFile == file.absoluteFile)
            val bytes = file.inputStream().use { it.readThemeBytes(ThemeMetadataLimit) }
            val stock = Json.decodeFromString<StockPreviewIndex>(bytes.decodeToString(throwOnInvalidSequence = true))
            check(stock.schemaVersion == 1 && stock.previews.isNotEmpty())
            stock.previews.mapTo(protected) { it.sha256 }
        }
        val registry = File(context.filesDir, PROFILE_NAMES_FILE_NAME)
        val raw = if (registry.name in checkNotNull(context.filesDir.list())) registry.readText() else ""
        val profiles = parseProfileEntries(raw)
        check(profiles.size == raw.lineSequence().count { it.isNotBlank() })
        for (id in listOf(DEFAULT_PROFILE_ID) + profiles.map { it.first }) {
            protected += ThemeStoreLibrary.previewHashes(profileDataPrefs(context, id))
        }
        check(protected.all { themeStoreSha256Pattern.matches(it) })
        metadata + candidates.filter { it.substringBefore('.') !in protected }
    } catch (error: Exception) {
        Timber.tag("ThemeStore").w("Could not verify preview references (%s)", error.javaClass.simpleName)
        metadata
    }
}
