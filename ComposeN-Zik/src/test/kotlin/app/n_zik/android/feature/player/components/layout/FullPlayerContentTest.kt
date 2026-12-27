package app.n_zik.android.feature.player.components.layout

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class FullPlayerContentTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun preparesOnceAfterSettlingAndReusesTheSceneUntilDismissal() {
        var media by mutableStateOf<String?>(null)
        var expanded by mutableStateOf(false)
        var present by mutableStateOf(true)
        var mounts = 0
        var disposals = 0
        compose.setContent {
            if (present) {
                FullPlayerContent(media, expanded, pendingAction = false) {
                    DisposableEffect(Unit) {
                        mounts++
                        onDispose { disposals++ }
                    }
                    Box(Modifier.size(24.dp).testTag("full"))
                }
            }
        }
        compose.onNodeWithTag("full").assertDoesNotExist()
        compose.runOnIdle { media = "first" }
        compose.onNodeWithTag("full").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(1, mounts)
            media = null
            expanded = true
        }
        compose.onNodeWithTag("full").assertIsDisplayed()
        compose.runOnIdle {
            expanded = false
            media = "next"
        }
        compose.runOnIdle {
            assertEquals(1, mounts)
            assertEquals(0, disposals)
            present = false
        }
        compose.runOnIdle { assertEquals(1, disposals) }
    }

    @Test
    fun draggingBeforeIdleOpensTheCurrentTrackAndNeverDisplaysStaleContent() {
        var track by mutableStateOf("first")
        var drag by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val current = track
            FullPlayerContent(current.takeUnless { drag }, drag, pendingAction = false) {
                Box(Modifier.size(24.dp).testTag(current))
            }
        }
        compose.runOnIdle {
            track = "second"
            drag = true
        }
        compose.mainClock.advanceTimeBy(48)
        compose.onNodeWithTag("second").assertIsDisplayed()
        compose.onNodeWithTag("first").assertDoesNotExist()
        compose.mainClock.autoAdvance = true
        compose.onNodeWithTag("first").assertDoesNotExist()
    }

    @Test
    fun dismissalBeforePreparationCancelsTheHiddenSceneAndAllowsTheNextTrack() {
        var media by mutableStateOf<String?>("first")
        val mounted = mutableListOf<String>()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            media?.let { current ->
                FullPlayerContent(current, aboveMini = false, pendingAction = false) {
                    DisposableEffect(Unit) {
                        mounted += current
                        onDispose { }
                    }
                    Box(Modifier.size(24.dp).testTag(current))
                }
            }
        }
        compose.runOnIdle { media = null }
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithTag("first").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(emptyList<String>(), mounted)
            media = "second"
        }
        compose.mainClock.autoAdvance = true
        compose.onNodeWithTag("second").assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf("second"), mounted) }
    }

    @Test
    fun pendingActionOpensImmediatelyWithoutASettledMini() {
        var action by mutableStateOf(false)
        compose.setContent {
            FullPlayerContent(null, aboveMini = false, pendingAction = action) {
                Box(Modifier.size(24.dp).testTag("full"))
            }
        }
        compose.onNodeWithTag("full").assertDoesNotExist()
        compose.runOnIdle { action = true }
        compose.onNodeWithTag("full").assertIsDisplayed()
        compose.runOnIdle { action = false }
        compose.onNodeWithTag("full").assertIsDisplayed()
    }
}
