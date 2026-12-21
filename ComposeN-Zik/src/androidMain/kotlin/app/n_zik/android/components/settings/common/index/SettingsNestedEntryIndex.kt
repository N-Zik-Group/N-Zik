package app.n_zik.android.components.settings.common.index

import android.content.Context
import app.n_zik.android.components.dialog.common.frame.Dialog
import app.n_zik.android.components.dialog.settings.collection.HistorySortSettingsDialog
import app.n_zik.android.components.dialog.settings.collection.LocalPlaylistSortSettingsDialog
import app.n_zik.android.components.dialog.settings.collection.LocalPlaylistToolbarSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeAlbumsSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeAlbumsSortSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeAlbumsToolbarSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeArtistsSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeArtistsSortSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeArtistsToolbarSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeLibrarySortSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeLibraryToolbarSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomePlaylistsSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeSectionsSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeSongsSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeSongsSortSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeSongsToolbarSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeTabsSettingsDialog
import app.n_zik.android.components.dialog.settings.navigation.AppShortcutsSettingsDialog
import app.n_zik.android.components.dialog.settings.navigation.BurgerMenuSettingsDialog
import app.n_zik.android.components.dialog.settings.navigation.DockToolbarSettingsDialog
import app.n_zik.android.components.dialog.settings.player.MiniPlayerButtonsSettingsDialog
import app.n_zik.android.components.dialog.settings.player.PlayerActionBarSettingsDialog
import app.n_zik.android.components.dialog.settings.toolbar.customToolbarSettingsDialogs
import app.n_zik.android.components.search.history.SearchHistoryPageDialog
import app.n_zik.android.components.settings.common.navigation.SettingsNestedDestination
import app.n_zik.android.components.settings.common.navigation.SettingsNestedOption
import app.n_zik.android.components.settings.privacy.PermissionUsageDialog
import app.n_zik.android.shortcuts.supportsLauncherShortcuts

private data class NestedDialogRegistration(
    val dialogId: String,
    val openerId: String,
    val options: () -> List<SettingsNestedOption>,
    val dialog: Dialog,
)

private val appShortcutsRegistration = NestedDialogRegistration(
    "AppShortcutsSettingsDialog",
    "general.app_shortcuts_settings.app_shortcuts_settings",
    AppShortcutsSettingsDialog::searchOptions,
    AppShortcutsSettingsDialog,
)

private val nestedDialogRegistrations = listOf(
    appShortcutsRegistration,
    NestedDialogRegistration("HomeTabsSettingsDialog", "ui.user_interface.home_tabs_settings", HomeTabsSettingsDialog::searchOptions, HomeTabsSettingsDialog),
    NestedDialogRegistration("HomeSongsSettingsDialog", "ui.home_tabs_settings.songs", HomeSongsSettingsDialog::searchOptions, HomeSongsSettingsDialog),
    NestedDialogRegistration("HomeArtistsSettingsDialog", "ui.home_tabs_settings.artists", HomeArtistsSettingsDialog::searchOptions, HomeArtistsSettingsDialog),
    NestedDialogRegistration("HomeAlbumsSettingsDialog", "ui.home_tabs_settings.albums", HomeAlbumsSettingsDialog::searchOptions, HomeAlbumsSettingsDialog),
    NestedDialogRegistration("HomePlaylistsSettingsDialog", "ui.home_tabs_settings.playlists", HomePlaylistsSettingsDialog::searchOptions, HomePlaylistsSettingsDialog),
    NestedDialogRegistration("HomeSectionsSettingsDialog", "ui.home_tabs_settings.quick_picks", HomeSectionsSettingsDialog::searchOptions, HomeSectionsSettingsDialog),
    NestedDialogRegistration("HomeSectionsSettingsDialog", "ai.quick_picks.quick_picks_content", HomeSectionsSettingsDialog::searchOptions, HomeSectionsSettingsDialog),
    NestedDialogRegistration("HomeSongsSortSettingsDialog", "ui.sort_menu.songs", HomeSongsSortSettingsDialog::searchOptions, HomeSongsSortSettingsDialog),
    NestedDialogRegistration("HomeArtistsSortSettingsDialog", "ui.sort_menu.artists", HomeArtistsSortSettingsDialog::searchOptions, HomeArtistsSortSettingsDialog),
    NestedDialogRegistration("HomeAlbumsSortSettingsDialog", "ui.sort_menu.albums", HomeAlbumsSortSettingsDialog::searchOptions, HomeAlbumsSortSettingsDialog),
    NestedDialogRegistration("HomeLibrarySortSettingsDialog", "ui.sort_menu.playlists", HomeLibrarySortSettingsDialog::searchOptions, HomeLibrarySortSettingsDialog),
    NestedDialogRegistration("LocalPlaylistSortSettingsDialog", "ui.sort_menu.local_playlist_sort", LocalPlaylistSortSettingsDialog::searchOptions, LocalPlaylistSortSettingsDialog),
    NestedDialogRegistration("HistorySortSettingsDialog", "ui.sort_menu.history", HistorySortSettingsDialog::searchOptions, HistorySortSettingsDialog),
    NestedDialogRegistration("HomeSongsToolbarSettingsDialog", "ui.toolbar.songs", HomeSongsToolbarSettingsDialog::searchOptions, HomeSongsToolbarSettingsDialog),
    NestedDialogRegistration("HomeArtistsToolbarSettingsDialog", "ui.toolbar.artists", HomeArtistsToolbarSettingsDialog::searchOptions, HomeArtistsToolbarSettingsDialog),
    NestedDialogRegistration("HomeAlbumsToolbarSettingsDialog", "ui.toolbar.albums", HomeAlbumsToolbarSettingsDialog::searchOptions, HomeAlbumsToolbarSettingsDialog),
    NestedDialogRegistration("HomeLibraryToolbarSettingsDialog", "ui.toolbar.playlists", HomeLibraryToolbarSettingsDialog::searchOptions, HomeLibraryToolbarSettingsDialog),
    NestedDialogRegistration("LocalPlaylistToolbarSettingsDialog", "ui.toolbar.local_playlist_sort", LocalPlaylistToolbarSettingsDialog::searchOptions, LocalPlaylistToolbarSettingsDialog),
    NestedDialogRegistration("DockToolbarSettingsDialog", "ui.floating_dock.toolbar_order", DockToolbarSettingsDialog::searchOptions, DockToolbarSettingsDialog),
    NestedDialogRegistration("BurgerMenuSettingsDialog", "embedded.burger.burger_menu", BurgerMenuSettingsDialog::searchOptions, BurgerMenuSettingsDialog),
    NestedDialogRegistration("PlayerActionBarSettingsDialog", "appearance.player_action_bar.player_action_bar_buttons", PlayerActionBarSettingsDialog::searchOptions, PlayerActionBarSettingsDialog),
    NestedDialogRegistration("MiniPlayerButtonsSettingsDialog", "appearance.timeline_and_controls.miniplayer_buttons_config", MiniPlayerButtonsSettingsDialog::searchOptions, MiniPlayerButtonsSettingsDialog),
    NestedDialogRegistration("PermissionUsageDialog", "privacy.permissions.open", PermissionUsageDialog::searchOptions, PermissionUsageDialog),
    NestedDialogRegistration("SearchHistoryPageDialog", "data.history.search_history_per_page", SearchHistoryPageDialog::searchOptions, SearchHistoryPageDialog),
) + customToolbarSettingsDialogs.map { dialog ->
    NestedDialogRegistration(dialog.dialogId, dialog.entryId, dialog::searchOptions, dialog)
}

private val nestedDialogOpeners by lazy {
    (SettingsEntryTargets + EmbeddedSettingsEntryTargets + PrivacySettingsEntryTargets).associateBy { it.id }
}

private fun NestedDialogRegistration.targets(options: List<SettingsNestedOption>): List<SettingsEntryTarget> {
    val opener = nestedDialogOpeners.getValue(openerId)
    return options.map { option ->
        SettingsEntryTarget(
            id = "nested.${opener.id}.${option.tabIndex}.${option.itemId}",
            tab = opener.tab,
            cardTitleRes = opener.cardTitleRes,
            labelRes = option.labelRes,
            labelFormatRes = option.labelFormatRes,
            secondLabelRes = option.secondLabelRes,
            displayLabel = option.displayLabel,
            keywordRes = listOfNotNull(option.descriptionRes),
            groupTitleRes = opener.groupTitleRes,
            nestedDestination = SettingsNestedDestination(
                openerId = opener.id,
                dialogId = dialogId,
                tabIndex = option.tabIndex,
                itemId = option.itemId,
                sectionTitleRes = option.sectionTitleRes,
            ),
        )
    }
}

/** Dialog options derive their IDs, resources and availability from the actual configuration source. */
val SettingsNestedEntryTargets: List<SettingsEntryTarget> by lazy {
    nestedDialogRegistrations.flatMap { it.targets(it.options()) }
}

internal fun profileShortcutSettingsTargets(context: Context): List<SettingsEntryTarget> {
    if (!supportsLauncherShortcuts) return emptyList()
    return appShortcutsRegistration.targets(AppShortcutsSettingsDialog.profileSearchOptions(context))
}

internal fun isProfileShortcutSettingsTarget(id: String): Boolean =
    id.startsWith("nested.${appShortcutsRegistration.openerId}.")

/** Returns only configuration dialogs available from registered Settings rows. */
fun settingsNestedDialog(dialogId: String): Dialog? =
    nestedDialogRegistrations.firstOrNull { it.dialogId == dialogId }?.dialog
