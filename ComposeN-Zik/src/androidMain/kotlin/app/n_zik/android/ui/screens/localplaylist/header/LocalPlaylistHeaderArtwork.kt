package app.n_zik.android.ui.screens.localplaylist.header

import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import app.n_zik.android.components.ui.loading.ArtworkShimmerSlot
import app.n_zik.android.components.ui.screens.home.ondevice.OnDeviceCoverBadge
import app.n_zik.android.models.Playlist as PlaylistModel
import app.n_zik.android.ui.components.themed.Playlist
import app.n_zik.android.ui.items.ItemArtworkPlaceholder
import app.n_zik.android.ui.items.ItemContainer
import app.n_zik.android.ui.styling.thumbnailShape

@Composable
internal fun LocalPlaylistHeaderArtwork(
    loading: Boolean,
    playlist: PlaylistModel?,
    songCount: Int,
    playlistThumbnailSizeDp: Dp,
    playlistThumbnailSizePx: Int,
    disableScrollingText: () -> Boolean,
    thumbnailUrl: () -> String?,
    showDeviceBadge: () -> Boolean,
) {
    ArtworkShimmerSlot(loading, placeholder = {
        ItemContainer(
            alternative = true,
            thumbnailSizeDp = playlistThumbnailSizeDp,
        ) {
            ItemArtworkPlaceholder(playlistThumbnailSizeDp, card = true, shape = thumbnailShape())
        }
    }) {
        if (playlist != null) Playlist(
            playlist = playlist,
            songCount = songCount,
            thumbnailSizeDp = playlistThumbnailSizeDp,
            thumbnailSizePx = playlistThumbnailSizePx,
            alternative = true,
            showName = false,
            disableScrollingText = disableScrollingText(),
            thumbnailUrl = thumbnailUrl(),
            coverOverlay = {
                if (showDeviceBadge()) {
                    OnDeviceCoverBadge(Modifier.align(Alignment.TopEnd))
                }
            },
        )
    }
}
