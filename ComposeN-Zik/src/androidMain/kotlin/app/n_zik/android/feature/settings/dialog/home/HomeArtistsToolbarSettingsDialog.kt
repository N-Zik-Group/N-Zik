package app.n_zik.android.feature.settings.dialog.home

import app.n_zik.android.R
import app.n_zik.android.data.settings.homeArtistsDislikedSortMenuOrderKey
import app.n_zik.android.data.settings.homeArtistsDislikedToolbarOrderKey
import app.n_zik.android.data.settings.homeArtistsFavoritesSortMenuOrderKey
import app.n_zik.android.data.settings.homeArtistsFavoritesToolbarOrderKey
import app.n_zik.android.data.settings.homeArtistsHistorySortMenuOrderKey
import app.n_zik.android.data.settings.homeArtistsHistoryToolbarOrderKey
import app.n_zik.android.data.settings.homeArtistsLibrarySortMenuOrderKey
import app.n_zik.android.data.settings.homeArtistsLibraryToolbarOrderKey
import app.n_zik.android.data.settings.homeArtistsOnDeviceSortMenuOrderKey
import app.n_zik.android.data.settings.homeArtistsOnDeviceToolbarOrderKey

/** Edits the artists toolbar independently for each library tab. */
object HomeArtistsToolbarSettingsDialog : HomeCollectionToolbarDialog(
    section = "art",
    sectionTitle = R.string.library_artists_title,
    syncLabelId = R.string.sync_channels,
    sortIds = { HomeArtistsSortSettingsDialog.menuIds(it) },
    toolbarTabs = listOf(
        Triple("lib", homeArtistsLibraryToolbarOrderKey, homeArtistsLibrarySortMenuOrderKey),
        Triple("favs", homeArtistsFavoritesToolbarOrderKey, homeArtistsFavoritesSortMenuOrderKey),
        Triple("disliked", homeArtistsDislikedToolbarOrderKey, homeArtistsDislikedSortMenuOrderKey),
        Triple("dev", homeArtistsOnDeviceToolbarOrderKey, homeArtistsOnDeviceSortMenuOrderKey),
        Triple("history", homeArtistsHistoryToolbarOrderKey, homeArtistsHistorySortMenuOrderKey),
    ),
)
