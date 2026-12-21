package app.n_zik.android.feature.library.songs.dialog.metadata

import java.io.File

import android.app.Application
import android.net.Uri
import android.os.Looper
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.input.TextFieldValue
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkConstructor
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

import app.n_zik.android.design.dialog.common.progress.FfmpegPreparation
import app.n_zik.android.design.image.PickedImageEditor
import app.n_zik.android.design.image.PreparedImage
import app.n_zik.android.models.Song
import app.n_zik.android.integration.downloadable.catalog.ModuleState
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class EditMetadataCoverConfirmationTest {
    @get:Rule val compose = createComposeRule()

    private fun awaitEditor(condition: () -> Boolean) {
        compose.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            condition()
        }
    }

    @Test
    fun `a confirmed link and subsequent crop reach the outer save without prefilling a link`() {
        val context = RuntimeEnvironment.getApplication()
        val remote = Uri.parse("https://example.com/cover.png")
        val original = byteArrayOf(1, 2, 3)
        val cropped = byteArrayOf(4, 5, 6)
        val remoteFile = File(context.cacheDir, "metadata-import.png").apply { writeBytes(original) }
        val cropFile = File(context.cacheDir, "metadata-crop.png").apply { writeBytes(cropped) }
        val imported = mockk<PreparedImage>(relaxed = true)
        val edited = mockk<PreparedImage>(relaxed = true)
        every { imported.uri } returns Uri.fromFile(remoteFile)
        every { edited.uri } returns Uri.fromFile(cropFile)

        val song = Song("local:123", "Title", "Artist", "1:00", null)
        lateinit var dialog: EditMetadataDialog
        mockkObject(PickedImageEditor)
        mockkConstructor(FfmpegPreparation::class)
        mockkStatic(::readTagsFromFile)
        try {
            coEvery { anyConstructed<FfmpegPreparation>().awaitReady() } returns ModuleState.READY
            every { readTagsFromFile(any(), song) } returns LocalMetadataReadResult("song.mp3", null, emptyList())
            coEvery { PickedImageEditor.prepareSource(any(), remote) } returns imported
            coEvery { PickedImageEditor.edit(any(), match<ByteArray> { it.contentEquals(original) }, any()) } returns edited

            compose.setContent {
                CompositionLocalProvider(LocalAppearance provides Appearance(
                    ColorPalette.fallback, Typography.fallback, CircleShape, CircleShape, CircleShape,
                )) {
                    dialog = EditMetadataDialog { song }
                    dialog.Render()
                }
            }
            compose.runOnIdle { dialog.showDialog() }
            awaitEditor { dialog.captureSaveRequest("song.mp3") != null }
            val cover = dialog.coverDialog
            compose.runOnIdle {
                cover.showDialog()
                cover.value = TextFieldValue(remote.toString())
                assertNull(dialog.captureSaveRequest("song.mp3"))
                cover.onSet(cover.value.text)
            }
            awaitEditor { !cover.isActive }
            compose.runOnIdle {
                assertArrayEquals(original, dialog.captureSaveRequest("song.mp3")?.coverBytes)
                cover.showDialog()
                assertEquals("", cover.value.text)
                cover.editCurrentCover()
            }
            awaitEditor { cover.value.text == edited.uri.toString() }
            compose.runOnIdle { cover.onSet(cover.value.text) }
            awaitEditor { !cover.isActive }
            compose.runOnIdle {
                assertArrayEquals(cropped, dialog.captureSaveRequest("song.mp3")?.coverBytes)
            }
        } finally {
            unmockkStatic(::readTagsFromFile)
            unmockkConstructor(FfmpegPreparation::class)
            unmockkObject(PickedImageEditor)
            remoteFile.delete()
            cropFile.delete()
        }
    }
}
