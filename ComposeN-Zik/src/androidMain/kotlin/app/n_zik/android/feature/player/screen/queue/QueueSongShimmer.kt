package app.n_zik.android.feature.player.screen.queue

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.glass.queue.GlassSongRowSurface
import app.n_zik.android.models.Song
import app.n_zik.android.design.buttons.icon.IconButton
import app.n_zik.android.design.items.SongItemPlaceholder
import app.n_zik.android.design.styling.favoritesOverlay
import app.n_zik.android.design.styling.uiRoundnessShape

@Composable
internal fun QueueSongShimmer(
    song: Song?,
    background: Color,
    isCurrent: Boolean,
    hasReorderSlot: Boolean,
    showReorderHandle: Boolean,
    showSelection: Boolean,
    handleAlpha: Float,
) {
    val palette = colorPalette()
    val shape = uiRoundnessShape()
    val reorderSpace = if (hasReorderSlot) 36.dp else 0.dp
    val selectionSpace = if (showSelection) 52.dp else 0.dp
    GlassSongRowSurface(background, palette.favoritesOverlay.takeIf { isCurrent }, shape) { rowBackground ->
        Box(Modifier.fillMaxWidth().clip(shape).then(rowBackground)) {
            SongItemPlaceholder(
                modifier = Modifier.padding(end = reorderSpace + selectionSpace),
                title = song?.cleanTitle(),
                artist = song?.cleanArtistsText(),
            )
            if (showSelection) {
                IconButton(
                    icon = R.drawable.unchecked_outline,
                    color = palette.textDisabled,
                    enabled = false,
                    onClick = {},
                    modifier = Modifier.align(Alignment.CenterEnd)
                        .padding(end = 24.dp + reorderSpace)
                        .size(24.dp),
                )
            }
            if (showReorderHandle) {
                IconButton(
                    icon = R.drawable.reorder,
                    color = palette.textDisabled,
                    enabled = false,
                    onClick = {},
                    modifier = Modifier.align(Alignment.CenterEnd)
                        .padding(end = 16.dp)
                        .size(24.dp)
                        .alpha(handleAlpha),
                )
            }
        }
    }
}
