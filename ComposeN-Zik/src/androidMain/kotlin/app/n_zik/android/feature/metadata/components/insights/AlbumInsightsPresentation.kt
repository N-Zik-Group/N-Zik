// Adapted from RiPlay (GPL-3.0, license checked at upstream revision f69d6760bd09b29e18591cdc1339d3dd8b6bdf55).
package app.n_zik.android.feature.metadata.components.insights

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.design.loading.ItemTextPlaceholder
import app.n_zik.android.design.items.SongItemPlaceholder
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.onOverlay
import app.n_zik.android.design.styling.overlay
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.helpers.ui.center
import app.n_zik.android.design.helpers.ui.color
import app.n_zik.android.core.formatting.compactPlayTimeLabel
import app.n_zik.android.design.helpers.ui.semiBold
import app.n_zik.android.design.helpers.ui.shimmerEffect

@Composable
internal fun AlbumHeader(
    album: Album?,
    artist: Artist?,
    onArtistClick: (() -> Unit)?
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val artworkModifier = Modifier.size(200.dp)
        val artworkShape = thumbnailShape()
        if (album == null) {
            Spacer(artworkModifier.clip(artworkShape).shimmerEffect())
        } else {
            InsightsThumbnail(album.thumbnailUrl, artworkShape, artworkModifier)
        }
        Spacer(Modifier.height(16.dp))

        val titleStyle = typography().l.semiBold
        if (album == null) {
            ItemTextPlaceholder(text = null, style = titleStyle, width = 0.65f)
        } else {
            InsightsText(
                text = cleanPrefix(album.title.orEmpty()),
                style = titleStyle,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(Modifier.height(4.dp))

        if (album == null) {
            ItemTextPlaceholder(text = null, style = typography().m, width = 0.4f)
            Spacer(Modifier.height(8.dp))
            return@Column
        }

        val artistName = cleanPrefix(artist?.name ?: album.authorsText.orEmpty())
        if (onArtistClick != null && !forceLoadingShimmerPreview()) {
            Text(
                text = artistName,
                style = typography().m,
                color = colorPalette().textSecondary,
                modifier = Modifier.clip(uiRoundnessShape()).clickable(onClick = onArtistClick),
            )
        } else {
            InsightsText(text = artistName, style = typography().m, color = colorPalette().textSecondary)
        }

        Spacer(Modifier.height(8.dp))

        val infoText = buildList {
            (album.originalYear?.toString() ?: album.year)?.let { add(it) }
            album.albumType?.let { add(it) }
        }.joinToString(" • ")

        if (infoText.isNotBlank()) {
            InsightsText(
                text = infoText,
                style = typography().s,
                color = colorPalette().textSecondary
            )
        }
    }
}

@Composable
internal fun RankedInsightsSongPlaceholder(song: Song?, rank: Int) {
    Box(Modifier.fillMaxWidth()) {
        SongItemPlaceholder(title = song?.cleanTitle(), artist = song?.cleanArtistsText())
        RankedInsightsArtworkOverlay(
            rank = rank,
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 16.dp)
                .size(Dimensions.thumbnails.song),
        )
    }
}

@Composable
internal fun RankedInsightsArtworkOverlay(rank: Int, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.clip(thumbnailShape()).background(colorPalette().overlay),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = rank.toString(),
            style = typography().s.semiBold.center.color(colorPalette().onOverlay),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun AlbumStatsRow(stats: AlbumStats) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        StatItem(stringResource(R.string.metadata_musicbrainz_stat_songs), stats.tracksCount.toString())
        StatItem(stringResource(R.string.metadata_musicbrainz_stat_listens), stats.playCount.toString())
        StatItem(stringResource(R.string.metadata_musicbrainz_stat_liked_songs), stats.likedSongsCount.toString())
        StatItem(stringResource(R.string.metadata_musicbrainz_stat_time), compactPlayTimeLabel(stats.totalPlayTimeMs))
    }
}

@Composable
private fun StatItem(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        InsightsText(
            text = value,
            style = typography().xs.semiBold
        )
        InsightsText(
            text = label,
            style = typography().xxs,
            color = colorPalette().textSecondary
        )
    }
}
