package app.n_zik.android.feature.home.screen.library

import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.n_zik.android.R
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.feature.home.screen.ondevice.OnDeviceCoverBadge
import app.n_zik.android.data.database.tables.PlaylistListening
import app.n_zik.android.feature.library.options.PlaylistSortBy
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.onOverlay
import app.n_zik.android.design.styling.overlay
import app.n_zik.android.design.helpers.ui.center
import app.n_zik.android.design.helpers.ui.color
import app.n_zik.android.core.formatting.formatAsTime
import app.n_zik.android.design.helpers.ui.semiBold
import androidx.compose.foundation.layout.BoxScope

@Composable
internal fun BoxScope.HomeLibraryPlaylistOverlay(
    showDeviceBadge: Boolean,
    selected: Boolean?,
    sortBy: PlaylistSortBy,
    songCount: Int,
    listeningTotal: () -> PlaylistListening?,
) {
        if (showDeviceBadge) {
            OnDeviceCoverBadge(Modifier.align(Alignment.TopEnd).zIndex(3f))
        }
        if (selected != null) {
            Icon(
                painter = painterResource(if (selected) R.drawable.checked_filled else R.drawable.unchecked_outline),
                contentDescription = null,
                tint = if (selected) colorPalette().accent else colorPalette().text,
                modifier = Modifier
                    .padding(4.dp)
                    .size(24.dp)
                    .align(Alignment.TopStart)
                    .zIndex(2f)
            )
        } else if (sortBy == PlaylistSortBy.SongCount) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(thumbnailShape())
                    .background(colorPalette().overlay)
            ) {
                BasicText(
                    text = songCount.toString(),
                    style = typography().s.semiBold.center.color(colorPalette().onOverlay),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.Center).basicMarquee(iterations = Int.MAX_VALUE)
                )
            }
        } else if (sortBy == PlaylistSortBy.PlayCount) {
                val playCount = listeningTotal()?.playCount ?: 0
                Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(thumbnailShape())
                    .background(colorPalette().overlay)
            ) {
                BasicText(
                    text = playCount.toString(),
                    style = typography().s.semiBold.center.color(colorPalette().onOverlay),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.Center).basicMarquee(iterations = Int.MAX_VALUE)
                )
            }
        } else if (sortBy == PlaylistSortBy.ListeningTime) {
                val playTime = listeningTotal()?.totalPlayTimeMs ?: 0L
                Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(thumbnailShape())
                    .background(colorPalette().overlay)
            ) {
                BasicText(
                    text = formatAsTime(playTime),
                    style = typography().s.semiBold.center.color(colorPalette().onOverlay),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.Center).basicMarquee(iterations = Int.MAX_VALUE)
                )
            }
        }
}
