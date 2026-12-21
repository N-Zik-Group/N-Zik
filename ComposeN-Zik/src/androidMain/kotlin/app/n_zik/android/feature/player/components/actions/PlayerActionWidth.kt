package app.n_zik.android.feature.player.components.actions

import kotlin.math.roundToInt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import app.n_zik.android.feature.player.options.PlayerActionBarWidth
import app.n_zik.android.feature.player.options.PlayerTimelineSize
import app.n_zik.android.data.settings.playerActionBarFollowsTimelineKey
import app.n_zik.android.data.settings.playerActionBarWidthKey
import app.n_zik.android.data.settings.playerTimelineSizeKey
import app.n_zik.android.data.settings.rememberPreference

private val PlayerLandscapeInformationClearance = 8.dp

@Composable
internal fun rememberPlayerActionBarWidth(landscape: Boolean): PlayerActionBarWidth {
    val manual by rememberPreference(playerActionBarWidthKey, PlayerActionBarWidth.Medium)
    val followsTimeline by rememberPreference(playerActionBarFollowsTimelineKey, false)
    if (!followsTimeline) return manual
    if (landscape) return PlayerActionBarWidth.Medium
    val timelineSize by rememberPreference(playerTimelineSizeKey, PlayerTimelineSize.Biggest)
    return PlayerActionBarWidth.entries.firstOrNull { it.timelineSize == timelineSize } ?: PlayerActionBarWidth.Medium
}

private fun Density.playerActionRailWidth(
    viewport: Int,
    landscape: Boolean,
    preset: PlayerActionBarWidth,
): Int {
    val fraction = if (landscape && preset != PlayerActionBarWidth.Small) 1f else when (preset) {
        PlayerActionBarWidth.Small -> .8f
        PlayerActionBarWidth.Medium -> PlayerControlsWidthFraction
        PlayerActionBarWidth.Big -> .93f
        PlayerActionBarWidth.Biggest -> .97f
        PlayerActionBarWidth.Expanded -> 1f
    }
    val margin = if (landscape) when (preset) {
        PlayerActionBarWidth.Small, PlayerActionBarWidth.Medium -> 12.dp
        PlayerActionBarWidth.Big -> 8.dp
        PlayerActionBarWidth.Biggest -> 4.dp
        PlayerActionBarWidth.Expanded -> 0.dp
    } else 0.dp
    val available = (viewport - 2 * margin.roundToPx()).coerceAtLeast(0)
    return minOf((viewport * fraction).roundToInt(), available)
}

/** Shared horizontal geometry for the full-player lower rows and landscape information plate. */
fun Modifier.playerActionToolbarWidth(
    landscape: Boolean,
    preset: PlayerActionBarWidth = PlayerActionBarWidth.Medium,
): Modifier = layout { measurable, constraints ->
    if (!constraints.hasBoundedWidth) {
        val child = measurable.measure(constraints)
        layout(child.width, child.height) { child.placeRelative(0, 0) }
    } else {
        val viewport = constraints.maxWidth
        val rail = playerActionRailWidth(viewport, landscape, preset)
        val contentWidth = if (landscape) rail else maxOf(constraints.minWidth, rail)
        val child = measurable.measure(constraints.copy(minWidth = contentWidth, maxWidth = contentWidth))
        val width = if (landscape) viewport else child.width
        layout(width, child.height) { child.placeRelative((width - child.width) / 2, 0) }
    }
}

internal fun Modifier.playerLandscapeInformationWidth(
    timelineInset: Dp,
    contentInset: Dp,
): Modifier = layout { measurable, constraints ->
    val extra = if (constraints.hasBoundedWidth && constraints.maxWidth > 0) {
        // The surrounding column already applied the Timeline size. Honor it wherever the text fits.
        val existingInset = timelineInset.roundToPx()
        val viewport = constraints.maxWidth + 2 * existingInset
        val rail = playerActionRailWidth(viewport, true, PlayerActionBarWidth.Medium)
        ((viewport - rail + 1) / 2 + PlayerLandscapeInformationClearance.roundToPx() -
            existingInset - contentInset.roundToPx()).coerceIn(0, constraints.maxWidth / 2)
    } else 0
    val child = measurable.measure(constraints.offset(horizontal = -2 * extra))
    layout(child.width + 2 * extra, child.height) { child.placeRelative(extra, 0) }
}
