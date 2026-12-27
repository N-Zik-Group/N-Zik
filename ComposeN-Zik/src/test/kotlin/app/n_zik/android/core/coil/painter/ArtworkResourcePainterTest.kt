package app.n_zik.android.core.coil.painter

import android.app.Application
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.test.junit4.createComposeRule
import app.n_zik.android.app.runtime.appContext
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import androidx.compose.runtime.mutableStateOf
import app.n_zik.android.core.coil.artwork.ArtworkPresentation
import coil3.request.ImageRequest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

import app.n_zik.android.core.coil.ImageCacheFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ArtworkResourcePainterTest {
    @get:Rule val compose = createComposeRule()

    @Test fun aThemeFrameReusesTheRequestButAProfileQualityOrUrlChangeReplacesIt() {
        val application = RuntimeEnvironment.getApplication()
        val frame = mutableIntStateOf(0)
        val url = mutableStateOf<String?>("https://example.org/cover.jpg")
        val profile = mutableStateOf("first")
        val quality = mutableStateOf(ImageCacheFactory.NetworkQuality.LOW)
        lateinit var current: ImageRequest
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        every { appContext() } returns application
        try {
            compose.setContent {
                val tick = frame.intValue
                val request = ArtworkPresentation.rememberThumbnailRequest(
                    url.value, ImageCacheFactory.DownloadDecision(true, quality.value), url, true, profile.value,
                )
                SideEffect { if (tick >= 0) current = request }
            }
            val first = compose.runOnIdle { current.also { frame.intValue++ } }
            compose.runOnIdle { assertSame(first, current); profile.value = "second" }
            val second = compose.runOnIdle {
                assertNotSame(first, current)
                current.also { quality.value = ImageCacheFactory.NetworkQuality.HIGH }
            }
            val third = compose.runOnIdle {
                assertNotSame(second, current)
                current.also { url.value = "https://example.org/other.jpg" }
            }
            compose.runOnIdle { assertNotSame(third, current) }
        } finally {
            unmockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        }
    }

    @Test fun `new artwork slots share one bundled bitmap and retain separate painters`() {
        val application = RuntimeEnvironment.getApplication()
        val track = mutableIntStateOf(0)
        lateinit var painter: Painter
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        every { appContext() } returns application
        try {
            compose.setContent {
                key(track.intValue) {
                    val fallback = ImageCacheFactory.rememberArtworkResourcePainter()
                    SideEffect { painter = fallback }
                }
            }
            val first = compose.runOnIdle {
                assertEquals(Size(1200f, 1200f), painter.intrinsicSize)
                painter.also { track.intValue++ }
            }
            compose.runOnIdle {
                assertNotSame(first, painter)
                assertEquals(first, painter)
            }
        } finally {
            unmockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        }
    }
}
