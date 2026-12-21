package app.n_zik.android.data.images

import java.io.File
import java.io.IOException
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.design.dialog.common.cover.isTemporaryImageUri
import app.n_zik.android.design.image.PosixAtomicFileShadow
import app.n_zik.android.playback.services.automotive.models.artwork.ArtworkRevisions

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, shadows = [PosixAtomicFileShadow::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OwnedImageStorageTest {
    @Test
    fun `legacy quality moves to the new key and is removed`() {
        val preferences = profileDataPrefs(RuntimeEnvironment.getApplication(), "default")
        preferences.edit().putBoolean("originalCustomArtworkQuality", true).apply()
        assertTrue(readOriginalImageQuality(preferences))
        assertTrue(preferences.getBoolean(ORIGINAL_IMAGE_QUALITY_KEY, false))
        assertFalse(preferences.contains("originalCustomArtworkQuality"))
    }

    @Test
    fun `original keeps source bytes while default limits the longest side`() {
        val context = RuntimeEnvironment.getApplication()
        val source = File(context.cacheDir, "large-source.png")
        val bitmap = Bitmap.createBitmap(4800, 180, Bitmap.Config.ARGB_8888)
        try {
            source.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally {
            bitmap.recycle()
        }

        val optimized = requireNotNull(saveOwnedImage(context, Uri.fromFile(source), "artwork", "cover_test.jpg"))
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(optimized.path, bounds)
        assertEquals(1000, bounds.outWidth)

        profileDataPrefs(context, "default").edit().putBoolean(ORIGINAL_IMAGE_QUALITY_KEY, true).commit()
        val original = requireNotNull(saveOwnedImage(context, Uri.fromFile(source), "artwork", "cover_test.png"))
        val saved = File(requireNotNull(original.path))
        assertArrayEquals(source.readBytes(), saved.readBytes())
        BitmapFactory.decodeFile(saved.path, bounds)
        assertEquals(4800, bounds.outWidth)
    }

    @Test
    fun `failed atomic publication reports error and removes unfinished staging`() {
        val context = RuntimeEnvironment.getApplication()
        val target = File(context.filesDir, "blocked-destination").apply { mkdirs() }
        val existing = File(target, "keep").apply { writeText("original") }
        try {
            writeOwnedImageAtomically(target) { it.write("new cover".toByteArray()) }
            fail("A failed rename must not report successful publication")
        } catch (_: IOException) {
            assertTrue(existing.readText() == "original")
            assertFalse(File(target.path + ".new").exists())
        }
    }

    @Test
    fun `rollback restores previous bytes and invalidates artwork read during failed commit`() {
        val context = RuntimeEnvironment.getApplication()
        val target = File(context.filesDir, "rolled-back-cover.jpg").apply { writeText("confirmed") }
        val previous = target.readBytes()
        target.writeText("cancelled")
        val beforeRollback = ArtworkRevisions.current()
        restoreOwnedCover(target, previous)
        assertArrayEquals(previous, target.readBytes())
        assertTrue(ArtworkRevisions.current() > beforeRollback)
        restoreOwnedCover(target, null)
        assertFalse(target.exists())
    }

    @Test
    fun `failed replacement restores original bytes`() {
        val context = RuntimeEnvironment.getApplication()
        val target = File(context.filesDir, "atomic-cover.jpg").apply { writeText("previous cover") }
        val original = target.readBytes()
        try {
            writeOwnedImageAtomically(target) {
                it.write("partial new image".toByteArray())
                throw IOException("disk failure")
            }
        } catch (_: IOException) {
            // Simulates a failed encode or write after the output stream was opened.
        }
        assertArrayEquals(original, target.readBytes())
    }

    @Test
    fun `cache drafts and provider grants cannot become typed database covers`() {
        // Android URI paths are POSIX paths; host Windows drive-letter URIs are not Android inputs.
        val context = mockk<Context> {
            every { packageName } returns "app.n_zik.android"
            every { cacheDir } returns File("/data/user/0/app.n_zik.android/cache")
            every { codeCacheDir } returns File("/data/user/0/app.n_zik.android/code_cache")
        }
        assertTrue(isTemporaryImageUri(context, "file:///data/user/0/app.n_zik.android/cache/image_edit/session/input.jpg"))
        assertTrue(isTemporaryImageUri(context, "content://${context.packageName}.fileprovider/image_edit/session/input.jpg"))
        assertFalse(isTemporaryImageUri(context, "file:///data/user/0/app.n_zik.android/files/app_covers/cover_song.jpg"))
        assertFalse(isTemporaryImageUri(context, "file:///data/user/0/app.n_zik.android/cache-archive/cover.jpg"))
        assertFalse(isTemporaryImageUri(context, "https://example.com/cover.jpg"))
    }
}
