@file:kotlin.OptIn(ExperimentalMaterial3ExpressiveApi::class)
package app.n_zik.android.design.items

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi

import app.n_zik.android.R
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.buttons.icon.IconButton
import app.n_zik.android.design.loading.ItemTextPlaceholder
import app.n_zik.android.design.styling.medium
import app.n_zik.android.design.styling.secondary
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.design.layout.modifiers.shimmerEffect
import app.n_zik.android.design.theme.options.LibraryDisplay

internal const val FullSongListPlaceholderCount = 12

@Composable
internal fun SongItemPlaceholders(count: Int, modifier: Modifier = Modifier, showThumbnail: Boolean = true) {
    Column(modifier) {
        repeat(count) { index ->
            SongItemPlaceholder(trackNumber = if (showThumbnail) null else index + 1)
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun SongItemPlaceholder(
    modifier: Modifier = Modifier,
    trackNumber: Int? = null,
    title: String? = null,
    artist: String? = null,
    onDevice: Boolean = false,
    display: LibraryDisplay = LibraryDisplay.STANDARD,
) {
    LibrarySongLayout(
        display = display,
        modifier = modifier.fillMaxWidth(),
        artwork = {
            if (trackNumber == null) {
                Box(Modifier.fillMaxSize().clip(thumbnailShape()).shimmerEffect())
            } else {
                BasicText(
                    trackNumber.toString(),
                    style = typography().s.semiBold.copy(color = colorPalette().textDisabled),
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        },
        details = { width ->
            Column(
                width,
                horizontalAlignment = if (display.isGrid) Alignment.CenterHorizontally else Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ItemTextPlaceholder(title, typography().xs.semiBold, width = 0.7f)
                SongMetadataLine(stacked = display.isGrid, text = { artistWidth ->
                    Box(artistWidth, contentAlignment = if (display.isGrid) Alignment.Center else Alignment.CenterStart) {
                        ItemTextPlaceholder(artist, typography().xs.semiBold.secondary, width = 0.3f)
                    }
                }) {
                    BasicText(
                        text = "--:--",
                        style = typography().xxs.secondary.medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (display.isGrid) Modifier else Modifier.padding(top = 4.dp, start = 5.dp),
                    )
                    Spacer(if (display.isGrid) Modifier.weight(1f) else Modifier.padding(horizontal = 4.dp))
                    IconButton(
                        onClick = {},
                        icon = if (onDevice) R.drawable.folder else DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED.iconId,
                        color = colorPalette().textDisabled,
                        modifier = Modifier.size(20.dp),
                        enabled = false,
                    )
                }
            }
        },
    )
}
