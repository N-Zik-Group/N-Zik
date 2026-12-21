package app.n_zik.android.components.player.controls

import java.util.concurrent.TimeUnit

import android.content.SharedPreferences
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.robolectric.Shadows.shadowOf

import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassAreaMode
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.policy.glassEnabledKey
import app.n_zik.android.core.settings.preferences

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
internal class PlayerTransportFilmScenarios(
    private val compose: ComposeContentTestRule,
    private val player: Player,
    private val preferences: SharedPreferences,
    private val material: PlayerTransportMaterialScenarios,
) {

    fun `small transport draws one bounded highlight and keeps its native hit slot fixed`() {
        preferences.edit().putBoolean(glassEnabledKey, true).commit()
        val source = MutableInteractionSource()
        var clicks = 0
        compose.mainClock.autoAdvance = false
        compose.setContent {
            material.AppearanceProvider {
                Box(Modifier.size(80.dp).background(Color.Black).testTag("feedback.host"), contentAlignment = Alignment.Center) {
                    PlayerTransportSmallControl("feedback", interactionSource = source, settings = GlassSettings(
                        film = 0f, rim = 0f, blur = 0f, tintStrength = 0f)) {
                        PlayerTransportIconButton({ clicks++ }, app.n_zik.android.R.drawable.play,
                            Color.Transparent, source, Modifier.size(26.dp).testTag("feedback.icon"))
                    }
                }
            }
        }
        val icon = compose.onNodeWithTag("feedback.icon")
        val originalBounds = icon.fetchSemanticsNode().boundsInRoot
        icon.performTouchInput { down(center) }
        shadowOf(Looper.getMainLooper()).idleFor(150, TimeUnit.MILLISECONDS)
        compose.mainClock.advanceTimeBy(300)
        assertEquals(originalBounds, icon.fetchSemanticsNode().boundsInRoot)
        val pixels = compose.onNodeWithTag("feedback.host").captureToImage().toPixelMap()
        val center = pixels[pixels.width / 2, pixels.height / 2]
        assertTrue("One highlight paints once across surface and glyph", center.red > .15f && center.red < .30f)
        assertEquals("Highlight cannot cover the surrounding touch space", Color.Black,
            pixels[2, pixels.height / 2])
        assertEquals("Rounded pane corners stay outside the highlight", Color.Black,
            pixels[pixels.width / 2 - 24, pixels.height / 2 - 24])
        icon.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(1500)
        compose.runOnIdle { assertEquals(1, clicks) }
        compose.onAllNodes(hasClickAction())[0].performTouchInput { click(Offset(1f, this.center.y)) }
        compose.mainClock.advanceTimeBy(1500)
        compose.runOnIdle { assertEquals("The enlarged canvas edge is actionable", 2, clicks) }
    }

    fun `small transport controls keep the contour envelope in contour only mode`() {
        compose.setContent {
            material.AppearanceProvider {
                Box(Modifier.size(70.dp).background(Color.Black), contentAlignment = Alignment.Center) {
                    PlayerTransportSmallControl("contour", settings = GlassSettings(
                        areaModes = mapOf(GlassArea.ActionButtons to GlassAreaMode.ContourOnly))) {
                        Box(Modifier.size(26.dp).testTag("contour.slot"))
                    }
                }
            }
        }
        compose.onNodeWithTag("player.transport.contour.material")
            .assertWidthIsEqualTo(46.dp).assertHeightIsEqualTo(46.dp)
        compose.onNodeWithTag("contour.slot").assertWidthIsEqualTo(26.dp).assertHeightIsEqualTo(26.dp)
    }

    fun `small surface has one uniform film across glyph slot and overdraw`() {
        compose.setContent {
            material.AppearanceProvider {
                Box(Modifier.size(70.dp).background(Color.Black), contentAlignment = Alignment.Center) {
                    PlayerTransportSmallControl("fixture", settings = GlassSettings(
                        film = .5f, rim = 0f, tintStrength = 0f, blur = 0f)) {
                        Box(Modifier.size(26.dp))
                    }
                }
            }
        }
        val material = compose.onNodeWithTag("player.transport.fixture.material")
            .assertWidthIsEqualTo(46.dp).assertHeightIsEqualTo(46.dp)
        val pixels = material.captureToImage().toPixelMap()
        val center = pixels[pixels.width / 2, pixels.height / 2]
        val overdraw = pixels[4, pixels.height / 2]
        assertEquals(center.red, overdraw.red, .02f)
        assertEquals(center.green, overdraw.green, .02f)
        assertEquals(center.blue, overdraw.blue, .02f)
    }
}
