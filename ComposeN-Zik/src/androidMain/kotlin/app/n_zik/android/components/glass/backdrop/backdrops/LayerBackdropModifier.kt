/*
 * Vendored from Kyant0/backdrop v2.0.0 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/backdrop — Copyright 2025 Kyant0, Apache License 2.0
 *
 * Vendored so the library ships as source with this app (binary AARs compiled
 * against older Compose broke at runtime) and to add a backdrop resolution
 * scale for cheaper effect rendering. KMP expect/actual declarations were
 * merged into this single Android source set. Package renamed accordingly.
 */
package app.n_zik.android.components.glass.backdrop.backdrops

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import app.n_zik.android.components.glass.backdrop.internal.recordLayer

/**
 * @param drawOnScreen True to also draw the source content on screen.
 * @param frozen Reuse an existing capture. When drawing on-screen, Compose still draws updated children.
 */
fun Modifier.layerBackdrop(
    backdrop: LayerBackdrop,
    drawOnScreen: Boolean = true,
    frozen: () -> Boolean = { false },
): Modifier = this then LayerBackdropElement(backdrop, frozen, drawOnScreen)

private class LayerBackdropElement(
    val backdrop: LayerBackdrop,
    val frozen: () -> Boolean,
    val drawOnScreen: Boolean,
) : ModifierNodeElement<LayerBackdropNode>() {

    override fun create(): LayerBackdropNode {
        return LayerBackdropNode(backdrop, frozen, drawOnScreen)
    }

    override fun update(node: LayerBackdropNode) {
        if (node.backdrop != backdrop) {
            node.backdrop.layerCoordinates = null
            node.backdrop = backdrop
        }
        node.frozen = frozen
        node.drawOnScreen = drawOnScreen
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "layerBackdrop"
        properties["backdrop"] = backdrop
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LayerBackdropElement) return false

        if (backdrop != other.backdrop) return false
        if (frozen != other.frozen || drawOnScreen != other.drawOnScreen) return false

        return true
    }

    override fun hashCode(): Int {
        return 31 * (31 * backdrop.hashCode() + frozen.hashCode()) + drawOnScreen.hashCode()
    }
}

private class LayerBackdropNode(
    var backdrop: LayerBackdrop,
    var frozen: () -> Boolean,
    var drawOnScreen: Boolean,
) : DrawModifierNode, GlobalPositionAwareModifierNode, Modifier.Node() {

    override fun ContentDrawScope.draw() {
        // Frozen draws can reuse unchanged child RenderNodes instead of re-recording the subtree.
        // On Home, recording took 47ms versus 1.9ms of drawing on the incremental path.
        if (frozen() && backdrop.hasRecording) {
            if (drawOnScreen) backdrop.onDraw(this@draw)
            return
        }
        // When drawing on screen, replay the recording to avoid traversing the source twice.
        // On a Galaxy M34 scrolling Home on v1.4, display-list recording took 38.6ms median (42.9ms p90).
        backdrop.isRecording = true
        try {
            recordLayer(this@LayerBackdropNode, backdrop.graphicsLayer) { backdrop.onDraw(this@draw) }
        } finally {
            backdrop.isRecording = false
        }
        if (drawOnScreen) drawLayer(backdrop.graphicsLayer)
        backdrop.contentRecorded()
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            backdrop.capturesSubtree = true
            backdrop.layerCoordinates = coordinates
        }
    }

    override fun onDetach() {
        backdrop.layerCoordinates = null
    }
}
