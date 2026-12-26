package app.n_zik.android.feature.settings.dialog.home

import app.n_zik.android.R
import app.n_zik.android.data.settings.homeLibraryHistorySortMenuOrderKey
import app.n_zik.android.data.settings.homeLibraryHistoryToolbarOrderKey
import app.n_zik.android.data.settings.homeLibraryMonthlyPlaylistSortMenuOrderKey
import app.n_zik.android.data.settings.homeLibraryMonthlyPlaylistToolbarOrderKey
import app.n_zik.android.data.settings.homeLibraryOnDeviceSortMenuOrderKey
import app.n_zik.android.data.settings.homeLibraryOnDeviceToolbarOrderKey
import app.n_zik.android.data.settings.homeLibraryPinnedPlaylistSortMenuOrderKey
import app.n_zik.android.data.settings.homeLibraryPinnedPlaylistToolbarOrderKey
import app.n_zik.android.data.settings.homeLibraryPlaylistSortMenuOrderKey
import app.n_zik.android.data.settings.homeLibraryToolbarOrderKey
import app.n_zik.android.data.settings.homeLibraryYTPlaylistSortMenuOrderKey
import app.n_zik.android.data.settings.homeLibraryYTPlaylistToolbarOrderKey

/** Edits playlist actions, with no position lock on the history tab. */
object HomeLibraryToolbarSettingsDialog : HomeCollectionToolbarDialog(
    section = "lib",
    sectionTitle = R.string.library_title,
    syncLabelId = R.string.sync_imported_playlists_automatic_title,
    sortIds = { HomeLibrarySortSettingsDialog.menuIds(it) },
    toolbarTabs = listOf(
        Triple("all", homeLibraryToolbarOrderKey, homeLibraryPlaylistSortMenuOrderKey),
        Triple("pin", homeLibraryPinnedPlaylistToolbarOrderKey, homeLibraryPinnedPlaylistSortMenuOrderKey),
        Triple("rw", homeLibraryMonthlyPlaylistToolbarOrderKey, homeLibraryMonthlyPlaylistSortMenuOrderKey),
        Triple("yt", homeLibraryYTPlaylistToolbarOrderKey, homeLibraryYTPlaylistSortMenuOrderKey),
        Triple("dev", homeLibraryOnDeviceToolbarOrderKey, homeLibraryOnDeviceSortMenuOrderKey),
        Triple("history", homeLibraryHistoryToolbarOrderKey, homeLibraryHistorySortMenuOrderKey),
    ),
    allButtonIds = listOf(
        "sort", "position_lock", "search", "shuffle", "smart_shuffle", "play_next", "enqueue", "item_selector",
        "add_to_playlist", "sync", "import_menu", "export_dialog", "delete_playlists", "item_size"
    ),
    historyPositionLock = false,
)
