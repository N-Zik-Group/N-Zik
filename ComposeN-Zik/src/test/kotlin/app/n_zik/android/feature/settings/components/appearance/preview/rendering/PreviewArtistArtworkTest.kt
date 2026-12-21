package app.n_zik.android.feature.settings.components.appearance.preview.rendering

import java.io.File

import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import io.mockk.mockk
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

import app.n_zik.android.core.coil.painter.ArtworkPresentedPainter
import app.n_zik.android.feature.settings.components.appearance.preview.capture.CaptureFrame
import app.n_zik.android.feature.settings.components.appearance.preview.capture.stagePreviewFrame

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PreviewArtistArtworkTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val working = TemporaryFolder()

    private val scheduler = TestCoroutineScheduler()
    private val captureContext = StandardTestDispatcher(scheduler) + object : MonotonicFrameClock {
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            delay(16)
            return onFrame(scheduler.currentTime * 1_000_000L)
        }
    }

    @Test
    fun `delayed artist draw replaces placeholder pixels in the staged WebP`() = runTest(captureContext) {
        val frame = CaptureFrame(ThemePreviewScene.ARTIST, false, null)
        val session = ThemePreviewSession(frame.scene, mockk())
        val gate = checkNotNull(session.artistArtwork)
        val staging = mutableMapOf<CaptureFrame, File>()
        val loaded = mutableStateOf(false)
        val artwork = ArtworkPresentedPainter(ColorPainter(ComposeColor.Green), gate::presented)
        compose.setContent {
            Image(
                painter = if (loaded.value) artwork else ColorPainter(ComposeColor.Red),
                contentDescription = "Artist",
                modifier = Modifier.size(48.dp).testTag("artist"),
            )
        }
        fun pixels() = compose.onNodeWithTag("artist").captureToImage().asAndroidBitmap()
        assertTrue(Color.red(pixels().getPixel(10, 10)) > 240)
        var copies = 0
        val pending = async {
            stagePreviewFrame(session, frame, working.root, staging, "document") {
                copies++
                pixels()
            }
        }
        delay(3000)
        gate.success()
        delay(100)
        assertEquals(0, copies)
        assertFalse(pending.isCompleted)
        compose.runOnIdle { loaded.value = true }
        assertTrue(Color.green(pixels().getPixel(10, 10)) > 240)
        pending.await()

        assertEquals(1, copies)
        val saved = checkNotNull(BitmapFactory.decodeFile(staging.getValue(frame).absolutePath))
        val pixel = saved.getPixel(saved.width / 2, saved.height / 2)
        saved.recycle()
        assertTrue(Color.green(pixel) > 240 && Color.red(pixel) < 15 && Color.blue(pixel) < 15)
        assertEquals("document", File(working.root, "complete").readText())
    }

    @Test
    fun `artist draw timeout leaves no preview or completion file`() = runTest(captureContext) {
        val frame = CaptureFrame(ThemePreviewScene.ARTIST, true, null)
        val session = ThemePreviewSession(frame.scene, mockk())
        val staging = mutableMapOf<CaptureFrame, File>()
        checkNotNull(session.artistArtwork).success()
        val failure = runCatching {
            stagePreviewFrame(session, frame, working.root, staging, "document") {
                throw AssertionError("Unexpected frame copy before draw")
            }
        }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
        assertEquals("Preview artist artwork did not render", failure?.message)
        assertTrue(staging.isEmpty())
        assertTrue(checkNotNull(working.root.listFiles()).isEmpty())
    }

    @Test
    fun `only the current successful draw releases slow artist capture`() = runTest(captureContext) {
        val gate = PreviewArtistArtwork("artist")
        assertFalse(gate.matches("other"))
        val pending = async { gate.awaitDraw() }
        gate.presented()
        delay(3000)
        gate.success()
        delay(1)
        assertFalse(pending.isCompleted)
        gate.presented()
        pending.await()
        val next = PreviewArtistArtwork("artist")
        assertTrue(runCatching { next.awaitDraw() }.isFailure)
        val cancelled = async { next.awaitDraw() }
        delay(1)
        cancelled.cancel()
        cancelled.join()
        assertTrue(cancelled.isCancelled)
    }
}
