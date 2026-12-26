package app.n_zik.android.feature.library.songs.menu

import androidx.compose.foundation.ExperimentalFoundationApi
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
import app.n_zik.android.design.menu.entries.ListMenuItems
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon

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
    val sections = TrackMenuSections.Song
    val navigation = sections.navigation(buttons.size, showLastFmSection())
    // Section: Info
    MenuSectionTitle(stringResource(R.string.common_information_title))
    (buttons.getOrNull(0) as? MenuIcon)?.ListMenuItem()
    comments?.ListMenuItem()

    if (isLocal()) {
        // Local songs: editMetadata at index 1 (always present - the FFmpeg module
        // is downloaded on first use, spec-ffmpeg-extension-module)
        val playbackStart = LOCAL_SONG_PLAYBACK_START
        // Section: Management
        MenuSectionTitle(stringResource(R.string.library_management_section_title))
        (refreshBtn() as? MenuIcon)?.ListMenuItem()
        buttons.ListMenuItems(1 until playbackStart)
        buttons.firstNotNullOfOrNull { it as? ExportCacheDialog }?.ListMenuItem()
        buttons.ListMenuItems((playbackStart + LOCAL_PLAYBACK_COUNT - 2) until playbackStart + LOCAL_PLAYBACK_COUNT)

        // Section: Playback
        MenuSectionTitle(stringResource(R.string.common_playback_section_title))
        buttons.activeRadioAction()?.ListMenuItem()
        buttons.ListMenuItems((playbackStart + 1) until playbackStart + LOCAL_PLAYBACK_COUNT - 2)
        MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
        buttons.localTrackNavigationActions().forEach { it.ListMenuItem() }
    } else {
        // Remote songs: renameSong(1), changeAuthor(2), changeCover(3)
        // Section: Playback
        MenuSectionTitle(stringResource(R.string.common_playback_section_title))
        buttons.trackRadioAction(offlineMode())?.ListMenuItem()
        buttons.ListMenuItems(sections.queue)

        // Section: Listen Together (room menu, then suggest-to-host for guests in a room) -
        // pruned in full offline mode (network feature)
        ListenTogetherListSection(listenTogetherActions)

        // Section: Management
        MenuSectionTitle(stringResource(R.string.library_management_section_title))
        buttons.ListMenuItems(sections.metadata)
        buttons.firstNotNullOfOrNull { it as? ChangeAlbumBrowseIdDialog }?.let { it.ListMenuItem() }
        buttons.firstNotNullOfOrNull { it as? ChangeArtistBrowseIdDialog }?.let { it.ListMenuItem() }
        rating?.ListMenuItem()
        (buttons.getOrNull(7) as? MenuIcon)?.ListMenuItem()
        (buttons.getOrNull(8) as? MenuIcon)?.ListMenuItem()
        buttons.firstNotNullOfOrNull { it as? UpdateSongDialog }?.let { it.ListMenuItem() }
        buttons.firstNotNullOfOrNull { it as? DeleteSongDialog }?.let { it.ListMenuItem() }
        buttons.firstNotNullOfOrNull { it as? ExportCacheDialog }?.let { it.ListMenuItem() }
        (refreshBtn() as? MenuIcon)?.ListMenuItem()

        // Section: Navigation
        MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
        buttons.ListMenuItems(navigation, sections::isNavigation)

        if (showLastFmSection() && !offlineMode()) {
            // Section: Last.fm
            MenuSectionTitle(stringResource(R.string.settings_lastfm_title))
            buttons.ListMenuItems(buttons.size - 2 until buttons.size)
        }
    }
}
