package app.n_zik.android.feature.player.screen.miniplayer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

import app.n_zik.android.feature.settings.components.common.search.settingsEntrySearchIndex
import app.n_zik.android.feature.player.options.BackgroundProgress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], qualifiers = "en-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiniPlayerProgressLineTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `bottom line is the fifth searchable progress choice`() {
        val resources = RuntimeEnvironment.getApplication().resources
        assertEquals(BackgroundProgress.MiniPlayerLine, BackgroundProgress.entries[4])
        val matches = settingsEntrySearchIndex(resources).search("bottom line")
        assertTrue(matches.any { it.id == "appearance.player_behavior_and_visuals.background_progress_bar" })
    }

    @Test
    fun `line follows control color and playback at the bottom of both sizes without a click target`() {
        val compact = mutableStateOf(false)
        val accent = mutableStateOf(Color.Red)
        val progress = mutableFloatStateOf(.5f)
        compose.setContent {
            Spacer(
                Modifier.size(if (compact.value) 80.dp else 240.dp, if (compact.value) 48.dp else 64.dp)
                    .background(Color.Black)
                    .miniPlayerProgressLine({ progress.floatValue }) { accent.value }
                    .testTag("line")
            )
        }
        val node = compose.onNodeWithTag("line").assertHasNoClickAction()
        fun checkLine(color: Color, width: Int) {
            val pixels = node.captureToImage().toPixelMap()
            val bottom = pixels.height - 1
            assertEquals(Color.Black, pixels[0, bottom - 2])
            assertEquals(color, pixels[0, bottom - 1])
            assertEquals(color, pixels[width - 1, bottom])
            assertEquals(Color.Black, pixels[width, bottom])
        }
        checkLine(Color.Red, 120)
        compose.runOnIdle {
            compact.value = true
            accent.value = Color.Green
            progress.floatValue = .25f
        }
        checkLine(Color.Green, 20)
        compose.runOnIdle { progress.floatValue = 0f }
        val empty = node.captureToImage().toPixelMap()
        assertEquals(Color.Black, empty[0, empty.height - 1])
    }
}
