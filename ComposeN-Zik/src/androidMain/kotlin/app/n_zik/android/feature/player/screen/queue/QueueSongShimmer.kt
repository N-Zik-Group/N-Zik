package app.n_zik.android.feature.player.screen.queue

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.design.buttons.icon.IconButton
import app.n_zik.android.design.glass.queue.GlassSongRowSurface
import app.n_zik.android.design.items.SongItemPlaceholder
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.favoritesOverlay
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.theme.options.LibraryDisplay
import app.n_zik.android.models.Song

@Composable
internal fun QueueSongShimmer(
    song: Song?,
    background: Color,
    isCurrent: Boolean,
    hasReorderSlot: Boolean,
    showReorderHandle: Boolean,
    showSelection: Boolean,
    handleAlpha: Float,
    display: LibraryDisplay = LibraryDisplay.STANDARD,
) {
    val palette = colorPalette()
    val shape = uiRoundnessShape()
    val reorderSpace = if (hasReorderSlot && !display.isGrid) 36.dp else 0.dp
    val selectionSpace = if (showSelection && !display.isGrid) 52.dp else 0.dp
    GlassSongRowSurface(background, palette.favoritesOverlay.takeIf { isCurrent }, shape) { rowBackground ->
        Box(Modifier.fillMaxWidth().clip(shape).then(rowBackground)) {
            SongItemPlaceholder(
                display = display,
                modifier = Modifier.padding(end = reorderSpace + selectionSpace),
                title = song?.cleanTitle(),
                artist = song?.cleanArtistsText(),
            )
            QueueShimmerActions(display, showSelection, showReorderHandle, palette.textDisabled, reorderSpace, handleAlpha)
        }
    }
}

@Composable
private fun BoxScope.QueueShimmerActions(
    display: LibraryDisplay,
    showSelection: Boolean,
    showReorderHandle: Boolean,
    disabledColor: Color,
    reorderSpace: Dp,
    handleAlpha: Float,
) {
    if (showSelection) {
        IconButton(
            icon = R.drawable.unchecked_outline,
            color = disabledColor,
            enabled = false,
            onClick = {},
            modifier = Modifier.align(if (display.isGrid) Alignment.TopStart else Alignment.CenterEnd)
                .padding(end = 24.dp + reorderSpace, start = if (display.isGrid) 8.dp else 0.dp)
                .size(24.dp),
        )
    }
    if (showReorderHandle) {
        IconButton(
            icon = R.drawable.reorder,
            color = disabledColor,
            enabled = false,
            onClick = {},
            modifier = Modifier.align(if (display.isGrid) Alignment.TopEnd else Alignment.CenterEnd)
                .padding(end = if (display.isGrid) 8.dp else 16.dp, top = if (display.isGrid) 8.dp else 0.dp)
                .size(24.dp)
                .alpha(handleAlpha),
        )
    }
}
