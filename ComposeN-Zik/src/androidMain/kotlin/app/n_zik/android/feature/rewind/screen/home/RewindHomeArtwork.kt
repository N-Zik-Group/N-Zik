package app.n_zik.android.feature.rewind.screen.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.feature.rewind.screen.slides.RewindArtwork
import app.n_zik.android.feature.rewind.screen.slides.RewindPlaylistArtwork
import app.n_zik.android.feature.rewind.screen.data.TopArtworks

@Composable
internal fun RewindHomeLauncherBox(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.ic_launcher_box),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
    )
}

/** A 2x2 collage of the month's top song, album, artist and playlist. */
@Composable
internal fun RewindHomeMonthCollage(
    tops: TopArtworks,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            RewindHomeThumbnailCell(tops.song, Modifier.weight(1f))
            RewindHomeThumbnailCell(tops.album, Modifier.weight(1f))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            RewindHomeThumbnailCell(tops.artist, Modifier.weight(1f))
            // Size the mosaic by height so its square covers fill the quadrant.
            BoxWithConstraints(modifier = Modifier.weight(1f)) {
                val playlist = tops.playlist
                if (playlist != null) {
                    RewindPlaylistArtwork(
                        playlistId = playlist.playlist.id,
                        title = playlist.playlist.cleanName(),
                        name = playlist.playlist.name,
                        browseId = playlist.playlist.browseId,
                        isYoutubePlaylist = playlist.playlist.isYoutubePlaylist,
                        sizeDp = maxHeight,
                        shape = RoundedCornerShape(0.dp),
                        emptyFallback = true,
                        // The month cell paints its own dark scrim over the collage.
                        dimOverlay = false,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    RewindHomeLauncherBox(Modifier.fillMaxSize())
                }
            }
        }
    }
}

@Composable
private fun RewindHomeThumbnailCell(
    thumbnail: String?,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier) {
        if (thumbnail.isNullOrBlank()) {
            RewindHomeLauncherBox(Modifier.fillMaxSize())
        } else {
            RewindArtwork(
                imageUrl = thumbnail,
                contentDescription = null,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
