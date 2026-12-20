package app.n_zik.android.playback.services.automotive.browse.handlers

import app.n_zik.android.components.dialog.settings.home.buildSectionDefs
import app.n_zik.android.components.ui.screens.home.library.YOUTUBE_LIBRARY_FILTER_KEY
import app.n_zik.android.components.ui.screens.home.shortcuts.HOME_SHORTCUTS_KEY
import app.n_zik.android.core.ondevice.DEVICE_LIBRARY_ENABLED_KEY
import app.n_zik.android.core.rewind.RewindPlaylists
import app.n_zik.android.utils.DataStoreUtils
import app.n_zik.android.utils.MaxTopPlaylistItemsCustomValueKey
import app.n_zik.android.utils.MaxTopPlaylistItemsKey
import app.n_zik.android.utils.Preference
import app.n_zik.android.utils.defaultFolderKey
import app.n_zik.android.utils.enableQuickPicksPageKey
import app.n_zik.android.utils.enableYouTubeLoginKey
import app.n_zik.android.utils.enableYouTubeSyncKey
import app.n_zik.android.utils.excludeDislikedAlbumsKey
import app.n_zik.android.utils.excludeDislikedArtistsKey
import app.n_zik.android.utils.excludeDislikedSongsKey
import app.n_zik.android.utils.excludeSongsWithDurationLimitKey
import app.n_zik.android.utils.filterByKey
import app.n_zik.android.utils.homeAlbumsOrderKey
import app.n_zik.android.utils.homeArtistsOrderKey
import app.n_zik.android.utils.homePlaylistsOrderKey
import app.n_zik.android.utils.homeSongsOrderKey
import app.n_zik.android.utils.homeTabsOrderKey
import app.n_zik.android.utils.parentalControlEnabledKey
import app.n_zik.android.utils.pauseListenHistoryKey
import app.n_zik.android.utils.playEventsTypeKey
import app.n_zik.android.utils.quickPicksSectionOrderKey
import app.n_zik.android.utils.selectedCountryCodeKey
import app.n_zik.android.utils.showCachedPlaylistKey
import app.n_zik.android.utils.showDownloadedPlaylistKey
import app.n_zik.android.utils.showFavoritesAlbumKey
import app.n_zik.android.utils.showFavoritesArtistKey
import app.n_zik.android.utils.showFavoritesPlaylistKey
import app.n_zik.android.utils.showFoldersOnDeviceKey
import app.n_zik.android.utils.showHistoryAlbumsKey
import app.n_zik.android.utils.showHistoryArtistsKey
import app.n_zik.android.utils.showHistoryPlaylistKey
import app.n_zik.android.utils.showHistoryPlaylistsKey
import app.n_zik.android.utils.showMonthlyPlaylistsKey
import app.n_zik.android.utils.showMyTopPlaylistKey
import app.n_zik.android.utils.showOnDeviceAlbumsKey
import app.n_zik.android.utils.showOnDeviceArtistsKey
import app.n_zik.android.utils.showOnDevicePlaylistKey
import app.n_zik.android.utils.showOnDevicePlaylistsKey
import app.n_zik.android.utils.showPinnedPlaylistsKey
import app.n_zik.android.utils.showYtPlaylistsKey
import app.n_zik.android.utils.useLoginForBrowseKey
import app.n_zik.android.utils.ytCookieExpiredKey
import app.n_zik.android.utils.ytCookieKey

private val homeBrowsePreferenceKeys = setOf(
    showHistoryAlbumsKey, showHistoryArtistsKey, showHistoryPlaylistsKey,
    quickPicksSectionOrderKey, pauseListenHistoryKey, showHistoryPlaylistKey, selectedCountryCodeKey,
    HOME_SHORTCUTS_KEY,
    homeTabsOrderKey, enableQuickPicksPageKey, homeSongsOrderKey, homeArtistsOrderKey,
    homeAlbumsOrderKey, homePlaylistsOrderKey, filterByKey, YOUTUBE_LIBRARY_FILTER_KEY,
    useLoginForBrowseKey, ytCookieExpiredKey,
    RewindPlaylists.REWIND_PLAYLISTS_FILTER_KEY, DEVICE_LIBRARY_ENABLED_KEY, parentalControlEnabledKey,
    showFavoritesPlaylistKey, showCachedPlaylistKey, showDownloadedPlaylistKey, showMyTopPlaylistKey,
    showOnDevicePlaylistKey, showFavoritesArtistKey, showOnDeviceArtistsKey, showFavoritesAlbumKey,
    showOnDeviceAlbumsKey, showPinnedPlaylistsKey, showMonthlyPlaylistsKey, showYtPlaylistsKey,
    showOnDevicePlaylistsKey, excludeDislikedSongsKey, excludeDislikedArtistsKey, excludeDislikedAlbumsKey,
    Preference.HOME_SONGS_TOP_PLAYLIST_PERIOD.key, MaxTopPlaylistItemsKey, MaxTopPlaylistItemsCustomValueKey,
    Preference.HISTORY_SORT_BY.key, Preference.HISTORY_SORT_ORDER.key, playEventsTypeKey, "LocalRecommandationsNumber",
    excludeSongsWithDurationLimitKey, showFoldersOnDeviceKey, defaultFolderKey,
    "hometab_songs_enabled", "hometab_artists_enabled", "hometab_albums_enabled", "hometab_playlists_enabled",
) + buildSectionDefs().values.map { it.preferenceKey }

private val homeSortKey = Regex("Home[A-Za-z]+Sort(?:By|Order)|PlaylistSongsSort(?:By|Order)_-?[0-9]+")

internal fun isAutoHomeBrowsePreference(key: String?): Boolean =
    key == null || key in homeBrowsePreferenceKeys || homeSortKey.matches(key)

internal fun isAutoEncryptedHomeBrowsePreference(key: String?): Boolean = when (key) {
    null, enableYouTubeLoginKey, enableYouTubeSyncKey, ytCookieKey -> true
    else -> false
}

internal fun isAutoRewindPreference(key: String?): Boolean = when (key) {
    null, DataStoreUtils.KEY_REWIND_ENABLED, DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_ENABLED,
    DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_ENABLED -> true
    else -> false
}
