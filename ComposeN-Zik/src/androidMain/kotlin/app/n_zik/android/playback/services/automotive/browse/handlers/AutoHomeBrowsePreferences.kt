package app.n_zik.android.playback.services.automotive.browse.handlers

import app.n_zik.android.feature.settings.dialog.home.buildSectionDefs
import app.n_zik.android.feature.home.screen.library.YOUTUBE_LIBRARY_FILTER_KEY
import app.n_zik.android.components.ui.screens.home.shortcuts.HOME_SHORTCUTS_KEY
import app.n_zik.android.data.ondevice.DEVICE_LIBRARY_ENABLED_KEY
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.data.settings.MaxTopPlaylistItemsCustomValueKey
import app.n_zik.android.data.settings.MaxTopPlaylistItemsKey
import app.n_zik.android.data.settings.Preference
import app.n_zik.android.data.settings.defaultFolderKey
import app.n_zik.android.data.settings.enableQuickPicksPageKey
import app.n_zik.android.data.settings.enableYouTubeLoginKey
import app.n_zik.android.data.settings.enableYouTubeSyncKey
import app.n_zik.android.data.settings.excludeDislikedAlbumsKey
import app.n_zik.android.data.settings.excludeDislikedArtistsKey
import app.n_zik.android.data.settings.excludeDislikedSongsKey
import app.n_zik.android.data.settings.excludeSongsWithDurationLimitKey
import app.n_zik.android.data.settings.filterByKey
import app.n_zik.android.data.settings.homeAlbumsOrderKey
import app.n_zik.android.data.settings.homeArtistsOrderKey
import app.n_zik.android.data.settings.homePlaylistsOrderKey
import app.n_zik.android.data.settings.homeSongsOrderKey
import app.n_zik.android.data.settings.homeTabsOrderKey
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.pauseListenHistoryKey
import app.n_zik.android.data.settings.playEventsTypeKey
import app.n_zik.android.data.settings.quickPicksSectionOrderKey
import app.n_zik.android.data.settings.selectedCountryCodeKey
import app.n_zik.android.data.settings.showCachedPlaylistKey
import app.n_zik.android.data.settings.showDownloadedPlaylistKey
import app.n_zik.android.data.settings.showFavoritesAlbumKey
import app.n_zik.android.data.settings.showFavoritesArtistKey
import app.n_zik.android.data.settings.showFavoritesPlaylistKey
import app.n_zik.android.data.settings.showFoldersOnDeviceKey
import app.n_zik.android.data.settings.showHistoryAlbumsKey
import app.n_zik.android.data.settings.showHistoryArtistsKey
import app.n_zik.android.data.settings.showHistoryPlaylistKey
import app.n_zik.android.data.settings.showHistoryPlaylistsKey
import app.n_zik.android.data.settings.showMonthlyPlaylistsKey
import app.n_zik.android.data.settings.showMyTopPlaylistKey
import app.n_zik.android.data.settings.showOnDeviceAlbumsKey
import app.n_zik.android.data.settings.showOnDeviceArtistsKey
import app.n_zik.android.data.settings.showOnDevicePlaylistKey
import app.n_zik.android.data.settings.showOnDevicePlaylistsKey
import app.n_zik.android.data.settings.showPinnedPlaylistsKey
import app.n_zik.android.data.settings.showYtPlaylistsKey
import app.n_zik.android.data.settings.useLoginForBrowseKey
import app.n_zik.android.data.settings.ytCookieExpiredKey
import app.n_zik.android.data.settings.ytCookieKey
import app.n_zik.android.data.settings.options.LOCAL_RECOMMENDATIONS_NUMBER_KEY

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
    Preference.HISTORY_SORT_BY.key, Preference.HISTORY_SORT_ORDER.key, playEventsTypeKey, LOCAL_RECOMMENDATIONS_NUMBER_KEY,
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
