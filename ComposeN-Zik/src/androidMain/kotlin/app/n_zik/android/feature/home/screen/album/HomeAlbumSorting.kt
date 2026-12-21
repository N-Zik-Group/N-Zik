@file:Suppress("OPT_IN_USAGE", "OPT_IN_USAGE_ERROR")
package app.n_zik.android.feature.home.screen.album

import androidx.compose.runtime.Composable
import app.n_zik.android.feature.settings.dialog.home.HomeAlbumsSortSettingsDialog
import app.n_zik.android.design.menu.sort.Sort
import app.n_zik.android.feature.library.options.AlbumSortBy
import app.n_zik.android.feature.library.options.AlbumsType
import app.n_zik.android.data.settings.Preference.HOME_ALBUMS_DISLIKED_SORT_BY
import app.n_zik.android.data.settings.Preference.HOME_ALBUMS_DISLIKED_SORT_ORDER
import app.n_zik.android.data.settings.Preference.HOME_ALBUMS_FAVORITES_SORT_BY
import app.n_zik.android.data.settings.Preference.HOME_ALBUMS_FAVORITES_SORT_ORDER
import app.n_zik.android.data.settings.Preference.HOME_ALBUMS_HISTORY_SORT_BY
import app.n_zik.android.data.settings.Preference.HOME_ALBUMS_HISTORY_SORT_ORDER
import app.n_zik.android.data.settings.Preference.HOME_ALBUMS_LIBRARY_SORT_BY
import app.n_zik.android.data.settings.Preference.HOME_ALBUMS_LIBRARY_SORT_ORDER
import app.n_zik.android.data.settings.Preference.HOME_ON_DEVICE_ALBUMS_SORT_BY
import app.n_zik.android.data.settings.Preference.HOME_ON_DEVICE_ALBUMS_SORT_ORDER
import app.n_zik.android.data.settings.homeAlbumsDislikedSortMenuOrderKey
import app.n_zik.android.data.settings.homeAlbumsFavoritesSortMenuOrderKey
import app.n_zik.android.data.settings.homeAlbumsHistorySortMenuOrderKey
import app.n_zik.android.data.settings.homeAlbumsLibrarySortMenuOrderKey
import app.n_zik.android.data.settings.homeAlbumsOnDeviceSortMenuOrderKey

@Composable
internal fun homeAlbumSort(albumType: AlbumsType): Sort<AlbumSortBy> {
    val sortOptionId: (AlbumSortBy) -> String = { option ->
        // The existing menu preferences use AlbumName outside the on-device view.
        if (albumType != AlbumsType.OnDevice && option == AlbumSortBy.Title) "AlbumName" else option.name
    }
    return when (albumType) {
        AlbumsType.Favorites -> Sort(
            HOME_ALBUMS_FAVORITES_SORT_BY, HOME_ALBUMS_FAVORITES_SORT_ORDER,
            homeAlbumsFavoritesSortMenuOrderKey, "alb_fav",
            optionIds = HomeAlbumsSortSettingsDialog.menuIds(homeAlbumsFavoritesSortMenuOrderKey),
            optionId = sortOptionId,
        )
        AlbumsType.OnDevice -> Sort(
            HOME_ON_DEVICE_ALBUMS_SORT_BY, HOME_ON_DEVICE_ALBUMS_SORT_ORDER,
            homeAlbumsOnDeviceSortMenuOrderKey, "alb_dev",
            optionIds = HomeAlbumsSortSettingsDialog.menuIds(homeAlbumsOnDeviceSortMenuOrderKey),
            optionId = sortOptionId,
        )
        AlbumsType.Library -> Sort(
            HOME_ALBUMS_LIBRARY_SORT_BY, HOME_ALBUMS_LIBRARY_SORT_ORDER,
            homeAlbumsLibrarySortMenuOrderKey, "alb_lib",
            optionIds = HomeAlbumsSortSettingsDialog.menuIds(homeAlbumsLibrarySortMenuOrderKey),
            optionId = sortOptionId,
        )
        AlbumsType.Disliked -> Sort(
            HOME_ALBUMS_DISLIKED_SORT_BY, HOME_ALBUMS_DISLIKED_SORT_ORDER,
            homeAlbumsDislikedSortMenuOrderKey, "alb_dis",
            optionIds = HomeAlbumsSortSettingsDialog.menuIds(homeAlbumsDislikedSortMenuOrderKey),
            optionId = sortOptionId,
        )
        AlbumsType.History -> Sort(
            HOME_ALBUMS_HISTORY_SORT_BY, HOME_ALBUMS_HISTORY_SORT_ORDER,
            homeAlbumsHistorySortMenuOrderKey, "alb_hist",
            optionIds = HomeAlbumsSortSettingsDialog.menuIds(homeAlbumsHistorySortMenuOrderKey),
            optionId = sortOptionId,
        )
    }
}
