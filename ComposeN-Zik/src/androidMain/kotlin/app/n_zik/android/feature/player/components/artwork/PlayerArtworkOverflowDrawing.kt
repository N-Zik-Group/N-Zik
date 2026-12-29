@file:JvmName("PlayerArtworkShadowOverflowKt")
@file:JvmMultifileClass

package app.n_zik.android.feature.player.components.artwork

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp

private val ArtworkOverflowBleed = 32.dp

private val ArtworkEdgeTaper = 12.dp

/** Uses the same continuous fade for the pager and its passive artwork overflow. */
@Composable
fun Modifier.playerArtworkOverflowFade(
    overflow: PlayerArtworkShadowOverflow,
    enabled: Boolean,
    fade: Float,
): Modifier {
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val strength = if (enabled && fade.isFinite()) fade.coerceIn(0f, .5f) else 0f
    SideEffect { overflow.fade = strength }
    DisposableEffect(overflow) {
        onDispose { overflow.fade = 0f }
    }
    if (strength == 0f) return this
    return onGloballyPositioned { coordinates = it }
        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        .drawWithContent {
            drawContent()
            val local = coordinates?.takeIf { it.isAttached }
            val viewport = overflow.coordinates?.takeIf { it.isAttached }
            if (local != null && viewport != null) {
                drawArtworkOverflowFade(local.localBoundingBoxOf(viewport, clipBounds = false), strength)
            }
        }
}

private fun DrawScope.drawArtworkOverflowFade(viewport: Rect, strength: Float, drawSize: Size = size) {
    if (strength <= 0f || viewport.height <= 0f) return
    // Extend the same gradient past both pager edges, where the replay takes over.
    val extension = ArtworkOverflowBleed.toPx()
    drawRect(
        brush = Brush.verticalGradient(
            0f to Color.Transparent,
            strength to Color.Black,
            1f - strength to Color.Black,
            1f to Color.Transparent,
            startY = viewport.top - extension,
            endY = viewport.bottom + extension,
        ),
        blendMode = BlendMode.DstIn,
        size = drawSize,
    )
}

internal fun PlayerArtworkShadowOverflow.carouselPaintBounds(host: LayoutCoordinates, viewport: Rect): Rect {
    val hostWidth = host.size.width.toFloat()
    val hostHeight = host.size.height.toFloat()
    if (!protectsCarouselEdges) return Rect(0f, 0f, hostWidth, hostHeight)
    val top = viewport.top.coerceIn(0f, hostHeight)
    val geometry = transportGeometry
    val transportHost = geometry?.host?.takeIf { it.isAttached }
    val lowerTop = geometry?.lowerViewportTop
    val bottom = if (transportHost != null && lowerTop != null) {
        host.localPositionOf(transportHost, Offset(0f, lowerTop)).y
    } else viewport.bottom
    return Rect(0f, top, hostWidth, bottom.coerceIn(top, hostHeight))
}

private fun Rect.limitToArtworkBleed(viewport: Rect, bleed: Float): Rect =
    copy(top = maxOf(top, viewport.top - bleed), bottom = minOf(bottom, viewport.bottom + bleed))

/** Applies the same taper to the pager's visible portion of a rear card and its native shadow. */
@Composable
internal fun Modifier.playerArtworkNeighborEdge(
    overflow: PlayerArtworkShadowOverflow?,
    stack: Boolean,
    isNeighbor: () -> Boolean,
): Modifier {
    if (overflow == null) return this
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val paint = remember { Paint() }
    return onGloballyPositioned { coordinates = it }.drawWithContent {
        val local = coordinates?.takeIf { it.isAttached }
        val host = overflow.hostCoordinates?.takeIf { it.isAttached }
        val pager = overflow.coordinates?.takeIf { it.isAttached }
        if (local == null || host == null || pager == null || !isNeighbor() ||
            (stack && !overflow.protectsCarouselEdges)) {
            drawContent()
            return@drawWithContent
        }
        val viewport = host.localBoundingBoxOf(pager, clipBounds = false)
        val cover = host.localBoundingBoxOf(local, clipBounds = false)
        if (!artworkShadowIntersectsViewport(cover, viewport)) {
            drawContent()
            return@drawWithContent
        }
        val bleed = ArtworkOverflowBleed.toPx()
        val usable = overflow.carouselPaintBounds(host, viewport).let {
            if (stack) it else it.limitToArtworkBleed(viewport, bleed)
        }
        val localTop = local.localPositionOf(host, Offset(0f, usable.top)).y
        val localBottom = local.localPositionOf(host, Offset(0f, usable.bottom)).y
        val taper = ArtworkEdgeTaper.toPx() * size.height / cover.height
        val cardPaint = Rect(-bleed, -bleed, size.width + bleed, size.height + bleed)
        if (cardPaint.top >= localTop + taper && cardPaint.bottom <= localBottom - taper) {
            drawContent()
        } else {
            drawTaperedArtwork(cardPaint, localTop, localBottom, taper, paint) {
                this@drawWithContent.drawContent()
            }
        }
    }
}

private inline fun DrawScope.drawTaperedArtwork(
    bounds: Rect,
    top: Float,
    bottom: Float,
    width: Float,
    paint: Paint,
    draw: DrawScope.() -> Unit,
) {
    val clipped = bounds.copy(top = maxOf(bounds.top, top), bottom = minOf(bounds.bottom, bottom))
    if (clipped.height <= 0f) return
    val fadeWidth = minOf(width, (bottom - top) / 2f)
    val fadeTop = clipped.top < top + fadeWidth
    val fadeBottom = clipped.bottom > bottom - fadeWidth
    clipRect(clipped.left, clipped.top, clipped.right, clipped.bottom) {
        if (fadeTop || fadeBottom) drawContext.canvas.saveLayer(clipped, paint)
        draw()
        if (fadeTop) {
            drawArtworkTaper(clipped, top, top + fadeWidth, Color.Transparent, Color.Black)
        }
        if (fadeBottom) {
            drawArtworkTaper(clipped, bottom - fadeWidth, bottom, Color.Black, Color.Transparent)
        }
        if (fadeTop || fadeBottom) drawContext.canvas.restore()
    }
}

private fun DrawScope.drawArtworkTaper(bounds: Rect, start: Float, end: Float, startColor: Color, endColor: Color) {
    drawRect(
        brush = Brush.verticalGradient(listOf(startColor, endColor), startY = start, endY = end),
        topLeft = Offset(bounds.left, maxOf(bounds.top, start)),
        size = Size(bounds.width, minOf(bounds.bottom, end) - maxOf(bounds.top, start)),
        blendMode = BlendMode.DstIn,
    )
}

internal fun DrawScope.drawPlayerArtworkOverflow(
    overflow: PlayerArtworkShadowOverflow,
    host: LayoutCoordinates,
    pager: LayoutCoordinates,
    maskPaint: Paint,
) {
    val hostSize = Size(host.size.width.toFloat(), host.size.height.toFloat())
    val viewport = host.localBoundingBoxOf(pager, clipBounds = false)
    val upperEnd = viewport.top.coerceIn(0f, hostSize.height)
    val lowerStart = viewport.bottom.coerceIn(0f, hostSize.height)
    if (upperEnd == 0f && lowerStart == hostSize.height) return

    val frames = overflow.shadows.values.mapNotNull { readFrame ->
        val frame = readFrame()?.takeIf { it.coordinates.isAttached && it.alpha > 0f }
            ?: return@mapNotNull null
        val bounds = host.localBoundingBoxOf(frame.coordinates, clipBounds = false)
        if (artworkShadowIntersectsViewport(bounds, viewport)) frame to bounds else null
    }.sortedBy { (frame, _) -> frame.zIndex }
    if (frames.isEmpty()) return

    val stackBounds = connectedArtworkBounds(frames)
    val bands = ArtworkOverflowBands(
        overflow, frames, hostSize, viewport, stackBounds, ArtworkOverflowBleed.toPx(),
        ArtworkEdgeTaper.toPx(), overflow.carouselPaintBounds(host, viewport), overflow.fade, maskPaint,
    )
    with(bands) {
        drawOverflowBand(0f, upperEnd)
        drawOverflowBand(lowerStart, hostSize.height)
    }
}

private fun connectedArtworkBounds(frames: List<Pair<ArtworkShadowFrame, Rect>>): Rect? {
    // Traverse from the front card toward the back of the stack. Retained pages
    // separated by a gap must never contribute an artwork body outside the pager.
    var stackBounds: Rect? = null
    for (index in frames.indices.reversed()) {
        val (frame, bounds) = frames[index]
        if (!frame.imageOverflow) continue
        val stack = stackBounds
        if (stack == null) stackBounds = bounds
        else if (bounds.overlaps(stack)) {
            stackBounds = Rect(minOf(stack.left, bounds.left), minOf(stack.top, bounds.top),
                maxOf(stack.right, bounds.right), maxOf(stack.bottom, bounds.bottom))
        }
    }
    return stackBounds
}

private class ArtworkOverflowBands(
    private val overflow: PlayerArtworkShadowOverflow,
    private val frames: List<Pair<ArtworkShadowFrame, Rect>>,
    private val hostSize: Size,
    private val viewport: Rect,
    private val stackBounds: Rect?,
    private val bleed: Float,
    private val taper: Float,
    private val carouselBounds: Rect,
    private val fade: Float,
    private val maskPaint: Paint,
) {
    fun DrawScope.drawOverflowBand(top: Float, bottom: Float) {
        if (bottom <= top) return
        val band = Rect(0f, top, hostSize.width, bottom)
        val boundedBand = band.limitToArtworkBleed(viewport, bleed)
        clipRect(band.left, band.top, band.right, band.bottom) {
            var masked = false
            frames.forEach { (frame, bounds) ->
                val replaysStackImage = frame.imageOverflow && stackBounds?.overlaps(bounds) == true
                val usable = if (replaysStackImage) carouselBounds else carouselBounds.limitToArtworkBleed(viewport, bleed)
                val paintBand = frame.paintBand(replaysStackImage, band, boundedBand, usable)
                if (paintBand.height <= 0f) return@forEach
                val drawsImage = imageOverlaps(replaysStackImage, frame, bounds, paintBand)
                val drawsShadow = frame.shadow && bounds.inflate(bleed).overlaps(paintBand)
                if (!drawsImage && !drawsShadow) return@forEach
                if (!masked && fade > 0f) {
                    drawContext.canvas.saveLayer(band, maskPaint)
                    masked = true
                }
                drawOverflowFrame(frame, bounds, replaysStackImage, usable, paintBand, drawsImage, drawsShadow)
            }
            if (masked) {
                drawArtworkOverflowFade(viewport, fade, hostSize)
                drawContext.canvas.restore()
            }
        }
    }

    private fun ArtworkShadowFrame.paintBand(
        replaysStackImage: Boolean,
        band: Rect,
        boundedBand: Rect,
        carouselClip: Rect,
    ): Rect {
        val frameBand = if (replaysStackImage) band else boundedBand
        return if (carousel) frameBand.intersect(carouselClip) else frameBand
    }

    private fun imageOverlaps(
        replaysStackImage: Boolean,
        frame: ArtworkShadowFrame,
        bounds: Rect,
        paintBand: Rect,
    ): Boolean {
        return (replaysStackImage || frame.boundedImageOverflow) && bounds.overlaps(paintBand)
    }

    private fun DrawScope.drawOverflowFrame(
        frame: ArtworkShadowFrame,
        bounds: Rect,
        replaysStackImage: Boolean,
        usable: Rect,
        paintBand: Rect,
        drawsImage: Boolean,
        drawsShadow: Boolean,
    ) {
        val drawFrame: DrawScope.() -> Unit = {
            if (drawsShadow) drawArtworkOverflowShadow(bounds, frame)
            if (drawsImage) drawArtworkOverflowImage(bounds, frame)
        }
        if (frame.neighbor && (!replaysStackImage || overflow.protectsCarouselEdges)) {
            drawTaperedArtwork(paintBand, usable.top, usable.bottom, taper, maskPaint, drawFrame)
        } else {
            clipRect(paintBand.left, paintBand.top, paintBand.right, paintBand.bottom, block = drawFrame)
        }
    }
}

private fun DrawScope.drawArtworkOverflowImage(bounds: Rect, frame: ArtworkShadowFrame) {
    val originalSize = frame.coordinates.size
    if (originalSize.width <= 0 || originalSize.height <= 0 || frame.alpha <= 0f) return
    val canvas = drawContext.canvas
    canvas.save()
    canvas.translate(bounds.left, bounds.top)
    canvas.scale(bounds.width / originalSize.width, bounds.height / originalSize.height)
    val alpha = frame.alpha.coerceIn(0f, 1f)
    if (alpha < 1f) {
        canvas.saveLayer(Rect(0f, 0f, originalSize.width.toFloat(), originalSize.height.toFloat()),
        frame.shadowCache.alphaPaint.apply { color = Color.Black.copy(alpha = alpha) })
    }
    drawLayer(frame.layer)
    if (alpha < 1f) canvas.restore()
    canvas.restore()
}

private fun DrawScope.drawArtworkOverflowShadow(bounds: Rect, frame: ArtworkShadowFrame) {
    val originalWidth = frame.coordinates.size.width.toFloat()
    if (originalWidth <= 0f || frame.alpha <= 0f) return
    val scale = bounds.width / originalWidth
    val originalHeight = frame.coordinates.size.height.toFloat()
    val outline = frame.shadowCache.outline(frame, this)
    val offset = 4.dp.toPx()
    val paint = frame.shadowCache.paint
    drawIntoCanvas { canvas ->
        canvas.save()
        canvas.translate(bounds.left, bounds.top)
        canvas.scale(scale, scale)
        // The recorded image owns this area, including translucent rear cards.
        canvas.clipPath(frame.shadowCache.mask, ClipOp.Difference)
        val alpha = frame.alpha.coerceIn(0f, 1f)
        if (alpha < 1f) {
            val bleed = ArtworkOverflowBleed.toPx()
            canvas.saveLayer(Rect(-bleed, -bleed, originalWidth + bleed, originalHeight + bleed),
                frame.shadowCache.alphaPaint.apply { color = Color.Black.copy(alpha = alpha) })
        }
        paint.color = Color.Black.copy(alpha = .75f)
        canvas.save()
        canvas.translate(offset, offset)
        canvas.drawOutline(outline, paint)
        canvas.restore()
        paint.color = Color.Black.copy(alpha = .5f)
        canvas.save()
        canvas.translate(-offset, -offset)
        canvas.drawOutline(outline, paint)
        canvas.restore()
        if (alpha < 1f) canvas.restore()
        canvas.restore()
    }
}
