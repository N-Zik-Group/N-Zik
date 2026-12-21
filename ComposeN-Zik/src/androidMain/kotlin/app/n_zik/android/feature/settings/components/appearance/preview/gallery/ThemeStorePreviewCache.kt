package app.n_zik.android.feature.settings.components.appearance.preview.gallery

import java.io.File

import android.util.AtomicFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber

import app.n_zik.android.data.profiles.cleanup.withPreviewWrites
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.components.settings.appearance.preview.archive.BundledThemeId
import app.n_zik.android.components.settings.appearance.preview.archive.StockPreviewDirectory
import app.n_zik.android.components.settings.appearance.preview.catalog.StorePreview
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreImageLimit
import app.n_zik.android.components.settings.appearance.preview.catalog.readThemeBytes
import app.n_zik.android.components.settings.appearance.preview.catalog.sha256
import app.n_zik.android.components.settings.appearance.preview.catalog.writeThemeFile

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
