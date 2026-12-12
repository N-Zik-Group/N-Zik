package app.n_zik.android.components.menu.player

import app.n_zik.android.components.menu.MenuSectionTitle
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import app.n_zik.android.enums.PlayerTimelineType
import app.n_zik.android.ui.components.tab.toolbar.Button
import app.n_zik.android.ui.components.tab.toolbar.Menu
import app.n_zik.android.ui.components.tab.toolbar.MenuIcon
import app.n_zik.android.utils.playerTimelineTypeKey
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.R
import app.n_zik.android.components.dialog.export.ExportCacheDialog
import app.n_zik.android.components.dialog.tab.DeleteSongDialog
import app.n_zik.android.components.menu.ListMenu
import app.n_zik.android.components.menu.song.localTrackNavigationActions
import app.n_zik.android.components.menu.song.activeRadioAction
import app.n_zik.android.components.menu.song.trackRadioAction
import app.n_zik.android.playback.services.isLocal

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
        // Section: Information
        MenuSectionTitle(stringResource(R.string.common_information_title))
    buttons.getOrNull(0)?.let { if (it is MenuIcon) it.ListMenuItem() }
    comments?.ListMenuItem()
    statsButton()?.takeIf { it.isAvailable }?.ListMenuItem()

    if (isLocal()) {
        // Local songs: 0=info, 1=waves, 2=editMetadata, 3=equalizer, 4=sleep, 5=fav, 6=playlist, 7+=delete/export
        // The FFmpeg gate is gone (spec-ffmpeg-extension-module): the module is downloaded on
        // first use, so editMetadata (index 2) is always present and the indexes are fixed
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
        // Remote songs: 0=info, 1=waves, 2=rename, 3=author, 4=cover, 5=radio, 6=equalizer, 7=sleep, 8=fav, 9=playlist, 10=refetch, 11+=nav
        MenuSectionTitle(stringResource(R.string.common_playback_section_title))
        buttons.trackRadioAction(offlineMode())?.ListMenuItem()
        buttons.getOrNull(6)?.let { if (it is MenuIcon) it.ListMenuItem() }
        buttons.getOrNull(7)?.let { if (it is MenuIcon) it.ListMenuItem() }

        // Section: Listen Together (room menu, then suggest-to-host for guests in a room)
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
