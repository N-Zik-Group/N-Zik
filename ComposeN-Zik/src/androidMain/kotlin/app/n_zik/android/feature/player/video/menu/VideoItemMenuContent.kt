package app.n_zik.android.feature.player.video.menu

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.feature.library.albums.dialog.ChangeAlbumBrowseIdDialog
import app.n_zik.android.feature.library.artists.dialog.ChangeArtistBrowseIdDialog
import app.n_zik.android.design.menu.GridMenu
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.design.menu.entries.MenuSectionTitle
import app.n_zik.android.design.menu.entries.ListMenuItems
import app.n_zik.android.design.menu.entries.gridMenuItems
import app.n_zik.android.feature.library.songs.menu.TrackMenuSections
import app.n_zik.android.feature.library.songs.menu.ListenTogetherListSection
import app.n_zik.android.feature.library.songs.menu.listenTogetherGridSection
import app.n_zik.android.feature.library.songs.menu.trackRadioAction
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun VideoItemListMenu(
    buttons: List<Button>,
    listenTogetherActions: List<MenuIcon>,
    showLastFmSection: () -> Boolean,
    offlineMode: () -> Boolean,
    refreshButton: () -> Button?,
    comments: MenuIcon? = null,
) = ListMenu.Menu(title = null, showDragHandle = false) {
    val sections = TrackMenuSections.Video
    val navigation = sections.navigation(buttons.size, showLastFmSection())
    // Section: Info
    MenuSectionTitle(stringResource(R.string.common_information_title))
    (buttons.getOrNull(0) as? MenuIcon)?.ListMenuItem()
    comments?.ListMenuItem()

    // Section: Playback
    MenuSectionTitle(stringResource(R.string.common_playback_section_title))
    buttons.trackRadioAction(offlineMode())?.ListMenuItem()
    buttons.ListMenuItems(sections.queue)

    // Section: Listen Together (room menu, then suggest-to-host for guests in a room)
    ListenTogetherListSection(listenTogetherActions)

    // Section: Management
    MenuSectionTitle(stringResource(R.string.library_management_section_title))
    buttons.ListMenuItems(sections.metadata)
    buttons.firstNotNullOfOrNull { it as? ChangeAlbumBrowseIdDialog }?.let { it.ListMenuItem() }
    buttons.firstNotNullOfOrNull { it as? ChangeArtistBrowseIdDialog }?.let { it.ListMenuItem() }
    (buttons.getOrNull(7) as? MenuIcon)?.ListMenuItem()
    (refreshButton() as? MenuIcon)?.ListMenuItem()

    // Section: Navigation
    MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
    buttons.ListMenuItems(navigation, sections::isNavigation)

    if (showLastFmSection() && !offlineMode()) {
        // Section: Last.fm
        MenuSectionTitle(stringResource(R.string.settings_lastfm_title))
        buttons.ListMenuItems(buttons.size - 2 until buttons.size)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun VideoItemGridMenu(
    buttons: List<Button>,
    listenTogetherActions: List<MenuIcon>,
    showLastFmSection: () -> Boolean,
    offlineMode: () -> Boolean,
    refreshButton: () -> Button?,
    comments: MenuIcon? = null,
) = GridMenu.Menu(title = null, showDragHandle = false) {
    val sections = TrackMenuSections.Video
    val navigation = sections.navigation(buttons.size, showLastFmSection())
    // Section: Info
    item(span = { GridItemSpan(maxLineSpan) }) {
        MenuSectionTitle(stringResource(R.string.common_information_title))
    }
    buttons.getOrNull(0)?.let { button -> item { (button as? MenuIcon)?.GridMenuItem() } }
    comments?.let { action -> item(key = "clip_comments", contentType = "menu_icon") { action.GridMenuItem() } }

    // Section: Playback
    item(span = { GridItemSpan(maxLineSpan) }) {
        MenuSectionTitle(stringResource(R.string.common_playback_section_title))
    }
    buttons.trackRadioAction(offlineMode())?.let { action -> item { action.GridMenuItem() } }
    gridMenuItems(buttons, sections.queue)

    // Section: Listen Together (room menu, then suggest-to-host for guests in a room)
    listenTogetherGridSection(listenTogetherActions)

    // Section: Management
    item(span = { GridItemSpan(maxLineSpan) }) {
        MenuSectionTitle(stringResource(R.string.library_management_section_title))
    }
    gridMenuItems(buttons, sections.metadata)
    buttons.firstNotNullOfOrNull { it as? ChangeAlbumBrowseIdDialog }?.let { item { it.GridMenuItem() } }
    buttons.firstNotNullOfOrNull { it as? ChangeArtistBrowseIdDialog }?.let { item { it.GridMenuItem() } }
    buttons.getOrNull(7)?.let { button -> item { (button as? MenuIcon)?.GridMenuItem() } }
    refreshButton()?.let { item { if (it is MenuIcon) it.GridMenuItem() } }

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
