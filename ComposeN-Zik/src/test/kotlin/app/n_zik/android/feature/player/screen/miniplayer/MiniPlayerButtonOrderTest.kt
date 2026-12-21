package app.n_zik.android.feature.player.screen.miniplayer

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import app.n_zik.android.data.settings.miniPlayerButtonOrderKey
import app.n_zik.android.data.settings.miniPlayerSlot1Key
import app.n_zik.android.data.settings.miniPlayerSlot2Key
import app.n_zik.android.data.settings.miniPlayerSlot3Key
import app.n_zik.android.data.settings.miniPlayerSlot4Key
import app.n_zik.android.data.settings.showMiniPlayerLyricsKey
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class MiniPlayerButtonOrderTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun restoredOrderKeepsTheFirstOccurrenceOfEachButton() {
        val saved = listOf("lyrics", "skip_back")
        val order = parseMiniPlayerOrder("""["lyrics","unknown","skip_back","lyrics"]""")

        assertEquals(saved + defaultMiniPlayerButtonOrder.filterNot { it in saved }, order)
    }

    @Test
    fun legacySlotsAreReadOnlyAndModernPreferencesTakePrecedence() {
        val legacy = mapOf(
            miniPlayerSlot1Key to "AudioOutput",
            miniPlayerSlot2Key to "skip_back",
            miniPlayerSlot3Key to "audio_output",
            miniPlayerSlot4Key to "unknown",
        )
        val configuration = readMiniPlayerButtonConfiguration(legacy)
        assertEquals(listOf("audio_output", "skip_back"), configuration.order.take(2))
        assertEquals(setOf("audio_output", "skip_back"), configuration.visibleIds)

        val modern = readMiniPlayerButtonConfiguration(
            legacy + mapOf(miniPlayerButtonOrderKey to """["lyrics","skip_forward"]""", showMiniPlayerLyricsKey to true),
        )
        assertEquals(listOf("lyrics", "skip_forward"), modern.order.take(2))
        assertEquals(defaultMiniPlayerButtonOrder.take(4).toSet() + "lyrics", modern.visibleIds)
        assertEquals(defaultMiniPlayerButtonOrder, readMiniPlayerButtonConfiguration(legacy + (showMiniPlayerLyricsKey to true)).order)
    }

    @Test
    fun finalActionCanBeReachedAtNarrowWidth() {
        var clicked = -1
        compose.setContent {
            MiniPlayerActionRow(Arrangement.spacedBy(8.dp), Modifier.width(130.dp)) {
                repeat(6) { index ->
                    Box(Modifier.size(36.dp).testTag("action-$index").clickable { clicked = index })
                }
            }
        }
        compose.onNodeWithTag("action-0").assertIsDisplayed()
        compose.onNodeWithTag("action-5").performScrollTo().assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(5, clicked) }
    }
}
