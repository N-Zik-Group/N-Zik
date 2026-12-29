package app.n_zik.android.feature.player.components.actions

import androidx.annotation.OptIn as AndroidOptIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

import app.n_zik.android.R
import app.n_zik.android.design.glass.policy.GlassSettings

@AndroidOptIn(UnstableApi::class)
internal class PlayerGlassActionGeometryScenarios(
    private val compose: ComposeContentTestRule,
    private val settings: GlassSettings,
) {

    fun `both fifty six dp toolbars preserve glyphs distribution and safe margins`() {
        val glass = mutableStateOf(false)
        val width = mutableStateOf(360.dp)
        val count = mutableStateOf(6)
        val nextSongs = mutableStateOf(false)
        val downloadState = mutableStateOf(Download.STATE_COMPLETED)
        val safeInsets = mutableStateOf(WindowInsets(0.dp))
        compose.setContent {
            PlayerGlassActionAppearance.AppearanceProvider {
                val currentSettings = settings.copy(enabled = glass.value)
                val layout = rememberPlayerActionToolbarLayout(currentSettings)
                Column(Modifier.requiredWidth(width.value)) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Row(Modifier.padding(safeInsets.value.asPaddingValues())
                            .fillMaxWidth(PlayerControlsWidthFraction).height(40.dp).testTag("top.row")) {}
                    }
                    Column(Modifier.fillMaxWidth()
                        .height(layout.hostHeight(if (nextSongs.value) 90.dp else 50.dp))
                        .testTag("geometry.host"), verticalArrangement = Arrangement.SpaceAround) {
                        if (nextSongs.value) Box(Modifier.fillMaxWidth().height(50.dp).testTag("next.preview"))
                        PlayerActionToolbar(List(count.value) { index -> PlayerActionSlot(
                            if (index == 5) "arrow" else index.toString(), nativeHeight = if (index == 1) 20.dp else 24.dp,
                        ) {
                            ToolbarGlyph(index, downloadState.value)
                        } }, Modifier.testTag("geometry"), currentSettings, layout,
                            horizontalInsets = safeInsets.value, landscape = false)
                    }
                }
            }
        }
        for (viewport in listOf(400.dp, 720.dp))
            for (actionCount in listOf(1, 6)) for (state in listOf(Download.STATE_COMPLETED, Download.STATE_QUEUED))
            for (showNext in listOf(false, true)) for (inset in listOf(false, true)) {
            compose.runOnIdle {
                width.value = viewport; count.value = actionCount
                downloadState.value = state; nextSongs.value = showNext; glass.value = false
                safeInsets.value = if (inset) WindowInsets(left = 20.dp, right = 30.dp) else WindowInsets(0.dp)
            }
            assertToolbarLayout(actionCount, showNext, glass, viewport, state, inset)
        }
    }

    fun `landscape panels consume safe insets once and retain twelve dp margins`() {
        val width = mutableStateOf(720.dp)
        val glass = mutableStateOf(true)
        val safeInsets = WindowInsets(left = 20.dp, right = 30.dp)
        compose.setContent {
            PlayerGlassActionAppearance.AppearanceProvider {
                Row(Modifier.requiredWidth(width.value).windowInsetsPadding(safeInsets)) {
                    Box(Modifier.weight(1f).height(82.dp))
                    Box(Modifier.weight(1f).height(82.dp).testTag("landscape.panel")) {
                        PlayerActionToolbar(List(3) { index -> PlayerActionSlot(index.toString()) {
                            PlayerActionIcon(R.drawable.play, Color.White, {},
                                Modifier.size(24.dp).testTag("landscape.glyph.$index"))
                        } }, settings = settings.copy(enabled = glass.value),
                            horizontalInsets = safeInsets, landscape = true)
                    }
                }
            }
        }
        for (viewport in listOf(440.dp, 720.dp)) {
            compose.runOnIdle { width.value = viewport; glass.value = false }
            val original = (0..2).map { compose.onNodeWithTag("landscape.glyph.$it", useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot }
            compose.runOnIdle { glass.value = true }
            val panel = compose.onNodeWithTag("landscape.panel").fetchSemanticsNode().boundsInRoot
            val material = compose.onNodeWithTag("player.actionToolbar.material", useUnmergedTree = true)
                .assertHeightIsEqualTo(56.dp).fetchSemanticsNode().boundsInRoot
            val margin = with(compose.density) { 12.dp.toPx() }
            assertEquals(panel.left + margin, material.left, .5f)
            assertEquals(panel.right - margin, material.right, .5f)
            original.forEachIndexed { index, before ->
                val after = compose.onNodeWithTag("landscape.glyph.$index", useUnmergedTree = true)
                    .fetchSemanticsNode().boundsInRoot
                assertEquals("native panel action center", before.center.x, after.center.x, .5f)
                assertEquals(before.width, after.width, .5f)
            }
        }
    }

    fun `host height uses exact twenty dp slots for both presentations and has no empty increment`() {
        val layout = PlayerActionToolbarLayout()
        assertEquals(82.dp, layout.hostHeight(50.dp))
        layout.reconcile(listOf(PlayerActionSlot("equalizer", 20.dp) {}))
        assertEquals(86.dp, layout.hostHeight(50.dp))
        layout.configure(settings)
        assertEquals(86.dp, layout.hostHeight(50.dp))
        layout.reconcile(emptyList())
        assertEquals(50.dp, layout.hostHeight(50.dp))
    }

    @Composable
    private fun ToolbarGlyph(
        index: Int,
        downloadState: Int,
    ) {
        if (index == 2) PlayerDownloadAction({}, {}, R.drawable.download, Color.White,
            Modifier.size(24.dp).testTag("glyph.$index"), downloadState = downloadState)
        else PlayerActionIcon(R.drawable.play, Color.White, {},
            Modifier.size(if (index == 1) 20.dp else 24.dp).testTag("glyph.$index"))
    }

    private fun assertToolbarLayout(
        actionCount: Int,
        showNext: Boolean,
        glass: MutableState<Boolean>,
        viewport: Dp,
        state: Int,
        inset: Boolean,
    ) {
        val native = (0 until actionCount).map { compose.onNodeWithTag("glyph.$it", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot }
        compose.onNodeWithTag("player.actionToolbar.native", useUnmergedTree = true)
            .assertHeightIsEqualTo(56.dp)
        val preview = if (showNext) compose.onNodeWithTag("next.preview").fetchSemanticsNode().boundsInRoot else null
        compose.onNodeWithTag("geometry.host").assertHeightIsEqualTo(if (showNext) 122.dp else 82.dp)
        compose.runOnIdle { glass.value = true }
        val decorated = (0 until actionCount).map { compose.onNodeWithTag("glyph.$it", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot }
        val top = compose.onNodeWithTag("top.row").fetchSemanticsNode().boundsInRoot
        val host = compose.onNodeWithTag("geometry.host").fetchSemanticsNode().boundsInRoot
        val materialNode = compose.onNodeWithTag("player.actionToolbar.material", useUnmergedTree = true)
        val material = materialNode.assertHeightIsEqualTo(56.dp).fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag("geometry.host").assertHeightIsEqualTo(if (showNext) 122.dp else 82.dp)
        assertEquals(top.left, material.left, .5f)
        assertEquals(top.right, material.right, .5f)
        val actualRow = compose.onNodeWithTag("player.actionToolbar.row", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val rowLeft = actualRow.left
        val rowRight = actualRow.right
        val slots = List(actionCount) { index -> compose.onNodeWithTag("player.actionSlot.$index", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot }
        val context = "viewport=$viewport count=$actionCount state=$state preview=$showNext " +
            "inset=$inset row=$actualRow canvas=$material slots=$slots"
        assertEquals("Both modes keep the glyphs aligned $context", native, decorated)
        if (actionCount > 1) {
            slots.zipWithNext().forEach { (left, right) ->
                assertTrue("Configured action order and nonoverlapping slots are retained $context", left.right <= right.left + 1f)
            }
            assertTrue("SpaceEvenly leaves space at both row ends $context",
                slots.first().left > rowLeft && slots.last().right < rowRight)
        }
        assertToolbarTargets(actionCount, material, context)
        if (showNext) assertEquals(preview, compose.onNodeWithTag("next.preview").fetchSemanticsNode().boundsInRoot)
        assertTrue("material top fits enlarged container", material.top >= host.top - .5f)
        assertTrue("material bottom fits enlarged container", material.bottom <= host.bottom + .5f)
    }

    private fun assertToolbarTargets(
        actionCount: Int,
        material: Rect,
        context: String,
    ) {
        compose.onAllNodes(hasClickAction()).assertCountEquals(actionCount)
        val targets = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().map { it.boundsInRoot }
        targets.forEach { target ->
            assertTrue("Full interaction canvas stays inside the capsule $context target=$target",
                target.left >= material.left - 1f && target.right <= material.right + 1f &&
                    target.top >= material.top - 1f && target.bottom <= material.bottom + 1f)
        }
        targets.zipWithNext().forEach { (left, right) ->
            assertTrue("Adjacent interaction canvases do not overlap $context", left.right <= right.left + 1f)
        }
    }

}
