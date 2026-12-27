package app.n_zik.android.feature.player.components.information

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.R
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.GlassQuality
import app.n_zik.android.design.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerTitleBadgesTest {
    @get:Rule val compose = createComposeRule()

    @Test fun miniBadgeHandoffWaitsForTheStreamEvenWithCachedArtworkAndExpiresOnFailure() {
        val track = mutableStateOf("first")
        val missing = mutableStateOf(true)
        var held = false
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val value = app.n_zik.android.feature.player.screen.miniplayer.rememberMiniBadgeHold(
                track.value, artworkPending = false, qualityPending = missing.value,
            )
            androidx.compose.runtime.SideEffect { held = value }
        }
        fun frames(count: Int) = repeat(count) {
            compose.runOnIdle { Snapshot.sendApplyNotifications() }
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        }
        frames(2)
        compose.runOnIdle { assertTrue(!held); track.value = "second" }
        frames(10)
        compose.runOnIdle { assertTrue(held); missing.value = false }
        frames(8)
        compose.runOnIdle { assertTrue(!held); track.value = "third"; missing.value = true }
        frames(10)
        compose.runOnIdle { assertTrue(held) }
        frames(25)
        compose.runOnIdle { assertTrue(!held) }
        compose.mainClock.autoAdvance = true
    }

    @Test fun nativeTitleBadgesUseAccent() = checkBadges(glass = false)

    @Test fun glassExplicitMatchesNeutralSongBadgeAndShuffleKeepsAccent() = checkBadges(glass = true)

    @Test fun titleBadgeSlotsWaitForArtworkAndRetireTheirSpacingTogether() {
        val artworkRunning = mutableStateOf(false)
        val visible = mutableStateOf(true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(
                LocalGlassPreviewSettings provides GlassSettings(enabled = false),
                LocalAppearance provides Appearance(DefaultDarkColorPalette, Typography.fallback, CircleShape, CircleShape, CircleShape),
            ) {
                Column {
                    for (badges in listOf("smart", "explicit", "both")) {
                        Row {
                            PlayerTitleBadges(visible.value && badges != "explicit", visible.value && badges != "smart",
                                18.dp, passiveExplicit = true, artworkTransitionRunning = artworkRunning.value)
                            Box(Modifier.size(12.dp).testTag("title.$badges"))
                        }
                    }
                }
            }
        }
        fun titleX(badges: String) = compose.onNodeWithTag("title.$badges").fetchSemanticsNode().boundsInRoot.left
        fun frame() {
            compose.runOnIdle { Snapshot.sendApplyNotifications() }
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        }
        val initial = titleX("smart")
        compose.runOnIdle { artworkRunning.value = true; visible.value = false }
        repeat(6) { frame() }
        assertEquals(initial, titleX("smart"), 0f)
        assertEquals(initial * 2, titleX("both"), 0f)
        compose.runOnIdle { visible.value = true }
        frame()
        compose.runOnIdle { visible.value = false; artworkRunning.value = false }
        val closing = mutableListOf(initial)
        repeat(45) {
            frame()
            val smart = titleX("smart")
            assertEquals(smart, titleX("explicit"), 0f)
            assertEquals(smart * 2, titleX("both"), 1f)
            closing.add(smart)
        }
        assertTrue(closing.any { it > 0f && it < initial })
        assertEquals(0f, closing.last(), 0f)
        assertTrue("The last frame includes no leftover gap: $closing", closing.last { it > 0f } <= 1f)
    }

    private fun checkBadges(glass: Boolean) {
        val recommended = mutableStateOf(true)
        compose.setContent {
            CompositionLocalProvider(
                LocalGlassPreviewSettings provides GlassSettings(enabled = glass, quality = GlassQuality.Performance, rim = 0f),
                LocalAppearance provides Appearance(
                    DefaultDarkColorPalette.copy(accent = Color.Green), Typography.fallback, CircleShape, CircleShape, CircleShape,
                ),
            ) {
                Row(Modifier.background(Color.Black), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    PlayerTitleBadges(recommended.value, true, 18.dp, passiveExplicit = true)
                }
            }
        }
        val context = ApplicationProvider.getApplicationContext<Application>()
        val shuffle = compose.onNodeWithContentDescription(context.getString(R.string.recommendations_action_smart_shuffle))
        val explicit = compose.onNodeWithContentDescription(context.getString(R.string.common_content_explicit_label))
        assertTrue(shuffle.fetchSemanticsNode().boundsInRoot.right < explicit.fetchSemanticsNode().boundsInRoot.left)
        for (badge in listOf(shuffle, explicit)) {
            val pixels = badge.captureToImage().toPixelMap()
            assertTrue((0 until pixels.width).any { x -> (0 until pixels.height).any { y ->
                val pixel = pixels[x, y]
                if (glass && badge === explicit) {
                    pixel.green > .7f && pixel.red > .7f && pixel.blue > .7f
                } else pixel.green > .8f && pixel.red < .1f && pixel.blue < .1f
            } })
        }
        compose.runOnIdle { recommended.value = false }
        shuffle.assertDoesNotExist()
        explicit.assertExists()
    }
}
