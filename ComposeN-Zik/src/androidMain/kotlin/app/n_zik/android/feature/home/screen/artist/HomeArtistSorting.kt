@file:Suppress("OPT_IN_USAGE", "OPT_IN_USAGE_ERROR")
package app.n_zik.android.feature.home.screen.artist

import androidx.compose.runtime.Composable
import app.n_zik.android.feature.settings.dialog.home.HomeArtistsSortSettingsDialog
import app.n_zik.android.design.menu.sort.Sort
import app.n_zik.android.feature.library.options.ArtistsType
import app.n_zik.android.data.settings.Preference.HOME_ARTISTS_DISLIKED_SORT_BY
import app.n_zik.android.data.settings.Preference.HOME_ARTISTS_DISLIKED_SORT_ORDER
import app.n_zik.android.data.settings.Preference.HOME_ARTISTS_FAVORITES_SORT_BY
import app.n_zik.android.data.settings.Preference.HOME_ARTISTS_FAVORITES_SORT_ORDER
import app.n_zik.android.data.settings.Preference.HOME_ARTISTS_HISTORY_SORT_BY
import app.n_zik.android.data.settings.Preference.HOME_ARTISTS_HISTORY_SORT_ORDER
import app.n_zik.android.data.settings.Preference.HOME_ARTISTS_LIBRARY_SORT_BY
import app.n_zik.android.data.settings.Preference.HOME_ARTISTS_LIBRARY_SORT_ORDER
import app.n_zik.android.data.settings.Preference.HOME_ON_DEVICE_ARTISTS_SORT_BY
import app.n_zik.android.data.settings.Preference.HOME_ON_DEVICE_ARTISTS_SORT_ORDER
import app.n_zik.android.data.settings.homeArtistsDislikedSortMenuOrderKey
import app.n_zik.android.data.settings.homeArtistsFavoritesSortMenuOrderKey
import app.n_zik.android.data.settings.homeArtistsHistorySortMenuOrderKey
import app.n_zik.android.data.settings.homeArtistsLibrarySortMenuOrderKey
import app.n_zik.android.data.settings.homeArtistsOnDeviceSortMenuOrderKey

@Composable
internal fun homeArtistSort(artistType: ArtistsType) = when (artistType) {
    ArtistsType.Favorites -> Sort(
        HOME_ARTISTS_FAVORITES_SORT_BY, HOME_ARTISTS_FAVORITES_SORT_ORDER,
        homeArtistsFavoritesSortMenuOrderKey, "art_fav",
        optionIds = HomeArtistsSortSettingsDialog.menuIds(homeArtistsFavoritesSortMenuOrderKey),
    )
    ArtistsType.OnDevice -> Sort(
        HOME_ON_DEVICE_ARTISTS_SORT_BY, HOME_ON_DEVICE_ARTISTS_SORT_ORDER,
        homeArtistsOnDeviceSortMenuOrderKey, "art_dev",
        optionIds = HomeArtistsSortSettingsDialog.menuIds(homeArtistsOnDeviceSortMenuOrderKey),
    )
    ArtistsType.Library -> Sort(
        HOME_ARTISTS_LIBRARY_SORT_BY, HOME_ARTISTS_LIBRARY_SORT_ORDER,
        homeArtistsLibrarySortMenuOrderKey, "art_lib",
        optionIds = HomeArtistsSortSettingsDialog.menuIds(homeArtistsLibrarySortMenuOrderKey),
    )
    ArtistsType.Disliked -> Sort(
        HOME_ARTISTS_DISLIKED_SORT_BY, HOME_ARTISTS_DISLIKED_SORT_ORDER,
        homeArtistsDislikedSortMenuOrderKey, "art_dis",
        optionIds = HomeArtistsSortSettingsDialog.menuIds(homeArtistsDislikedSortMenuOrderKey),
    )
    ArtistsType.History -> Sort(
        HOME_ARTISTS_HISTORY_SORT_BY, HOME_ARTISTS_HISTORY_SORT_ORDER,
        homeArtistsHistorySortMenuOrderKey, "art_hist",
        optionIds = HomeArtistsSortSettingsDialog.menuIds(homeArtistsHistorySortMenuOrderKey),
    )
}
