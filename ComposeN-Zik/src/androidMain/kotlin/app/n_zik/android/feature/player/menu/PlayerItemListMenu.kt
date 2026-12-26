package app.n_zik.android.feature.player.menu

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.feature.backup.exporting.dialog.ExportCacheDialog
import app.n_zik.android.design.dialog.common.actions.DeleteSongDialog
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.design.menu.entries.MenuSectionTitle
import app.n_zik.android.design.menu.entries.ListMenuItems
import app.n_zik.android.feature.library.songs.menu.TrackMenuSections
import app.n_zik.android.feature.library.songs.menu.ListenTogetherListSection
import app.n_zik.android.feature.library.songs.menu.activeRadioAction
import app.n_zik.android.feature.library.songs.menu.localTrackNavigationActions
import app.n_zik.android.feature.library.songs.menu.trackRadioAction
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.feature.player.options.PlayerTimelineType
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
        val sections = TrackMenuSections.Player
        val navigation = sections.navigation(buttons.size, showLastFmSection())
        MenuSectionTitle(stringResource(R.string.common_information_title))
        (buttons.getOrNull(0) as? MenuIcon)?.ListMenuItem()
        comments?.ListMenuItem()
        statsButton()?.takeIf { it.isAvailable }?.ListMenuItem()

        if (isLocal()) {
            // Metadata editing keeps its slot because FFmpeg downloads on first use.
            val playbackStart = LOCAL_PLAYER_PLAYBACK_START
            MenuSectionTitle(stringResource(R.string.library_management_section_title))
            if (playerTimelineType == PlayerTimelineType.AudioWaves) {
                (buttons.getOrNull(1) as? MenuIcon)?.ListMenuItem()
            }
            (buttons.getOrNull(2) as? MenuIcon)?.ListMenuItem()
            buttons.firstNotNullOfOrNull { it as? ExportCacheDialog }?.ListMenuItem()
            buttons.ListMenuItems((playbackStart + LOCAL_PLAYER_PLAYBACK_COUNT - 2) until playbackStart + LOCAL_PLAYER_PLAYBACK_COUNT)

            MenuSectionTitle(stringResource(R.string.common_playback_section_title))
            buttons.activeRadioAction()?.ListMenuItem()
            buttons.ListMenuItems(playbackStart until playbackStart + LOCAL_PLAYER_PLAYBACK_COUNT - 2)

            MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
            buttons.localTrackNavigationActions().forEach { it.ListMenuItem() }
        } else {
            MenuSectionTitle(stringResource(R.string.common_playback_section_title))
            buttons.trackRadioAction(offlineMode())?.ListMenuItem()
            buttons.ListMenuItems(sections.queue)

            ListenTogetherListSection(listenTogetherActions)

            MenuSectionTitle(stringResource(R.string.library_management_section_title))
            if (playerTimelineType == PlayerTimelineType.AudioWaves) {
                (buttons.getOrNull(1) as? MenuIcon)?.ListMenuItem()
            }
            buttons.ListMenuItems(sections.metadata)
            (buttons.getOrNull(8) as? MenuIcon)?.ListMenuItem()
            buttons.ListMenuItems(9..10)
            buttons.firstNotNullOfOrNull { it as? ExportCacheDialog }?.ListMenuItem()
            buttons.ListMenuItems(11..12)
            buttons.firstNotNullOfOrNull { it as? DeleteSongDialog }?.let { it.ListMenuItem() }

            MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
            buttons.ListMenuItems(navigation, sections::isNavigation)

            if (showLastFmSection() && !offlineMode()) {
                MenuSectionTitle(stringResource(R.string.settings_lastfm_title))
                lastFmLoveButton().ListMenuItem()
                lastFmUnloveButton().ListMenuItem()
            }
        }
    }
}
