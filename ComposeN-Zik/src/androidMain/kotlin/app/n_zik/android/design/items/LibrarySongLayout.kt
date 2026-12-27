package app.n_zik.android.design.items

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.theme.options.LibraryDisplay

/** Shares geometry between songs, local folders and their loading placeholders. */
@Composable
internal fun LibrarySongLayout(
    display: LibraryDisplay,
    modifier: Modifier,
    artwork: @Composable BoxScope.() -> Unit,
    details: @Composable (Modifier) -> Unit,
    controls: @Composable RowScope.() -> Unit = {},
) {
    val frame = modifier.padding(
        vertical = Dimensions.itemsVerticalPadding,
        horizontal = if (display.isGrid) 8.dp else 16.dp,
    )
    if (display.isGrid) {
        Column(frame, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                artwork()
                Row(Modifier.align(Alignment.BottomEnd), verticalAlignment = Alignment.CenterVertically, content = controls)
            }
            details(Modifier.fillMaxWidth())
        }
    } else {
        Row(
            modifier = frame,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(display.artworkSize), content = artwork)
            details(Modifier.weight(1f))
            controls()
        }
    }
}

/** Grid badges follow the title width. Only playback details need a separate line. */
@Composable
internal fun SongMetadataLine(
    stacked: Boolean,
    text: @Composable (Modifier) -> Unit,
    leading: Boolean = false,
    indicators: @Composable RowScope.() -> Unit,
) {
    if (stacked && !leading) {
        text(Modifier)
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = indicators,
        )
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (leading) indicators()
        text(Modifier.weight(1f, fill = !stacked))
        if (!leading) indicators()
    }
}
