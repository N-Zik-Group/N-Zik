package app.n_zik.android.legacyoffmain.player

import android.app.Application
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.themed.n_zik.screen.player.timeline.timelineOutlineColor

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class DurationIndicatorOutlineOffMainTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `timeline honors the outline opt-out and effective palette tone`() {
        var outlines = emptyList<Color>()
        compose.setContent {
            outlines = listOf(
                timelineOutlineColor(false, false),
                timelineOutlineColor(false, true),
                timelineOutlineColor(true, false),
                timelineOutlineColor(true, true),
            )
        }
        compose.runOnIdle {
            assertEquals(
                listOf(Color.Transparent, Color.Transparent, Color.White.copy(alpha = .5f), Color.Black.copy(alpha = .5f)),
                outlines,
            )
        }
    }
}
