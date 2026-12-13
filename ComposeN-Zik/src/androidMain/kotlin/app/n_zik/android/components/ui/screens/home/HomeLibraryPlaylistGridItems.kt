package app.n_zik.android.components.ui.screens.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import sh.calvin.reorderable.ReorderableLazyGridState

import app.n_zik.android.R
import app.n_zik.android.components.tab.ItemSelector
import app.n_zik.android.core.database.PlaylistListening
import app.n_zik.android.enums.PlaylistSortBy
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.PlaylistPreview
import app.n_zik.android.ui.components.tab.ItemSize
import app.n_zik.android.ui.items.PlaylistItem
import app.n_zik.android.ui.items.PlaylistItemPlaceholder
import app.n_zik.android.ui.items.RenderThumbnail
import app.n_zik.android.uiRoundnessShape

internal fun LazyGridScope.homeLibraryPlaylistGridItems(
    displayedGrid: List<LibraryPlaylistRow>?,
    itemSize: ItemSize,
    forceShimmer: Boolean,
    playlistDisplayName: (String) -> String,
    reorderableLazyGridState: ReorderableLazyGridState,
    gridReady: Boolean,
    canReorderPlaylists: () -> Boolean,
    hapticFeedback: HapticFeedback,
    onReorderFinished: () -> Unit,
    itemSelector: ItemSelector<PlaylistPreview>,
    disableScrollingText: () -> Boolean,
    showDeviceBadge: (Playlist) -> Boolean,
    sortBy: () -> PlaylistSortBy,
    listeningTotal: (Long) -> PlaylistListening?,
    onOpenOnline: (String) -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onLongClick: (PlaylistPreview) -> Unit,
) {
    if (displayedGrid == null) items(HomePlaceholderCount, key = { "loading_playlist_$it" }, contentType = { "loading" }) {
        PlaylistItemPlaceholder(itemSize.size.dp, alternative = true, showChannel = false)
    }
    items(displayedGrid.orEmpty(), key = { it.key }, contentType = { it is LibraryPlaylistRow.Stored }) { row ->
        if (forceShimmer) {
            PlaylistItemPlaceholder(
                itemSize.size.dp, alternative = true, showChannel = false,
                title = playlistDisplayName(row.name),
            )
            return@items
        }
        if (row is LibraryPlaylistRow.Online) {
            PlaylistItem(
                browseId = row.browseId,
                thumbnailContent = {
                    if (row.thumbnail == null) {
                        Image(painterResource(R.drawable.ytmusic), row.name, Modifier.fillMaxSize())
                    } else {
                        RenderThumbnail(row.thumbnail, row.name, ContentScale.Crop, Modifier.fillMaxSize())
                    }
                },
                songCount = null,
                name = row.name,
                channelName = null,
                thumbnailSizeDp = itemSize.size.dp,
                alternative = true,
                remoteSource = true,
                disableScrollingText = disableScrollingText(),
                modifier = Modifier.fillMaxSize().clip(uiRoundnessShape())
                    .clickable(enabled = gridReady && !itemSelector.isActive) { onOpenOnline(row.browseId) },
            )
            return@items
        }
        val preview = (row as LibraryPlaylistRow.Stored).preview
        HomeLibraryPlaylistCell(
            preview = preview,
            reorderableLazyGridState = reorderableLazyGridState,
            itemSize = itemSize,
            gridReady = gridReady,
            canReorderPlaylists = canReorderPlaylists,
            hapticFeedback = hapticFeedback,
            onReorderFinished = onReorderFinished,
            itemSelector = itemSelector,
            disableScrollingText = disableScrollingText,
            showDeviceBadge = { showDeviceBadge(preview.playlist) },
            sortBy = sortBy,
            listeningTotal = { listeningTotal(preview.playlist.id) },
            onOpenPlaylist = { onOpenPlaylist(preview.playlist) },
            onLongClick = { onLongClick(preview) },
        )
    }
}
