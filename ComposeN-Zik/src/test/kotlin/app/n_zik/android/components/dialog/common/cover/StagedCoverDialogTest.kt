package app.n_zik.android.components.dialog.common.cover

import java.io.File
import java.io.IOException
import android.app.Application
import android.net.Uri
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.text.input.TextFieldValue
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.n_zik.android.components.image.PickedImageEditor
import app.n_zik.android.components.image.PreparedImage
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.core.profiles.setActiveProfile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StagedCoverDialogTest {
    private val scope = CoroutineScope(SupervisorJob() + NzikDispatchers.DATA)
    private val context get() = RuntimeEnvironment.getApplication()
    private var currentId = "song-one"
    private var writes = 0

    private fun dialog(editScope: CoroutineScope = scope) = object : StagedCoverDialog(
        mutableStateOf(false), mutableStateOf(TextFieldValue()), context, editScope,
        getTarget = { CoverEditTarget(currentId, "https://example.com/original.jpg") { writes++ } },
        save = { _, _, _, _, _ -> writes++; error("Unexpected file save") },
    ) {}

    @After
    fun cleanup() { scope.cancel() }

    @Test
    fun `malformed custom address cannot overwrite an existing cover`() {
        val dialog = dialog().apply { showDialog() }
        dialog.onSet("not an image link")
        assertTrue(dialog.isActive)
        assertTrue(dialog.errorMessage.isNotEmpty())
        assertEquals(0, writes)
    }

    @Test
    fun `a URL that returns non-image content leaves the stored cover intact`() {
        mockkObject(PickedImageEditor)
        try {
            val uri = Uri.parse("https://example.com/not-an-image")
            coEvery { PickedImageEditor.prepareSource(context, uri) } throws IOException("invalid image")
            // JUnit shares the event loop with the cover validation job.
            runBlocking {
                val dialog = dialog(this).apply { showDialog() }
                dialog.onSet(uri.toString())
                dialog.requestDismiss()
                assertTrue(dialog.isActive)
                yield()
                assertTrue(dialog.errorMessage.isNotEmpty())
                assertEquals(0, writes)
                dialog.requestDismiss()
                assertFalse(dialog.isActive)
            }
        } finally {
            unmockkObject(PickedImageEditor)
        }
    }

    @Test
    fun `unreadable cover keeps the dialog open and reports a failure`() {
        mockkObject(PickedImageEditor)
        try {
            coEvery { PickedImageEditor.edit(context, any<Uri>()) } throws IOException("invalid image")
            // JUnit shares the event loop with the cover preparation job.
            runBlocking {
                val dialog = dialog(this).apply { showDialog() }
                dialog.editCurrentCover()
                yield()
                assertTrue(dialog.isActive)
                assertTrue(dialog.errorMessage.isNotEmpty())
                assertEquals(0, writes)
            }
        } finally {
            unmockkObject(PickedImageEditor)
        }
    }

    @Test
    fun `temporary URI cannot be confirmed without its live edited draft`() {
        val dialog = dialog().apply { showDialog() }
        val source = File(context.cacheDir, "image_edit/input.jpg").apply { parentFile?.mkdirs(); writeText("draft") }
        dialog.onSet("content://${context.packageName}.fileprovider/image_edit/input.jpg")
        assertEquals(0, writes)
        assertTrue(dialog.isActive)
        assertEquals("draft", source.readText())
    }

    @Test
    fun `recropping opens the live draft and cancelling keeps it until the dialog is dismissed`() {
        mockkObject(PickedImageEditor)
        try {
            val original = Uri.parse("https://example.com/original.jpg")
            val stagedUri = Uri.fromFile(File(context.cacheDir, "staged.jpg"))
            val staged = mockk<PreparedImage>(relaxed = true)
            every { staged.uri } returns stagedUri
            coEvery { PickedImageEditor.edit(context, original) } returns staged
            coEvery { PickedImageEditor.edit(context, stagedUri) } returns null

            // JUnit is synchronous; the dialog jobs share this test event loop.
            runBlocking {
                val dialog = dialog(this).apply { showDialog() }
                dialog.editCurrentCover()
                yield()
                assertEquals(stagedUri.toString(), dialog.value.text)

                dialog.editCurrentCover()
                yield()
                coVerify(exactly = 1) { PickedImageEditor.edit(context, stagedUri) }
                verify(exactly = 0) { staged.close() }
                assertEquals(stagedUri.toString(), dialog.value.text)

                dialog.hideDialog()
                verify(exactly = 1) { staged.close() }
                assertEquals(original.toString(), dialog.value.text)
                assertEquals(0, writes)
            }
        } finally {
            unmockkObject(PickedImageEditor)
        }
    }

    @Test
    fun `changed entity after opening cannot receive confirmation`() {
        val dialog = dialog().apply { showDialog() }
        currentId = "song-two"
        dialog.onSet("https://example.com/new.jpg")
        assertEquals(0, writes)
        assertFalse(dialog.isActive)
    }

    @Test
    fun `changed profile after opening cannot receive confirmation`() {
        val dialog = dialog().apply { showDialog() }
        setActiveProfile("other-profile", context)
        dialog.onSet("https://example.com/new.jpg")
        assertEquals(0, writes)
        assertFalse(dialog.isActive)
    }
}
