package app.n_zik.android.core.database

import app.n_zik.android.enums.ArtistSortBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Artist
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.take

internal fun ArtistTable.dispatchFollowedArtists(
    sortBy: ArtistSortBy,
    sortOrder: SortOrder,
    limit: Int,
    includeDeviceGroups: Boolean,
): Flow<List<Artist>> = when( sortBy ) {
    ArtistSortBy.OnDevice, ArtistSortBy.Name       -> sortFollowingByName()
    ArtistSortBy.LastPlayed, ArtistSortBy.DateAdded  -> allFollowing()
    ArtistSortBy.PlayCount -> sortFollowingByPlayCount(limit, includeDeviceGroups)
    ArtistSortBy.ListeningTime -> sortFollowingByListeningTime(limit, includeDeviceGroups)
    ArtistSortBy.Custom    -> sortFollowingByPosition( limit )
}.map( sortOrder::applyTo ).take( limit )

internal fun ArtistTable.dispatchLibraryArtists(
    sortBy: ArtistSortBy,
    sortOrder: SortOrder,
    limit: Int,
    includeDeviceGroups: Boolean,
): Flow<List<Artist>> = when( sortBy ) {
    ArtistSortBy.OnDevice, ArtistSortBy.Name       -> sortInLibraryByName()
    ArtistSortBy.LastPlayed, ArtistSortBy.DateAdded  -> allInLibrary()     // Already sorted by ROWID
    ArtistSortBy.PlayCount -> sortInLibraryByPlayCount(limit, includeDeviceGroups)
    ArtistSortBy.ListeningTime -> sortInLibraryByListeningTime(limit, includeDeviceGroups)
    ArtistSortBy.Custom    -> sortInLibraryByPosition(limit, includeDeviceGroups)
}.map( sortOrder::applyTo ).take( limit )
