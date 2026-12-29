package app.n_zik.android.feature.player.components.timeline

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

import app.n_zik.android.feature.player.options.PlayerControlsType
import app.n_zik.android.feature.player.options.PlayerInfoType
import app.n_zik.android.feature.player.options.PlayerTimelineSize

internal class PlayerTransportBalanceChecks(
    private val compose: ComposeContentTestRule,
) {
    private fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    fun assertBalance(
        portrait: Boolean,
        focused: Boolean,
        controls: PlayerControlsType,
        swapped: Boolean,
        enabled: Boolean,
        size: PlayerTimelineSize,
        info: PlayerInfoType,
        viewportSize: MutableState<Pair<Dp, Dp>>,
        portraitLayout: MutableState<Boolean>,
        translation: MutableState<Float>,
    ) {
        val transport = bounds("player.transport.row")
        val timeline = bounds("player.informationRegion.timeline")
        val metadata = bounds("player.informationRegion.info")
        val toolbar = bounds(if (enabled) "player.actionToolbar.material" else "center.lower.lyrics")
        val padding = with(compose.density) { if (enabled) 10.dp.toPx() else 0f }
        val (above, below) = transportNeighbors(swapped, enabled, metadata, timeline, toolbar, padding)
        val context = "portrait=$portrait glass=$enabled size=$size info=$info controls=$controls swap=$swapped " +
            "above=$above below=$below transport=$transport toolbar=$toolbar"
        val expectedTop = expectedTransportTop(portrait, swapped, enabled, above, below, transport, padding)
        assertEquals("Transport balances against the information edge or time labels within collision bounds $context",
            expectedTop, transport.top, 2f)
        val transportButtons = transportButtons(transport)
        assertEquals("Actual transport click targets retain their configured count $context",
            if (controls == PlayerControlsType.Modern) 3 else 5, transportButtons.size)
        val visibleCenter = (transportButtons.minOf { it.top } + transportButtons.maxOf { it.bottom }) / 2f
        assertEquals("Actual transport glyph/button union is vertically centered $context",
            expectedTop + transport.height / 2f, visibleCenter, 2f)
        assertTrue("Transport stays between its configured neighbors $context",
            transport.top >= above - 1f && transport.bottom <= below + 1f)
        if (focused && !swapped) {
            assertResizeFrames(enabled, viewportSize, portraitLayout)
        }
        if (size == PlayerTimelineSize.Small && info == PlayerInfoType.Essential &&
            controls == PlayerControlsType.Essential && !swapped) {
            assertTranslation(transportButtons, translation, context)
        }
    }

    private fun expectedTransportTop(
        portrait: Boolean,
        swapped: Boolean,
        enabled: Boolean,
        above: Float,
        below: Float,
        transport: Rect,
        padding: Float,
    ): Float {
        val duration = bounds("player.timeline.duration")
        val anchorAbove = when {
            swapped && portrait -> above - padding
            swapped -> above
            enabled -> bounds("player.informationBlock.surface").bottom
            else -> duration.center.y
        }
        val anchorBelow = when {
            swapped && portrait -> bounds("player.seekBar.track").center.y
            swapped && !enabled -> duration.center.y
            else -> below
        }
        val requestedTop = (anchorAbove + anchorBelow - transport.height) / 2f
        val expectedTop = if (below - transport.height >= above)
            requestedTop.coerceIn(above, below - transport.height) else requestedTop
        return expectedTop
    }

    private fun transportButtons(transport: Rect): List<Rect> =
        compose.onAllNodes(hasClickAction(), useUnmergedTree = true)
            .fetchSemanticsNodes().map { it.boundsInRoot }.filter {
                it.center.y >= transport.top - 1f && it.center.y <= transport.bottom + 1f &&
                    it.center.x >= bounds("center.viewport").left && it.center.x <= bounds("center.viewport").right
            }

    private fun assertResizeFrames(
        enabled: Boolean,
        viewportSize: MutableState<Pair<Dp, Dp>>,
        portraitLayout: MutableState<Boolean>,
    ) {
        compose.mainClock.autoAdvance = false
        for ((width, height) in listOf(700.dp to 420.dp, 360.dp to 700.dp,
            620.dp to 380.dp, 360.dp to 700.dp)) {
            compose.runOnIdle {
                viewportSize.value = width to height
                portraitLayout.value = width < height
                Snapshot.sendApplyNotifications()
            }
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            val firstFrameTransport = bounds("player.transport.row")
            val firstFrameDuration = bounds("player.timeline.duration")
            val firstFrameToolbar = bounds(if (enabled)
                "player.actionToolbar.material" else "center.lower.lyrics")
            val firstFrameReference = if (enabled)
                bounds("player.informationBlock.surface").bottom else firstFrameDuration.center.y
            val clearance = if (enabled) firstFrameReference else firstFrameDuration.bottom
            val desired = (firstFrameReference + firstFrameToolbar.top - firstFrameTransport.height) / 2f
            val expected = if (firstFrameToolbar.top - firstFrameTransport.height >= clearance)
                desired.coerceIn(clearance, firstFrameToolbar.top - firstFrameTransport.height) else desired
            assertEquals("First frame after player resize $width x $height glass=$enabled",
                expected, firstFrameTransport.top, 2f)
            assertTrue("First frame transport does not pile into metadata after resize",
                firstFrameTransport.top >= bounds("player.informationRegion.info").bottom - 1f)
            compose.mainClock.advanceTimeByFrame()
        }
        compose.mainClock.autoAdvance = true
    }

    private fun assertTranslation(
        transportButtons: List<Rect>,
        translation: MutableState<Float>,
        context: String,
    ) {
        val viewport = bounds("center.viewport")
        val before = transportButtons.map { it.translate(-viewport.left, -viewport.top) }
        for (progress in listOf(0f, .25f, .75f, 1f, .75f, .25f, 0f)) {
            compose.runOnIdle { translation.value = progress }
            val movedViewport = bounds("center.viewport")
            val movedTransport = bounds("player.transport.row")
            val movedButtons = compose.onAllNodes(hasClickAction(), useUnmergedTree = true)
                .fetchSemanticsNodes().map { it.boundsInRoot }.filter {
                    it.center.y >= movedTransport.top - 1f && it.center.y <= movedTransport.bottom + 1f &&
                        it.center.x >= movedViewport.left && it.center.x <= movedViewport.right
                }
            assertEquals("Opening/closing preserves all relative button rectangles progress=$progress $context",
                before, movedButtons.map { it.translate(-movedViewport.left, -movedViewport.top) })
            assertEquals("Only the player translation moves the actual buttons progress=$progress $context",
                transportButtons.first().top + with(compose.density) { (16.dp * progress).toPx() },
                movedButtons.first().top, 1f)
        }
    }

    private fun transportNeighbors(
        swapped: Boolean,
        enabled: Boolean,
        metadata: Rect,
        timeline: Rect,
        toolbar: Rect,
        padding: Float,
    ): Pair<Float, Float> {
        val infoCapsules = compose.onAllNodes(hasTestTag("player.infoRail.surface"), useUnmergedTree = true)
            .fetchSemanticsNodes().map { it.boundsInRoot }
        val timeCapsules = compose.onAllNodes(hasTestTag("player.skipTime.material"), useUnmergedTree = true)
            .fetchSemanticsNodes().map { it.boundsInRoot }
        val above = if (swapped) maxOf(metadata.bottom, infoCapsules.maxOfOrNull { it.bottom } ?: metadata.bottom) + padding
            else if (enabled) bounds("player.informationBlock.surface").bottom else maxOf(metadata.bottom, timeline.bottom)
        val below = if (swapped) minOf(timeline.top, timeCapsules.minOfOrNull { it.top } ?: timeline.top) - padding
            else toolbar.top
        return above to below
    }
}
