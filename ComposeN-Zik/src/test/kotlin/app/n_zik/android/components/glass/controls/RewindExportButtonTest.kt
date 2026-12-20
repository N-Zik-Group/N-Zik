package app.n_zik.android.components.glass.controls

import java.util.concurrent.TimeUnit
import android.app.Application
import android.os.Looper
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.n_zik.android.R
import app.n_zik.android.components.ui.screens.rewind.RewindPeriod
import app.n_zik.android.components.ui.screens.rewind.emptyRewindData
import app.n_zik.android.components.ui.screens.rewind.slides.LocalRewindTextScale
import app.n_zik.android.components.ui.screens.rewind.slides.RewindFinaleCard
import app.n_zik.android.components.ui.screens.rewind.slides.rememberRewindScale
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.Typography

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RewindExportButtonTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `finale export button opens options and invokes page action`() {
        val context = RuntimeEnvironment.getApplication()
        val shape = RoundedCornerShape(24.dp)
        val appearance = Appearance(
            colorPalette = DefaultDarkColorPalette, typography = Typography.fallback,
            thumbnailShape = shape, uiRoundnessShape = shape, artistThumbnailShape = shape,
        )
        var shares = 0
        compose.setContent {
            CompositionLocalProvider(
                LocalAppearance provides appearance,
                LocalRewindTextScale provides rememberRewindScale(),
            ) {
                RewindFinaleCard(
                    data = emptyRewindData(RewindPeriod.Year(2026)), username = "Listener",
                    page = 15, pageCount = 16, active = true, shareMode = false,
                    onShare = {}, onRestart = {}, onShareSlide = { shares++ },
                )
            }
        }
        // RewindReveal starts after a coroutine delay, which can outlast Compose idleness.
        shadowOf(Looper.getMainLooper()).idleFor(1_080L, TimeUnit.MILLISECONDS)
        compose.mainClock.advanceTimeBy(1_080L + 520L)
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        compose.onNode(hasText(context.getString(R.string.rewind_finale_export_options)) and hasClickAction())
            .assertIsDisplayed().performClick()
        val exportPage = compose.onNodeWithText(context.getString(R.string.rewind_finale_export_page))
        compose.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS)
            exportPage.isDisplayed()
        }
        exportPage.assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(1, shares) }
    }
}
