package app.n_zik.android.feature.player.components.actions

import kotlinx.coroutines.flow.map

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

import app.n_zik.android.R
import app.n_zik.android.design.glass.policy.GlassSettings

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class PlayerGlassActionGestureScenarios(
    private val compose: ComposeContentTestRule,
    private val settings: GlassSettings,
) {

    fun `group owns one click long click and disabled target per action in both modes`() {
        val glass = mutableStateOf(true)
        var clicks = 0
        var holds = 0
        var disabled = 0
        var queue = 0
        compose.setContent {
            PlayerGlassActionAppearance.AppearanceProvider {
                Box(Modifier.width(280.dp).clickable { queue++ }) {
                    PlayerActionToolbar(listOf(
                        PlayerActionSlot("lyrics") { PlayerActionIcon(R.drawable.play, Color.White,
                            { clicks++ }, Modifier.size(24.dp), onLongClick = { holds++ }) },
                        PlayerActionSlot("shuffle") { PlayerActionIcon(R.drawable.shuffle, Color.Gray,
                            { disabled++ }, Modifier.size(24.dp), enabled = false) },
                    ), settings = settings.copy(enabled = glass.value))
                }
            }
        }
        for (enabled in listOf(true, false)) {
            compose.runOnIdle { glass.value = enabled }
            // The first click node is the queue parent. Child presses must not reach it.
            compose.onAllNodes(hasClickAction(), useUnmergedTree = true).assertCountEquals(3)
            compose.onAllNodes(hasClickAction(), useUnmergedTree = true)[1].performTouchInput { click() }
            compose.onAllNodes(hasClickAction(), useUnmergedTree = true)[1].performTouchInput { longClick() }
            compose.onAllNodes(hasClickAction(), useUnmergedTree = true)[2].assertIsNotEnabled()
                .performTouchInput { click() }
        }
        compose.runOnIdle { assertEquals(2, clicks); assertEquals(2, holds); assertEquals(0, disabled); assertEquals(0, queue) }
    }

    fun `glass action drag stays on its button while outside gesture can open queue`() {
        var queueDrags = 0
        compose.setContent {
            PlayerGlassActionAppearance.AppearanceProvider {
                Box(Modifier.size(200.dp, 100.dp).testTag("queue.drag.surface").pointerInput(Unit) {
                    detectVerticalDragGestures { change, amount ->
                        change.consume()
                        if (amount < 0f) queueDrags++
                    }
                }) {
                    PlayerActionToolbar(listOf("a", "b").map { id -> PlayerActionSlot(id) {
                        PlayerActionIcon(R.drawable.play, Color.White, {}, Modifier.size(24.dp))
                    } }, settings = settings)
                }
            }
        }
        compose.onAllNodes(hasClickAction())[0].performTouchInput { swipeUp() }
        compose.runOnIdle { assertEquals(0, queueDrags) }
        compose.onNodeWithTag("queue.drag.surface").performTouchInput {
            swipe(androidx.compose.ui.geometry.Offset(190f, 95f), androidx.compose.ui.geometry.Offset(190f, 65f), 300)
        }
        compose.runOnIdle { assertTrue(queueDrags > 0) }
    }

    fun `queue tap feedback keeps each toolbar button clickable in both modes`() {
        val glass = mutableStateOf(false)
        val interaction = MutableInteractionSource()
        var opens = 0
        var buttonClicks = 0
        compose.setContent { PlayerGlassActionAppearance.AppearanceProvider {
            Box(Modifier.size(300.dp, 100.dp).background(Color.Black)
                .playerActionQueueTap(true, interaction) { opens++ }.testTag("queue.canvas"),
                contentAlignment = Alignment.Center) {
                PlayerActionToolbar(listOf("lyrics", "menu").map { id -> PlayerActionSlot(id) {
                    PlayerActionIcon(R.drawable.play, Color.White, { buttonClicks++ },
                        Modifier.size(24.dp).testTag("queue.button.$id"))
                } }, settings = settings.copy(enabled = glass.value), landscape = true, queueTapInteraction = interaction)
            }
        } }
        for (enabled in listOf(false, true)) {
            compose.runOnIdle { glass.value = enabled }
            compose.onNodeWithTag("queue.button.lyrics", useUnmergedTree = true).performTouchInput { click() }
            compose.onNodeWithTag("queue.button.menu", useUnmergedTree = true).performTouchInput { click() }
            val host = compose.onNodeWithTag("queue.canvas")
            val before = host.captureToImage().toPixelMap()
            host.performTouchInput { down(androidx.compose.ui.geometry.Offset(center.x, 2f)) }
            compose.mainClock.advanceTimeBy(200)
            val pressed = host.captureToImage().toPixelMap()
            for (x in 0 until before.width) for (y in 0 until minOf(10, before.height))
                assertEquals("Empty-space press paints no full-width queue indication glass=$enabled", before[x, y], pressed[x, y])
            host.performTouchInput { up() }
        }
        compose.runOnIdle {
            assertEquals(2, opens)
            assertEquals(4, buttonClicks)
        }
    }

    fun `queue swipe respects changes while tap remains available`() {
        val swipeEnabled = mutableStateOf(false)
        var taps = 0
        var swipes = 0
        compose.setContent {
            Box(Modifier.size(160.dp)
                .playerActionQueueTap(enabled = true) { taps++ }
                .playerActionQueueSwipe(swipeEnabled.value) { swipes++ }
                .testTag("queue-gestures"),
            )
        }
        val panel = compose.onNodeWithTag("queue-gestures")
        panel.performTouchInput { swipeUp() }
        compose.runOnIdle {
            assertEquals(0, taps)
            assertEquals(0, swipes)
            swipeEnabled.value = true
        }
        panel.performTouchInput { swipeUp() }
        compose.runOnIdle {
            assertEquals(0, taps)
            assertEquals(1, swipes)
            swipes = 0
            swipeEnabled.value = false
        }
        panel.performTouchInput { swipeUp() }
        panel.performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(1, taps)
            assertEquals(0, swipes)
        }
    }
}
