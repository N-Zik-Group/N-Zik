package app.n_zik.android.feature.settings.dialog.home

import app.n_zik.android.R
import app.n_zik.android.data.settings.homeAlbumsDislikedSortMenuOrderKey
import app.n_zik.android.data.settings.homeAlbumsDislikedToolbarOrderKey
import app.n_zik.android.data.settings.homeAlbumsFavoritesSortMenuOrderKey
import app.n_zik.android.data.settings.homeAlbumsFavoritesToolbarOrderKey
import app.n_zik.android.data.settings.homeAlbumsHistorySortMenuOrderKey
import app.n_zik.android.data.settings.homeAlbumsHistoryToolbarOrderKey
import app.n_zik.android.data.settings.homeAlbumsLibrarySortMenuOrderKey
import app.n_zik.android.data.settings.homeAlbumsLibraryToolbarOrderKey
import app.n_zik.android.data.settings.homeAlbumsOnDeviceSortMenuOrderKey
import app.n_zik.android.data.settings.homeAlbumsOnDeviceToolbarOrderKey

/** Edits the albums toolbar independently for each library tab. */
object HomeAlbumsToolbarSettingsDialog : HomeCollectionToolbarDialog(
    section = "alb",
    sectionTitle = R.string.library_albums_title,
    syncLabelId = R.string.sync_albums,
    sortIds = { HomeAlbumsSortSettingsDialog.menuIds(it) },
    toolbarTabs = listOf(
        Triple("lib", homeAlbumsLibraryToolbarOrderKey, homeAlbumsLibrarySortMenuOrderKey),
        Triple("favs", homeAlbumsFavoritesToolbarOrderKey, homeAlbumsFavoritesSortMenuOrderKey),
        Triple("disliked", homeAlbumsDislikedToolbarOrderKey, homeAlbumsDislikedSortMenuOrderKey),
        Triple("dev", homeAlbumsOnDeviceToolbarOrderKey, homeAlbumsOnDeviceSortMenuOrderKey),
        Triple("history", homeAlbumsHistoryToolbarOrderKey, homeAlbumsHistorySortMenuOrderKey),
    ),
)
