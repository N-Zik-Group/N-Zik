package app.n_zik.android.feature.library.playlists.local.screen.header

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.loading.InlineCircularLoader
import app.n_zik.android.models.Song
import app.n_zik.android.design.icons.IconInfo
import app.n_zik.android.feature.library.playlists.local.screen.tracks.visiblePlaylistSummary
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.core.formatting.formatAsTime

@Composable
internal fun RowScope.LocalPlaylistHeaderSummary(
    itemsOnDisplay: List<Song>,
    recommendationsOnDisplay: Set<String>,
    songProjectionReady: Boolean,
    isPreview: Boolean,
    isRecommendationEnabled: Boolean,
    isRecommendationsLoading: () -> Boolean,
) {
    Column(
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.Start,
        modifier = Modifier
            .padding(end = 10.dp)
            .weight(1f)
    ) {
        Spacer(modifier = Modifier.height(10.dp))
        val summary = remember(itemsOnDisplay, recommendationsOnDisplay) {
            itemsOnDisplay.visiblePlaylistSummary(recommendationsOnDisplay)
        }
        IconInfo(
            title = if (!songProjectionReady) null
                else if (!isPreview) summary.songCount.toString()
                else pluralStringResource(R.plurals.library_song_count, summary.songCount, summary.songCount),
            icon = painterResource(R.drawable.musical_notes)
        )
        Spacer(modifier = Modifier.height(5.dp))

        IconInfo(
            title = if (songProjectionReady) formatAsTime(summary.durationMs) else null,
            icon = painterResource(R.drawable.time)
        )
        if (isRecommendationEnabled) {
            Spacer(modifier = Modifier.height(5.dp))
            if (isRecommendationsLoading()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.smart_shuffle),
                        contentDescription = null,
                        tint = colorPalette().text,
                        modifier = Modifier.size(16.dp)
                    )
                    InlineCircularLoader(
                        modifier = Modifier.size(16.dp),
                        color = colorPalette().text
                    )
                }
            } else {
                IconInfo(
                    title = if (songProjectionReady) summary.recommendationCount.toString() else null,
                    icon = painterResource(R.drawable.smart_shuffle)
                )
            }
        }
        Spacer(modifier = Modifier.height(30.dp))
    }
}
