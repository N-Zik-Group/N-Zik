@file:kotlin.OptIn(ExperimentalMaterial3ExpressiveApi::class)
package app.n_zik.android.design.items

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.helpers.ui.medium
import app.n_zik.android.design.helpers.ui.secondary
import app.n_zik.android.design.helpers.ui.semiBold
import app.n_zik.android.design.helpers.ui.shimmerEffect

internal const val FullSongListPlaceholderCount = 12

@Composable
internal fun SongItemPlaceholders(count: Int, modifier: Modifier = Modifier, showThumbnail: Boolean = true) {
    Column(modifier) {
        repeat(count) { index ->
            SongItemPlaceholder(trackNumber = if (showThumbnail) null else index + 1)
        }
    }
}

/** New component that more closely resembles the final SongItem currently in use. */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun SongItemPlaceholder(
    modifier: Modifier = Modifier,
    trackNumber: Int? = null,
    title: String? = null,
    artist: String? = null,
    onDevice: Boolean = false,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy( 12.dp ),
        modifier = modifier.fillMaxWidth()
                           .padding(
                               vertical = Dimensions.itemsVerticalPadding,
                               horizontal = 16.dp
                           )
    ) {
        val artworkSlot = Modifier.size(Dimensions.thumbnails.song)
        if (trackNumber == null) {
            Box(artworkSlot.clip(thumbnailShape()).shimmerEffect())
        } else {
            Box(artworkSlot, contentAlignment = Alignment.Center) {
                BasicText(trackNumber.toString(), style = typography().s.semiBold.copy(color = colorPalette().textDisabled))
            }
        }

        Column(
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val titleStyle = typography().xs.semiBold
            Box(Modifier.fillMaxWidth()) {
                ItemTextPlaceholder(title, titleStyle, width = 0.7f)
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                val artistStyle = typography().xs.semiBold.secondary
                Box(Modifier.weight(1f)) {
                    ItemTextPlaceholder(artist, artistStyle, width = 0.3f)
                }

                BasicText(
                    text = "--:--",
                    style = typography().xxs.secondary.medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp, start = 5.dp)
                )

                Spacer(modifier = Modifier.padding( horizontal = 4.dp ))

                IconButton(
                    onClick = {},
                    icon = if (onDevice) R.drawable.folder else DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED.iconId,
                    color = colorPalette().textDisabled,
                    modifier = Modifier.size( 20.dp ),
                    enabled = false
                )
            }
        }
    }
}
