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
    val lastFmSectionSize = if (showLastFmSection()) 2 else 0
    // Section: Info
    MenuSectionTitle(stringResource(R.string.common_information_title))
    buttons.getOrNull(0)?.let { if (it is MenuIcon) it.ListMenuItem() }
    comments?.ListMenuItem()

    // Section: Playback
    MenuSectionTitle(stringResource(R.string.common_playback_section_title))
    buttons.trackRadioAction(offlineMode())?.ListMenuItem()
    buttons.getOrNull(5)?.let { if (it is MenuIcon) it.ListMenuItem() }
    buttons.getOrNull(6)?.let { if (it is MenuIcon) it.ListMenuItem() }

    // Section: Listen Together (room menu, then suggest-to-host for guests in a room)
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
    buttons.getOrNull(7)?.let { if (it is MenuIcon) it.ListMenuItem() }
    refreshButton()?.let { if (it is MenuIcon) it.ListMenuItem() }

    // Section: Navigation
    MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
    for (i in 10 until buttons.size - lastFmSectionSize) {
        val btn = buttons.getOrNull(i)
        if (btn is ChangeAlbumBrowseIdDialog || btn is ChangeArtistBrowseIdDialog) continue
        btn?.let { if (it is MenuIcon) it.ListMenuItem() }
    }

    if (showLastFmSection() && !offlineMode()) {
        // Section: Last.fm
        MenuSectionTitle(stringResource(R.string.settings_lastfm_title))
        buttons.getOrNull(buttons.size - 2)?.let { if (it is MenuIcon) it.ListMenuItem() }
        buttons.getOrNull(buttons.size - 1)?.let { if (it is MenuIcon) it.ListMenuItem() }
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
    val lastFmSectionSize = if (showLastFmSection()) 2 else 0
    // Section: Info
    item(span = { GridItemSpan(maxLineSpan) }) {
        MenuSectionTitle(stringResource(R.string.common_information_title))
    }
    buttons.getOrNull(0)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
    comments?.let { action -> item(key = "clip_comments", contentType = "menu_icon") { action.GridMenuItem() } }

    // Section: Playback
    item(span = { GridItemSpan(maxLineSpan) }) {
        MenuSectionTitle(stringResource(R.string.common_playback_section_title))
    }
    buttons.trackRadioAction(offlineMode())?.let { action -> item { action.GridMenuItem() } }
    buttons.getOrNull(5)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
    buttons.getOrNull(6)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }

    // Section: Listen Together (room menu, then suggest-to-host for guests in a room)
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
    buttons.getOrNull(7)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
    refreshButton()?.let { item { if (it is MenuIcon) it.GridMenuItem() } }

    // Section: Navigation
    item(span = { GridItemSpan(maxLineSpan) }) {
        MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
    }
    for (i in 10 until buttons.size - lastFmSectionSize) {
        val btn = buttons.getOrNull(i)
        if (btn is ChangeAlbumBrowseIdDialog || btn is ChangeArtistBrowseIdDialog) continue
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
