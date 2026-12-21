package app.n_zik.android.playback.services.automotive.browse.handlers

import app.n_zik.android.components.dialog.settings.home.buildSectionDefs
import app.n_zik.android.components.ui.screens.home.library.YOUTUBE_LIBRARY_FILTER_KEY
import app.n_zik.android.components.ui.screens.home.shortcuts.HOME_SHORTCUTS_KEY
import app.n_zik.android.core.ondevice.DEVICE_LIBRARY_ENABLED_KEY
import app.n_zik.android.core.rewind.RewindPlaylists
import app.n_zik.android.core.settings.DataStoreUtils
import app.n_zik.android.core.settings.MaxTopPlaylistItemsCustomValueKey
import app.n_zik.android.core.settings.MaxTopPlaylistItemsKey
import app.n_zik.android.core.settings.Preference
import app.n_zik.android.core.settings.defaultFolderKey
import app.n_zik.android.core.settings.enableQuickPicksPageKey
import app.n_zik.android.core.settings.enableYouTubeLoginKey
import app.n_zik.android.core.settings.enableYouTubeSyncKey
import app.n_zik.android.core.settings.excludeDislikedAlbumsKey
import app.n_zik.android.core.settings.excludeDislikedArtistsKey
import app.n_zik.android.core.settings.excludeDislikedSongsKey
import app.n_zik.android.core.settings.excludeSongsWithDurationLimitKey
import app.n_zik.android.core.settings.filterByKey
import app.n_zik.android.core.settings.homeAlbumsOrderKey
import app.n_zik.android.core.settings.homeArtistsOrderKey
import app.n_zik.android.core.settings.homePlaylistsOrderKey
import app.n_zik.android.core.settings.homeSongsOrderKey
import app.n_zik.android.core.settings.homeTabsOrderKey
import app.n_zik.android.core.settings.parentalControlEnabledKey
import app.n_zik.android.core.settings.pauseListenHistoryKey
import app.n_zik.android.core.settings.playEventsTypeKey
import app.n_zik.android.core.settings.quickPicksSectionOrderKey
import app.n_zik.android.core.settings.selectedCountryCodeKey
import app.n_zik.android.core.settings.showCachedPlaylistKey
import app.n_zik.android.core.settings.showDownloadedPlaylistKey
import app.n_zik.android.core.settings.showFavoritesAlbumKey
import app.n_zik.android.core.settings.showFavoritesArtistKey
import app.n_zik.android.core.settings.showFavoritesPlaylistKey
import app.n_zik.android.core.settings.showFoldersOnDeviceKey
import app.n_zik.android.core.settings.showHistoryAlbumsKey
import app.n_zik.android.core.settings.showHistoryArtistsKey
import app.n_zik.android.core.settings.showHistoryPlaylistKey
import app.n_zik.android.core.settings.showHistoryPlaylistsKey
import app.n_zik.android.core.settings.showMonthlyPlaylistsKey
import app.n_zik.android.core.settings.showMyTopPlaylistKey
import app.n_zik.android.core.settings.showOnDeviceAlbumsKey
import app.n_zik.android.core.settings.showOnDeviceArtistsKey
import app.n_zik.android.core.settings.showOnDevicePlaylistKey
import app.n_zik.android.core.settings.showOnDevicePlaylistsKey
import app.n_zik.android.core.settings.showPinnedPlaylistsKey
import app.n_zik.android.core.settings.showYtPlaylistsKey
import app.n_zik.android.core.settings.useLoginForBrowseKey
import app.n_zik.android.core.settings.ytCookieExpiredKey
import app.n_zik.android.core.settings.ytCookieKey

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
