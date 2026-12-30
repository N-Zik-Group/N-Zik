package app.n_zik.android.playback.services.automotive.browse.handlers

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import kotlinx.coroutines.flow.first

import app.n_zik.android.R
import app.n_zik.android.core.device.PathUtils
import app.n_zik.android.core.formatting.durationToMillis
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.LibrarySongRow
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.metadata.hasExplicitPrefix
import app.n_zik.android.data.ondevice.getProfileLocalSongs
import app.n_zik.android.data.ondevice.groupByDeviceAvailability
import app.n_zik.android.data.ondevice.isDeviceLibraryEnabled
import app.n_zik.android.data.ondevice.scanDeviceLibrary
import app.n_zik.android.data.recommendations.eligibleTopSongs
import app.n_zik.android.data.settings.MaxTopPlaylistItemsCustomValueKey
import app.n_zik.android.data.settings.MaxTopPlaylistItemsKey
import app.n_zik.android.data.settings.Preference
import app.n_zik.android.data.settings.defaultFolderKey
import app.n_zik.android.data.settings.excludeDislikedSongsKey
import app.n_zik.android.data.settings.excludeSongsWithDurationLimitKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.homeSongsOrderKey
import app.n_zik.android.data.settings.options.DislikeMode
import app.n_zik.android.data.settings.options.DurationInMinutes
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.showCachedPlaylistKey
import app.n_zik.android.data.settings.showDownloadedPlaylistKey
import app.n_zik.android.data.settings.showFavoritesPlaylistKey
import app.n_zik.android.data.settings.showFoldersOnDeviceKey
import app.n_zik.android.data.settings.showHistoryPlaylistKey
import app.n_zik.android.data.settings.showMyTopPlaylistKey
import app.n_zik.android.data.settings.showOnDevicePlaylistKey
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.feature.history.components.sortHistoryByText
import app.n_zik.android.feature.home.screen.songs.historySongsFlow
import app.n_zik.android.feature.home.screen.songs.projectHomeLibrarySongs
import app.n_zik.android.feature.library.options.FilterBy
import app.n_zik.android.feature.library.options.HistorySortOrder
import app.n_zik.android.feature.library.options.MaxTopPlaylistItems
import app.n_zik.android.feature.library.options.SongSortBy
import app.n_zik.android.feature.settings.dialog.home.songsDefaultOrder
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.access.AutoAccessPolicy
import app.n_zik.android.playback.services.automotive.access.autoCached
import app.n_zik.android.playback.services.automotive.access.autoDownloads
import app.n_zik.android.playback.services.automotive.browse.collections.DislikedExclusion
import app.n_zik.android.playback.services.automotive.browse.playlist.isUnmatchedPlaylistImport
import app.n_zik.android.playback.services.automotive.mapping.AutoMediaItemMapper.browsableMediaItem
import app.n_zik.android.playback.services.automotive.mapping.AutoMediaItemMapper.drawableUri
import app.n_zik.android.playback.services.automotive.mapping.CancellableAutoMediaItemMapper
import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.playback.services.isLocal

class SongsBrowseHandler : BrowseHandler {
    override fun handles(parentId: String): Boolean = parentId == PlayerServiceModern.SONG ||
        parentId.startsWith("SONGS_")

    override suspend fun getChildren(
        parentId: String,
        context: Context,
        database: Database,
        downloadHelper: MyDownloadHelper,
        binder: PlayerServiceModern.Binder?,
    ): List<MediaItem> {
        val access = AutoAccessPolicy(context, database, downloadHelper, binder)
        if (parentId == PlayerServiceModern.SONG) {
            val excludedIds = DislikedExclusion.excludedSongIds(context, database)
            fun shown(id: String) = autoSongCategoryVisible(context, id)
            val categories = linkedMapOf(
                "all" to SongFolder(AutoSessionConstants.ID_SONGS_ALL, R.string.common_option_all, R.drawable.musical_notes),
                "favorites" to SongFolder(AutoSessionConstants.ID_SONGS_FAVORITES, R.string.library_favorites_title, R.drawable.heart, shown(AutoSessionConstants.ID_SONGS_FAVORITES)),
                "disliked" to SongFolder(AutoSessionConstants.ID_SONGS_DISLIKED, R.string.library_disliked_title, R.drawable.heart_dislike, shown(AutoSessionConstants.ID_SONGS_DISLIKED)),
                "cached" to SongFolder(AutoSessionConstants.ID_SONGS_CACHED, R.string.library_cached_title, R.drawable.server, shown(AutoSessionConstants.ID_SONGS_CACHED)),
                "downloaded" to SongFolder(AutoSessionConstants.ID_SONGS_DOWNLOADED, R.string.library_downloaded_title, R.drawable.downloaded, shown(AutoSessionConstants.ID_SONGS_DOWNLOADED)),
                "top" to SongFolder(AutoSessionConstants.ID_SONGS_TOP, R.string.playlist_top, R.drawable.trending, shown(AutoSessionConstants.ID_SONGS_TOP)),
                "history" to SongFolder(AutoSessionConstants.ID_SONGS_HISTORY, R.string.library_history_title, R.drawable.history, shown(AutoSessionConstants.ID_SONGS_HISTORY)),
                "on_device" to SongFolder(AutoSessionConstants.ID_SONGS_ONDEVICE, R.string.library_on_device_title, R.drawable.folder, shown(AutoSessionConstants.ID_SONGS_ONDEVICE)),
            )
            val folders = homeCategoryOrder(context, homeSongsOrderKey, songsDefaultOrder).mapNotNull { key ->
                val folder = categories[key]?.takeIf { it.visible } ?: return@mapNotNull null
                val count = countAutoFolder(folder.id) {
                    val songs = loadAutoHomeSongs(
                        context, database, downloadHelper, binder, folder.id, excludedIds, countOnly = true,
                    )
                    if (folder.id == AutoSessionConstants.ID_SONGS_ALL) songs.size else access.availableSongs(songs).size
                }
                browsableMediaItem(folder.id, context.getString(folder.label), count,
                    drawableUri(context, folder.icon), MediaMetadata.MEDIA_TYPE_PLAYLIST)
            }
            return folders
        }
        if (isAutoDeviceFolderParent(parentId)) {
            return deviceFolderChildren(parentId, context, database)
        }

        if (!autoSongCategoryVisible(context, autoOriginParent(parentId))) return emptyList()
        val songs = loadAutoHomeSongs(context, database, downloadHelper, binder, parentId)
        if (autoOriginParent(parentId) == parentId && autoOriginAvailable(parentId)) {
            return autoOriginFolders(context, parentId, access.availableSongs(songs), Song::isYoutubeSong)
        }
        if (songs.isEmpty()) return emptyList()
        val folders = if (parentId == AutoSessionConstants.ID_SONGS_ONDEVICE &&
            context.preferences.getBoolean(showFoldersOnDeviceKey, true)
        ) listOf(browsableMediaItem(AutoSessionConstants.ID_SONGS_DEVICE_FOLDERS,
            context.getString(R.string.settings_local_music_folders_label), null, drawableUri(context, R.drawable.folder),
            MediaMetadata.MEDIA_TYPE_FOLDER_MIXED))
        else emptyList()
        return listOf(AutoSessionConstants.shuffleItem(context, "${parentId}_SHUFFLE")) + folders +
            songs.map { CancellableAutoMediaItemMapper.mapSongToMediaItem(it, parentId, loadArtwork = it.isLocal) }
    }

    private suspend fun deviceFolderChildren(
        parentId: String,
        context: Context,
        database: Database,
    ): List<MediaItem> {
        val root = AutoSessionConstants.ID_SONGS_DEVICE_FOLDERS
        val (path, visible) = loadAutoDeviceFolder(context, database, parentId) ?: return emptyList()
        val folders = PathUtils.getAvailablePaths(visible.values, path).map { folder ->
            val id = "$root/${Uri.encode(PathUtils.childPath(path, folder))}"
            browsableMediaItem(id, folder, null, drawableUri(context, R.drawable.folder),
                MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
        }
        val rootLink = if (parentId == root && path.isNotEmpty()) listOf(browsableMediaItem(
            "$root/", context.getString(R.string.common_option_all), null, drawableUri(context, R.drawable.folder),
            MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
        )) else emptyList()
        val tracks = visible.filterValues { it == path }.keys.map {
            CancellableAutoMediaItemMapper.mapSongToMediaItem(it, parentId, loadArtwork = true)
        }
        val shuffle = if (tracks.isEmpty()) emptyList() else listOf(AutoSessionConstants.shuffleItem(
            context, AutoMediaIdContract.playlistShuffle("device-folder"),
        ))
        return shuffle + rootLink + folders + tracks
    }

    private data class SongFolder(val id: String, val label: Int, val icon: Int, val visible: Boolean = true)
}

internal fun isAutoFavoritesParent(parentId: String): Boolean =
    (autoOriginParent(parentId) == AutoSessionConstants.ID_SONGS_FAVORITES &&
        (parentId == AutoSessionConstants.ID_SONGS_FAVORITES || autoOriginSelection(parentId) != null)) ||
        parentId == "${PlayerServiceModern.PLAYLIST}/${AutoSessionConstants.ID_FAVORITES}"

internal fun isAutoDeviceFolderParent(parentId: String): Boolean =
    parentId.substringBefore('/') == AutoSessionConstants.ID_SONGS_DEVICE_FOLDERS

internal fun canBrowseAutoDeviceFolder(context: Context, parentId: String): Boolean =
    isAutoDeviceFolderParent(parentId) && '/' !in parentId.substringAfter('/', "") &&
        autoSongCategoryVisible(context, AutoSessionConstants.ID_SONGS_ONDEVICE) &&
        context.preferences.getBoolean(showFoldersOnDeviceKey, true)

internal suspend fun loadAutoDeviceFolder(
    context: Context,
    database: Database,
    parentId: String,
): Pair<String, Map<Song, String>>? {
    if (!canBrowseAutoDeviceFolder(context, parentId)) return null

    val excludedIds = DislikedExclusion.excludedSongIds(context, database)
    val parental = context.preferences.getBoolean(parentalControlEnabledKey, false)
    val visible = loadDeviceSongs(context, database).filterKeys {
        it.id !in excludedIds && (!parental || !it.title.hasExplicitPrefix())
    }
    val path = if (parentId == AutoSessionConstants.ID_SONGS_DEVICE_FOLDERS) PathUtils.resolveFolder(
        visible.values, null, context.preferences.getString(defaultFolderKey, "/").orEmpty(),
    ) else Uri.decode(parentId.substringAfter('/'))
    return path to visible
}

private fun autoSongCategoryVisible(context: Context, id: String): Boolean {
    val prefs = context.preferences
    return when (id) {
        AutoSessionConstants.ID_SONGS_ALL -> true
        AutoSessionConstants.ID_SONGS_FAVORITES -> prefs.getBoolean(showFavoritesPlaylistKey, true)
        AutoSessionConstants.ID_SONGS_DISLIKED -> prefs.getEnum(excludeDislikedSongsKey, DislikeMode.Enabled).isEnabled
        AutoSessionConstants.ID_SONGS_CACHED -> prefs.getBoolean(showCachedPlaylistKey, true)
        AutoSessionConstants.ID_SONGS_DOWNLOADED -> prefs.getBoolean(showDownloadedPlaylistKey, true)
        AutoSessionConstants.ID_SONGS_HISTORY -> prefs.getBoolean(showHistoryPlaylistKey, true)
        AutoSessionConstants.ID_SONGS_TOP -> prefs.getBoolean(showMyTopPlaylistKey, true)
        AutoSessionConstants.ID_SONGS_ONDEVICE -> context.isDeviceLibraryEnabled() && prefs.getBoolean(showOnDevicePlaylistKey, true)
        else -> false
    }
}

/** Library and download actions use playback exclusions even when the phone hides disliked rows. */
internal suspend fun loadAutoHomeSongs(
    context: Context,
    database: Database,
    downloadHelper: MyDownloadHelper,
    binder: PlayerServiceModern.Binder?,
    parentId: String,
    excludedIds: Set<String>? = null,
    queueAction: Boolean = false,
    countOnly: Boolean = false,
): List<Song> {
    val prefs = context.preferences
    val category = autoOriginParent(parentId)
    if (!autoSongCategoryVisible(context, category)) return emptyList()
    val explicitOrigin = autoOriginSelection(parentId)
    if (category != parentId && (explicitOrigin == null || !autoOriginAvailable(category))) return emptyList()
    // Counts and individual taps can supply exclusions. Other requests validate the route before reading them.
    val exclusions = excludedIds ?: DislikedExclusion.excludedSongIds(context, database)
    val sort = autoSongSort(context, prefs, category, explicitOrigin, countOnly)
    val downloadedIds = sort.downloadedIds(context, downloadHelper, binder)
    val useDeviceTracks = explicitOrigin != FilterBy.YoutubeLibrary && context.isDeviceLibraryEnabled() &&
        supportsDeviceTracks(category)
    val localIds = if (useDeviceTracks) context.scanDeviceLibrary().songIds else emptySet()
    val songs = sort.loadSongs(context, prefs, database, binder, downloadedIds, useDeviceTracks, localIds)
        ?: return emptyList()
    val source = explicitOrigin ?: FilterBy.All
    val parentalControl = prefs.getBoolean(parentalControlEnabledKey, false)
    val eligibleSongs = eligibleHomeSongs(songs, category, queueAction, exclusions, localIds, source, parentalControl)
    val filtered = if (category == AutoSessionConstants.ID_SONGS_TOP) {
        val count = prefs.getEnum(MaxTopPlaylistItemsKey, MaxTopPlaylistItems.`10`)
            .toInt(prefs.getInt(MaxTopPlaylistItemsCustomValueKey, 10))
        AutoAccessPolicy(context, database, downloadHelper, binder)
            .availableSongs(eligibleSongs)
            .eligibleTopSongs(count, prefs.getEnum(excludeSongsWithDurationLimitKey, DurationInMinutes.Disabled), parentalControl)
    } else eligibleSongs
    return if (countOnly) filtered else sort.orderedSongs(filtered, prefs, useDeviceTracks, localIds, downloadedIds)
}

private fun songSortKeys(category: String) = when (category) {
    AutoSessionConstants.ID_SONGS_FAVORITES -> Preference.HOME_SONGS_FAVORITES_SORT_BY to Preference.HOME_SONGS_FAVORITES_SORT_ORDER
    AutoSessionConstants.ID_SONGS_DISLIKED -> Preference.HOME_SONGS_DISLIKED_SORT_BY to Preference.HOME_SONGS_DISLIKED_SORT_ORDER
    AutoSessionConstants.ID_SONGS_CACHED -> Preference.HOME_SONGS_OFFLINE_SORT_BY to Preference.HOME_SONGS_OFFLINE_SORT_ORDER
    AutoSessionConstants.ID_SONGS_DOWNLOADED -> Preference.HOME_SONGS_DOWNLOADED_SORT_BY to Preference.HOME_SONGS_DOWNLOADED_SORT_ORDER
    AutoSessionConstants.ID_SONGS_HISTORY -> Preference.HOME_SONGS_HISTORY_SORT_BY to Preference.HOME_SONGS_HISTORY_SORT_ORDER
    AutoSessionConstants.ID_SONGS_TOP -> Preference.HOME_SONGS_TOP_SORT_BY to Preference.HOME_SONGS_TOP_SORT_ORDER
    else -> Preference.HOME_SONGS_SORT_BY to Preference.HOME_SONGS_SORT_ORDER
}

private fun supportsDeviceTracks(category: String): Boolean = when (category) {
    AutoSessionConstants.ID_SONGS_ALL, AutoSessionConstants.ID_SONGS_FAVORITES,
    AutoSessionConstants.ID_SONGS_DISLIKED, AutoSessionConstants.ID_SONGS_TOP,
    AutoSessionConstants.ID_SONGS_HISTORY -> true
    else -> false
}

private class AutoSongSort(
    val category: String,
    val sort: SongSortBy,
    val order: SortOrder,
    val historyFilter: Boolean,
    val groupByDevice: Boolean,
) {
    val byDownload = sort == SongSortBy.Downloaded
    val baseSort = if (byDownload || sort == SongSortBy.OnDevice) SongSortBy.Title else sort
    val baseOrder = if (groupByDevice || (byDownload && category != AutoSessionConstants.ID_SONGS_DOWNLOADED)) {
        SortOrder.Ascending
    } else order
}

private fun autoSongSort(
    context: Context,
    prefs: SharedPreferences,
    category: String,
    explicitOrigin: FilterBy?,
    countOnly: Boolean,
): AutoSongSort {
    // History and Top can depend on the ordering before eligibility and limits are applied.
    if (countOnly && category != AutoSessionConstants.ID_SONGS_HISTORY && category != AutoSessionConstants.ID_SONGS_TOP) {
        return AutoSongSort(category, SongSortBy.DateAdded, SortOrder.Ascending, historyFilter = false, groupByDevice = false)
    }
    val (sortKey, orderKey) = songSortKeys(category)
    val historyFilter = category == AutoSessionConstants.ID_SONGS_HISTORY &&
        (prefs.contains(sortKey.key) || prefs.contains(orderKey.key))
    val sort = prefs.getEnum(sortKey.key, sortKey.default)
    val order = prefs.getEnum(orderKey.key, orderKey.default)
    val groupByDevice = sort == SongSortBy.OnDevice && explicitOrigin != FilterBy.YoutubeLibrary &&
        context.isDeviceLibraryEnabled() && when (category) {
            AutoSessionConstants.ID_SONGS_ALL, AutoSessionConstants.ID_SONGS_FAVORITES,
            AutoSessionConstants.ID_SONGS_DISLIKED -> true
            else -> false
        }
    return AutoSongSort(category, sort, order, historyFilter, groupByDevice)
}

private suspend fun AutoSongSort.downloadedIds(
    context: Context,
    downloadHelper: MyDownloadHelper,
    binder: PlayerServiceModern.Binder?,
): Set<String> {
    if (!byDownload && category != AutoSessionConstants.ID_SONGS_DOWNLOADED) return emptySet()
    downloadHelper.getDownloadManager(context)
    return downloadHelper.autoDownloads(binder?.downloadCache ?: downloadHelper.boundDownloadCache()).keys
}

private suspend fun AutoSongSort.loadSongs(
    context: Context,
    prefs: SharedPreferences,
    database: Database,
    binder: PlayerServiceModern.Binder?,
    downloadedIds: Set<String>,
    useDeviceTracks: Boolean,
    localIds: Set<String>,
): List<Song>? = when (category) {
    AutoSessionConstants.ID_SONGS_ALL -> {
        val candidates = database.songTable.sortAll(baseSort, baseOrder, excludeHidden = !useDeviceTracks).first()
        projectHomeLibrarySongs(candidates, localIds, excludeHidden = true)
    }
    AutoSessionConstants.ID_SONGS_FAVORITES -> database.songTable.sortFavorites(baseSort, baseOrder).first()
    AutoSessionConstants.ID_SONGS_DISLIKED -> database.songTable.sortAll(
        baseSort, baseOrder, excludeHidden = !useDeviceTracks, dislikedOnly = true,
    ).first()
    AutoSessionConstants.ID_SONGS_CACHED -> database.songTable.cachedCandidates(baseSort, baseOrder)
        .first().filter { binder?.cache?.autoCached(it.id) == true }
    AutoSessionConstants.ID_SONGS_DOWNLOADED -> database.songTable.autoDownloadedSongs(downloadedIds, baseSort, baseOrder)
    AutoSessionConstants.ID_SONGS_TOP -> database.eventTable.findSongsMostPlayedBetween(
        from = prefs.getEnum(Preference.HOME_SONGS_TOP_PLAYLIST_PERIOD.key,
            Preference.HOME_SONGS_TOP_PLAYLIST_PERIOD.default).timeStampInMillis(),
    ).first()
    AutoSessionConstants.ID_SONGS_HISTORY -> if (historyFilter) {
        historySongsFlow(sort, order, downloadedIds).first()
    } else database.eventTable.findSongsLastPlayed().first()
    AutoSessionConstants.ID_SONGS_ONDEVICE -> loadDeviceSongs(context, database).keys.toList()
    else -> null
}

private const val DOWNLOAD_QUERY_LIMIT = 900

internal suspend fun SongTable.autoDownloadedSongs(
    ids: Set<String>,
    sort: SongSortBy,
    order: SortOrder,
): List<Song> {
    if (ids.isEmpty()) return emptyList()
    // These orders require aggregate, album or event joins from the library DAO.
    if (sort == SongSortBy.PlayCount || sort == SongSortBy.DatePlayed || sort == SongSortBy.AlbumName) {
        return sortAll(sort, order).first().filter { it.id in ids }
    }
    val rows = ids.chunked(DOWNLOAD_QUERY_LIMIT).flatMap { findLibraryRows(it) }
    val songs = if (ids.size <= DOWNLOAD_QUERY_LIMIT) rows.map(LibrarySongRow::song)
        else rows.sortedBy(LibrarySongRow::insertionOrder).map(LibrarySongRow::song)
    val sorted = when (sort) {
        SongSortBy.DateAdded -> songs
        SongSortBy.Artist -> songs.sortedBy(Song::cleanArtistsText)
        SongSortBy.DateLiked -> songs.sortedBy(Song::likedAt)
        SongSortBy.Duration -> songs.sortedBy { durationToMillis(it.durationText ?: "0:0") }
        SongSortBy.PlayTime -> songs.sortedBy(Song::totalPlayTimeMs)
        SongSortBy.RelativePlayTime -> songs.sortedBy(Song::relativePlayTime)
        SongSortBy.Custom -> songs.sortedWith(compareBy<Song> { it.position == -1 }.thenBy { it.position })
        else -> songs.sortedBy(Song::cleanTitle)
    }
    return if (order == SortOrder.Descending) sorted.asReversed() else sorted
}

private fun eligibleHomeSongs(
    songs: List<Song>,
    category: String,
    queueAction: Boolean,
    excludedIds: Set<String>,
    localIds: Set<String>,
    source: FilterBy,
    parentalControl: Boolean,
): List<Song> {
    val disliked = category == AutoSessionConstants.ID_SONGS_DISLIKED
    val usePlaybackExclusions = category == AutoSessionConstants.ID_SONGS_ONDEVICE ||
        (queueAction && (category == AutoSessionConstants.ID_SONGS_ALL ||
            category == AutoSessionConstants.ID_SONGS_DOWNLOADED))
    return songs.filter {
        val eligible = when {
            disliked -> it.likedAt == -1L
            usePlaybackExclusions -> it.id !in excludedIds
            else -> it.likedAt != -1L && it.id !in excludedIds
        }
        it.visibleFromSource(eligible, category, localIds, source, parentalControl)
    }
}

private fun Song.visibleFromSource(
    eligible: Boolean,
    category: String,
    localIds: Set<String>,
    source: FilterBy,
    parentalControl: Boolean,
): Boolean {
    val localAllowed = !isLocal || category == AutoSessionConstants.ID_SONGS_ONDEVICE || id in localIds
    return eligible && !isUnmatchedPlaylistImport() && localAllowed && source.matchesOrigin(isYoutubeSong) &&
        (!parentalControl || !title.hasExplicitPrefix())
}

private fun AutoSongSort.orderedSongs(
    filtered: List<Song>,
    prefs: SharedPreferences,
    useDeviceTracks: Boolean,
    localIds: Set<String>,
    downloadedIds: Set<String>,
): List<Song> {
    if (category == AutoSessionConstants.ID_SONGS_HISTORY) {
        return orderHistory(filtered, prefs, useDeviceTracks, localIds)
    }
    if (groupByDevice) return filtered.groupByDeviceAvailability(order) { it.id in localIds }
    if (!byDownload || category in setOf(AutoSessionConstants.ID_SONGS_ONDEVICE, AutoSessionConstants.ID_SONGS_DOWNLOADED)) {
        return filtered
    }
    return if (order == SortOrder.Ascending) filtered.sortedByDescending { it.id in downloadedIds }
        else filtered.sortedBy { it.id in downloadedIds }
}

private fun AutoSongSort.orderHistory(
    filtered: List<Song>,
    prefs: SharedPreferences,
    useDeviceTracks: Boolean,
    localIds: Set<String>,
): List<Song> {
    if (historyFilter) return if (sort == SongSortBy.OnDevice && useDeviceTracks) {
        filtered.groupByDeviceAvailability(order) { it.id in localIds }
    } else filtered
    val savedBy = prefs.getEnum(Preference.HISTORY_SORT_BY.key, Preference.HISTORY_SORT_BY.default)
    val historyBy = if (savedBy == HistorySortOrder.OnDevice && !useDeviceTracks) HistorySortOrder.DATE else savedBy
    val historyOrder = prefs.getEnum(Preference.HISTORY_SORT_ORDER.key, Preference.HISTORY_SORT_ORDER.default)
    return when (historyBy) {
        HistorySortOrder.DATE -> if (historyOrder == SortOrder.Descending) filtered else filtered.asReversed()
        HistorySortOrder.ALPHABETICAL -> filtered.sortHistoryByText(historyOrder, Song::cleanTitle)
        HistorySortOrder.ARTIST -> filtered.sortHistoryByText(historyOrder, Song::cleanArtistsText)
        HistorySortOrder.OnDevice -> filtered.groupByDeviceAvailability(historyOrder) { it.id in localIds }
    }
}

private suspend fun loadDeviceSongs(context: Context, database: Database): Map<Song, String> {
    val prefs = context.preferences
    val sort = Preference.HOME_ON_DEVICE_SONGS_SORT_BY
    val order = Preference.HOME_ON_DEVICE_SONGS_SORT_ORDER
    val storedById = database.songTable.allOnDevice().first().associateBy(Song::id)
    return context.getProfileLocalSongs(prefs.getEnum(sort.key, sort.default),
        prefs.getEnum(order.key, order.default)).first().mapKeys { (song, _) -> storedById[song.id] ?: song }
}
