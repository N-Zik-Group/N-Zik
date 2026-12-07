@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
package app.n_zik.android.ui.screens.player

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.LayoutDirection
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
