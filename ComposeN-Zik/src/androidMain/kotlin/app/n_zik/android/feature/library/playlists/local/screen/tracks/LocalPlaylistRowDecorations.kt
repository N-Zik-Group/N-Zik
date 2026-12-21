package app.n_zik.android.feature.library.playlists.local.screen.tracks

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.feature.library.options.PlaylistSongSortBy
import app.n_zik.android.models.Song
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.onOverlay
import app.n_zik.android.design.styling.overlay
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.helpers.ui.center
import app.n_zik.android.design.helpers.ui.color
import app.n_zik.android.core.formatting.compactPlayTimeLabel
import app.n_zik.android.design.helpers.ui.semiBold

@Composable
internal fun LocalPlaylistRowTrailing(showUnmatched: Boolean, reserveDragAnchor: Boolean) {
    if (showUnmatched) {
        Icon(
            painter = painterResource(R.drawable.alert),
            contentDescription = stringResource(R.string.song_matching_unmatched_label),
            tint = Color(0xFFFF9800),
            modifier = Modifier.padding(start = 8.dp).size(18.dp),
        )
    }
    if (reserveDragAnchor) Box(Modifier.width(24.dp))
}

@Composable
internal fun LocalPlaylistRowThumbnailOverlay(song: Song, sortBy: PlaylistSongSortBy) {
    if (sortBy == PlaylistSongSortBy.PlayTime || sortBy == PlaylistSongSortBy.RelativePlayTime || sortBy == PlaylistSongSortBy.PlayCount) {
        val text = if (sortBy == PlaylistSongSortBy.PlayCount) {
            song.playCount.toString()
        } else {
            compactPlayTimeLabel(song.totalPlayTimeMs)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(thumbnailShape())
                .background(colorPalette().overlay)
        ) {
            BasicText(
                text = text,
                style = typography().xxs.semiBold.center.color(
                    colorPalette().onOverlay
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .align(Alignment.BottomCenter)
            )
        }
    }
}
