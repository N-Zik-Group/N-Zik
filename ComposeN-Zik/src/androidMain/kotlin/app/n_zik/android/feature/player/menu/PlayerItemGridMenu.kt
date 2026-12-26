package app.n_zik.android.feature.player.menu

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.feature.backup.exporting.dialog.ExportCacheDialog
import app.n_zik.android.design.dialog.common.actions.DeleteSongDialog
import app.n_zik.android.design.menu.GridMenu
import app.n_zik.android.design.menu.entries.MenuSectionTitle
import app.n_zik.android.design.menu.entries.gridMenuItems
import app.n_zik.android.feature.library.songs.menu.TrackMenuSections
import app.n_zik.android.feature.library.songs.menu.listenTogetherGridSection
import app.n_zik.android.feature.library.songs.menu.visibleLocalGridAction
import app.n_zik.android.feature.library.songs.menu.activeRadioAction
import app.n_zik.android.feature.library.songs.menu.localTrackNavigationActions
import app.n_zik.android.feature.library.songs.menu.trackRadioAction
import app.n_zik.android.app.navigation.tabs.collection.LikeComponent
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.feature.player.options.PlayerTimelineType
import app.n_zik.android.data.settings.playerTimelineTypeKey
import app.n_zik.android.data.settings.rememberPreference

@UnstableApi
@ExperimentalFoundationApi
@Composable
internal fun PlayerItemGridMenu(
    buttons: List<Button>,
    listenTogetherActions: List<MenuIcon>,
    statsButton: PlayerStatsMenuIcon?,
    isLocal: () -> Boolean,
    showLastFmSection: () -> Boolean,
    offlineMode: () -> Boolean,
    lastFmLoveButton: () -> MenuIcon,
    lastFmUnloveButton: () -> MenuIcon,
    comments: MenuIcon? = null,
) {
    val playerTimelineType by rememberPreference(playerTimelineTypeKey, PlayerTimelineType.Wavy)
    val availableStatsButton = statsButton?.takeIf { it.isAvailable }
    GridMenu.Menu(title = null, showDragHandle = false) {
        val sections = TrackMenuSections.Player
        val navigation = sections.navigation(buttons.size, showLastFmSection())
        // Section: Information
        item(span = { GridItemSpan(maxLineSpan) }) {
            MenuSectionTitle(stringResource(R.string.common_information_title))
        }
        buttons.getOrNull(0)?.let { button -> item { (button as? MenuIcon)?.GridMenuItem() } }
        comments?.let { action -> item(key = "clip_comments", contentType = "menu_icon") { action.GridMenuItem() } }
        availableStatsButton?.let { button ->
            item(key = "player_stats", contentType = "menu_icon") { button.GridMenuItem() }
        }

        if (isLocal()) {
            // Metadata editing keeps its slot because FFmpeg downloads on first use.
            val playbackStart = LOCAL_PLAYER_PLAYBACK_START
            item(span = { GridItemSpan(maxLineSpan) }) {
                MenuSectionTitle(stringResource(R.string.library_management_section_title))
            }
            if (playerTimelineType == PlayerTimelineType.AudioWaves) {
                buttons.getOrNull(1)?.let { button -> item { (button as? MenuIcon)?.GridMenuItem() } }
            }
            buttons.getOrNull(2)?.let { button -> item { (button as? MenuIcon)?.GridMenuItem() } }
            buttons.firstNotNullOfOrNull { it as? ExportCacheDialog }?.let { item { it.GridMenuItem() } }
            gridMenuItems(buttons, (playbackStart + LOCAL_PLAYER_PLAYBACK_COUNT - 2) until playbackStart + LOCAL_PLAYER_PLAYBACK_COUNT, ::visibleLocalGridAction)

            item(span = { GridItemSpan(maxLineSpan) }) {
                MenuSectionTitle(stringResource(R.string.common_playback_section_title))
            }
            buttons.activeRadioAction()?.let { action -> item { action.GridMenuItem() } }
            gridMenuItems(buttons, playbackStart until playbackStart + LOCAL_PLAYER_PLAYBACK_COUNT - 2)

            item(span = { GridItemSpan(maxLineSpan) }) {
                MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
            }
            buttons.localTrackNavigationActions().forEach { button -> item { button.GridMenuItem() } }
        } else {
            item(span = { GridItemSpan(maxLineSpan) }) {
                MenuSectionTitle(stringResource(R.string.common_playback_section_title))
            }
            buttons.trackRadioAction(offlineMode())?.let { action -> item { action.GridMenuItem() } }
            gridMenuItems(buttons, sections.queue)

            // Section: Listen Together (room menu, then suggest-to-host for guests in a room)
            listenTogetherGridSection(listenTogetherActions)

            item(span = { GridItemSpan(maxLineSpan) }) {
                MenuSectionTitle(stringResource(R.string.library_management_section_title))
            }
            if (playerTimelineType == PlayerTimelineType.AudioWaves) {
                buttons.getOrNull(1)?.let { button -> item { (button as? MenuIcon)?.GridMenuItem() } }
            }
            gridMenuItems(buttons, sections.metadata)
            (buttons.getOrNull(8) as? LikeComponent)?.takeIf { it.isMenuVisible }?.let { item { it.GridMenuItem() } }
            gridMenuItems(buttons, 9..10)
            buttons.firstNotNullOfOrNull { it as? ExportCacheDialog }?.let { item { it.GridMenuItem() } }
            gridMenuItems(buttons, 11..12)
            buttons.firstNotNullOfOrNull { it as? DeleteSongDialog }?.let { item { it.GridMenuItem() } }

            item(span = { GridItemSpan(maxLineSpan) }) {
                MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
            }
            gridMenuItems(buttons, navigation, sections::isNavigation)

            if (showLastFmSection() && !offlineMode()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    MenuSectionTitle(stringResource(R.string.settings_lastfm_title))
                }
                item { lastFmLoveButton().GridMenuItem() }
                item { lastFmUnloveButton().GridMenuItem() }
            }
        }
    }
}
