package app.n_zik.android.feature.player.components.sheet

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

/** Shared bounds for the deploy card background and content clip. */
internal data class CardGeometry(
    val left: Float,
    val width: Float,
    val height: Float,
    val cornerPx: Float,
)

internal fun computeCardGeometry(
    p: Float,
    size: Size,
    collapsedHeightPx: Float,
    horizontalPaddingPx: Float,
    baseCornerPx: Float,
    corner28Px: Float,
    startInsetPx: Float = 0f,
    endInsetPx: Float = 0f,
): CardGeometry {
    val cardHeight = collapsedHeightPx + (size.height - collapsedHeightPx) * p
    // The collapsed card can be narrowed on either side (a navigation rail there); it still
    // grows to the full width, so its left edge goes from the collapsed edge to 0
    val collapsedLeft = horizontalPaddingPx + startInsetPx
    val startWidth = size.width - collapsedLeft - (horizontalPaddingPx + endInsetPx)
    val cardWidth = startWidth + (size.width - startWidth) * p
    val cardLeft = collapsedLeft * (1f - p)
    val cornerPx = if (p < 0.5f) {
        baseCornerPx + (corner28Px - baseCornerPx) * (p / 0.5f)
    } else {
        corner28Px * (1f - (p - 0.5f) / 0.5f)
    }
    return CardGeometry(cardLeft, cardWidth, cardHeight, cornerPx)
}

/** Resolve bounded user roundness against the actual mini, never the fullscreen sheet. */
internal fun collapsedCardCornerPx(
    shape: Shape,
    size: Size,
    collapsedHeightPx: Float,
    horizontalPaddingPx: Float,
    startInsetPx: Float = 0f,
    endInsetPx: Float = 0f,
    density: Density,
): Float {
    val collapsedSize = Size(
        (size.width - 2f * horizontalPaddingPx - startInsetPx - endInsetPx).coerceAtLeast(0f),
        collapsedHeightPx.coerceAtLeast(0f),
    )
    return (shape as? RoundedCornerShape)?.topStart?.toPx(collapsedSize, density)
        ?: with(density) { 16.dp.toPx() }
}

/** Translates the sheet from its collapsed top or bottom anchor to full screen. */
internal fun sheetTranslationY(
    progress: Float,
    parentHeightPx: Float,
    collapsedHeightPx: Float,
    bottomPaddingPx: Float,
    topPaddingPx: Float?,
): Float {
    val collapsedY = topPaddingPx ?: (parentHeightPx - collapsedHeightPx - bottomPaddingPx)
    return collapsedY * (1f - progress.coerceIn(0f, 1f))
}

/** Map only the part below the collapsed anchor, including drags that reverse across it. */
internal fun sheetAnchorDelta(deltaPx: Float, belowAnchorPx: Float, scale: Float): Float {
    if (scale <= 0f || scale == 1f || !scale.isFinite()) return deltaPx
    val current = if (belowAnchorPx > 0f) belowAnchorPx * scale else belowAnchorPx
    val next = current + deltaPx
    return (if (next > 0f) next / scale else next) - belowAnchorPx
}

/** Moves the card from its collapsed anchor toward the edge it dismisses through. */
internal fun miniPlayerDismissOffset(
    dismissProgress: Float,
    collapsedYPx: Float,
    parentHeightPx: Float,
    collapsedHeightPx: Float,
    anchoredAtTop: Boolean,
): Float {
    val edgeY = if (anchoredAtTop) -collapsedHeightPx else parentHeightPx
    return (edgeY - collapsedYPx) * dismissProgress
}

/** The full player fades in once the mini-player has faded out. */
const val PLAYER_SHEET_HANDOVER_PROGRESS = 0.45f

fun playerContentFade(progress: Float): Float =
    ((progress - PLAYER_SHEET_HANDOVER_PROGRESS) / (1f - PLAYER_SHEET_HANDOVER_PROGRESS)).coerceIn(0f, 1f)

/** Fades the mini-player out before the full player appears. */
fun miniPlayerFade(progress: Float): Float =
    1f - (progress / PLAYER_SHEET_HANDOVER_PROGRESS).coerceIn(0f, 1f)

/** Glass fades its body first, retaining the cover and controls until the full player takes over. */
internal fun miniPlayerContentFade(progress: Float, glassMaterial: Boolean): Float {
    val position = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f
    return if (glassMaterial) 1f - playerContentFade(position) else miniPlayerFade(position)
}

/** The mini-player owns the background below this progress. */
internal const val CARD_BG_COLLAPSED_EPSILON = 0.01f

/** Keeps the expanded sheet opaque behind transparent player content. */
internal fun shouldDrawCardBackground(progress: Float): Boolean =
    progress.coerceIn(0f, 1f) > CARD_BG_COLLAPSED_EPSILON
