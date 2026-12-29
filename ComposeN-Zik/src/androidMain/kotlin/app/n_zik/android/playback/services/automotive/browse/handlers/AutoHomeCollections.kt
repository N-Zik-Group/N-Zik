package app.n_zik.android.playback.services.automotive.browse.handlers

import android.content.Context
import android.content.SharedPreferences
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import timber.log.Timber

import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.queries.sortDisliked
import app.n_zik.android.data.database.queries.sortHistory
import app.n_zik.android.data.ondevice.groupByDeviceAvailability
import app.n_zik.android.data.ondevice.isDeviceAlbumId
import app.n_zik.android.data.ondevice.isDeviceArtistId
import app.n_zik.android.data.ondevice.isDeviceLibraryEnabled
import app.n_zik.android.data.ondevice.scanDeviceLibrary
import app.n_zik.android.data.settings.Preference
import app.n_zik.android.data.settings.excludeDislikedAlbumsKey
import app.n_zik.android.data.settings.excludeDislikedArtistsKey
import app.n_zik.android.data.settings.filterByKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.options.DislikeMode
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.showFavoritesAlbumKey
import app.n_zik.android.data.settings.showFavoritesArtistKey
import app.n_zik.android.data.settings.showHistoryAlbumsKey
import app.n_zik.android.data.settings.showHistoryArtistsKey
import app.n_zik.android.data.sync.isYouTubeSyncEnabled
import app.n_zik.android.data.youtube.provenance.YouTubeArtistProvenance
import app.n_zik.android.design.menu.libraryOriginFilters
import app.n_zik.android.design.menu.originIconRes
import app.n_zik.android.design.menu.originLabelRes
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.feature.library.options.AlbumSortBy
import app.n_zik.android.feature.library.options.ArtistSortBy
import app.n_zik.android.feature.library.options.FilterBy
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.playback.services.automotive.mapping.AutoMediaItemMapper
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants

private const val ORIGIN_SEPARATOR = "_ORIGIN_"

internal fun autoOriginParent(category: String): String = category.substringBefore(ORIGIN_SEPARATOR)

internal fun autoOriginSelection(category: String): FilterBy? {
    val value = category.substringAfter(ORIGIN_SEPARATOR, "")
    return libraryOriginFilters.firstOrNull { it.name == value }
}

internal fun autoOriginAvailable(category: String): Boolean = when (autoOriginParent(category)) {
    AutoSessionConstants.ID_ALBUMS_LIBRARY,
    AutoSessionConstants.ID_ALBUMS_HISTORY,
    AutoSessionConstants.ID_ALBUMS_FAVORITES,
    AutoSessionConstants.ID_ALBUMS_DISLIKED,
    AutoSessionConstants.ID_SONGS_FAVORITES,
    AutoSessionConstants.ID_SONGS_DISLIKED -> isYouTubeSyncEnabled()
    AutoSessionConstants.ID_ARTISTS_LIBRARY,
    AutoSessionConstants.ID_ARTISTS_HISTORY,
    AutoSessionConstants.ID_ARTISTS_FAVORITES,
    AutoSessionConstants.ID_ARTISTS_DISLIKED -> YouTubeArtistProvenance.showOrigin.value
    else -> false
}

internal fun autoHomeCollectionVisible(context: Context, category: String): Boolean {
    val prefs = context.preferences
    return when (category) {
        AutoSessionConstants.ID_ALBUMS_HISTORY -> prefs.getBoolean(showHistoryAlbumsKey, true)
        AutoSessionConstants.ID_ALBUMS_FAVORITES -> prefs.getBoolean(showFavoritesAlbumKey, true)
        AutoSessionConstants.ID_ARTISTS_HISTORY -> prefs.getBoolean(showHistoryArtistsKey, true)
        AutoSessionConstants.ID_ARTISTS_FAVORITES -> prefs.getBoolean(showFavoritesArtistKey, true)
        AutoSessionConstants.ID_ALBUMS_DISLIKED -> prefs.getEnum(excludeDislikedAlbumsKey, DislikeMode.Enabled).isEnabled
        AutoSessionConstants.ID_ARTISTS_DISLIKED -> prefs.getEnum(excludeDislikedArtistsKey, DislikeMode.Enabled).isEnabled
        else -> true
    }
}

internal fun <T> autoOriginFolders(
    context: Context,
    category: String,
    items: List<T>,
    isYouTube: (T) -> Boolean,
): List<MediaItem> {
    val selected = context.preferences.getEnum(filterByKey, FilterBy.All)
    val youtubeCount = items.count(isYouTube)
    return libraryOriginFilters.sortedByDescending { it == selected }.map { filter ->
        val count = when (filter) {
            FilterBy.All -> items.size
            FilterBy.YoutubeLibrary -> youtubeCount
            FilterBy.Local -> items.size - youtubeCount
        }
        AutoMediaItemMapper.browsableMediaItem(
            "$category$ORIGIN_SEPARATOR${filter.name}",
            context.getString(filter.originLabelRes),
            count.toString(),
            AutoMediaItemMapper.drawableUri(context, filter.originIconRes),
            MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
        )
    }
}

internal fun FilterBy.matchesOrigin(youtube: Boolean): Boolean = when (this) {
    FilterBy.All -> true
    FilterBy.Local -> !youtube
    FilterBy.YoutubeLibrary -> youtube
}

internal suspend fun countAutoFolder(id: String, count: suspend () -> Int): String? = try {
    count().toString()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Exception) {
    Timber.tag("AutoLibraryChildren").w(error, "Could not count folder %s", id)
    null
}

private fun Context.visibleCollectionOrigin(category: String, base: String): FilterBy? {
    if (!autoHomeCollectionVisible(this, base)) return null
    if (base == category) return FilterBy.All
    val selected = autoOriginSelection(category) ?: return null
    return selected.takeIf { autoOriginAvailable(base) }
}

internal suspend fun loadAutoHomeAlbums(
    context: Context,
    database: Database,
    category: String,
    queueAction: Boolean = false,
): List<Album> {
    val prefs = context.preferences
    val base = autoOriginParent(category)
    val source = context.visibleCollectionOrigin(category, base) ?: return emptyList()
    val localIds = if (source != FilterBy.YoutubeLibrary && context.isDeviceLibraryEnabled()) {
        context.scanDeviceLibrary().albumIds
    } else emptySet()
    val (byKey, orderKey) = homeAlbumSortKeys(base)
    val sortBy = prefs.getEnum(byKey.key, byKey.default)
    val order = prefs.getEnum(orderKey.key, orderKey.default)
    val groupByDevice = sortBy == AlbumSortBy.OnDevice && source != FilterBy.YoutubeLibrary &&
        context.isDeviceLibraryEnabled()
    val databaseSort = if (sortBy == AlbumSortBy.OnDevice) AlbumSortBy.Title else sortBy
    val databaseOrder = if (groupByDevice) SortOrder.Ascending else order
    val albums = database.homeAlbums(base, databaseSort, databaseOrder, localIds.isNotEmpty())
    val includeDisliked = includeDislikedAlbums(base, queueAction, prefs)
    val visible = albums.filter { album ->
        (!isDeviceAlbumId(album.id) || album.id in localIds) &&
            (includeDisliked || album.dislikedAt == null) &&
            source.matchesOrigin(album.isYoutubeAlbum)
    }
    return if (groupByDevice) visible.groupByDeviceAvailability(order) { it.id in localIds } else visible
}

private fun homeAlbumSortKeys(base: String) = when (base) {
    AutoSessionConstants.ID_ALBUMS_HISTORY -> Preference.HOME_ALBUMS_HISTORY_SORT_BY to Preference.HOME_ALBUMS_HISTORY_SORT_ORDER
    AutoSessionConstants.ID_ALBUMS_FAVORITES -> Preference.HOME_ALBUMS_FAVORITES_SORT_BY to Preference.HOME_ALBUMS_FAVORITES_SORT_ORDER
    AutoSessionConstants.ID_ALBUMS_DISLIKED -> Preference.HOME_ALBUMS_DISLIKED_SORT_BY to Preference.HOME_ALBUMS_DISLIKED_SORT_ORDER
    else -> Preference.HOME_ALBUMS_LIBRARY_SORT_BY to Preference.HOME_ALBUMS_LIBRARY_SORT_ORDER
}

private suspend fun Database.homeAlbums(
    base: String,
    databaseSort: AlbumSortBy,
    databaseOrder: SortOrder,
    includeDeviceGroups: Boolean,
): List<Album> = when (base) {
    AutoSessionConstants.ID_ALBUMS_HISTORY -> albumTable.sortHistory(databaseSort, databaseOrder).first()
    AutoSessionConstants.ID_ALBUMS_LIBRARY -> albumTable.sortInLibrary(
        databaseSort,
        databaseOrder,
        includeDeviceGroups = includeDeviceGroups,
    ).first()
    AutoSessionConstants.ID_ALBUMS_FAVORITES -> albumTable.sortBookmarked(
        databaseSort,
        databaseOrder,
        includeDeviceGroups = includeDeviceGroups,
    ).first()
    AutoSessionConstants.ID_ALBUMS_DISLIKED -> albumTable.sortDisliked(databaseSort, databaseOrder).first()
    else -> emptyList()
}

private fun includeDislikedAlbums(base: String, queueAction: Boolean, prefs: SharedPreferences): Boolean {
    return base == AutoSessionConstants.ID_ALBUMS_DISLIKED ||
        (queueAction && base == AutoSessionConstants.ID_ALBUMS_LIBRARY &&
            !prefs.getEnum(excludeDislikedAlbumsKey, DislikeMode.Enabled).isEnabled)
}

internal suspend fun loadAutoHomeArtists(
    context: Context,
    database: Database,
    category: String,
): List<Artist> {
    val prefs = context.preferences
    val base = autoOriginParent(category)
    val source = context.visibleCollectionOrigin(category, base) ?: return emptyList()
    val localIds = if (source != FilterBy.YoutubeLibrary && context.isDeviceLibraryEnabled()) {
        context.scanDeviceLibrary().artistIds
    } else emptySet()
    val (byKey, orderKey) = homeArtistSortKeys(base)
    val sortBy = prefs.getEnum(byKey.key, byKey.default)
    val order = prefs.getEnum(orderKey.key, orderKey.default)
    val groupByDevice = sortBy == ArtistSortBy.OnDevice && source != FilterBy.YoutubeLibrary &&
        context.isDeviceLibraryEnabled()
    val databaseSort = if (sortBy == ArtistSortBy.OnDevice) ArtistSortBy.Name else sortBy
    val databaseOrder = if (groupByDevice) SortOrder.Ascending else order
    val artists = database.homeArtists(base, databaseSort, databaseOrder, localIds.isNotEmpty())
    val visible = artists.filter { artist ->
        (!isDeviceArtistId(artist.id) || artist.id in localIds) &&
            (base == AutoSessionConstants.ID_ARTISTS_DISLIKED || artist.dislikedAt == null) &&
            source.matchesOrigin(artist.isYoutubeArtist)
    }
    return if (groupByDevice) visible.groupByDeviceAvailability(order) { it.id in localIds } else visible
}

private fun homeArtistSortKeys(base: String) = when (base) {
    AutoSessionConstants.ID_ARTISTS_HISTORY -> Preference.HOME_ARTISTS_HISTORY_SORT_BY to Preference.HOME_ARTISTS_HISTORY_SORT_ORDER
    AutoSessionConstants.ID_ARTISTS_FAVORITES -> Preference.HOME_ARTISTS_FAVORITES_SORT_BY to Preference.HOME_ARTISTS_FAVORITES_SORT_ORDER
    AutoSessionConstants.ID_ARTISTS_DISLIKED -> Preference.HOME_ARTISTS_DISLIKED_SORT_BY to Preference.HOME_ARTISTS_DISLIKED_SORT_ORDER
    else -> Preference.HOME_ARTISTS_LIBRARY_SORT_BY to Preference.HOME_ARTISTS_LIBRARY_SORT_ORDER
}

private suspend fun Database.homeArtists(
    base: String,
    databaseSort: ArtistSortBy,
    databaseOrder: SortOrder,
    includeDeviceGroups: Boolean,
): List<Artist> = when (base) {
    AutoSessionConstants.ID_ARTISTS_HISTORY -> artistTable.sortHistory(databaseSort, databaseOrder).first()
    AutoSessionConstants.ID_ARTISTS_LIBRARY -> artistTable.sortInLibrary(
        databaseSort,
        databaseOrder,
        includeDeviceGroups = includeDeviceGroups,
    ).first()
    AutoSessionConstants.ID_ARTISTS_FAVORITES -> artistTable.sortFollowing(
        databaseSort,
        databaseOrder,
        includeDeviceGroups = includeDeviceGroups,
    ).first()
    AutoSessionConstants.ID_ARTISTS_DISLIKED -> artistTable.sortDisliked(databaseSort, databaseOrder).first()
    else -> emptyList()
}
