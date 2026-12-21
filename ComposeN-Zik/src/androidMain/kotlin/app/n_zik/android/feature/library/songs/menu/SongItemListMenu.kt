package app.n_zik.android.feature.library.songs.menu

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.feature.library.albums.dialog.ChangeAlbumBrowseIdDialog
import app.n_zik.android.feature.library.artists.dialog.ChangeArtistBrowseIdDialog
import app.n_zik.android.feature.backup.exporting.dialog.ExportCacheDialog
import app.n_zik.android.feature.library.songs.dialog.update.UpdateSongDialog
import app.n_zik.android.design.dialog.common.actions.DeleteSongDialog
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.design.menu.entries.MenuSectionTitle
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.Menu
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.playback.services.isLocal

@ExperimentalFoundationApi
@Composable
internal fun SongItemListMenu(
    buttons: List<Button>,
    listenTogetherActions: List<MenuIcon>,
    isLocal: () -> Boolean,
    showLastFmSection: () -> Boolean,
    offlineMode: () -> Boolean,
    refreshBtn: () -> Button?,
    comments: MenuIcon? = null,
    rating: MenuIcon? = null,
) = ListMenu.Menu(title = null, showDragHandle = false, drawSurface = false) {
    val lastFmSectionSize = if (showLastFmSection()) 2 else 0
    // Section: Info
    MenuSectionTitle(stringResource(R.string.common_information_title))
    buttons.getOrNull(0)?.let { if (it is MenuIcon) it.ListMenuItem() }
    comments?.ListMenuItem()

    if (isLocal()) {
        // Local songs: editMetadata at index 1 (always present - the FFmpeg module
        // is downloaded on first use, spec-ffmpeg-extension-module)
        val playbackStart = LOCAL_SONG_PLAYBACK_START
        // Section: Management
        MenuSectionTitle(stringResource(R.string.library_management_section_title))
        refreshBtn()?.let { if (it is MenuIcon) it.ListMenuItem() }
        for (i in 1 until playbackStart) {
            buttons.getOrNull(i)?.let { if (it is MenuIcon) it.ListMenuItem() }
        }
        buttons.filterIsInstance<ExportCacheDialog>().firstOrNull()?.ListMenuItem()
        for (i in (playbackStart + LOCAL_PLAYBACK_COUNT - 2) until playbackStart + LOCAL_PLAYBACK_COUNT) {
            buttons.getOrNull(i)?.let { if (it is MenuIcon) it.ListMenuItem() }
        }

        // Section: Playback
        MenuSectionTitle(stringResource(R.string.common_playback_section_title))
        buttons.activeRadioAction()?.ListMenuItem()
        for (i in (playbackStart + 1) until playbackStart + LOCAL_PLAYBACK_COUNT - 2) {
            buttons.getOrNull(i)?.let { if (it is MenuIcon) it.ListMenuItem() }
        }
        MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
        buttons.localTrackNavigationActions().forEach { it.ListMenuItem() }
    } else {
        // Remote songs: renameSong(1), changeAuthor(2), changeCover(3)
        // Section: Playback
        MenuSectionTitle(stringResource(R.string.common_playback_section_title))
        buttons.trackRadioAction(offlineMode())?.ListMenuItem()
        buttons.getOrNull(5)?.let { if (it is MenuIcon) it.ListMenuItem() }
        buttons.getOrNull(6)?.let { if (it is MenuIcon) it.ListMenuItem() }

        // Section: Listen Together (room menu, then suggest-to-host for guests in a room) -
        // pruned in full offline mode (network feature)
        if (listenTogetherActions.isNotEmpty()) {
            MenuSectionTitle(stringResource(R.string.listen_together_title))
            listenTogetherActions.forEach { it.ListMenuItem() }
        }

        // Section: Management
        MenuSectionTitle(stringResource(R.string.library_management_section_title))
        buttons.getOrNull(1)?.let { if (it is MenuIcon) it.ListMenuItem() }
        buttons.getOrNull(2)?.let { if (it is MenuIcon) it.ListMenuItem() }
        buttons.getOrNull(3)?.let { if (it is MenuIcon) it.ListMenuItem() }
        buttons.filterIsInstance<ChangeAlbumBrowseIdDialog>().firstOrNull()?.let { it.ListMenuItem() }
        buttons.filterIsInstance<ChangeArtistBrowseIdDialog>().firstOrNull()?.let { it.ListMenuItem() }
        rating?.ListMenuItem()
        buttons.getOrNull(7)?.let { if (it is MenuIcon) it.ListMenuItem() }
        buttons.getOrNull(8)?.let { if (it is MenuIcon) it.ListMenuItem() }
        buttons.filterIsInstance<UpdateSongDialog>().firstOrNull()?.let { it.ListMenuItem() }
        buttons.filterIsInstance<DeleteSongDialog>().firstOrNull()?.let { it.ListMenuItem() }
        buttons.filterIsInstance<ExportCacheDialog>().firstOrNull()?.let { it.ListMenuItem() }
        refreshBtn()?.let { if (it is MenuIcon) it.ListMenuItem() }

        // Section: Navigation
        MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
        for (i in 9 until buttons.size - lastFmSectionSize) {
            val btn = buttons.getOrNull(i)
            if (btn is ChangeAlbumBrowseIdDialog || btn is ChangeArtistBrowseIdDialog || btn is UpdateSongDialog || btn is DeleteSongDialog || btn is ExportCacheDialog) continue
            btn?.let { if (it is MenuIcon) it.ListMenuItem() }
        }

        if (showLastFmSection() && !offlineMode()) {
            // Section: Last.fm
            MenuSectionTitle(stringResource(R.string.settings_lastfm_title))
            buttons.getOrNull(buttons.size - 2)?.let { if (it is MenuIcon) it.ListMenuItem() }
            buttons.getOrNull(buttons.size - 1)?.let { if (it is MenuIcon) it.ListMenuItem() }
        }
    }
}
