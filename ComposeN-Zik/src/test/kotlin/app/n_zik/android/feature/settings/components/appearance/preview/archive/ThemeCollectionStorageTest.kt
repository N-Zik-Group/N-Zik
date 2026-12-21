package app.n_zik.android.feature.settings.components.appearance.preview.archive

import java.io.ByteArrayOutputStream
import java.util.zip.ZipException
import java.util.zip.ZipOutputStream

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.preferences.writeProfileEntriesOrThrow
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreAuthor
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreCompatibility
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreFile
import app.n_zik.android.components.settings.appearance.preview.catalog.StorePreview
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.sha256
import app.n_zik.android.feature.settings.components.appearance.preview.format.encodeThemeAppearance
import app.n_zik.android.feature.settings.components.appearance.preview.gallery.reclaimableThemeFiles
import app.n_zik.android.feature.settings.components.appearance.preview.gallery.withPreviewWrites
import app.n_zik.android.components.settings.appearance.preview.store.SavedTheme
import app.n_zik.android.components.settings.appearance.preview.store.ThemeStoreLibrary
import app.n_zik.android.components.settings.appearance.preview.submissions.requiredPreviews
import app.n_zik.android.components.settings.appearance.preview.archive.StockPreviewIndexFileName
import app.n_zik.android.components.settings.appearance.preview.archive.bundledDefaultTheme
import app.n_zik.android.components.settings.appearance.preview.archive.readThemeCollectionIndex
import app.n_zik.android.components.settings.appearance.preview.archive.stageThemeCollection
import app.n_zik.android.components.settings.appearance.preview.archive.withThemeCollection

abstract class ThemeArchiveFixture {
    protected val context = ApplicationProvider.getApplicationContext<Context>()
    protected val preview = ByteArrayOutputStream().use { buffer ->
        val bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        try {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, buffer))
        } finally {
            bitmap.recycle()
        }
        buffer.toByteArray()
    }

    internal fun theme(id: String, imported: Boolean = true): SavedTheme {
        val document = encodeThemeAppearance(emptyMap<String, Any>(), emptyMap<String, Any>())
        val theme = StoreTheme(
            1, id, 1, "Same name", "A portable theme", StoreAuthor(12, "alice"), emptyList(),
            StoreCompatibility(97), StoreFile("appearance.json", document.encodeToByteArray().sha256()),
            requiredPreviews.map { slot -> StorePreview("previews/$slot.png", "other", preview.sha256()) },
        )
        cacheThemeArchivePreviews(context, theme) { preview }
        return SavedTheme(theme.title, document, theme, imported)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ThemeCollectionStorageTest : ThemeArchiveFixture() {
    @Test
    fun `embedded Stock survives missing index and an unreadable index protects uncertain previews`() {
        val stock = requireNotNull(bundledDefaultTheme(context).theme).previews.first()
        val image = themeArchivePreviewFile(context, stock)
        val directory = requireNotNull(image.parentFile).apply { mkdirs() }
        image.writeBytes(preview)
        val orphan = directory.resolve("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.png").apply { writeBytes(preview) }
        val candidates = reclaimableThemeFiles(context)
        assertTrue(image.name !in candidates)
        assertTrue(orphan.name in candidates)
        withPreviewWrites { assertTrue(reclaimableThemeFiles(context).isEmpty()) }
        directory.resolve(StockPreviewIndexFileName).writeText("{")
        val uncertain = reclaimableThemeFiles(context)
        assertTrue(uncertain.none { it.startsWith(StockPreviewIndexFileName) })
        assertTrue(orphan.name !in uncertain)
    }

    @Test
    fun `preview cleanup requires every profile to release the image and no active writers`() {
        val saved = theme("12345678-1111-2222-3333-123456789012")
        val image = themeArchivePreviewFile(context, requireNotNull(saved.theme).previews.first())
        val name = image.name
        val pending = image.resolveSibling("$name.new")
        // Repeated AtomicFile writes can leave a sidecar on Windows.
        if (!pending.exists()) pending.writeBytes(preview)
        assertTrue(name !in reclaimableThemeFiles(context))
        assertTrue(pending.delete())
        assertTrue(image.isFile)
        context.writeProfileEntriesOrThrow(listOf("travel" to "Travel"))
        val base = ThemeStoreLibrary(profileDataPrefs(context, DEFAULT_PROFILE_ID))
        val travel = ThemeStoreLibrary(profileDataPrefs(context, "travel"))
        base.save(saved)
        travel.save(saved)
        base.removeDownload(saved.id)
        assertTrue(name !in reclaimableThemeFiles(context))
        travel.removeDownload(saved.id)
        withPreviewWrites { assertTrue(name !in reclaimableThemeFiles(context)) }
        assertTrue(name in reclaimableThemeFiles(context))
        profileDataPrefs(context, "travel").edit().putString("themeStore.download.broken", "{").apply()
        assertTrue(name !in reclaimableThemeFiles(context))
    }

    @Test
    fun `invalid cancelled and oversized imports leave no staged copies`() {
        fun stages() = context.cacheDir.listFiles().orEmpty().filter { it.name.startsWith("theme-collection-") }.toSet()
        val before = stages()
        assertThrows(IllegalArgumentException::class.java) {
            stageThemeCollection(context, preview.inputStream(), 1L)
        }
        assertThrows(ZipException::class.java) {
            readThemeCollectionIndex(context, preview.inputStream())
        }
        val emptyZip = ByteArrayOutputStream().also { ZipOutputStream(it).close() }.toByteArray()
        assertThrows(CancellationException::class.java) {
            withThemeCollection(context, emptyZip.inputStream()) {
                throw CancellationException("Test cancellation")
            }
        }
        assertEquals(before, stages())
    }
}
