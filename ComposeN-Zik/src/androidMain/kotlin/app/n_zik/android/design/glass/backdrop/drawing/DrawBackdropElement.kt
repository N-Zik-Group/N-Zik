/*
 * Vendored from Kyant0/backdrop v2.0.0 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/backdrop - Copyright 2025 Kyant0, Apache License 2.0
 *
 * Vendored so the library ships as source with this app (binary AARs compiled
 * against older Compose broke at runtime) and to add a backdrop resolution
 * scale for cheaper effect rendering. KMP expect/actual declarations were
 * merged into this single Android source set. Package renamed accordingly.
 */
package app.n_zik.android.design.glass.backdrop.drawing

import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo

import app.n_zik.android.design.glass.backdrop.backdrops.LayerBackdrop
import app.n_zik.android.design.glass.backdrop.internal.ShapeProvider
import app.n_zik.android.design.glass.backdrop.Backdrop
import app.n_zik.android.design.glass.backdrop.shaders.BackdropEffectScope

internal class DrawBackdropElement(
    val backdrop: Backdrop,
    val shapeProvider: ShapeProvider,
    val effects: BackdropEffectScope.() -> Unit,
    val layerBlock: (GraphicsLayerScope.() -> Unit)?,
    val exportedBackdrop: LayerBackdrop?,
    val compositingStrategy: CompositingStrategy,
    val onDrawBehind: (DrawScope.() -> Unit)?,
    val onDrawBackdrop: DrawScope.(drawBackdrop: DrawScope.() -> Unit) -> Unit,
    val onDrawSurface: (DrawScope.() -> Unit)?,
    val onDrawFront: (DrawScope.() -> Unit)?,
    val opticsAlpha: Float,
    val opticsAlphaProvider: (() -> Float)?,
    val backdropScale: Float,
    val frozen: () -> Boolean,
    val heldWhileMoving: () -> Boolean,
    val liveFrame: (() -> Long)?,
    val loopBucket: (() -> Int)?
) : ModifierNodeElement<DrawBackdropNode>() {

    override fun create(): DrawBackdropNode {
        return DrawBackdropNode(
            backdrop = backdrop,
            shapeProvider = shapeProvider,
            effects = effects,
            layerBlock = layerBlock,
            exportedBackdrop = exportedBackdrop,
            compositingStrategy = compositingStrategy,
            onDrawBehind = onDrawBehind,
            onDrawBackdrop = onDrawBackdrop,
            onDrawSurface = onDrawSurface,
            onDrawFront = onDrawFront,
            opticsAlpha = opticsAlpha,
            opticsAlphaProvider = opticsAlphaProvider,
            backdropScale = backdropScale,
            frozen = frozen,
            heldWhileMoving = heldWhileMoving,
            liveFrame = liveFrame,
            loopBucket = loopBucket
        )
    }

    override fun update(node: DrawBackdropNode) {
        // Only the parameters that feed the CAPTURE invalidate it. onDrawBehind/
        // Surface/Front (and with them the highlight rim, shadow and tint) are
        // painted over an already-captured layer, so a change there needs a
        // repaint, not a re-record. Conflating the two meant any recomposition
        // reaching a glass call site - every one of which allocates fresh
        // lambdas - re-sampled the screen and re-ran saturation/blur/lens.
        val captureChanged =
            node.backdrop !== backdrop ||
                // The wrapper is rebuilt with the modifier; only its shape input
                // changes the capture. Keep dynamic shape reads in the draw phase.
                node.shapeProvider.shapeBlock !== shapeProvider.shapeBlock ||
                node.effects !== effects ||
                node.layerBlock !== layerBlock ||
                node.onDrawBackdrop !== onDrawBackdrop ||
                node.backdropScale != backdropScale ||
                node.liveFrame !== liveFrame

        val exportedMaterialChanged = captureChanged ||
            node.exportedBackdrop !== exportedBackdrop ||
            node.compositingStrategy != compositingStrategy ||
            node.onDrawBehind !== onDrawBehind ||
            node.onDrawSurface !== onDrawSurface ||
            node.onDrawFront !== onDrawFront ||
            node.opticsAlpha != opticsAlpha.coerceIn(0f, 1f) ||
            node.opticsAlphaProvider !== opticsAlphaProvider

        node.backdrop = backdrop
        node.shapeProvider = shapeProvider
        node.effects = effects
        node.compositingStrategy = compositingStrategy
        node.layerBlock = layerBlock
        if (node.exportedBackdrop != exportedBackdrop) {
            node.exportedBackdrop?.layerCoordinates = null
            node.exportedBackdrop = exportedBackdrop
        }
        node.onDrawBehind = onDrawBehind
        node.onDrawBackdrop = onDrawBackdrop
        node.onDrawSurface = onDrawSurface
        node.onDrawFront = onDrawFront
        node.opticsAlpha = opticsAlpha.coerceIn(0f, 1f)
        node.opticsAlphaProvider = opticsAlphaProvider
        node.backdropScale = backdropScale
        node.liveFrame = liveFrame
        node.frozen = frozen
        node.heldWhileMoving = heldWhileMoving
        // Queue one consumer notification after the changed export is ready. Ordinary
        // contentRecorded calls do not publish revisions, avoiding draw feedback loops.
        if (exportedMaterialChanged) exportedBackdrop?.materialChanged()
        if (node.loopBucket !== loopBucket) {
            // A different bucket function (or losing/gaining one) invalidates
            // whatever's pooled - the old buckets no longer mean anything under
            // the new function's numbering, or looping stopped/started. Force
            // surfaceDirty too: switching TO null must not let the single-layer
            // path's stale recordedBackdropVersion/size fields (last touched
            // before bucketing started, or never) accidentally read as "still
            // valid" and skip drawing into the never-yet-recorded graphicsLayer.
            node.loopBucket = loopBucket
            node.surfaceDirty = true
        }
        if (captureChanged) {
            node.surfaceDirty = true
            node.clearLoopPool()
        }
        // Always: the overlay repaints even when the capture is reused.
        if (captureChanged) node.invalidateDrawCache() else node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "drawBackdrop"
        properties["backdrop"] = backdrop
        properties["shapeProvider"] = shapeProvider
        properties["effects"] = effects
        properties["layerBlock"] = layerBlock
        properties["exportedBackdrop"] = exportedBackdrop
        properties["onDrawBehind"] = onDrawBehind
        properties["onDrawBackdrop"] = onDrawBackdrop
        properties["onDrawSurface"] = onDrawSurface
        properties["onDrawFront"] = onDrawFront
        properties["opticsAlpha"] = opticsAlpha
        properties["opticsAlphaProvider"] = opticsAlphaProvider
        properties["liveFrame"] = liveFrame
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DrawBackdropElement) return false

        if (liveFrame != other.liveFrame) return false
        if (backdrop != other.backdrop) return false
        if (shapeProvider != other.shapeProvider) return false
        if (effects != other.effects) return false
        if (layerBlock != other.layerBlock) return false
        if (exportedBackdrop != other.exportedBackdrop) return false
        if (compositingStrategy != other.compositingStrategy) return false
        if (!sameDrawCallbacks(other)) return false
        return sameOptics(other)
    }

    private fun sameDrawCallbacks(other: DrawBackdropElement): Boolean {
        if (onDrawBehind != other.onDrawBehind) return false
        if (onDrawBackdrop != other.onDrawBackdrop) return false
        if (onDrawSurface != other.onDrawSurface) return false
        if (onDrawFront != other.onDrawFront) return false
        return true
    }

    private fun sameOptics(other: DrawBackdropElement): Boolean {
        if (backdropScale != other.backdropScale) return false
        if (opticsAlpha != other.opticsAlpha) return false
        if (opticsAlphaProvider != other.opticsAlphaProvider) return false

        return true
    }

    override fun hashCode(): Int {
        var result = backdrop.hashCode()
        result = 31 * result + (liveFrame?.hashCode() ?: 0)
        result = 31 * result + shapeProvider.hashCode()
        result = 31 * result + effects.hashCode()
        result = 31 * result + (layerBlock?.hashCode() ?: 0)
        result = 31 * result + (exportedBackdrop?.hashCode() ?: 0)
        result = 31 * result + compositingStrategy.hashCode()
        result = 31 * result + (onDrawBehind?.hashCode() ?: 0)
        result = 31 * result + onDrawBackdrop.hashCode()
        result = 31 * result + (onDrawSurface?.hashCode() ?: 0)
        result = 31 * result + (onDrawFront?.hashCode() ?: 0)
        result = 31 * result + backdropScale.hashCode()
        result = 31 * result + opticsAlpha.hashCode()
        result = 31 * result + (opticsAlphaProvider?.hashCode() ?: 0)
        return result
    }
}
