@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
package app.n_zik.android.feature.player.screen.miniplayer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp

internal fun miniFoldPadding(values: () -> PaddingValues): PaddingValues = object : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection) = values().calculateLeftPadding(layoutDirection)
    override fun calculateTopPadding() = values().calculateTopPadding()
    override fun calculateRightPadding(layoutDirection: LayoutDirection) = values().calculateRightPadding(layoutDirection)
    override fun calculateBottomPadding() = values().calculateBottomPadding()
}

internal fun Modifier.reserveMiniPlayerSongInfo(): Modifier = layout { measurable, constraints ->
    val actionWidth = if (constraints.hasBoundedWidth) {
        val available = constraints.maxWidth
        val textReserve = minOf(64.dp.roundToPx(), (available - 48.dp.roundToPx()).coerceAtLeast(0))
        (available - textReserve).coerceAtLeast(constraints.minWidth)
    } else constraints.maxWidth
    val child = measurable.measure(constraints.copy(maxWidth = actionWidth))
    layout(child.width, child.height) { child.placeRelative(0, 0) }
}

internal fun miniFoldSpacing(resting: Dp, progress: () -> Float): Arrangement.Horizontal =
    object : Arrangement.Horizontal {
        override val spacing: Dp get() = resting * (1f - progress())

        override fun Density.arrange(totalSize: Int, sizes: IntArray, layoutDirection: LayoutDirection, outPositions: IntArray) {
            with(Arrangement.spacedBy(spacing)) { arrange(totalSize, sizes, layoutDirection, outPositions) }
        }
    }

internal fun Modifier.miniFoldSize(
    width: (() -> Dp)? = null,
    height: (() -> Dp)? = null,
    square: Boolean = false,
): Modifier = layout { measurable, constraints ->
    val widthPx = width?.invoke()?.roundToPx()
    val heightPx = if (square) widthPx else height?.invoke()?.roundToPx()
    val fittedWidth = widthPx?.let(constraints::constrainWidth)
    val fittedHeight = heightPx?.let(constraints::constrainHeight)
    val child = measurable.measure(constraints.copy(
        minWidth = fittedWidth ?: constraints.minWidth,
        maxWidth = fittedWidth ?: constraints.maxWidth,
        minHeight = fittedHeight ?: constraints.minHeight,
        maxHeight = fittedHeight ?: constraints.maxHeight,
    ))
    layout(child.width, child.height) { child.placeRelative(0, 0) }
}
