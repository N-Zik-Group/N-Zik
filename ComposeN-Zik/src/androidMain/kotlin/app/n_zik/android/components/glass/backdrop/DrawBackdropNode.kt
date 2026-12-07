/*
 * Vendored from Kyant0/backdrop v2.0.0 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/backdrop - Copyright 2025 Kyant0, Apache License 2.0
 *
 * Vendored so the library ships as source with this app (binary AARs compiled
 * against older Compose broke at runtime) and to add a backdrop resolution
 * scale for cheaper effect rendering. KMP expect/actual declarations were
 * merged into this single Android source set. Package renamed accordingly.
 */
package app.n_zik.android.components.glass.backdrop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.CompositingStrategy as LayerCompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.layer.setOutline
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ObserverModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.observeReads
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.util.fastCoerceIn

import app.n_zik.android.components.glass.backdrop.backdrops.LayerBackdrop
import app.n_zik.android.components.glass.backdrop.backdrops.opticalRecordingCoordinates
import app.n_zik.android.components.glass.backdrop.internal.ShapeProvider
import app.n_zik.android.components.glass.backdrop.internal.recordLayer

/** Cross-fade duration between the held capture and its fresh replacement. */
private const val HandoverMillis = 180f

/** Refresh interval for the held capture during a fold. */
private const val HoldRefreshMillis = 110f

/** Defensive cap on a loop-bucket pool's size - see [DrawBackdropNode.drawBucketedLayer]. */
private const val LoopPoolMaxSize = 64

internal class DrawBackdropNode(
    var backdrop: Backdrop,
    var shapeProvider: ShapeProvider,
    var effects: BackdropEffectScope.() -> Unit,
    var layerBlock: (GraphicsLayerScope.() -> Unit)?,
    var exportedBackdrop: LayerBackdrop?,
    var compositingStrategy: CompositingStrategy,
    var onDrawBehind: (DrawScope.() -> Unit)?,
    var onDrawBackdrop: DrawScope.(drawBackdrop: DrawScope.() -> Unit) -> Unit,
    var onDrawSurface: (DrawScope.() -> Unit)?,
    var onDrawFront: (DrawScope.() -> Unit)?,
    var opticsAlpha: Float,
    var opticsAlphaProvider: (() -> Float)?,
    var backdropScale: Float,
    var frozen: () -> Boolean,
    var heldWhileMoving: () -> Boolean,
    var liveFrame: (() -> Long)?,
    var loopBucket: (() -> Int)?
) : DrawModifierNode, GlobalPositionAwareModifierNode, ObserverModifierNode, DelegatingNode() {

    private val materialObserver = delegate(MaterialObserverNode {
        exportedBackdrop?.materialChanged()
        invalidateDraw()
    })
    private var exportedOutline: Outline? = null
    private var exportedHighlight: Any? = null
    private var exportedShadow: Any? = null
    private var exportedInnerShadow: Any? = null

    private val effectScope =
        object : BackdropEffectScopeImpl() {

            override val shape: Shape get() = shapeProvider.innerShape
        }

    private var graphicsLayer: GraphicsLayer? = null

    // A loop repeats the same source pixels per bucket, so version changes leave the pool intact.
    // Changed capture inputs clear the pool.
    private var loopPool: HashMap<Int, GraphicsLayer>? = null

    internal fun clearLoopPool() {
        val pool = loopPool ?: return
        val graphicsContext = requireGraphicsContext()
        pool.values.forEach { graphicsContext.releaseGraphicsLayer(it) }
        pool.clear()
    }

    private var layoutCoordinates: LayoutCoordinates? by mutableStateOf(null, neverEqualPolicy())

    private var padding by mutableFloatStateOf(0f)

    // Surface-local animations can replay the previous capture while the source and geometry stay stable.
    internal var surfaceDirty = true

    private var recordedBackdropVersion: Int? = null
    private var recordedBackdropOffset: Offset? = null
    private var recordedBackdropSize: IntSize = IntSize.Zero

    private fun currentBackdropVersion(): Int? = backdrop.contentVersion

    /** Position of this surface within the backdrop source's coordinate space. */
    private fun currentBackdropOffset(): Offset? {
        val selfCoordinates = layoutCoordinates?.takeIf { it.isAttached } ?: return null
        // Combined sources have no single producer origin. Their capture still depends
        // on the consumer's window position, even when every source revision is stable.
        val source = backdrop as? LayerBackdrop
            ?: return if (backdrop.isCoordinatesDependent) selfCoordinates.localToWindow(Offset.Zero) else null
        val sourceCoordinates = source.layerCoordinates ?: return null
        return try {
            sourceCoordinates.localPositionOf(selfCoordinates)
        } catch (_: Exception) {
            null
        }
    }

    private val recordBackdropBlock: (DrawScope.() -> Unit) = {
        val canvas = drawContext.canvas
        val padding = padding
        val scale = backdropScale

        if (padding != 0f) {
            canvas.translate(padding, padding)
        }
        // Vendored addition: draw the backdrop content downscaled so the recorded
        // layer (and therefore the RenderEffect chain) covers fewer pixels.
        if (scale != 1f) {
            canvas.scale(scale, scale)
        }
        // Canvas sources use DrawScope.size for their geometry. The recorded buffer
        // is reduced, but drawing coordinates remain logical after the canvas scale.
        // Keep the effect expansion in the same logical grid, including at scale 1.
        val recordedSize = drawContext.size
        try {
            drawContext.size = Size(
                (effectScope.size.width + padding * 2f) / scale,
                (effectScope.size.height + padding * 2f) / scale,
            )
            val coordinates = layoutCoordinates
            val previousRecording = opticalRecordingCoordinates.get()
            opticalRecordingCoordinates.set(coordinates)
            try {
                onDrawBackdrop {
                    with(backdrop) {
                        drawBackdrop(
                            density = effectScope,
                            coordinates = coordinates,
                            layerBlock = layerBlock
                        )
                    }
                }
            } finally {
                opticalRecordingCoordinates.set(previousRecording)
            }
        } finally {
            drawContext.size = recordedSize
        }
        if (scale != 1f) {
            canvas.scale(1f / scale, 1f / scale)
        }
        if (padding != 0f) {
            canvas.translate(-padding, -padding)
        }
    }

    /** True on the previous frame; see the hand-over in [drawBackdropLayer]. */
    private var wasHolding = false

    /** When this surface last recorded, for the refresh while held. */
    private var lastRecordedAt = 0L

    /** The capture being faded out of, and when that fade began. */
    private var handoverLayer: GraphicsLayer? = null
    private var handoverStartedAt = 0L

    private fun DrawScope.drawBucketedLayer(bucket: Int): Boolean {
        val padding = padding
        val scale = backdropScale
        val recordSize = IntSize(
            ((size.width * scale).toInt() + padding.toInt() * 2).coerceAtLeast(1),
            ((size.height * scale).toInt() + padding.toInt() * 2).coerceAtLeast(1)
        )
        val offset = currentBackdropOffset()
        val geometryChanged = surfaceDirty ||
            offset != recordedBackdropOffset ||
            recordSize != recordedBackdropSize
        if (geometryChanged) {
            clearLoopPool()
        }
        recordedBackdropOffset = offset
        recordedBackdropSize = recordSize

        val pool = loopPool ?: HashMap<Int, GraphicsLayer>().also { loopPool = it }
        var recorded = false
        val layer = pool.getOrPut(bucket) {
            recorded = true
            val newLayer = requireGraphicsContext().createGraphicsLayer()
            recordLayer(this@DrawBackdropNode, newLayer, size = recordSize, block = recordBackdropBlock)
            newLayer.renderEffect = effectScope.renderEffect
            newLayer
        }
        if (pool.size > LoopPoolMaxSize) {
            val staleKey = pool.keys.first { it != bucket }
            pool.remove(staleKey)?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        }

        layer.topLeft =
            if (padding != 0f) IntOffset(-padding.toInt(), -padding.toInt())
            else IntOffset.Zero
        if (scale != 1f) {
            scale(1f / scale, pivot = Offset.Zero) {
                drawLayer(layer)
            }
        } else {
            drawLayer(layer)
        }
        return recorded
    }

    private val drawBackdropLayer: DrawScope.() -> Boolean = drawBackdropLayer@{
        // The modal frame read invalidates this draw node while open, even when
        // ordinary source generations are intentionally not snapshot-observable.
        liveFrame?.invoke()
        val live = liveFrame != null
        val bucket = if (live) null else loopBucket?.invoke()
        if (bucket != null) {
            return@drawBackdropLayer drawBucketedLayer(bucket)
        }
        val previousLayer = graphicsLayer
        if (previousLayer != null) {
            val padding = padding
            val scale = backdropScale
            val recordSize = IntSize(
                ((size.width * scale).toInt() + padding.toInt() * 2).coerceAtLeast(1),
                ((size.height * scale).toInt() + padding.toInt() * 2).coerceAtLeast(1)
            )
            val version = currentBackdropVersion()
            val offset = currentBackdropOffset()

            // Unversioned sources still need a new capture on every draw outside a hold.
            val hasRecording = recordedBackdropSize != IntSize.Zero
            val geometryChanged = surfaceDirty ||
                offset != recordedBackdropOffset ||
                recordSize != recordedBackdropSize
            val versionChanged = version == null || version != recordedBackdropVersion
            // Moving surfaces need a fresh reflection unless the caller allows lag during a morph.
            // The next draw after the hold threshold can refresh the capture for the handover.
            val now = System.nanoTime()
            val heldLongEnough = (now - lastRecordedAt) / 1_000_000f >= HoldRefreshMillis
            val inMotion = !live && frozen()
            val holding = inMotion &&
                hasRecording &&
                !heldLongEnough &&
                (!geometryChanged || heldWhileMoving())

            // Ending any hold forces a refresh because an idle source may keep its version.
            val refreshAfterHold = wasHolding && !holding
            val needsRecord = when {
                live -> true
                holding -> false
                refreshAfterHold -> true
                else -> geometryChanged || versionChanged
            }

            // Fade after motion ends, when the stale capture is most visible.
            val endingHold = refreshAfterHold && !live && !inMotion
            val layer = if (endingHold) {
                val context = requireGraphicsContext()
                val next = handoverLayer ?: context.createGraphicsLayer()
                next.alpha = 1f
                next.renderEffect = effectScope.renderEffect
                handoverLayer = previousLayer
                graphicsLayer = next
                handoverStartedAt = now
                next
            } else previousLayer
            wasHolding = holding

            if (needsRecord) {
                recordLayer(
                    this@DrawBackdropNode,
                    layer,
                    size = recordSize,
                    block = recordBackdropBlock
                )
                recordedBackdropVersion = version
                recordedBackdropOffset = offset
                recordedBackdropSize = recordSize
                lastRecordedAt = now
            }

            layer.topLeft =
                if (padding != 0f) IntOffset(-padding.toInt(), -padding.toInt())
                else IntOffset.Zero

            val handover = handoverLayer
            val fade = if (!live && handover != null && handoverStartedAt != 0L) {
                val elapsed = (System.nanoTime() - handoverStartedAt) / 1_000_000f
                (elapsed / HandoverMillis).fastCoerceIn(0f, 1f)
            } else {
                1f
            }

            fun DrawScope.paint(target: GraphicsLayer) {
                if (scale != 1f) {
                    // Vendored addition: stretch the low resolution layer back over
                    // the full surface; the blur in the chain masks the upscaling.
                    scale(1f / scale, pivot = Offset.Zero) {
                        drawLayer(target)
                    }
                } else {
                    drawLayer(target)
                }
            }

            if (fade < 1f && handover != null) {
                handover.topLeft = layer.topLeft
                handover.alpha = 1f - fade
                paint(handover)
                layer.alpha = fade
                paint(layer)
                layer.alpha = 1f
                // Nothing else is changing, so the next frame has to be asked
                // for or the fade would stop on its first step.
                this@DrawBackdropNode.invalidateDraw()
            } else {
                if (handover != null) {
                    requireGraphicsContext().releaseGraphicsLayer(handover)
                    handoverLayer = null
                    handoverStartedAt = 0L
                }
                paint(layer)
            }

            needsRecord
        } else {
            false
        }
    }

    /** Alpha belongs outside the processed layer, leaving capture/effect geometry stable. */
    private fun DrawScope.drawOpticalLayer() {
        val opticalAlpha = (opticsAlphaProvider?.invoke() ?: opticsAlpha).coerceIn(0f, 1f)
        if (opticalAlpha <= 0f) return
        if (opticalAlpha >= 1f) {
            drawBackdropLayer()
            return
        }
        val canvas = drawContext.canvas
        canvas.saveLayer(Rect(Offset.Zero, size), Paint().apply { alpha = opticalAlpha })
        try { drawBackdropLayer() } finally { canvas.restore() }
    }

    override fun ContentDrawScope.draw() {
        if (effectScope.update(this, backdropScale)) {
            updateEffects()
        }

        exportedBackdrop?.let { exported ->
            // Film/progress can invalidate drawing without changing the optical capture.
            // Publish before children sample it; never export descendant content.
            if (exported !== backdrop && !exported.isRecording) {
                exported.isRecording = true
                try {
                    materialObserver.observeMaterial {
                        val outline = shapeProvider.shape.createOutline(size, layoutDirection, this)
                        val material = shapeProvider.materialLayers
                        if (outline != exportedOutline ||
                            material?.highlight?.input != exportedHighlight ||
                            material?.shadow?.input != exportedShadow ||
                            material?.innerShadow?.input != exportedInnerShadow
                        ) {
                            exported.materialChanged()
                            exportedOutline = outline
                            exportedHighlight = material?.highlight?.input
                            exportedShadow = material?.shadow?.input
                            exportedInnerShadow = material?.innerShadow?.input
                        }
                        exported.graphicsLayer.setOutline(outline)
                        exported.graphicsLayer.clip = true
                        exported.graphicsLayer.compositingStrategy = when (compositingStrategy) {
                            CompositingStrategy.Offscreen -> LayerCompositingStrategy.Offscreen
                            CompositingStrategy.ModulateAlpha -> LayerCompositingStrategy.ModulateAlpha
                            else -> LayerCompositingStrategy.Auto
                        }
                        recordLayer(this@DrawBackdropNode, exported.graphicsLayer) {
                            material?.shadow?.draw(this)
                            onDrawBehind?.invoke(this)
                            drawOpticalLayer()
                            onDrawSurface?.invoke(this)
                            onDrawFront?.invoke(this)
                            material?.highlight?.draw(this)
                            material?.innerShadow?.draw(this)
                        }
                    }
                    exported.contentRecorded()
                } finally {
                    exported.isRecording = false
                }
            }
        }
        // Export preparation can refresh a changed peer's optical capture. Paint
        // that same prepared state on screen before descendants sample it.
        onDrawBehind?.invoke(this)
        drawOpticalLayer()
        onDrawSurface?.invoke(this)
        drawContent()
        onDrawFront?.invoke(this)
        surfaceDirty = false
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            if (backdrop.isCoordinatesDependent) {
                layoutCoordinates = coordinates
            } else {
                if (layoutCoordinates != null) {
                    layoutCoordinates = null
                }
            }
            exportedBackdrop?.layerCoordinates = coordinates
        }
    }

    override fun onObservedReadsChanged() {
        exportedBackdrop?.materialChanged()
        surfaceDirty = true
        invalidateDrawCache()
    }

    fun invalidateDrawCache() {
        observeDependencies()
        // An observed effect can change without an element update or new padding.
        invalidateDraw()
    }

    private fun observeDependencies() {
        observeReads {
            // A retained child layer may not redraw when its enclosing material does.
            backdrop.contentVersion
            updateEffects()
        }
    }

    private fun updateEffects() {
        if (!isRenderEffectSupported()) return

        effectScope.apply(effects)
        graphicsLayer?.renderEffect = effectScope.renderEffect
        val newPadding = effectScope.padding
        if (newPadding != padding) {
            padding = newPadding
            surfaceDirty = true
        }
    }

    override fun onAttach() {
        val graphicsContext = requireGraphicsContext()
        graphicsLayer = graphicsContext.createGraphicsLayer()
        exportedBackdrop?.materialChanged()

        surfaceDirty = true
        observeDependencies()
    }

    override fun onDetach() {
        val graphicsContext = requireGraphicsContext()
        graphicsLayer?.let { layer ->
            graphicsContext.releaseGraphicsLayer(layer)
            graphicsLayer = null
        }
        handoverLayer?.let { layer ->
            graphicsContext.releaseGraphicsLayer(layer)
            handoverLayer = null
        }
        clearLoopPool()

        effectScope.reset()
        layoutCoordinates = null
        exportedBackdrop?.layerCoordinates = null
        recordedBackdropVersion = null
        recordedBackdropOffset = null
        recordedBackdropSize = IntSize.Zero
        exportedOutline = null
        exportedHighlight = null
        exportedShadow = null
        exportedInnerShadow = null
    }
}

/** Observes film reads separately so their updates do not invalidate the optical capture. */
private class MaterialObserverNode(
    private val changed: () -> Unit,
) : ObserverModifierNode, Modifier.Node() {
    fun observeMaterial(block: () -> Unit) = observeReads(block)

    override fun onObservedReadsChanged() = changed()
}
