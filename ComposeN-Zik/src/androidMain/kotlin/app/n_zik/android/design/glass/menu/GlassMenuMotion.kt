package app.n_zik.android.design.glass.menu

import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.lerp
import app.n_zik.android.design.glass.overlay.GlassMenuEntry

/** Menu offset in window coordinates with the pivot relative to the pane. */
@Immutable
data class GlassMenuPlacement(val offset: IntOffset, val pivot: TransformOrigin)

/** Matches Material3 DropdownMenu's start/end and below/above/center placement candidates. */
fun placeGlassMenu(
    anchor: Rect,
    menu: IntSize,
    window: IntSize,
    margin: Int,
    layoutDirection: LayoutDirection = LayoutDirection.Ltr,
    anchorAligned: Boolean = false,
    anchorFraction: Float = 1f,
    anchorOffsetX: Int = 0,
): GlassMenuPlacement {
    // Candidate order and overflow policy follow AndroidX Material3 1.5 MenuPosition.kt (Apache-2.0).
    val left = anchor.left.roundToInt()
    val right = anchor.right.roundToInt() - menu.width
    val edgeX = if (anchor.center.x < window.width / 2) 0 else window.width - menu.width
    val candidatesX = if (layoutDirection == LayoutDirection.Ltr) listOf(left, right, edgeX)
        else listOf(right, left, edgeX)
    val logicalFraction = if (anchorFraction.isFinite()) anchorFraction.coerceIn(0f, 1f) else 1f
    val fraction = if (layoutDirection == LayoutDirection.Rtl) 1f - logicalFraction else logicalFraction
    val alignedX = (anchor.left + (anchor.width - menu.width) * fraction).roundToInt() + anchorOffsetX
    val x = if (anchorAligned) alignedX.coerceIn(0, (window.width - menu.width).coerceAtLeast(0))
        else candidatesX.firstOrNull { it >= 0 && it + menu.width <= window.width }
        ?: if (menu.width >= window.width) (window.width - menu.width) / 2
        else edgeX.coerceIn(0, window.width - menu.width)
    val y = menuTop(anchor, menu, window, margin, anchorAligned)
    return GlassMenuPlacement(
        IntOffset(x, y),
        TransformOrigin(
            ((anchor.center.x - x) / menu.width.coerceAtLeast(1)).coerceIn(0f, 1f),
            ((anchor.center.y - y) / menu.height.coerceAtLeast(1)).coerceIn(0f, 1f),
        ),
    )
}

private fun menuTop(
    anchor: Rect,
    menu: IntSize,
    window: IntSize,
    margin: Int,
    anchorAligned: Boolean,
): Int {
    val edgeY = if (anchor.center.y < window.height / 2) 0 else window.height - menu.height
    val candidatesY = listOf(
        anchor.bottom.roundToInt(),
        anchor.top.roundToInt() - menu.height,
        anchor.top.roundToInt() - menu.height / 2,
        edgeY,
    )
    return if (anchorAligned) {
        val limit = (window.height - menu.height).coerceAtLeast(0)
        val below = anchor.bottom.roundToInt()
        val above = anchor.top.roundToInt() - menu.height
        when {
            below in 0..limit -> below
            above in 0..limit -> above
            else -> below.coerceIn(0, limit)
        }
    } else candidatesY.firstOrNull { it >= margin && it + menu.height <= window.height - margin }
        ?: if (menu.height >= window.height - 2 * margin) (window.height - menu.height) / 2
        else edgeY.coerceIn(margin, window.height - margin - menu.height)
}

@Immutable
internal data class GlassMenuFrame(val bounds: Rect, val refractionPulse: Float)

internal const val GLASS_MENU_OPEN_DURATION_MS = 280
internal const val GLASS_MENU_CLOSE_DURATION_MS = 240
internal val GlassMenuOpenEasing = CubicBezierEasing(.28f, 0f, .18f, 1.04f)
internal val GlassMenuCloseEasing = CubicBezierEasing(.3f, 0f, .2f, 1.02f)

/** Size and a bounded spatial arc evolve independently, then retrace on close with elastic settling. */
internal fun glassMenuFrame(anchor: Rect, target: Rect, progress: Float, viewport: IntSize? = null): GlassMenuFrame {
    val p = progress.coerceIn(0f, 1f)
    // A safe viewport may exclude part of a chrome button. Its first/last frame must
    // still coincide with that button; clamping it first creates a visible jump.
    if (p == 0f) return GlassMenuFrame(anchor, 0f)
    val spatial = progress.coerceIn(-.03f, 1.03f)
    val pulse = if (p == 0f || p == 1f) 0f else sin(PI.toFloat() * p)
    // Open sideways before stretching down. Reversing the same path returns a soft bubble,
    // rather than a tall narrow column with the source glyph halfway down the screen.
    val widthProgress = if (spatial in 0f..1f) 1f - (1f - spatial).pow(1.35f) else spatial
    val heightProgress = if (spatial in 0f..1f) spatial.pow(1.6f) else spatial
    val sway = minOf(anchor.width, anchor.height).coerceAtLeast(0f) * .28f * pulse
    val width = lerp(anchor.width.coerceAtLeast(1f), target.width, widthProgress)
        .coerceIn(1f, (viewport?.width?.toFloat() ?: Float.POSITIVE_INFINITY).coerceAtLeast(1f))
    val height = lerp(anchor.height.coerceAtLeast(1f), target.height, heightProgress)
        .coerceIn(1f, (viewport?.height?.toFloat() ?: Float.POSITIVE_INFINITY).coerceAtLeast(1f))
    val centerX = lerp(anchor.center.x, target.center.x, widthProgress) + sign(target.center.x - anchor.center.x) * sway
    val centerY = lerp(anchor.center.y, target.center.y, heightProgress) + sign(target.center.y - anchor.center.y) * sway
    val left = if (viewport == null) centerX - width / 2
        else (centerX - width / 2).coerceIn(0f, (viewport.width - width).coerceAtLeast(0f))
    val top = if (viewport == null) centerY - height / 2
        else (centerY - height / 2).coerceIn(0f, (viewport.height - height).coerceAtLeast(0f))
    return GlassMenuFrame(
        bounds = Rect(left, top, left + width, top + height),
        refractionPulse = pulse,
    )
}

internal fun glassMenuContentAlpha(progress: Float): Float = ((progress - .5f) / .4f).coerceIn(0f, 1f)

internal fun glassMenuSourceAlpha(progress: Float): Float = ((.2f - progress) / .12f).coerceIn(0f, 1f)

/** Route changes may move the surviving trigger while the old pane is already closing. */
internal fun glassMenuReturnAnchor(entry: GlassMenuEntry): Rect =
    if (entry.visible) entry.anchor else entry.trigger?.bounds?.takeUnless { it == Rect.Zero } ?: entry.anchor
