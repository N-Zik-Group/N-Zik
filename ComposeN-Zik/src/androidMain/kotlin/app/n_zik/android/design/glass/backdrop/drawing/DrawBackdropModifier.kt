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

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer

import app.n_zik.android.design.glass.backdrop.backdrops.LayerBackdrop
import app.n_zik.android.design.glass.backdrop.highlight.Highlight
import app.n_zik.android.design.glass.backdrop.highlight.HighlightElement
import app.n_zik.android.design.glass.backdrop.internal.MaterialLayers
import app.n_zik.android.design.glass.backdrop.internal.ShapeProvider
import app.n_zik.android.design.glass.backdrop.shadow.InnerShadow
import app.n_zik.android.design.glass.backdrop.shadow.InnerShadowElement
import app.n_zik.android.design.glass.backdrop.shadow.Shadow
import app.n_zik.android.design.glass.backdrop.shadow.ShadowElement
import app.n_zik.android.design.glass.backdrop.Backdrop
import app.n_zik.android.design.glass.backdrop.shaders.BackdropEffectScope

private val DefaultHighlight = { Highlight.Default }
private val DefaultShadow = { Shadow.Default }
private val DefaultOnDrawBackdrop: DrawScope.(DrawScope.() -> Unit) -> Unit = { it() }

private val NeverFrozen: () -> Boolean = { false }

fun Modifier.drawPlainBackdrop(
    backdrop: Backdrop,
    shape: () -> Shape,
    effects: BackdropEffectScope.() -> Unit,
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
    exportedBackdrop: LayerBackdrop? = null,
    onDrawBehind: (DrawScope.() -> Unit)? = null,
    onDrawBackdrop: DrawScope.(drawBackdrop: DrawScope.() -> Unit) -> Unit = DefaultOnDrawBackdrop,
    onDrawSurface: (DrawScope.() -> Unit)? = null,
    onDrawFront: (DrawScope.() -> Unit)? = null,
    // Vendored addition: same meaning as [drawBackdrop]'s parameter of the same
    // name - record the backdrop at this fraction of the surface resolution so
    // the RenderEffect chain processes far fewer pixels. Callers must
    // pre-multiply pixel-sized effect parameters (blur radius) by the same
    // factor; the blur hides the upscaling. 1f keeps full resolution.
    backdropScale: Float = 1f,
    // While this returns true the surface reuses its last recorded backdrop
    // instead of re-capturing the source. Meant for the frames of a transition
    // that animates the surface's size or position: those change every frame, so
    // the size/offset checks below force a fresh full-screen capture (plus the
    // whole effect chain) on every one of them. Measured on the search
    // transition: 9 frames at a 250-450ms median with the nav bar's glass on,
    // versus 77 frames at 42ms with it off. The bar is moving and heavily
    // blurred for those ~300ms, so reusing the previous capture is not visible.
    frozen: () -> Boolean = NeverFrozen,
    heldWhileMoving: () -> Boolean = NeverFrozen,
    opticsAlpha: Float = 1f,
    opticsAlphaProvider: (() -> Float)? = null,
    // Passive exported tint surfaces have no effects and retain native clip compositing.
    compositingStrategy: CompositingStrategy = CompositingStrategy.Offscreen,
    liveFrame: (() -> Long)? = null,
): Modifier {
    val shapeProvider = ShapeProvider(shape)
    return this
        .then(
            if (layerBlock != null) {
                Modifier.graphicsLayer(layerBlock)
            } else {
                Modifier
            }
        )
        .graphicsLayer {
            clip = true
            this.shape = shapeProvider.shape
            this.compositingStrategy = compositingStrategy
        }
        .then(
            DrawBackdropElement(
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
                backdropScale = backdropScale.coerceIn(0.05f, 1f),
                frozen = frozen,
                heldWhileMoving = heldWhileMoving,
                liveFrame = liveFrame,
                loopBucket = null
            )
        )
}

fun Modifier.drawBackdrop(
    backdrop: Backdrop,
    shape: () -> Shape,
    effects: BackdropEffectScope.() -> Unit,
    highlight: (() -> Highlight?)? = DefaultHighlight,
    shadow: (() -> Shadow?)? = DefaultShadow,
    innerShadow: (() -> InnerShadow?)? = null,
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
    exportedBackdrop: LayerBackdrop? = null,
    onDrawBehind: (DrawScope.() -> Unit)? = null,
    onDrawBackdrop: DrawScope.(drawBackdrop: DrawScope.() -> Unit) -> Unit = DefaultOnDrawBackdrop,
    onDrawSurface: (DrawScope.() -> Unit)? = null,
    onDrawFront: (DrawScope.() -> Unit)? = null,
    // Vendored addition: records the backdrop into a layer at this fraction of the
    // surface resolution and draws it scaled back up, so the RenderEffect chain
    // processes far fewer pixels. Pixel-sized effect parameters (blur radius, lens
    // refraction) must be pre-multiplied by the same factor by the caller; the blur
    // hides the upscaling. 1f keeps the original full resolution behavior.
    backdropScale: Float = 1f,
    // While this returns true the surface reuses its last recorded backdrop
    // instead of re-capturing the source. Meant for the frames of a transition
    // that animates the surface's size or position: those change every frame, so
    // the size/offset checks below force a fresh full-screen capture (plus the
    // whole effect chain) on every one of them. Measured on the search
    // transition: 9 frames at a 250-450ms median with the nav bar's glass on,
    // versus 77 frames at 42ms with it off. The bar is moving and heavily
    // blurred for those ~300ms, so reusing the previous capture is not visible.
    frozen: () -> Boolean = NeverFrozen,
    /** See the use site: hold the capture even while this surface moves. */
    heldWhileMoving: () -> Boolean = NeverFrozen,
    // When set, this surface caches one recorded+effect-processed layer PER
    // bucket returned here instead of a single reused layer, and replays a
    // bucket's cached layer on repeat instead of re-recording. Meant for a
    // backdrop whose source loops (e.g. a looping canvas video): the visual
    // output at a given position in the loop is identical every repeat, so the
    // whole capture + blur/lens chain only needs to run once per bucket, ever,
    // instead of on every frame of every loop. Null (default) keeps the single-
    // layer behavior unchanged.
    loopBucket: (() -> Int)? = null,
    // Composite after RenderEffect processing; does not invalidate source captures.
    opticsAlpha: Float = 1f,
    opticsAlphaProvider: (() -> Float)? = null,
    liveFrame: (() -> Long)? = null,
): Modifier {
    val shapeProvider = ShapeProvider(shape, if (exportedBackdrop != null) MaterialLayers() else null)
    return this
        .then(
            if (layerBlock != null) {
                Modifier.graphicsLayer(layerBlock)
            } else {
                Modifier
            }
        )
        .graphicsLayer {
            clip = true
            this.shape = shapeProvider.shape
            compositingStrategy = CompositingStrategy.Offscreen
        }
        .then(
            if (innerShadow != null) {
                InnerShadowElement(
                    shapeProvider = shapeProvider,
                    shadow = innerShadow
                )
            } else {
                Modifier
            }
        )
        .then(
            if (shadow != null) {
                ShadowElement(
                    shapeProvider = shapeProvider,
                    shadow = shadow
                )
            } else {
                Modifier
            }
        )
        .then(
            if (highlight != null) {
                HighlightElement(
                    shapeProvider = shapeProvider,
                    highlight = highlight
                )
            } else {
                Modifier
            }
        )
        .then(
            DrawBackdropElement(
                backdrop = backdrop,
                shapeProvider = shapeProvider,
                effects = effects,
                layerBlock = layerBlock,
                exportedBackdrop = exportedBackdrop,
                compositingStrategy = CompositingStrategy.Offscreen,
                onDrawBehind = onDrawBehind,
                onDrawBackdrop = onDrawBackdrop,
                onDrawSurface = onDrawSurface,
                onDrawFront = onDrawFront,
                opticsAlpha = opticsAlpha,
                opticsAlphaProvider = opticsAlphaProvider,
                backdropScale = backdropScale.coerceIn(0.05f, 1f),
                frozen = frozen,
                heldWhileMoving = heldWhileMoving,
                liveFrame = liveFrame,
                loopBucket = loopBucket
            )
        )
}
