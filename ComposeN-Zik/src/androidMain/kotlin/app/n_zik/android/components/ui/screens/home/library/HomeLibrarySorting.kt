package app.n_zik.android.components.ui.screens.home.library

import androidx.compose.runtime.Composable
import app.n_zik.android.components.dialog.settings.home.HomeLibrarySortSettingsDialog
import app.n_zik.android.components.menu.sort.Sort
import app.n_zik.android.enums.library.PlaylistSortBy
import app.n_zik.android.enums.library.PlaylistsType
import app.n_zik.android.core.settings.Preference.HOME_LIBRARY_HISTORY_SORT_BY
import app.n_zik.android.core.settings.Preference.HOME_LIBRARY_HISTORY_SORT_ORDER
import app.n_zik.android.core.settings.Preference.HOME_LIBRARY_MONTHLY_PLAYLIST_SORT_BY
import app.n_zik.android.core.settings.Preference.HOME_LIBRARY_MONTHLY_PLAYLIST_SORT_ORDER
import app.n_zik.android.core.settings.Preference.HOME_LIBRARY_PINNED_PLAYLIST_SORT_BY
import app.n_zik.android.core.settings.Preference.HOME_LIBRARY_PINNED_PLAYLIST_SORT_ORDER
import app.n_zik.android.core.settings.Preference.HOME_LIBRARY_PLAYLIST_SORT_BY
import app.n_zik.android.core.settings.Preference.HOME_LIBRARY_PLAYLIST_SORT_ORDER
import app.n_zik.android.core.settings.Preference.HOME_LIBRARY_YT_PLAYLIST_SORT_BY
import app.n_zik.android.core.settings.Preference.HOME_LIBRARY_YT_PLAYLIST_SORT_ORDER
import app.n_zik.android.core.settings.Preference.HOME_ON_DEVICE_PLAYLISTS_SORT_BY
import app.n_zik.android.core.settings.Preference.HOME_ON_DEVICE_PLAYLISTS_SORT_ORDER
import app.n_zik.android.core.settings.homeLibraryHistorySortMenuOrderKey
import app.n_zik.android.core.settings.homeLibraryMonthlyPlaylistSortMenuOrderKey
import app.n_zik.android.core.settings.homeLibraryOnDeviceSortMenuOrderKey
import app.n_zik.android.core.settings.homeLibraryPinnedPlaylistSortMenuOrderKey
import app.n_zik.android.core.settings.homeLibraryPlaylistSortMenuOrderKey
import app.n_zik.android.core.settings.homeLibraryYTPlaylistSortMenuOrderKey

@Composable
internal fun rememberHomeLibrarySort(
    playlistType: PlaylistsType,
    deviceLibraryAvailable: Boolean,
): Sort<PlaylistSortBy> {
    val sort = when (playlistType) {
        PlaylistsType.History -> Sort(
            HOME_LIBRARY_HISTORY_SORT_BY, HOME_LIBRARY_HISTORY_SORT_ORDER,
            homeLibraryHistorySortMenuOrderKey, "lib_history",
            optionIds = HomeLibrarySortSettingsDialog.menuIds(homeLibraryHistorySortMenuOrderKey),
        )
        PlaylistsType.OnDevice -> Sort(
            HOME_ON_DEVICE_PLAYLISTS_SORT_BY, HOME_ON_DEVICE_PLAYLISTS_SORT_ORDER,
            homeLibraryOnDeviceSortMenuOrderKey, "lib_dev",
            optionIds = HomeLibrarySortSettingsDialog.menuIds(homeLibraryOnDeviceSortMenuOrderKey),
        )
        PlaylistsType.Playlist -> Sort(
            HOME_LIBRARY_PLAYLIST_SORT_BY, HOME_LIBRARY_PLAYLIST_SORT_ORDER,
            homeLibraryPlaylistSortMenuOrderKey, "lib_pl",
            optionIds = HomeLibrarySortSettingsDialog.menuIds(homeLibraryPlaylistSortMenuOrderKey),
        )
        PlaylistsType.YTPlaylist -> Sort(
            HOME_LIBRARY_YT_PLAYLIST_SORT_BY, HOME_LIBRARY_YT_PLAYLIST_SORT_ORDER,
            homeLibraryYTPlaylistSortMenuOrderKey, "lib_yt",
            optionIds = HomeLibrarySortSettingsDialog.menuIds(homeLibraryYTPlaylistSortMenuOrderKey),
        )

        PlaylistsType.PinnedPlaylist -> Sort(
            HOME_LIBRARY_PINNED_PLAYLIST_SORT_BY, HOME_LIBRARY_PINNED_PLAYLIST_SORT_ORDER,
            homeLibraryPinnedPlaylistSortMenuOrderKey, "lib_pin",
            optionIds = HomeLibrarySortSettingsDialog.menuIds(homeLibraryPinnedPlaylistSortMenuOrderKey),
        )
        PlaylistsType.MonthlyPlaylist -> Sort(
            HOME_LIBRARY_MONTHLY_PLAYLIST_SORT_BY, HOME_LIBRARY_MONTHLY_PLAYLIST_SORT_ORDER,
            homeLibraryMonthlyPlaylistSortMenuOrderKey, "lib_rw",
            optionIds = HomeLibrarySortSettingsDialog.menuIds(homeLibraryMonthlyPlaylistSortMenuOrderKey),
        )
    }
    sort.onDeviceCriterionAvailable = deviceLibraryAvailable &&
        playlistType in setOf(PlaylistsType.Playlist, PlaylistsType.PinnedPlaylist, PlaylistsType.History)
    return sort
}
