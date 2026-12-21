// Adapted from RiPlay (GPL-3.0, license checked at upstream revision f69d6760bd09b29e18591cdc1339d3dd8b6bdf55).
package app.n_zik.android.components.ui.screens.album.tracks

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.components.ui.collection.CollectionSmartShuffle
import app.n_zik.android.components.ui.collection.CollectionSmartShuffleCount
import app.n_zik.android.models.Song
import app.n_zik.android.components.ui.loading.MeasuredMetadataPlaceholder
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.typography
import app.n_zik.android.utils.formatting.durationTextToMillis
import app.n_zik.android.utils.formatting.formatAsTime
import app.n_zik.android.utils.ui.medium

@Composable
internal fun AlbumTrackSummary(
    items: List<Song>,
    smartShuffle: CollectionSmartShuffle,
    initialSongsLoading: Boolean,
    loadedSongsCount: Int,
    forceSongPlaceholders: Boolean,
    disableScrollingText: Boolean,
) {
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        val totalDuration = formatAsTime(items.sumOf {
            durationTextToMillis(it.durationText ?: "")
        } + smartShuffle.extraDuration)

        val trackCount = items.size + smartShuffle.extraCount
        val summary = pluralStringResource(
            R.plurals.library_song_count_with_duration, trackCount, trackCount, totalDuration,
        )
        val style = typography().xs.medium
        if (initialSongsLoading) BasicText(
            if (loadedSongsCount > 0) {
                pluralStringResource(R.plurals.album_loading_song_count, loadedSongsCount, loadedSongsCount)
            } else stringResource(R.string.common_loading_message),
            style = style.copy(color = colorPalette().textSecondary),
            maxLines = 1,
        )
        else if (forceSongPlaceholders) MeasuredMetadataPlaceholder(summary, style, maxLines = 1)
        else BasicText(
            summary,
            style = style,
            maxLines = 1,
            overflow = if (disableScrollingText) TextOverflow.Ellipsis else TextOverflow.Clip,
            modifier = if (disableScrollingText) Modifier else Modifier.basicMarquee(iterations = Int.MAX_VALUE),
        )
        CollectionSmartShuffleCount(
            smartShuffle.active, smartShuffle.loading, smartShuffle.extraCount,
            startPadding = 12.dp,
        )
    }
}
