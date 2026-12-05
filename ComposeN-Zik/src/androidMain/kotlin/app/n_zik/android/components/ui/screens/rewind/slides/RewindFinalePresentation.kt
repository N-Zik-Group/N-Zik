package app.n_zik.android.components.ui.screens.rewind.slides

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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

import app.n_zik.android.components.ui.screens.rewind.rewindCaptureMode
import app.n_zik.android.components.ui.screens.rewind.rewindShareCaptureActive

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
        // Natural height at the reference sizes: value line + label line + v-padding.
        // 1sp ≈ 1dp for layout purposes: the TextUnit/Dp unit converters are not
//
        // available in this Compose version, so the comparison runs on raw values.
        val naturalDp = valueSize.value.dp + textScale.size(8.sp).value.dp + 18.dp
        val tileHeightDp = with(density) { constraints.maxHeight.toDp() }
        // Compressed = the grid yielded vertical space on a tight screen. The tile height
        // is constraint-driven (fillMaxHeight below), so this decision can never feed back
//
        // into its own size — no oscillation is possible.
        val compressed = tileHeightDp < naturalDp
        // Compressed tile: drop the label and fit the value line into the inner height
        // (tile minus the vertical padding), so the number stays readable instead of
//
        // clipping top/bottom.
        val fittedValueSize = if (compressed) {
            (tileHeightDp - 18.dp).coerceAtLeast(6.dp).value.sp
        } else {
            valueSize
        }
        RewindReveal(active, delayMillis, scaleFrom = 0.86f, modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    // fillMaxHeight + clip: when the row above is capped by the tight-screen
                    // weight, the tile is capped with it instead of spilling over the next row.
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
            // No cover field on the DB playlist: use the exact same mosaic as the top
            // playlists slide, the statistics screen and the home library (the four
//
            // most-played track covers, or a single cover when they all match) so the
            // artwork can never disagree with what the user sees elsewhere.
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
