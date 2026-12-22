package app.n_zik.android.design.loading

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.layout.modifiers.shimmerEffect

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
class ShimmerFadeTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `load reserves space and reverses from the current opacity`() {
        val pending = mutableStateOf(true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Box(Modifier.testTag("slot").background(Color.Black)) {
                ShimmerSlot(pending.value, placeholder = {
                    Box(Modifier.size(48.dp).background(Color.Red))
                }) {
                    Box(Modifier.size(48.dp).background(Color.Blue))
                }
            }
        }
        compose.onNodeWithTag("slot").assertHeightIsEqualTo(48.dp)
        compose.mainClock.advanceTimeBy(96)
        assertTrue(pixel().red in 0.01f..0.99f)
        compose.mainClock.advanceTimeBy(250)
        assertEquals(1f, pixel().red, 0.01f)
        change { pending.value = false }
        compose.mainClock.advanceTimeBy(64)
        val leaving = pixel()
        assertTrue(leaving.red in 0.01f..0.99f)
        assertEquals(0f, leaving.blue, 0.01f)
        change { pending.value = true }
        compose.mainClock.advanceTimeBy(112)
        assertTrue(pixel().red > leaving.red)
        compose.mainClock.advanceTimeBy(250)
        change { pending.value = false }
        compose.mainClock.advanceTimeBy(176)
        val entering = pixel()
        assertEquals(0f, entering.red, 0.01f)
        assertTrue(entering.blue in 0.01f..0.99f)
    }

    @Composable
    private fun RedPlaceholder() {
        CompositionLocalProvider(LocalShimmerPalette provides DefaultDarkColorPalette) {
            Box(Modifier.size(48.dp).shimmerEffect().background(Color.Red))
        }
    }

    private fun pixel(tag: String = "slot"): Color {
        val image = compose.onNodeWithTag(tag).captureToImage().toPixelMap()
        return image[image.width / 2, image.height / 2]
    }

    @Test
    fun `lazy replacement preserves scroll and only fades incoming rows`() {
        val pending = mutableStateOf(true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ShimmerHost {
                val rows = rememberShimmerRows(pending.value, 12)
                LazyColumn(Modifier.size(48.dp).testTag("slot").background(Color.Black)) {
                    items(12, key = { "cached:$it" }, contentType = { "cached" }) {
                        Box(Modifier.size(48.dp).then(rows.modifier(it)).background(Color.Green))
                    }
                    if (pending.value) {
                        item(key = "pending", contentType = "pending") {
                            LazyShimmer(rows) { RedPlaceholder() }
                        }
                    } else {
                        item(key = "ready", contentType = "ready") {
                            Box(Modifier.size(48.dp).then(rows.modifier(12)).background(Color.Blue))
                        }
                    }
                }
            }
        }
        val list = compose.onNodeWithTag("slot")
        list.performScrollToIndex(12)
        compose.mainClock.advanceTimeBy(320)
        assertEquals(1f, pixel().red, 0.01f)
        change { pending.value = false }
        compose.mainClock.advanceTimeBy(64)
        assertTrue(pixel().red in 0.01f..0.99f)
        assertEquals(0f, pixel().blue, 0.01f)
        compose.mainClock.advanceTimeBy(112)
        assertTrue(pixel().blue in 0.01f..0.99f)
        assertEquals(0f, pixel().red, 0.01f)
        list.performScrollToIndex(2)
        compose.mainClock.advanceTimeByFrame()
        assertEquals(1f, pixel().green, 0.01f)
    }

    @Test
    fun `scrolling back keeps the original entrance while a second list starts independently`() {
        val second = mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ShimmerHost {
                val first = rememberShimmerRows(true, 0)
                LazyColumn(Modifier.size(48.dp).testTag("slot").background(Color.Black)) {
                    item(key = "pending", contentType = "pending") {
                        LazyShimmer(first) { RedPlaceholder() }
                    }
                    items(30, key = { "cached:$it" }, contentType = { "cached" }) {
                        Box(Modifier.size(48.dp).background(Color.Green))
                    }
                }
                if (second.value) {
                    val other = rememberShimmerRows(true, 0)
                    LazyColumn(Modifier.size(48.dp).testTag("other").background(Color.Black)) {
                        item(key = "pending", contentType = "pending") {
                            LazyShimmer(other) { RedPlaceholder() }
                        }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(320)
        val list = compose.onNodeWithTag("slot")
        list.performScrollToIndex(25)
        compose.mainClock.advanceTimeBy(64)
        assertEquals(1f, pixel().green, 0.01f)
        list.performScrollToIndex(0)
        compose.mainClock.advanceTimeBy(32)
        assertEquals(1f, pixel().red, 0.01f)
        change { second.value = true }
        compose.mainClock.advanceTimeBy(80)
        assertTrue(pixel("other").red in 0.01f..0.99f)
        assertEquals(1f, pixel().red, 0.01f)
    }

    @Test
    fun `reload fades the last frame without invoking unavailable content`() {
        val model = mutableStateOf<Color?>(Color.Blue)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val current = model.value
            Box(Modifier.testTag("slot").background(Color.Black)) {
                ShimmerSlot(current == null, placeholder = {
                    Box(Modifier.size(48.dp).background(Color.Red))
                }) {
                    Box(Modifier.size(48.dp).testTag("live").background(requireNotNull(current)))
                }
            }
        }
        assertEquals(1f, pixel().blue, 0.01f)
        change { model.value = null }
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithTag("live").assertDoesNotExist()
        val outgoing = pixel()
        assertTrue(outgoing.blue in 0.01f..0.99f)
        assertEquals(0f, outgoing.red, 0.01f)
        compose.mainClock.advanceTimeBy(112)
        assertEquals(0f, pixel().blue, 0.01f)
        assertTrue(pixel().red in 0.01f..0.99f)
        change { model.value = Color.Green }
        compose.mainClock.advanceTimeBy(300)
        assertEquals(1f, pixel().green, 0.01f)
    }

    @Test
    fun `cached rows survive pagination and retry is available during exit`() {
        val pending = mutableStateOf(false)
        var attachments = 0
        var retries = 0
        compose.mainClock.autoAdvance = false
        compose.setContent {
            DisposableEffect(Unit) {
                attachments++
                onDispose { attachments-- }
            }
            BasicText("cached")
            ShimmerSlot(pending.value, placeholder = { BasicText("placeholder") }) {
                BasicText("retry", Modifier.clickable { retries++ })
            }
        }
        val skeleton = compose.onNodeWithText("placeholder", useUnmergedTree = true)
        skeleton.assertDoesNotExist()
        change { pending.value = true }
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("cached").assertIsDisplayed()
        change { pending.value = false }
        compose.mainClock.advanceTimeBy(80)
        skeleton.assertExists()
        compose.onNodeWithText("placeholder").assertDoesNotExist()
        compose.onNodeWithText("retry").performClick()
        compose.mainClock.advanceTimeBy(300)
        skeleton.assertDoesNotExist()
        assertEquals(1, retries)
        assertEquals(1, attachments)
    }

    @Test
    fun `an immediate empty response releases the slot without replaying it`() {
        val pending = mutableStateOf(true)
        var mounted = 0
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ShimmerSlot(pending.value, placeholder = {
                DisposableEffect(Unit) {
                    mounted++
                    onDispose { mounted-- }
                }
                Box(Modifier.size(48.dp))
            }) { BasicText("empty") }
        }
        change { pending.value = false }
        compose.mainClock.advanceTimeBy(48)
        compose.onNodeWithText("empty").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(300)
        compose.runOnIdle { assertEquals(0, mounted) }
    }

    @Test
    fun `disabled motion shows preview immediately and drops it on completion`() {
        val pending = mutableStateOf(true)
        val clock = ShimmerClock(motion = false)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalShimmerClock provides clock) {
                ShimmerFade(pending.value, Modifier.testTag("preview")) { Box(Modifier.size(48.dp)) }
            }
        }
        compose.onNodeWithTag("preview").assertExists()
        change { pending.value = false }
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("preview").assertDoesNotExist()
    }

    private fun change(update: () -> Unit) {
        compose.runOnIdle {
            update()
            Snapshot.sendApplyNotifications()
        }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
    }
}
