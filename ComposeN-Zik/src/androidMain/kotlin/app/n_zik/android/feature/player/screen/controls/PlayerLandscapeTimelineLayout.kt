package app.n_zik.android.feature.player.screen.controls

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.n_zik.android.design.layout.modifiers.conditional

@Composable
internal fun ColumnScope.PlayerLandscapeTimelineLayout(
    expandedLandscape: Boolean,
    swapControlsWithTimeline: () -> Boolean,
    timeline: @Composable () -> Unit,
    transport: @Composable () -> Unit,
) {
    Spacer(
        modifier = Modifier
            .height(if (expandedLandscape) 10.dp else 25.dp)
    )

    if (!swapControlsWithTimeline()) {
        timeline()
        Spacer(
            modifier = Modifier
                .animateContentSize()
                .conditional(!expandedLandscape) { weight(0.4f) }
                .conditional(expandedLandscape) { height(15.dp) }
        )
        transport()
        Spacer(
            modifier = Modifier
                .animateContentSize()
                .conditional(!expandedLandscape) { weight(0.5f) }
                .conditional(expandedLandscape) { height(15.dp) }
        )
    } else {
        transport()
        Spacer(
            modifier = Modifier
                .animateContentSize()
                .conditional(!expandedLandscape) { weight(0.5f) }
                .conditional(expandedLandscape) { height(15.dp) }
        )
        timeline()
        Spacer(
            modifier = Modifier
                .animateContentSize()
                .conditional(!expandedLandscape) { weight(0.4f) }
                .conditional(expandedLandscape) { height(15.dp) }
        )
    }
}
