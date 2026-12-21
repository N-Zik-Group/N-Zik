package app.n_zik.android.data.database.queries

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.take
import app.n_zik.android.data.database.tables.AlbumTable
import app.n_zik.android.feature.library.options.AlbumSortBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Album

internal fun AlbumTable.dispatchBookmarkedAlbums(
    sortBy: AlbumSortBy,
    sortOrder: SortOrder,
    limit: Int,
    includeDeviceGroups: Boolean,
): Flow<List<Album>> = when( sortBy ) {
    AlbumSortBy.OnDevice, AlbumSortBy.Title       -> sortBookmarkedByTitle()
    AlbumSortBy.Year        -> sortBookmarkedByYear()
    AlbumSortBy.LastPlayed, AlbumSortBy.DateAdded   -> allBookmarked()       // Already sorted by ROWID
    AlbumSortBy.Artist      -> sortBookmarkedByArtist()
    AlbumSortBy.Songs       -> sortBookmarkedBySongsCount()
    AlbumSortBy.Duration    -> sortBookmarkedByDuration()
    AlbumSortBy.PlayCount   -> sortBookmarkedByPlayCount(limit, includeDeviceGroups)
    AlbumSortBy.ListeningTime -> sortBookmarkedByListeningTime(limit, includeDeviceGroups)
    AlbumSortBy.Custom      -> sortBookmarkedByPosition( limit )
}.map( sortOrder::applyTo ).take( limit )

internal fun AlbumTable.dispatchLibraryAlbums(
    sortBy: AlbumSortBy,
    sortOrder: SortOrder,
    limit: Int,
    includeDeviceGroups: Boolean,
): Flow<List<Album>> = when( sortBy ) {
    AlbumSortBy.OnDevice, AlbumSortBy.Title       -> sortInLibraryByTitle()
    AlbumSortBy.Year        -> sortInLibraryByYear()
    AlbumSortBy.LastPlayed, AlbumSortBy.DateAdded   -> allInLibrary()        // Already sorted by ROWID
    AlbumSortBy.Artist      -> sortInLibraryByArtist()
    AlbumSortBy.Songs       -> sortInLibraryBySongsCount(includeDeviceGroups = includeDeviceGroups)
    AlbumSortBy.Duration    -> sortInLibraryByDuration(includeDeviceGroups = includeDeviceGroups)
    AlbumSortBy.PlayCount   -> sortInLibraryByPlayCount(limit, includeDeviceGroups)
    AlbumSortBy.ListeningTime -> sortInLibraryByListeningTime(limit, includeDeviceGroups)
    AlbumSortBy.Custom      -> sortInLibraryByPosition(limit, includeDeviceGroups)
}.map( sortOrder::applyTo ).take( limit )
