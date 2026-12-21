package app.n_zik.android.feature.library.songs.dialog.library

import java.io.File
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.n_zik.android.design.image.PosixAtomicFileShadow
import app.n_zik.android.core.coroutines.NzikDispatchers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, shadows = [PosixAtomicFileShadow::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChangeCoverDialogSaveCoverArtOffMainTest {
    @Test
    fun `invalid picked image preserves previous cover`() {
        val context = RuntimeEnvironment.getApplication()
        val target = File(context.filesDir, "cover-tests/cover_existing.jpg").apply { parentFile?.mkdirs(); writeText("original") }
        val invalid = File(context.cacheDir, "invalid-cover").apply { writeText("not an image") }
        val before = target.readBytes()
        assertNull(ChangeCoverDialog.saveCoverArt(context, Uri.fromFile(invalid), target, "cover-tests", target.name))
        assertArrayEquals(before, target.readBytes())
        assertArrayEquals("not an image".toByteArray(), invalid.readBytes())
    }

    @Test
    fun `confirmed image replaces owned cover off caller thread without deleting source`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val target = File(context.filesDir, "cover-tests/cover_saved.jpg")
        val picked = File(context.cacheDir, "picked-cover.png")
        Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }.let { bitmap ->
            picked.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
        val original = picked.readBytes()
        val caller = Thread.currentThread()
        val result = withContext(NzikDispatchers.DATA) {
            assertNotEquals(caller, Thread.currentThread())
            ChangeCoverDialog.saveCoverArt(context, Uri.fromFile(picked), target, "cover-tests", target.name)
        }
        assertNotNull(result)
        assertArrayEquals(original, picked.readBytes())
    }
}
