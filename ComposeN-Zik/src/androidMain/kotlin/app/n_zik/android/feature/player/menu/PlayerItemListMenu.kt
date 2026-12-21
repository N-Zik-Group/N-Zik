package app.n_zik.android.feature.player.menu

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.feature.backup.exporting.dialog.ExportCacheDialog
import app.n_zik.android.design.dialog.common.actions.DeleteSongDialog
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.design.menu.entries.MenuSectionTitle
import app.n_zik.android.feature.library.songs.menu.activeRadioAction
import app.n_zik.android.feature.library.songs.menu.localTrackNavigationActions
import app.n_zik.android.feature.library.songs.menu.trackRadioAction
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.Menu
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.feature.player.options.PlayerTimelineType
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.data.settings.playerTimelineTypeKey
import app.n_zik.android.data.settings.rememberPreference

@ExperimentalFoundationApi
@Composable
internal fun PlayerItemListMenu(
    buttons: List<Button>,
    listenTogetherActions: List<MenuIcon>,
    isLocal: () -> Boolean,
    showLastFmSection: () -> Boolean,
    offlineMode: () -> Boolean,
    statsButton: () -> PlayerStatsMenuIcon?,
    lastFmLoveButton: () -> MenuIcon,
    lastFmUnloveButton: () -> MenuIcon,
    comments: MenuIcon? = null,
) {
    val playerTimelineType by rememberPreference(playerTimelineTypeKey, PlayerTimelineType.Wavy)
    ListMenu.Menu(title = null, showDragHandle = false) {
        val lastFmSectionSize = if (showLastFmSection()) 2 else 0
        MenuSectionTitle(stringResource(R.string.common_information_title))
    buttons.getOrNull(0)?.let { if (it is MenuIcon) it.ListMenuItem() }
    comments?.ListMenuItem()
    statsButton()?.takeIf { it.isAvailable }?.ListMenuItem()

    if (isLocal()) {
        // Metadata editing keeps its slot because FFmpeg downloads on first use.
        val playbackStart = LOCAL_PLAYER_PLAYBACK_START
        MenuSectionTitle(stringResource(R.string.library_management_section_title))
        if (playerTimelineType == PlayerTimelineType.AudioWaves) {
            buttons.getOrNull(1)?.let { if (it is MenuIcon) it.ListMenuItem() }
        }
        buttons.getOrNull(2)?.let { if (it is MenuIcon) it.ListMenuItem() }
        buttons.filterIsInstance<ExportCacheDialog>().firstOrNull()?.ListMenuItem()
        for (i in (playbackStart + LOCAL_PLAYER_PLAYBACK_COUNT - 2) until playbackStart + LOCAL_PLAYER_PLAYBACK_COUNT) {
            buttons.getOrNull(i)?.let { if (it is MenuIcon) it.ListMenuItem() }
        }

        MenuSectionTitle(stringResource(R.string.common_playback_section_title))
        buttons.activeRadioAction()?.ListMenuItem()
        for (i in playbackStart until playbackStart + LOCAL_PLAYER_PLAYBACK_COUNT - 2) {
            buttons.getOrNull(i)?.let { if (it is MenuIcon) it.ListMenuItem() }
        }

        MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
        buttons.localTrackNavigationActions().forEach { it.ListMenuItem() }
    } else {
        MenuSectionTitle(stringResource(R.string.common_playback_section_title))
        buttons.trackRadioAction(offlineMode())?.ListMenuItem()
        buttons.getOrNull(6)?.let { if (it is MenuIcon) it.ListMenuItem() }
        buttons.getOrNull(7)?.let { if (it is MenuIcon) it.ListMenuItem() }

        if (listenTogetherActions.isNotEmpty()) {
            MenuSectionTitle(stringResource(R.string.listen_together_title))
            listenTogetherActions.forEach { it.ListMenuItem() }
        }

        MenuSectionTitle(stringResource(R.string.library_management_section_title))
        if (playerTimelineType == PlayerTimelineType.AudioWaves) {
            buttons.getOrNull(1)?.let { if (it is MenuIcon) it.ListMenuItem() }
        }
        buttons.getOrNull(2)?.let { if (it is MenuIcon) it.ListMenuItem() }
        buttons.getOrNull(3)?.let { if (it is MenuIcon) it.ListMenuItem() }
        buttons.getOrNull(4)?.let { if (it is MenuIcon) it.ListMenuItem() }
        buttons.getOrNull(8)?.let { if (it is MenuIcon) it.ListMenuItem() }
        buttons.getOrNull(9)?.let { if (it is MenuIcon) it.ListMenuItem() }
        buttons.getOrNull(10)?.let { if (it is MenuIcon) it.ListMenuItem() }
        buttons.filterIsInstance<ExportCacheDialog>().firstOrNull()?.ListMenuItem()
        buttons.getOrNull(11)?.let { if (it is MenuIcon) it.ListMenuItem() }
        buttons.getOrNull(12)?.let { if (it is MenuIcon) it.ListMenuItem() }
        buttons.filterIsInstance<DeleteSongDialog>().firstOrNull()?.let { it.ListMenuItem() }

        MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
        for (i in 13 until buttons.size - lastFmSectionSize) {
            val btn = buttons.getOrNull(i)
            if (btn is DeleteSongDialog || btn is ExportCacheDialog) continue
            btn?.let { if (it is MenuIcon) it.ListMenuItem() }
        }

        if (showLastFmSection() && !offlineMode()) {
            MenuSectionTitle(stringResource(R.string.settings_lastfm_title))
            lastFmLoveButton().ListMenuItem()
            lastFmUnloveButton().ListMenuItem()
        }
    }
    }
}
