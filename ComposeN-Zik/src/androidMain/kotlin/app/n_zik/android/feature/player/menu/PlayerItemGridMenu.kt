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
        val lastFmSectionSize = if (showLastFmSection()) 2 else 0
        // Section: Information
        item(span = { GridItemSpan(maxLineSpan) }) {
            MenuSectionTitle(stringResource(R.string.common_information_title))
        }
        buttons.getOrNull(0)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
        comments?.let { action -> item(key = "clip_comments", contentType = "menu_icon") { action.GridMenuItem() } }
        availableStatsButton?.let { button ->
            item(key = "player_stats", contentType = "menu_icon") { button.GridMenuItem() }
        }

        if (isLocal()) {
            // editMetadata (index 2) is always present — the FFmpeg module is downloaded on
            // first use (spec-ffmpeg-extension-module)
            val playbackStart = LOCAL_PLAYER_PLAYBACK_START
            item(span = { GridItemSpan(maxLineSpan) }) {
                MenuSectionTitle(stringResource(R.string.library_management_section_title))
            }
            if (playerTimelineType == PlayerTimelineType.AudioWaves) {
                buttons.getOrNull(1)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
            }
            buttons.getOrNull(2)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
            buttons.filterIsInstance<ExportCacheDialog>().firstOrNull()?.let { item { it.GridMenuItem() } }
            for (i in (playbackStart + LOCAL_PLAYER_PLAYBACK_COUNT - 2) until playbackStart + LOCAL_PLAYER_PLAYBACK_COUNT) {
                val action = buttons.getOrNull(i) as? MenuIcon ?: continue
                if (action is LikeComponent && !action.isMenuVisible) continue
                item { action.GridMenuItem() }
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                MenuSectionTitle(stringResource(R.string.common_playback_section_title))
            }
            buttons.activeRadioAction()?.let { action -> item { action.GridMenuItem() } }
            for (i in playbackStart until playbackStart + LOCAL_PLAYER_PLAYBACK_COUNT - 2) {
                buttons.getOrNull(i)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
            }
            buttons.localTrackNavigationActions().forEach { button -> item { button.GridMenuItem() } }
        } else {
            item(span = { GridItemSpan(maxLineSpan) }) {
                MenuSectionTitle(stringResource(R.string.common_playback_section_title))
            }
            buttons.trackRadioAction(offlineMode())?.let { action -> item { action.GridMenuItem() } }
            buttons.getOrNull(6)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
            buttons.getOrNull(7)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }

            // Section: Listen Together (room menu, then suggest-to-host for guests in a room)
            if (listenTogetherActions.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    MenuSectionTitle(stringResource(R.string.listen_together_title))
                }
                listenTogetherActions.forEach { action -> item { action.GridMenuItem() } }
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                MenuSectionTitle(stringResource(R.string.library_management_section_title))
            }
            if (playerTimelineType == PlayerTimelineType.AudioWaves) {
                buttons.getOrNull(1)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
            }
            buttons.getOrNull(2)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
            buttons.getOrNull(3)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
            buttons.getOrNull(4)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
            (buttons.getOrNull(8) as? LikeComponent)?.takeIf { it.isMenuVisible }?.let { item { it.GridMenuItem() } }
            buttons.getOrNull(9)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
            buttons.getOrNull(10)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
            buttons.filterIsInstance<ExportCacheDialog>().firstOrNull()?.let { item { it.GridMenuItem() } }
            buttons.getOrNull(11)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
            buttons.getOrNull(12)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
            buttons.filterIsInstance<DeleteSongDialog>().firstOrNull()?.let { item { it.GridMenuItem() } }

            item(span = { GridItemSpan(maxLineSpan) }) {
                MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
            }
            for (i in 13 until buttons.size - lastFmSectionSize) {
                val btn = buttons.getOrNull(i)
                if (btn is DeleteSongDialog || btn is ExportCacheDialog) continue
                btn?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
            }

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
