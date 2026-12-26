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
import app.n_zik.android.design.menu.entries.gridMenuItems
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
    val sections = TrackMenuSections.Song
    val navigation = sections.navigation(buttons.size, showLastFmSection())
    // Section: Info
    item(span = { GridItemSpan(maxLineSpan) }) {
        MenuSectionTitle(stringResource(R.string.common_information_title))
    }
    buttons.getOrNull(0)?.let { button -> item { (button as? MenuIcon)?.GridMenuItem() } }
    comments?.let { action -> item(key = "clip_comments", contentType = "menu_icon") { action.GridMenuItem() } }

    if (isLocal()) {
        // FFmpeg is installed on first use, so the metadata action is always present.
        val playbackStart = LOCAL_SONG_PLAYBACK_START
        // Section: Management
        item(span = { GridItemSpan(maxLineSpan) }) {
            MenuSectionTitle(stringResource(R.string.library_management_section_title))
        }
        refreshBtn()?.let { if (it is MenuIcon) item { it.GridMenuItem() } }
        gridMenuItems(buttons, 1 until playbackStart)
        buttons.firstNotNullOfOrNull { it as? ExportCacheDialog }?.let { item { it.GridMenuItem() } }
        gridMenuItems(buttons, (playbackStart + LOCAL_PLAYBACK_COUNT - 2) until playbackStart + LOCAL_PLAYBACK_COUNT, ::visibleLocalGridAction)

        // Section: Playback
        item(span = { GridItemSpan(maxLineSpan) }) {
            MenuSectionTitle(stringResource(R.string.common_playback_section_title))
        }
        buttons.activeRadioAction()?.let { action -> item { action.GridMenuItem() } }
        gridMenuItems(buttons, (playbackStart + 1) until playbackStart + LOCAL_PLAYBACK_COUNT - 2)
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
        gridMenuItems(buttons, sections.queue)

        // In a room, the room action precedes the guest suggestion.
        listenTogetherGridSection(listenTogetherActions)

        // Section: Management
        item(span = { GridItemSpan(maxLineSpan) }) {
            MenuSectionTitle(stringResource(R.string.library_management_section_title))
        }
        gridMenuItems(buttons, sections.metadata)
        buttons.firstNotNullOfOrNull { it as? ChangeAlbumBrowseIdDialog }?.let { item { it.GridMenuItem() } }
        buttons.firstNotNullOfOrNull { it as? ChangeArtistBrowseIdDialog }?.let { item { it.GridMenuItem() } }
        rating?.let { action -> item(key = "youtube_rating", contentType = "menu_icon") { action.GridMenuItem() } }
        (buttons.getOrNull(7) as? LikeComponent)?.takeIf { it.isMenuVisible }?.let { item { it.GridMenuItem() } }
        buttons.getOrNull(8)?.let { button -> item { (button as? MenuIcon)?.GridMenuItem() } }
        buttons.firstNotNullOfOrNull { it as? UpdateSongDialog }?.let { item { it.GridMenuItem() } }
        buttons.firstNotNullOfOrNull { it as? DeleteSongDialog }?.let { item { it.GridMenuItem() } }
        buttons.firstNotNullOfOrNull { it as? ExportCacheDialog }?.let { item { it.GridMenuItem() } }
        refreshBtn()?.let { item { if (it is MenuIcon) it.GridMenuItem() } }

        // Section: Navigation
        item(span = { GridItemSpan(maxLineSpan) }) {
            MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
        }
        gridMenuItems(buttons, navigation, sections::isNavigation)

        if (showLastFmSection() && !offlineMode()) {
            // Section: Last.fm
            item(span = { GridItemSpan(maxLineSpan) }) {
                MenuSectionTitle(stringResource(R.string.settings_lastfm_title))
            }
            gridMenuItems(buttons, buttons.size - 2 until buttons.size)
        }
    }
}
