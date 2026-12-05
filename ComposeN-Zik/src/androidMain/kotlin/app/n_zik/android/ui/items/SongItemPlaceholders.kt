@file:kotlin.OptIn(ExperimentalMaterial3ExpressiveApi::class)
package app.n_zik.android.ui.items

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
import app.n_zik.android.colorPalette
import app.n_zik.android.enums.DownloadedStateMedia
import app.n_zik.android.thumbnailShape
import app.n_zik.android.typography
import app.n_zik.android.ui.components.themed.IconButton
import app.n_zik.android.ui.components.themed.MeasuredMetadataPlaceholder
import app.n_zik.android.ui.styling.Dimensions
import app.n_zik.android.uiRoundnessShape
import app.n_zik.android.utils.medium
import app.n_zik.android.utils.secondary
import app.n_zik.android.utils.semiBold
import app.n_zik.android.utils.shimmerEffect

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
                if (title == null) {
                    BasicText("", style = titleStyle, maxLines = 1,
                        modifier = Modifier.fillMaxWidth(0.7f).clip(uiRoundnessShape()).shimmerEffect())
                } else {
                    MeasuredMetadataPlaceholder(title, titleStyle, maxLines = 1)
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                val artistStyle = typography().xs.semiBold.secondary
                Box(Modifier.weight(1f)) {
                    if (artist == null) {
                        BasicText("", style = artistStyle, maxLines = 1,
                            modifier = Modifier.fillMaxWidth(0.3f).clip(uiRoundnessShape()).shimmerEffect())
                    } else {
                        MeasuredMetadataPlaceholder(artist, artistStyle, maxLines = 1)
                    }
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
