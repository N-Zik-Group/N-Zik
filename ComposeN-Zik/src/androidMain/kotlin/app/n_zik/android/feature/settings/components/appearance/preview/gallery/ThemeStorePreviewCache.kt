package app.n_zik.android.feature.settings.components.appearance.preview.gallery

import java.io.File

import android.content.Context
import android.util.AtomicFile
import kotlinx.serialization.json.Json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber

import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.preferences.PROFILE_NAMES_FILE_NAME
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.parseProfileEntries
import app.n_zik.android.components.settings.appearance.preview.archive.BundledThemeId
import app.n_zik.android.components.settings.appearance.preview.archive.StockPreviewDirectory
import app.n_zik.android.components.settings.appearance.preview.archive.StockPreviewIndex
import app.n_zik.android.components.settings.appearance.preview.archive.StockPreviewIndexFileName
import app.n_zik.android.components.settings.appearance.preview.catalog.StorePreview
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeMetadataLimit
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalogDirectory
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreImageLimit
import app.n_zik.android.components.settings.appearance.preview.catalog.readThemeBytes
import app.n_zik.android.components.settings.appearance.preview.catalog.sha256
import app.n_zik.android.components.settings.appearance.preview.catalog.themeCatalogMetadataFiles
import app.n_zik.android.components.settings.appearance.preview.catalog.themeStoreSha256Pattern
import app.n_zik.android.components.settings.appearance.preview.catalog.withThemeCatalogMetadata
import app.n_zik.android.components.settings.appearance.preview.catalog.writeThemeFile
import app.n_zik.android.components.settings.appearance.preview.store.ThemeStoreLibrary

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


internal class ThemeStorePreviewCache(
    private val directory: File,
    private val fetch: (String, Int) -> ByteArray,
) {
    suspend fun requirePreview(theme: StoreTheme, preview: StorePreview): File {
        require(preview in theme.previews)
        val lock = locks[preview.sha256.take(2).toInt(16) % locks.size]
        return lock.withLock {
            withPreviewWrites { runInterruptible(NzikDispatchers.DATA) { previewFile(theme, preview) } }
        }
    }

    private fun previewFile(theme: StoreTheme, preview: StorePreview): File {
        val file = File(directory, "${preview.sha256}.${preview.path.substringAfterLast('.')}")
        val cached = try {
            if (file.isFile) file.inputStream().use { it.readThemeBytes(ThemeStoreImageLimit) } else null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("ThemeStore").w(error, "Could not read cached preview for %s", theme.themeId)
            null
        }
        if (cached?.sha256() != preview.sha256) {
            val previewDirectory = if (theme.themeId == BundledThemeId) StockPreviewDirectory else theme.directory
            val bytes = fetch("$previewDirectory${preview.path}?sha=${preview.sha256}", ThemeStoreImageLimit)
            require(bytes.sha256() == preview.sha256)
            check(directory.isDirectory || directory.mkdirs() || directory.isDirectory)
            writeThemeFile(AtomicFile(file), bytes)
        }
        return file
    }

    private companion object {
        val locks = List(8) { Mutex() }
    }
}
