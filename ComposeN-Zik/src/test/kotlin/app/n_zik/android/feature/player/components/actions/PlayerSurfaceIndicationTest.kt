package app.n_zik.android.feature.player.components.actions

import java.util.concurrent.TimeUnit

import android.app.Application
import android.os.Looper
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

import app.n_zik.android.R
import app.n_zik.android.design.glass.feedback.GlassHighlightNode
import app.n_zik.android.design.glass.feedback.GlassRippleProvider
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassAreaMode
import app.n_zik.android.design.glass.policy.GlassQuality
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.design.glass.queue.GlassQueueToolbar
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.feature.player.components.information.PlayerInfoIconButton
import app.n_zik.android.feature.player.components.information.PlayerInformationFavoriteAction
import app.n_zik.android.feature.player.components.queue.PlayerWhatsNextAction

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [32])
class PlayerSurfaceIndicationTest {
    @get:Rule val compose = createComposeRule()

    private val controls = listOf("queue", "plate", "cell", "next", "favorite", "album", "artist")
    private val clicks = mutableListOf<String>()
    private val nodes = mutableListOf<GlassHighlightNode>()
    private val settings = GlassSettings(
        quality = GlassQuality.Performance,
        areaModes = mapOf(GlassArea.ActionButtons to GlassAreaMode.Disabled, GlassArea.Menus to GlassAreaMode.ContourOnly),
        jellyEnabled = false,
    )

    @Test
    fun `one global highlight follows each press even without a glass material`() {
        compose.setContent {
            Surfaces(settings) {
                val indication = LocalIndication.current as IndicationNodeFactory
                val recorder = remember(indication) { RecordingIndication(indication) { nodes.add(it) } }
                CompositionLocalProvider(LocalIndication provides recorder) { Controls() }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        controls.forEach { name ->
            val owner = compose.onNodeWithTag(name)
            owner.performTouchInput { down(center) }
            shadowOf(Looper.getMainLooper()).idleFor(150, TimeUnit.MILLISECONDS)
            compose.mainClock.advanceTimeBy(350)
            compose.runOnIdle {
                assertEquals(name, 1, nodes.count { (it.highlight?.pressProgress ?: 0f) > .1f })
            }
            owner.performTouchInput { cancel() }
            compose.mainClock.advanceTimeBy(1300)
            compose.runOnIdle {
                assertTrue(name, nodes.all { (it.highlight?.pressProgress ?: 0f) < .02f })
            }
            owner.performTouchInput { click() }
            compose.mainClock.advanceTimeBy(1300)
        }
        compose.runOnIdle { assertEquals(controls, clicks) }
    }

    @Test
    fun `disabling ripple keeps each original native press source and a single click`() =
        assertNativeSources(settings.copy(rippleEnabled = false))

    @Test
    fun `zero ripple intensity preserves native feedback when action surfaces are disabled`() =
        assertNativeSources(settings.copy(rippleIntensity = 0f))

    private fun assertNativeSources(options: GlassSettings) {
        val nativeSources = mutableSetOf<InteractionSource>()
        val native = object : IndicationNodeFactory {
            override fun equals(other: Any?) = this === other
            override fun hashCode() = System.identityHashCode(this)
            override fun create(interactionSource: InteractionSource): DelegatableNode {
                nativeSources.add(interactionSource)
                return object : Modifier.Node() {}
            }
        }
        compose.setContent {
            CompositionLocalProvider(LocalIndication provides native) {
                Surfaces(options) { Controls() }
            }
        }
        controls.forEach { name -> compose.onNodeWithTag(name).performTouchInput { click() } }
        compose.runOnIdle {
            assertEquals(controls, clicks)
            assertEquals(controls.size, nativeSources.size)
        }
    }

    @Composable
    private fun Surfaces(settings: GlassSettings, content: @Composable () -> Unit) {
        val appearance = Appearance(DefaultDarkColorPalette, Typography.fallback, CircleShape, RoundedCornerShape(8.dp), CircleShape)
        CompositionLocalProvider(LocalAppearance provides appearance, LocalGlassPreviewSettings provides settings) {
            GlassRippleProvider(settings, content)
        }
    }

    @Composable
    private fun Controls() {
        val queue = remember { MutableInteractionSource() }
        val plate = remember { MutableInteractionSource() }
        Column {
            GlassQueueToolbar(
                modifier = Modifier.size(120.dp, 44.dp).testTag("queue").playerActionQueueTap(true, queue) { clicks.add("queue") },
                tapInteraction = queue,
            ) {}
            Box(
                Modifier.size(120.dp, 44.dp).testTag("plate")
                    .playerActionQueueTap(true, plate) { clicks.add("plate") }
                    .playerActionTapFeedback(plate, RoundedCornerShape(12.dp), material = false),
            )
            Box(Modifier.size(56.dp).testTag("cell"), contentAlignment = Alignment.Center) {
                PlayerPlacedTopAction(PlayerActionSlot("test") {
                    PlayerActionCell(enabled = true, onClick = { clicks.add("cell") }) {}
                }, settings)
            }
            Box(Modifier.testTag("next")) {
                PlayerWhatsNextAction(R.drawable.play, Color.White, { clicks.add("next") })
            }
            Box(Modifier.size(56.dp).testTag("favorite"), contentAlignment = Alignment.Center) {
                PlayerInformationFavoriteAction(R.drawable.play, Color.White, { clicks.add("favorite") })
            }
            Box(Modifier.size(56.dp).testTag("album"), contentAlignment = Alignment.Center) {
                PlayerInfoIconButton({ clicks.add("album") }, R.drawable.album, Color.White, Modifier.size(26.dp))
            }
            Box(Modifier.size(56.dp).testTag("artist"), contentAlignment = Alignment.Center) {
                PlayerInfoIconButton({ clicks.add("artist") }, R.drawable.person, Color.White, Modifier.size(24.dp))
            }
        }
    }

    private class RecordingIndication(
        private val indication: IndicationNodeFactory,
        private val onCreate: (GlassHighlightNode) -> Unit,
    ) : IndicationNodeFactory {
        override fun equals(other: Any?) = this === other
        override fun hashCode() = System.identityHashCode(this)
        override fun create(interactionSource: InteractionSource): DelegatableNode =
            (indication.create(interactionSource) as GlassHighlightNode).also(onCreate)
    }
}
