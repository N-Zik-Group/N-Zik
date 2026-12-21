package app.n_zik.android.feature.player.components.miniplayer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

internal val MiniPlayerControlSize = 36.dp
internal val MiniPlayerRestingButtonSpacing = 8.dp
internal val LocalMiniPlayerActionRowScrollable = compositionLocalOf { false }

/** The row gives every action the same visual seat. Clickable supplies the expanded touch target. */
@Composable
internal fun MiniPlayerActionCanvas(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.(Modifier) -> Unit,
) {
    Box(modifier.size(MiniPlayerControlSize), contentAlignment = Alignment.Center) {
        content(Modifier.requiredSize(MiniPlayerControlSize))
    }
}
