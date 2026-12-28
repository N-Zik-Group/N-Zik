package app.n_zik.android.design.glass.overlay

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.backdrop.Backdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.design.glass.menu.GlassMenuTriggerState
import app.n_zik.android.design.glass.menu.glassMenuNeighbor

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class GlassOverlayHostTest {
    @Test
    fun overlayPaintAndPaneShareOneReadinessGate() {
        assertEquals(0f, overlayPaneAlpha(false, true, 1f), 0f)
        assertEquals(1f, overlayPaneAlpha(true, true, 0f), 0f)
        assertEquals(0f, overlayPaneAlpha(true, false, -0.1f), 0f)
        assertEquals(0.5f, overlayPaneAlpha(true, false, 0.1f), 0f)
        assertEquals(1f, overlayPaneAlpha(true, false, 0.5f), 0f)
    }

    @Test
    fun sideRailsMirrorTheAnchor() {
        assertEquals(0f, railAnchorFraction(true, LayoutDirection.Ltr), 0f)
        assertEquals(1f, railAnchorFraction(true, LayoutDirection.Rtl), 0f)
        assertEquals(1f, railAnchorFraction(false, LayoutDirection.Ltr), 0f)
        assertEquals(0f, railAnchorFraction(false, LayoutDirection.Rtl), 0f)
    }

    private val glassOverlayDropdownScenarios by lazy { GlassOverlayDropdownScenarios(compose) }

    @Test fun `middle trigger centers its menu while left rail trigger leaves a small gap`() =
        GlassOverlayPlacementScenarios.`middle trigger centers its menu while left rail trigger leaves a small gap`()
    @get:Rule val compose = createComposeRule()

    @Test
    @Config(sdk = [33])
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `native dropdown shares anchored motion and keeps opaque theme when glass is disabled`() {
        glassOverlayDropdownScenarios.assertNativeDropdown(globalGlass = false)
    }

    @Test
    @Config(sdk = [33])
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `disabled dropdown area keeps native theme even while global glass is enabled`() {
        glassOverlayDropdownScenarios.assertNativeDropdown(globalGlass = true)
    }

    @Test
    @Config(sdk = [33])
    fun `overlay menu is constrained above dispatched IME insets`() =
        glassOverlayDropdownScenarios.`overlay menu is constrained above dispatched IME insets`()

    @Test
    fun `real dropdown preserves caller locals while host supplies its sampled backdrop`() =
        glassOverlayDropdownScenarios.`real dropdown preserves caller locals while host supplies its sampled backdrop`()

    @Test
    fun `menu follows Material start alignment and opens above when below cannot fit`() =
        GlassOverlayPlacementScenarios.`menu follows Material start alignment and opens above when below cannot fit`()

    @Test
    fun `placement margin does not shrink or clip a tall menu`() =
        GlassOverlayPlacementScenarios.`placement margin does not shrink or clip a tall menu`()

    @Test
    fun `shared surface opens below or uses the available space above the trigger`() =
        GlassOverlayPlacementScenarios.`shared surface opens below or uses the available space above the trigger`()

    @Test fun `RTL menu opens toward the center from a leading physical edge`() =
        glassOverlayDropdownScenarios.`RTL menu opens toward the center from a leading physical edge`()

    @Test
    fun `surface deforms between trigger and menu with coordinated refraction`() =
        GlassOverlayPlacementScenarios.`surface deforms between trigger and menu with coordinated refraction`()

    @Test
    fun `closing pane returns to relocated sidebar trigger without moving its open target`() =
        GlassOverlayPlacementScenarios.`closing pane returns to relocated sidebar trigger without moving its open target`()

    @Test
    fun `spatial arc shifts aligned corners independently of size and stays inside viewport`() =
        GlassOverlayPlacementScenarios.`spatial arc shifts aligned corners independently of size and stays inside viewport`()

    @Test
    fun `motion eases into the bubble and settles before handing the source back`() =
        GlassOverlayPlacementScenarios.`motion eases into the bubble and settles before handing the source back`()

    @Test
    fun `source remains visible until the measured overlay can take ownership of its pixels`() =
        GlassOverlayPlacementScenarios.`source remains visible until the measured overlay can take ownership of its pixels`()

    @Test
    fun `neighbor pull follows only its owner and survives close reopen until released`() =
        GlassOverlayPlacementScenarios.`neighbor pull follows only its owner and survives close reopen until released`()

    @Test
    fun `neighbor search hit target and semantic bounds move with the pulled rendering`() {
        val trigger = GlassMenuTriggerState()
        val id = Any()
        var clicks = 0
        compose.setContent {
            Box(Modifier.requiredSize(320.dp, 180.dp).testTag("neighbor-root")) {
                Box(
                    Modifier.absoluteOffset(x = 180.dp, y = 20.dp)
                        .glassMenuNeighbor(trigger).size(48.dp)
                        .testTag("neighbor-search").clickable { clicks++ },
                )
            }
        }
        val root = compose.onNodeWithTag("neighbor-root").fetchSemanticsNode().boundsInRoot
        val original = compose.onNodeWithTag("neighbor-search").fetchSemanticsNode().boundsInRoot
        compose.runOnIdle {
            trigger.bounds = Rect(original.right + 8f, original.top, original.right + 8f + original.width, original.bottom)
            trigger.claim(id)
            trigger.updateMenuBounds(id, Rect(original.left - 16f, original.top, trigger.bounds.right, original.bottom + 100f))
        }
        compose.waitForIdle()
        val shifted = compose.onNodeWithTag("neighbor-search").fetchSemanticsNode().boundsInRoot
        assertTrue(shifted.right < original.left)
        compose.onNodeWithTag("neighbor-root").performTouchInput { click(original.center - root.topLeft) }
        compose.runOnIdle { assertEquals("the old location must not remain clickable", 0, clicks) }
        compose.onNodeWithTag("neighbor-root").performTouchInput { click(shifted.center - root.topLeft) }
        compose.runOnIdle { assertEquals(1, clicks) }
        compose.runOnIdle { trigger.release(id) }
        compose.waitForIdle()
        assertEquals(original, compose.onNodeWithTag("neighbor-search").fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithTag("neighbor-root").performTouchInput { click(original.center - root.topLeft) }
        compose.runOnIdle { assertEquals(2, clicks) }
    }

    @Test
    fun `menu morph follows zero small and large user corners with native dimension limits`() =
        GlassOverlayPlacementScenarios.`menu morph follows zero small and large user corners with native dimension limits`()

    @Test
    fun `dropdown keeps exact themed container color and alpha with native unspecified default`() =
        glassOverlayDropdownScenarios.`dropdown keeps exact themed container color and alpha with native unspecified default`()

    @Test
    fun `exit completion cannot clear a newly opened menu or a later exit of the same menu`() =
        GlassOverlayPlacementScenarios.`exit completion cannot clear a newly opened menu or a later exit of the same menu`()

    @Test
    fun `visible nested dropdown source survives while replacement uses its retained underlying scene`() {
        val host = GlassMenuHostState()
        val id = Any()
        lateinit var scene: Backdrop
        lateinit var completedMenu: Backdrop
        compose.setContent {
            scene = rememberLayerBackdrop()
            completedMenu = rememberLayerBackdrop()
        }
        compose.runOnIdle {
            val entry = GlassMenuEntry(id, Rect.Zero, GlassSettings(), {}, {}, shape = RectangleShape, backdrop = scene)
            host.show(entry)
            val source = GlassDropdownBackdropOwner(host, id, scene)
            assertSame(completedMenu, source.resolve(completedMenu))
            host.hide(id)
            assertSame("a successor never samples the animated dropdown being removed", scene, source.resolve(completedMenu))
            host.clear(id)
            assertSame("disposing the dropdown cannot invalidate the successor's source", scene, source.resolve(completedMenu))
            host.show(entry)
            assertSame(completedMenu, source.resolve(completedMenu))
        }
    }

    @Test
    fun `pane matches native intrinsic bounds keeps content size during morph and scrolls to last action`() =
        glassOverlayDropdownScenarios.`pane matches native intrinsic bounds keeps content size during morph and scrolls to last action`()

    @Test
    fun `profile row accepts touches across its full width and height as a long label scrolls`() =
        glassOverlayDropdownScenarios.`profile row accepts touches across its full width and height as a long label scrolls`()

    @Test
    fun `returning source icon stays centered and moves with the shrinking bubble`() =
        glassOverlayDropdownScenarios.`returning source icon stays centered and moves with the shrinking bubble`()

    @Test
    fun `source glyph starts at own button and follows the same pane arc back home`() =
        glassOverlayDropdownScenarios.`source glyph starts at own button and follows the same pane arc back home`()

    @Test
    fun `menu starts at source bounds even when safe viewport excludes its edges`() =
        GlassOverlayPlacementScenarios.`menu starts at source bounds even when safe viewport excludes its edges`()

    @Test
    fun `tall transferred menu scrolls below its own button instead of moving above it`() =
        glassOverlayDropdownScenarios.`tall transferred menu scrolls below its own button instead of moving above it`()

    @Test
    fun `animated close remains mounted and reopening cancels its removal`() =
        glassOverlayDropdownScenarios.`animated close remains mounted and reopening cancels its removal`()

    @Test
    fun `disabled motion removes a dismissed pane immediately`() =
        glassOverlayDropdownScenarios.`disabled motion removes a dismissed pane immediately`()

    @Test
    fun `only the owning source transfers to the menu and closing restores its unchanged hit target`() =
        glassOverlayDropdownScenarios.`only the owning source transfers to the menu and closing restores its unchanged hit target`()

    @Test
    fun `Square sampled image saturation and resolution mappings are exact`() =
        GlassOverlayPlacementScenarios.`Square sampled image saturation and resolution mappings are exact`()
}
