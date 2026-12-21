package app.n_zik.android.feature.home.screen.songs.overlays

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
import app.n_zik.android.core.formatting.compactPlayTimeLabel
import app.n_zik.android.design.helpers.ui.center
import app.n_zik.android.design.helpers.ui.color
import app.n_zik.android.design.helpers.ui.semiBold
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.onOverlay
import app.n_zik.android.design.styling.overlay
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.typography
import app.n_zik.android.feature.library.options.BuiltInPlaylist
import app.n_zik.android.feature.library.options.SongSortBy
import app.n_zik.android.models.Song

@Composable
internal fun HomeSongTrailingOverlay(
    showUnmatchedWarning: () -> Boolean,
    reserveDragHandle: () -> Boolean,
) {
    if (showUnmatchedWarning()) {
        Icon(
            painter = painterResource(R.drawable.alert),
            contentDescription = stringResource(R.string.song_matching_unmatched_label),
            tint = Color(0xFFFF9800),
            modifier = Modifier.padding(start = 8.dp).size(18.dp)
        )
    }
    if (reserveDragHandle())
        Box( Modifier.width( 24.dp ) )
}

@Composable
internal fun HomeSongThumbnailOverlay(
    song: Song,
    index: Int,
    builtInPlaylist: BuiltInPlaylist,
    sortBy: () -> SongSortBy,
) {
    if ( sortBy() == SongSortBy.PlayTime || sortBy() == SongSortBy.RelativePlayTime || sortBy() == SongSortBy.PlayCount || builtInPlaylist == BuiltInPlaylist.Top ) {
        var text = if (sortBy() == SongSortBy.PlayCount) {
            song.playCount.toString()
        } else {
            compactPlayTimeLabel(song.totalPlayTimeMs)
        }
        var typography = typography().xxs
        var alignment = Alignment.BottomCenter
        if( builtInPlaylist == BuiltInPlaylist.Top ) {
            text = (index + 1).toString()
            typography = typography().m
            alignment = Alignment.Center
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(thumbnailShape())
                .background(colorPalette().overlay)
        ) {
            BasicText(
                text = text,
                style = typography.semiBold.center.color(colorPalette().onOverlay),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .align(alignment)
            )
        }
    }
}
