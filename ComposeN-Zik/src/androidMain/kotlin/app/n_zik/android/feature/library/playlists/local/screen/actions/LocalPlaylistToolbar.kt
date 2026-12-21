package app.n_zik.android.feature.library.playlists.local.screen.actions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.n_zik.android.feature.settings.dialog.collection.LocalPlaylistToolbarSettingsDialog
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.toolbar.GlassToolbarButtons
import app.n_zik.android.design.glass.toolbar.GlassToolbarRow
import app.n_zik.android.feature.library.playlists.menu.actions.playlistActionsAnchor
import app.n_zik.android.feature.library.playlists.menu.actions.rememberCollectionAddAction
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewSession
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isUnmatched
import app.n_zik.android.data.settings.localPlaylistToolbarOrderKey
import app.n_zik.android.data.settings.rememberPreference

@Composable
internal fun LocalPlaylistToolbar(
    playlistId: Long,
    items: List<Song>,
    preview: ThemePreviewSession?,
    onDeviceOnly: Boolean,
    membershipEditable: Boolean,
    hasPlaylistActionSongs: Boolean,
    menuState: MenuState,
    isImportOpen: () -> Boolean,
    openImport: (onAccepted: () -> Unit) -> Unit,
    openPicker: (onReturn: (() -> Unit)?) -> Unit,
    openExport: () -> Unit,
    sort: Button,
    locator: Button,
    glassActions: Boolean,
    glassSettings: GlassSettings,
    toolbarAction: (id: String, hasUnmatchedSongs: Boolean) -> Button?,
) {
    Spacer(modifier = Modifier.height(10.dp))

    val toolbarOrderPref by rememberPreference(localPlaylistToolbarOrderKey, "")

    val hasUnmatchedSongs = remember(items, preview) { preview == null && items.any(Song::isUnmatched) }

    val order = LocalPlaylistToolbarSettingsDialog.parseOrder(toolbarOrderPref)

    val visibleToolbarOrder = order.mapNotNull { id ->
        key(id) {
            val enabled by rememberPreference("pl_ts_$id", true)
            id.takeIf { enabled || it in LocalPlaylistToolbarSettingsDialog.lockedActionIds }
        }
    }
    val playlistAnchor = playlistActionsAnchor(visibleToolbarOrder, exportId = "export")
    val playlistActions = rememberCollectionAddAction(
        sourceId = playlistId.toString(),
        menuState = menuState,
        canImportCollection = "import_menu" in visibleToolbarOrder && !onDeviceOnly && membershipEditable,
        hasTracks = "add_to_playlist" in visibleToolbarOrder && hasPlaylistActionSongs,
        supportsAdd = "add_to_playlist" in visibleToolbarOrder,
        supportsExport = "export" in visibleToolbarOrder && preview == null,
        importFromCurrentCollection = false,
        canExport = "export" in visibleToolbarOrder && preview == null && hasPlaylistActionSongs,
        importDialogOpen = isImportOpen(),
        openImport = openImport,
        openPicker = openPicker,
        openExport = openExport,
    )
    val toolbarButtons = visibleToolbarOrder.mapNotNull { id ->
        if (id == playlistAnchor) playlistActions else toolbarAction(id, hasUnmatchedSongs)
    }
    GlassToolbarButtons(toolbarButtons)

    Spacer(modifier = Modifier.height(10.dp))

    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(horizontal = 10.dp)
            .fillMaxWidth()
    ) {
        if (glassActions) {
            GlassToolbarRow(actionCount = 1, settings = glassSettings) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    sort.ToolBarButton()
                }
            }
        } else {
            sort.ToolBarButton()
        }

        Row(
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (glassActions) {
                GlassToolbarRow(actionCount = 1, settings = glassSettings) {
                    locator.ToolBarButton()
                }
            } else {
                locator.ToolBarButton()
            }
        }
    }
}
