package app.n_zik.android.feature.library.artists.screen.overview

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.n_zik.android.feature.settings.components.ui.ToolbarAction as ToolbarControl
import app.n_zik.android.feature.settings.components.ui.ToolbarSurface
import app.n_zik.android.feature.settings.components.ui.visibleActions
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.playback.Radio
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.design.collection.CollectionButtonToolbar
import app.n_zik.android.feature.library.artists.screen.catalog.artistLibraryToolbarAction
import app.n_zik.android.models.Song

@Composable
internal fun ArtistOverviewToolbar(
    followAction: @Composable () -> Unit,
    toolbarEnabled: Boolean,
    search: Button,
    locator: Button,
    itemSelector: ItemSelector<Song>,
    shuffler: MenuIcon,
    playNext: MenuIcon,
    enqueue: MenuIcon,
    radio: Radio,
    favorites: Button,
    openPlaylistPicker: () -> Unit,
    downloadAllDialog: MenuIcon,
    deleteAllDownloadsDialog: MenuIcon,
    smartShuffle: MenuIcon,
    hasSelection: () -> Boolean,
    hasVisibleSongs: () -> Boolean,
    queueEditPending: () -> Boolean,
) {
    val visible = ToolbarSurface.ARTIST_OVERVIEW.visibleActions()
    val actions = mapOf(
        ToolbarControl.SEARCH to search,
        ToolbarControl.LOCATE to locator,
        ToolbarControl.SHUFFLE to itemSelector.guard(shuffler, hasSelection),
        ToolbarControl.PLAY_NEXT to itemSelector.guard(playNext) { !queueEditPending() && hasSelection() },
        ToolbarControl.ENQUEUE to itemSelector.guard(enqueue) { !queueEditPending() && hasSelection() },
        ToolbarControl.RADIO to itemSelector.guard(radio) { radio.active || hasSelection() },
        ToolbarControl.SELECT to itemSelector.selectionButton(hasVisibleSongs),
        ToolbarControl.FAVORITES to favorites,
        ToolbarControl.ADD_TO_PLAYLIST to artistLibraryToolbarAction(
            ToolbarControl.ADD_TO_PLAYLIST,
            enabled = hasSelection(),
            dismissOnClick = false,
            onClick = openPlaylistPicker,
        ),
        ToolbarControl.DOWNLOAD to itemSelector.guard(downloadAllDialog, hasSelection),
        ToolbarControl.DELETE_DOWNLOADS to itemSelector.guard(deleteAllDownloadsDialog, hasSelection),
    )
    CollectionButtonToolbar(
        bookmark = followAction,
        enabled = toolbarEnabled,
        buttons = visible.mapNotNull { control ->
            if (control == ToolbarControl.SMART_SHUFFLE) {
                smartShuffle
            } else actions[control]
        },
        showBookmark = ToolbarControl.FOLLOW in visible,
        bookmarkWidth = 100.dp,
        modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
    )
}
