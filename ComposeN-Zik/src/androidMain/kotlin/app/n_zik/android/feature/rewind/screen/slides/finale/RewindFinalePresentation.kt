package app.n_zik.android.feature.rewind.screen.slides.finale

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

import app.n_zik.android.feature.rewind.screen.rewindCaptureMode
import app.n_zik.android.feature.rewind.screen.rewindShareCaptureActive
import app.n_zik.android.feature.rewind.screen.slides.LocalRewindTextScale
import app.n_zik.android.feature.rewind.screen.slides.RewindArtistArtwork
import app.n_zik.android.feature.rewind.screen.slides.RewindArtworkWithFallback
import app.n_zik.android.feature.rewind.screen.slides.RewindPlaylistArtwork
import app.n_zik.android.feature.rewind.screen.slides.RewindReveal
import app.n_zik.android.feature.rewind.screen.slides.rewindCardBackground
import app.n_zik.android.feature.rewind.screen.slides.rewindColors
import app.n_zik.android.feature.rewind.screen.slides.rewindMarqueeOnly

@Composable
internal fun FinaleStatTile(
    label: String,
    value: String,
    background: Color,
    foreground: Color,
    valueSize: TextUnit,
    active: Boolean,
    delayMillis: Int,
    modifier: Modifier = Modifier
) {
    val textScale = LocalRewindTextScale.current
    val density = LocalDensity.current
    BoxWithConstraints(modifier = modifier) {
        // Approximate sp as dp for the natural tile height.
        val naturalDp = valueSize.value.dp + textScale.size(8.sp).value.dp + 18.dp
        val tileHeightDp = with(density) { constraints.maxHeight.toDp() }
        // Constraint-driven height prevents text resizing from feeding back into layout.
        val compressed = tileHeightDp < naturalDp
        // Drop the label before clipping the value.
        val fittedValueSize = if (compressed) {
            (tileHeightDp - 18.dp).coerceAtLeast(6.dp).value.sp
        } else {
            valueSize
        }
        RewindReveal(active, delayMillis, scaleFrom = 0.86f, modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    // Clip to the row when the grid shrinks.
                    .fillMaxHeight()
                    .rewindCardBackground(background, RoundedCornerShape(10.dp))
                    .clip(RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp)
            ) {
                Text(
                    text = value,
                    color = foreground,
                    fontSize = fittedValueSize,
                    lineHeight = fittedValueSize,
                    fontWeight = FontWeight.Black,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!compressed) {
                    Text(
                        text = label,
                        color = foreground.copy(alpha = 0.66f),
                        fontSize = textScale.size(8.sp),
                        fontWeight = FontWeight.Black,
                        letterSpacing = textScale.letterSpacing(0.7.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
internal fun FinaleFeature(
    label: String,
    title: String,
    subtitle: String,
    imageUrl: String?,
    circular: Boolean,
    artistName: String?,
    background: androidx.compose.ui.graphics.Color,
    labelColor: androidx.compose.ui.graphics.Color = rewindColors.value.lime,
    playlistId: Long? = null,
    playlistName: String = "",
    playlistBrowseId: String? = null,
    playlistIsYoutube: Boolean = false
) {
    val textScale = LocalRewindTextScale.current
    val export = rewindShareCaptureActive.value || rewindCaptureMode.value
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .rewindCardBackground(background, RoundedCornerShape(10.dp))
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (circular && !artistName.isNullOrBlank()) {
            RewindArtistArtwork(
                artistName = artistName,
                primaryUrl = imageUrl,
                preferWikipedia = true,
                modifier = Modifier.size(36.dp)
            )
        } else if (playlistId != null) {
            // Match the top playlists mosaic because playlists have no cover field.
            RewindPlaylistArtwork(
                playlistId = playlistId,
                title = title,
                name = playlistName,
                browseId = playlistBrowseId,
                isYoutubePlaylist = playlistIsYoutube,
                sizeDp = 36.dp,
                modifier = Modifier.size(36.dp)
            )
        } else {
            RewindArtworkWithFallback(
                imageUrl = imageUrl,
                title = title,
                modifier = Modifier.size(36.dp),
                circular = circular,
                background = rewindColors.value.ink,
                foreground = rewindColors.value.cream
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                color = labelColor,
                fontSize = textScale.size(7.sp),
                fontWeight = FontWeight.Black,
                letterSpacing = textScale.letterSpacing(0.7.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (export) title else title.replace('\n', ' '),
                color = rewindColors.value.flatTextOn(background),
                fontSize = textScale.size(10.sp),
                lineHeight = textScale.size(12.sp),
                fontWeight = FontWeight.Black,
                minLines = 2,
                maxLines = 2,
                softWrap = export,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.rewindMarqueeOnly()
            )
            Text(
                text = subtitle,
                color = rewindColors.value.flatTextOn(background).copy(alpha = 0.56f),
                fontSize = textScale.size(8.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
