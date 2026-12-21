package app.n_zik.android.feature.player.components.actions

import kotlin.math.abs
import kotlin.math.roundToInt

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.usesGlassContour
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.feature.player.components.controls.LocalPlayerTransportGeometry

/** Reserve each action's touch width while its visible glyph retains its native size. */
internal fun playerBottomActionSpacing(
    actions: List<PlayerActionSlot>,
    sparseBottomActionsSpacedEvenly: Boolean,
): Arrangement.Horizontal =
    object : Arrangement.Horizontal {
        override fun Density.arrange(totalSize: Int, sizes: IntArray, layoutDirection: LayoutDirection, outPositions: IntArray) {
            val shares = FloatArray(sizes.size) { index ->
                val action = actions[index]
                val fullWidth = if (action.spansTwoCells) action.bottomTouchWidth else action.nativeHeight
                if (action.changingWidth) (sizes[index].toFloat() / fullWidth.roundToPx().coerceAtLeast(1)).coerceIn(0f, 1f)
                else 1f
            }
            val cellWidths = FloatArray(sizes.size) { index ->
                maxOf(sizes[index].toFloat(), actions[index].bottomTouchWidth.roundToPx() * shares[index])
            }
            val fullCellWidths = FloatArray(sizes.size) { index ->
                val action = actions[index]
                if (action.changingWidth) action.bottomTouchWidth.roundToPx().toFloat() else cellWidths[index]
            }
            val free = (totalSize - cellWidths.sum()).coerceAtLeast(0f)
            val gap = free / (shares.sum() + 1f)
            var occupied = gap
            val adaptiveCenters = FloatArray(sizes.size) { index ->
                val center = occupied + cellWidths[index] / 2f
                occupied += cellWidths[index] + gap * shares[index]
                center
            }
            // Keep the adaptive spacing while an ordinary fourth slot is leaving the row.
            val evenlySpaced = sparseBottomActionsSpacedEvenly && actions.none { it.spansTwoCells }
            val centers = if (evenlySpaced) {
                adaptiveCenters
            } else {
                val settled = sparseBottomActionCenters(actions, totalSize, fullCellWidths, sizes.indices) ?: adaptiveCenters
                // Blend from the remaining controls' anchors while a slot opens or closes.
                actions.indices.filter { actions[it].changingWidth }.singleOrNull()?.let { changing ->
                    val remaining = sparseBottomActionCenters(
                        actions, totalSize, fullCellWidths, sizes.indices.filter { it != changing },
                    ) ?: return@let null
                    val previous = remaining.getOrNull(changing - 1)
                    val next = remaining.getOrNull(changing + 1)
                    remaining[changing] = when {
                        previous == null -> 0f
                        next == null -> totalSize.toFloat()
                        else -> (previous + next) / 2f
                    }
                    FloatArray(sizes.size) { index ->
                        remaining[index] + (settled[index] - remaining[index]) * shares[changing]
                    }
                } ?: settled
            }
            sizes.forEachIndexed { index, width ->
                val start = (centers[index] - width / 2f).roundToInt()
                outPositions[index] = if (layoutDirection == LayoutDirection.Ltr) start else totalSize - start - width
            }
        }
    }

private fun sparseBottomActionCenters(
    actions: List<PlayerActionSlot>,
    totalSize: Int,
    cellWidths: FloatArray,
    indices: Iterable<Int>,
): FloatArray? {
    val occupied = indices.toList()
    if (occupied.isEmpty() || occupied.size > 3 ||
        occupied.size > 1 && occupied.any { actions[it].spansTwoCells }) return null

    val centers = FloatArray(actions.size)
    occupied.forEachIndexed { anchor, index ->
        centers[index] = when (anchor) {
            0 -> cellWidths[index] / 2f
            1 -> totalSize / 2f
            else -> totalSize - cellWidths[index] / 2f
        }
    }
    return centers.takeIf {
        occupied.zipWithNext().all { (left, right) ->
            centers[right] - centers[left] >= (cellWidths[left] + cellWidths[right]) / 2f
        }
    }
}

@Composable
internal fun Modifier.playerVisibleToolbarBounds(settings: GlassSettings, background: Color, nativeHeight: Dp): Modifier {
    val geometry = LocalPlayerTransportGeometry.current
    val surface = settings.usesGlassMaterial(GlassArea.ActionButtons) ||
        settings.usesGlassContour(GlassArea.ActionButtons) || background.alpha > 0f
    val nativePixels = with(LocalDensity.current) { nativeHeight.toPx() }
    DisposableEffect(geometry) { onDispose { geometry?.toolbar = null; geometry?.visibleToolbar = null } }
    return onPlaced { coordinates ->
        val frame = geometry?.bounds(coordinates)
        geometry?.toolbar = frame
        geometry?.visibleToolbar = frame?.let {
            val inset = if (surface) 0f else ((it.height - nativePixels) / 2).coerceAtLeast(0f)
            Rect(it.left, it.top + inset, it.right, it.bottom - inset)
        }
    }
}

internal fun Density.playerActionTouchCanvasWidth(
    index: Int,
    bounds: Map<Int, Rect>,
    actions: List<PlayerActionSlot>,
    horizontalOverflow: Boolean,
    requested: Dp,
    nativeSize: Dp,
): Int {
    val own = bounds[index].takeUnless { horizontalOverflow }
    fun availableWidth(neighborIndex: Int): Float {
        val neighbor = bounds[neighborIndex]
        if (own == null || neighbor == null) return Float.POSITIVE_INFINITY
        val distance = abs(own.center.x - neighbor.center.x)
        return if (actions.getOrNull(neighborIndex)?.spansTwoCells == true) {
            (distance - neighbor.width / 2) * 2
        } else distance
    }
    return minOf(requested.toPx(), availableWidth(index - 1), availableWidth(index + 1))
        .coerceAtLeast(nativeSize.toPx())
        .roundToInt()
}
