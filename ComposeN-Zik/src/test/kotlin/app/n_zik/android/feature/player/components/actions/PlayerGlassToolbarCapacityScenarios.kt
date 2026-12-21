package app.n_zik.android.feature.player.components.actions

import kotlinx.coroutines.flow.map

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

import app.n_zik.android.R
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.feature.player.options.PlayerActionBarWidth

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class PlayerGlassToolbarCapacityScenarios(
    private val compose: ComposeContentTestRule,
    private val settings: GlassSettings,
) {

    fun `spacing leaves wide controls and the scrolling layout in place`() {
        val rowWidth = mutableStateOf(350.dp)
        val wide = mutableStateOf(true)
        val evenlySpaced = mutableStateOf(false)
        val scroll = SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy)
        compose.setContent {
            PlayerGlassActionAppearance.AppearanceProvider {
                Box(Modifier.width(rowWidth.value)) {
                    val actions = List(3) { index ->
                        val wideControl = wide.value && index == 1
                        PlayerActionSlot(index.toString(), spansTwoCells = wideControl) {
                            if (wideControl) Box(Modifier.size(96.dp, 24.dp).testTag("spacing.$index"))
                            else PlayerActionIcon(R.drawable.play, Color.White, {}, Modifier.testTag("spacing.$index"))
                        }
                    }
                    PlayerActionToolbar(actions, settings = settings, horizontalInsets = WindowInsets(0.dp),
                        landscape = true, sparseBottomActionsSpacedEvenly = evenlySpaced.value)
                }
            }
        }

        fun firstBounds() = compose.onNodeWithTag("spacing.0", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot

        compose.onAllNodes(scroll).assertCountEquals(0)
        val wideBounds = firstBounds()
        compose.runOnIdle { evenlySpaced.value = true }
        assertEquals(wideBounds, firstBounds())
        compose.runOnIdle {
            evenlySpaced.value = false
            wide.value = false
            rowWidth.value = 140.dp
        }
        compose.onAllNodes(scroll).assertCountEquals(1)
        val scrolledLayoutBounds = firstBounds()
        compose.runOnIdle { evenlySpaced.value = true }
        compose.onAllNodes(scroll).assertCountEquals(1)
        assertEquals(scrolledLayoutBounds, firstBounds())
        compose.onNodeWithTag("spacing.2", useUnmergedTree = true).performScrollTo()
    }

    fun `toolbar scrolls when the audio video selector consumes a second touch cell`() {
        val glass = mutableStateOf(false)
        val width = mutableStateOf(350.dp)
        val video = mutableStateOf(false)
        val preset = mutableStateOf(PlayerActionBarWidth.Medium)
        val scroll = SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy)
        compose.setContent { PlayerGlassActionAppearance.AppearanceProvider {
            Box(Modifier.width(width.value)) {
                val actions = List(5) { index ->
                    val double = index == 2 && video.value
                    PlayerActionSlot(index.toString(), spansTwoCells = double) {
                        if (double) Box(Modifier.size(96.dp, 24.dp))
                        else PlayerActionIcon(R.drawable.play, Color.White, {})
                    }
                } + PlayerActionSlot("menu") {
                    PlayerActionIcon(R.drawable.play, Color.White, {}, Modifier.testTag("overflow.menu"))
                }
                PlayerActionToolbar(actions, settings = settings.copy(enabled = glass.value),
                    horizontalInsets = WindowInsets(0.dp), landscape = true, widthPreset = preset.value)
            }
        } }
        for (glassEnabled in listOf(false, true)) {
            compose.runOnIdle { glass.value = glassEnabled; width.value = 350.dp; video.value = false }
            compose.onAllNodes(scroll).assertCountEquals(0)
            compose.runOnIdle { video.value = true }
            compose.onAllNodes(scroll).assertCountEquals(1)
            compose.onNodeWithTag("player.actionToolbar.row", useUnmergedTree = true)
                .assertHeightIsEqualTo(56.dp)
            compose.onNodeWithTag("overflow.menu", useUnmergedTree = true).performScrollTo()
            compose.runOnIdle { width.value = 420.dp }
            compose.onAllNodes(scroll).assertCountEquals(0)
            compose.runOnIdle { width.value = 350.dp; video.value = false; preset.value = PlayerActionBarWidth.Small }
            compose.onAllNodes(scroll).assertCountEquals(1)
            compose.onNodeWithTag("overflow.menu", useUnmergedTree = true).performScrollTo()
            compose.runOnIdle { preset.value = PlayerActionBarWidth.Medium }
            compose.onAllNodes(scroll).assertCountEquals(0)
        }
    }

    fun `lower action canvas includes the space beside native glyphs in both modes`() {
        val glass = mutableStateOf(false)
        val clicked = IntArray(6)
        compose.setContent { PlayerGlassActionAppearance.AppearanceProvider {
            Box(Modifier.size(360.dp, 82.dp), contentAlignment = Alignment.Center) {
                PlayerActionToolbar(List(6) { index -> PlayerActionSlot("action.$index") {
                    PlayerActionIcon(R.drawable.play, Color.White, { clicked[index]++ },
                        Modifier.size(24.dp).testTag("canvas.glyph.$index"))
                } }, settings = settings.copy(enabled = glass.value), landscape = true)
            }
        } }
        var baseline: List<androidx.compose.ui.geometry.Rect>? = null
        for (enabled in listOf(false, true)) {
            compose.runOnIdle { glass.value = enabled }
            val glyphs = (0..5).map { compose.onNodeWithTag("canvas.glyph.$it", useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot }
            if (baseline == null) baseline = glyphs else assertEquals("Glyph bounds stay native", baseline, glyphs)
            compose.onAllNodes(hasClickAction()).assertCountEquals(6)
            val surface = compose.onNodeWithTag(if (enabled) "player.actionToolbar.material" else "player.actionToolbar.native",
                useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            for (index in 0..5) {
                val target = compose.onAllNodes(hasClickAction())[index]
                    .assertHeightIsEqualTo(48.dp)
                val bounds = target.fetchSemanticsNode().boundsInRoot
                assertTrue("Every action canvas stays within the toolbar's side margins glass=$enabled index=$index surface=$surface bounds=$bounds",
                    bounds.left >= surface.left - 1f && bounds.right <= surface.right + 1f)
                assertTrue("The capsule contains its full canvas glass=$enabled index=$index surface=$surface bounds=$bounds",
                    bounds.top >= surface.top - 1f && bounds.bottom <= surface.bottom + 1f)
                val availableWidth = minOf(with(compose.density) { 48.dp.toPx() },
                    if (index > 0) glyphs[index].center.x - glyphs[index - 1].center.x else Float.POSITIVE_INFINITY,
                    if (index < glyphs.lastIndex) glyphs[index + 1].center.x - glyphs[index].center.x else Float.POSITIVE_INFINITY)
                assertEquals("Canvas fills available space without overlapping its neighbor", availableWidth, bounds.width, 1f)
                assertEquals(glyphs[index].center.x, bounds.center.x, .5f)
                assertTrue("Canvas extends beyond the original glyph", bounds.left < glyphs[index].left)
                target.performTouchInput { click(androidx.compose.ui.geometry.Offset(2f, center.y)) }
                target.performTouchInput { click(androidx.compose.ui.geometry.Offset(center.x, 2f)) }
            }
        }
        compose.runOnIdle { clicked.forEach { assertEquals("Exactly one action owns both sides of each expanded canvas", 4, it) } }
    }
}
