@file:JvmName("PlayerArtworkShadowOverflowKt")
@file:JvmMultifileClass

package app.n_zik.android.feature.player.components.artwork

import android.graphics.BlurMaskFilter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativePaint
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.n_zik.android.design.glass.backdrop.Backdrop
import app.n_zik.android.design.glass.backdrop.internal.InverseLayerScope
import app.n_zik.android.feature.player.components.controls.LocalPlayerTransportGeometry
import app.n_zik.android.feature.player.components.controls.PlayerTransportGeometry

/** Shares passive artwork recordings between a clipped pager and its player backdrop. */
class PlayerArtworkShadowOverflow internal constructor() {
    internal var coordinates by mutableStateOf<LayoutCoordinates?>(null)
    internal var hostCoordinates by mutableStateOf<LayoutCoordinates?>(null)
    internal var fade by mutableStateOf(0f)
    internal var protectsCarouselEdges by mutableStateOf(false)
    internal var transportGeometry by mutableStateOf<PlayerTransportGeometry?>(null)
    internal val shadows = mutableStateMapOf<Any, () -> ArtworkShadowFrame?>()
}

internal data class ArtworkShadowFrame(
    val coordinates: LayoutCoordinates,
    val shape: Shape,
    val alpha: Float,
    val zIndex: Float,
    val layer: GraphicsLayer,
    val shadow: Boolean,
    val imageOverflow: Boolean,
    val boundedImageOverflow: Boolean,
    val carousel: Boolean,
    val neighbor: Boolean,
    val shadowCache: ArtworkOverflowShadowCache,
)

internal class ArtworkOverflowShadowCache {
    var imageVersion = 0
    private var shape: Shape? = null
    private var size = Size.Zero
    private var density = 0f
    private var layoutDirection: LayoutDirection? = null
    private var cachedOutline: Outline? = null
    val mask = Path()
    val paint = Paint()
    val alphaPaint = Paint()

    fun outline(frame: ArtworkShadowFrame, scope: DrawScope): Outline {
        val newSize = Size(frame.coordinates.size.width.toFloat(), frame.coordinates.size.height.toFloat())
        val previous = cachedOutline
        if (previous != null && shape == frame.shape && size == newSize &&
            density == scope.density && layoutDirection == scope.layoutDirection) return previous
        shape = frame.shape
        size = newSize
        density = scope.density
        layoutDirection = scope.layoutDirection
        return frame.shape.createOutline(newSize, scope.layoutDirection, scope).also { outline ->
            cachedOutline = outline
            mask.reset()
            when (outline) {
                is Outline.Rectangle -> mask.addRect(outline.rect)
                is Outline.Rounded -> mask.addRoundRect(outline.roundRect)
                is Outline.Generic -> mask.addPath(outline.path)
            }
            paint.nativePaint.maskFilter = BlurMaskFilter(8f * density, BlurMaskFilter.Blur.NORMAL)
        }
    }
}

/** Keeps a separate passive paint surface without changing artwork or gesture bounds. */
@Composable
fun rememberPlayerArtworkShadowOverflow(): PlayerArtworkShadowOverflow = remember { PlayerArtworkShadowOverflow() }

/** Samples only passive artwork replay over the existing player background, never its controls. */
@Composable
fun rememberPlayerArtworkControlsBackdrop(
    parent: Backdrop,
    overflow: PlayerArtworkShadowOverflow,
    enabled: Boolean,
): Backdrop = if (!enabled) parent else remember(parent, overflow) {
    object : Backdrop {
        private val inverse = InverseLayerScope()
        private val maskPaint = Paint()
        override val isCoordinatesDependent = true
        override val contentVersion: Int?
            get() {
                val parentVersion = parent.contentVersion ?: return null
                if (overflow.shadows.isEmpty()) return parentVersion
                var version = parentVersion
                val host = overflow.hostCoordinates?.takeIf { it.isAttached }
                val pager = overflow.coordinates?.takeIf { it.isAttached }
                version = 31 * version + overflow.fade.hashCode()
                if (host != null && pager != null) {
                    version = 31 * version + host.size.hashCode()
                    version = 31 * version + host.positionInWindow().hashCode()
                    val viewport = host.localBoundingBoxOf(pager, clipBounds = false)
                    version = 31 * version + viewport.hashCode()
                    version = 31 * version + overflow.carouselPaintBounds(host, viewport).hashCode()
                    overflow.shadows.values.forEach { readFrame ->
                        val frame = readFrame() ?: return@forEach
                        version = 31 * version + host.localBoundingBoxOf(frame.coordinates, clipBounds = false).hashCode()
                        version = 31 * version + frame.alpha.hashCode()
                        version = 31 * version + frame.zIndex.hashCode()
                        version = 31 * version + frame.shape.hashCode()
                        version = 31 * version + frame.shadow.hashCode()
                        version = 31 * version + frame.imageOverflow.hashCode()
                        version = 31 * version + frame.boundedImageOverflow.hashCode()
                        version = 31 * version + frame.carousel.hashCode()
                        version = 31 * version + frame.neighbor.hashCode()
                        version = 31 * version + frame.shadowCache.imageVersion
                        version = 31 * version + System.identityHashCode(frame.layer)
                    }
                }
                return version
            }

        override fun DrawScope.drawBackdrop(
            density: Density,
            coordinates: LayoutCoordinates?,
            layerBlock: (GraphicsLayerScope.() -> Unit)?,
        ) {
            with(parent) { drawBackdrop(density, coordinates, layerBlock) }
            val target = coordinates?.takeIf { it.isAttached } ?: return
            val host = overflow.hostCoordinates?.takeIf { it.isAttached } ?: return
            val pager = overflow.coordinates?.takeIf { it.isAttached } ?: return
            withTransform({
                if (layerBlock != null) with(inverse.apply { reset() }) { inverseTransform(density, layerBlock) }
                val offset = host.localPositionOf(target)
                translate(-offset.x, -offset.y)
            }) {
                drawPlayerArtworkOverflow(overflow, host, pager, maskPaint)
            }
        }
    }
}

/** Marks the pager viewport independently of the larger, navigation-safe paint host. */
fun Modifier.playerArtworkOverflowViewport(overflow: PlayerArtworkShadowOverflow): Modifier =
    onGloballyPositioned { overflow.coordinates = it }

/** Paints overflow above the host background and below the player foreground. */
@Composable
fun Modifier.playerArtworkShadowOverflow(
    overflow: PlayerArtworkShadowOverflow,
    protectCarouselEdges: Boolean = false,
    portrait: Boolean = false,
): Modifier {
    val transportGeometry = if (portrait) LocalPlayerTransportGeometry.current else null
    SideEffect {
        overflow.protectsCarouselEdges = protectCarouselEdges
        overflow.transportGeometry = transportGeometry
    }
    val hostModifier = onGloballyPositioned { overflow.hostCoordinates = it }
    if (overflow.shadows.isEmpty()) return hostModifier.drawWithContent { clipRect { this@drawWithContent.drawContent() } }
    val foreground = rememberGraphicsLayer()
    val maskPaint = remember { Paint() }
    return hostModifier.drawWithContent {
        // The inner layer refreshes the cover recordings before the replay reads them.
        foreground.record { this@drawWithContent.drawContent() }
        val host = overflow.hostCoordinates?.takeIf { it.isAttached }
        val pager = overflow.coordinates?.takeIf { it.isAttached }
        if (host == null || pager == null) {
            clipRect { drawLayer(foreground) }
            return@drawWithContent
        }
        clipRect {
            drawPlayerArtworkOverflow(overflow, host, pager, maskPaint)
            drawLayer(foreground)
        }
    }.graphicsLayer()
}

internal fun artworkShadowIntersectsViewport(bounds: Rect, viewport: Rect): Boolean =
    bounds.left.isFinite() && bounds.top.isFinite() && bounds.right.isFinite() && bounds.bottom.isFinite() &&
        bounds.width > 0f && bounds.height > 0f && bounds.overlaps(viewport)

/** Captures the original rounded image without adding any input or semantics surface. */
@Composable
internal fun Modifier.registerPlayerArtworkShadow(
    overflow: PlayerArtworkShadowOverflow?,
    shape: Shape,
    alpha: () -> Float,
    zIndex: () -> Float,
    isVisible: () -> Boolean = { true },
    shadow: Boolean = true,
    imageOverflow: Boolean = true,
    boundedImageOverflow: (() -> Boolean)? = null,
    carousel: Boolean = false,
    isNeighbor: () -> Boolean = { false },
): Modifier {
    if (overflow == null || (!shadow && !imageOverflow && boundedImageOverflow == null)) return this
    val owner = remember { Any() }
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val currentShape by rememberUpdatedState(shape)
    val currentAlpha by rememberUpdatedState(alpha)
    val currentZIndex by rememberUpdatedState(zIndex)
    val currentIsVisible by rememberUpdatedState(isVisible)
    val currentShadow by rememberUpdatedState(shadow)
    val currentImageOverflow by rememberUpdatedState(imageOverflow)
    val currentBoundedImageOverflow by rememberUpdatedState(boundedImageOverflow)
    val currentCarousel by rememberUpdatedState(carousel)
    val currentIsNeighbor by rememberUpdatedState(isNeighbor)
    val layer = rememberGraphicsLayer()
    val shadowCache = remember { ArtworkOverflowShadowCache() }
    DisposableEffect(overflow, owner) {
        overflow.shadows[owner] = {
            coordinates?.takeIf { currentIsVisible() && it.isAttached }?.let {
                ArtworkShadowFrame(
                    it, currentShape, currentAlpha(), currentZIndex(), layer, currentShadow, currentImageOverflow,
                    currentBoundedImageOverflow?.invoke() == true, currentCarousel, currentIsNeighbor(), shadowCache,
                )
            }
        }
        onDispose { overflow.shadows.remove(owner) }
    }
    return onGloballyPositioned { coordinates = it }.drawWithContent {
        if (currentImageOverflow || (currentBoundedImageOverflow?.invoke() == true && currentIsVisible())) {
            layer.record { this@drawWithContent.drawContent() }
            shadowCache.imageVersion++
            drawLayer(layer)
        } else {
            drawContent()
        }
    }
}
