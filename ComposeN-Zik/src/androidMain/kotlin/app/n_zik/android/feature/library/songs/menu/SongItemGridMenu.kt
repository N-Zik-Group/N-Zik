package app.n_zik.android.feature.library.songs.menu

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.feature.library.albums.dialog.ChangeAlbumBrowseIdDialog
import app.n_zik.android.feature.library.artists.dialog.ChangeArtistBrowseIdDialog
import app.n_zik.android.feature.backup.exporting.dialog.ExportCacheDialog
import app.n_zik.android.feature.library.songs.dialog.update.UpdateSongDialog
import app.n_zik.android.design.dialog.common.actions.DeleteSongDialog
import app.n_zik.android.design.menu.GridMenu
import app.n_zik.android.design.menu.entries.MenuSectionTitle
import app.n_zik.android.app.navigation.tabs.collection.LikeComponent
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon

@UnstableApi
@ExperimentalFoundationApi
@Composable
internal fun SongItemGridMenu(
    buttons: List<Button>,
    listenTogetherActions: List<MenuIcon>,
    isLocal: () -> Boolean,
    refreshBtn: () -> Button?,
    showLastFmSection: () -> Boolean,
    offlineMode: () -> Boolean,
    comments: MenuIcon? = null,
    rating: MenuIcon? = null,
) = GridMenu.Menu(title = null, showDragHandle = false, drawSurface = false) {
    val lastFmSectionSize = if (showLastFmSection()) 2 else 0
    // Section: Info
    item(span = { GridItemSpan(maxLineSpan) }) {
        MenuSectionTitle(stringResource(R.string.common_information_title))
    }
    buttons.getOrNull(0)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
    comments?.let { action -> item(key = "clip_comments", contentType = "menu_icon") { action.GridMenuItem() } }

    if (isLocal()) {
        // FFmpeg is installed on first use, so the metadata action is always present.
        val playbackStart = LOCAL_SONG_PLAYBACK_START
        // Section: Management
        item(span = { GridItemSpan(maxLineSpan) }) {
            MenuSectionTitle(stringResource(R.string.library_management_section_title))
        }
        refreshBtn()?.let { if (it is MenuIcon) item { it.GridMenuItem() } }
        for (i in 1 until playbackStart) {
            buttons.getOrNull(i)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
        }
        buttons.filterIsInstance<ExportCacheDialog>().firstOrNull()?.let { item { it.GridMenuItem() } }
        for (i in (playbackStart + LOCAL_PLAYBACK_COUNT - 2) until playbackStart + LOCAL_PLAYBACK_COUNT) {
            val action = buttons.getOrNull(i) as? MenuIcon ?: continue
            if (action is LikeComponent && !action.isMenuVisible) continue
            item { action.GridMenuItem() }
        }

        // Section: Playback
        item(span = { GridItemSpan(maxLineSpan) }) {
            MenuSectionTitle(stringResource(R.string.common_playback_section_title))
        }
        buttons.activeRadioAction()?.let { action -> item { action.GridMenuItem() } }
        for (i in (playbackStart + 1) until playbackStart + LOCAL_PLAYBACK_COUNT - 2) {
            buttons.getOrNull(i)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
        }
        buttons.localTrackNavigationActions().forEach { button -> item { button.GridMenuItem() } }
    } else {
        // Remote songs: renameSong(1), changeAuthor(2), changeCover(3)
        // Section: Playback
        item(span = { GridItemSpan(maxLineSpan) }) {
            MenuSectionTitle(stringResource(R.string.common_playback_section_title))
        }
        buttons.trackRadioAction(offlineMode())?.let { action -> item { action.GridMenuItem() } }
        buttons.getOrNull(5)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
        buttons.getOrNull(6)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }

        // In a room, the room action precedes the guest suggestion.
        if (listenTogetherActions.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                MenuSectionTitle(stringResource(R.string.listen_together_title))
            }
            listenTogetherActions.forEach { action -> item { action.GridMenuItem() } }
        }

        // Section: Management
        item(span = { GridItemSpan(maxLineSpan) }) {
            MenuSectionTitle(stringResource(R.string.library_management_section_title))
        }
        buttons.getOrNull(1)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
        buttons.getOrNull(2)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
        buttons.getOrNull(3)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
        buttons.filterIsInstance<ChangeAlbumBrowseIdDialog>().firstOrNull()?.let { item { it.GridMenuItem() } }
        buttons.filterIsInstance<ChangeArtistBrowseIdDialog>().firstOrNull()?.let { item { it.GridMenuItem() } }
        rating?.let { action -> item(key = "youtube_rating", contentType = "menu_icon") { action.GridMenuItem() } }
        (buttons.getOrNull(7) as? LikeComponent)?.takeIf { it.isMenuVisible }?.let { item { it.GridMenuItem() } }
        buttons.getOrNull(8)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
        buttons.filterIsInstance<UpdateSongDialog>().firstOrNull()?.let { item { it.GridMenuItem() } }
        buttons.filterIsInstance<DeleteSongDialog>().firstOrNull()?.let { item { it.GridMenuItem() } }
        buttons.filterIsInstance<ExportCacheDialog>().firstOrNull()?.let { item { it.GridMenuItem() } }
        refreshBtn()?.let { item { if (it is MenuIcon) it.GridMenuItem() } }

        // Section: Navigation
        item(span = { GridItemSpan(maxLineSpan) }) {
            MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
        }
        for (i in 9 until buttons.size - lastFmSectionSize) {
            val btn = buttons.getOrNull(i)
            if (btn is ChangeAlbumBrowseIdDialog || btn is ChangeArtistBrowseIdDialog || btn is UpdateSongDialog || btn is DeleteSongDialog || btn is ExportCacheDialog) continue
            btn?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
        }

        if (showLastFmSection() && !offlineMode()) {
            // Section: Last.fm
            item(span = { GridItemSpan(maxLineSpan) }) {
                MenuSectionTitle(stringResource(R.string.settings_lastfm_title))
            }
            buttons.getOrNull(buttons.size - 2)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
            buttons.getOrNull(buttons.size - 1)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
        }
    }
}
