package app.n_zik.android.components.ui.screens.home

import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.ui.hapticfeedback.HapticFeedback
import sh.calvin.reorderable.ReorderableLazyGridState

import app.n_zik.android.components.tab.ItemSelector
import app.n_zik.android.core.database.PlaylistListening
import app.n_zik.android.enums.PlaylistSortBy
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.PlaylistPreview
import app.n_zik.android.ui.components.tab.ItemSize
import app.n_zik.android.ui.items.PlaylistItemPlaceholder

internal fun LazyGridScope.homeLibraryPlaylistGridItems(
    displayedGrid: List<PlaylistPreview>?,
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
    onOpenPlaylist: (Playlist) -> Unit,
    onLongClick: (PlaylistPreview) -> Unit,
) {
    if (displayedGrid == null) items(HomePlaceholderCount, key = { "loading_playlist_$it" }) {
        PlaylistItemPlaceholder(itemSize.size.dp, alternative = true, showChannel = false)
    }
    items(displayedGrid.orEmpty(), key = { it.playlist.id }) { preview ->
        if (forceShimmer) {
            PlaylistItemPlaceholder(
                itemSize.size.dp, alternative = true, showChannel = false,
                title = playlistDisplayName(preview.playlist.name),
            )
            return@items
        }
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
