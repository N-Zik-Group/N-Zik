package app.n_zik.android.feature.library.playlists.local.screen.header

import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import app.n_zik.android.design.loading.ArtworkShimmerSlot
import app.n_zik.android.feature.home.screen.ondevice.OnDeviceCoverBadge
import app.n_zik.android.models.Playlist as PlaylistModel
import app.n_zik.android.design.items.Playlist
import app.n_zik.android.design.items.ItemArtworkPlaceholder
import app.n_zik.android.design.items.ItemContainer
import app.n_zik.android.design.styling.thumbnailShape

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
