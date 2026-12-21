package app.n_zik.android.data.database.queries

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.take
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.feature.library.options.SongSortBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song

internal fun SongTable.dispatchAllSongs(
    sortBy: SongSortBy,
    sortOrder: SortOrder,
    limit: Int,
    excludeHidden: Boolean,
    dislikedOnly: Boolean,
): Flow<List<Song>> = when( sortBy ){
    SongSortBy.PlayTime         -> sortAllByPlayTime(limit, excludeHidden, dislikedOnly)
    SongSortBy.RelativePlayTime -> sortAllByRelativePlayTime(limit, excludeHidden, dislikedOnly)
    SongSortBy.PlayCount        -> sortAllByPlayCount(limit, excludeHidden, dislikedOnly)
    SongSortBy.Title            -> sortAllByTitle(limit, excludeHidden, dislikedOnly)
    SongSortBy.DateAdded        -> all(limit, excludeHidden, dislikedOnly) // Already sorted by ROWID
    SongSortBy.DatePlayed       -> sortAllByDatePlayed(limit, excludeHidden, dislikedOnly)
    SongSortBy.DateLiked        -> sortAllByLikedAt(limit, excludeHidden, dislikedOnly)
    SongSortBy.Artist           -> sortAllByArtist(limit, excludeHidden, dislikedOnly)
    SongSortBy.Duration         -> sortAllByDuration(limit, excludeHidden, dislikedOnly)
    SongSortBy.AlbumName        -> sortAllByAlbumName(limit, excludeHidden, dislikedOnly)
    SongSortBy.Custom           -> sortAllByPosition(limit, excludeHidden, dislikedOnly)
    SongSortBy.OnDevice, SongSortBy.Downloaded       -> sortAllByTitle(limit, excludeHidden, dislikedOnly) // Handled in-memory
}.map( sortOrder::applyTo )

internal fun SongTable.dispatchCachedSongs(
    sortBy: SongSortBy,
    sortOrder: SortOrder,
    excludeHidden: Boolean,
): Flow<List<Song>> = if (sortBy == SongSortBy.Custom) {
    sortCachedCandidatesByPosition(excludeHidden).map(sortOrder::applyTo)
} else {
    sortAll(sortBy, sortOrder, excludeHidden = excludeHidden)
}

internal fun SongTable.dispatchFavoriteSongs(
    sortBy: SongSortBy,
    sortOrder: SortOrder,
    limit: Int
): Flow<List<Song>> = when( sortBy ) {
    SongSortBy.PlayTime         -> sortFavoritesByPlayTime()
    SongSortBy.RelativePlayTime -> sortFavoritesByRelativePlayTime()
    SongSortBy.PlayCount        -> sortFavoritesByPlayCount()
    SongSortBy.Title            -> sortFavoritesByTitle()
    SongSortBy.DateAdded        -> allFavorites()      // Already sorted by ROWID
    SongSortBy.DatePlayed       -> sortFavoritesByDatePlayed()
    SongSortBy.DateLiked        -> sortFavoritesByLikedAt()
    SongSortBy.Artist           -> sortFavoritesByArtist()
    SongSortBy.Duration         -> sortFavoritesByDuration()
    SongSortBy.AlbumName        -> sortFavoritesByAlbumName()
    SongSortBy.Custom           -> sortFavoritesByPosition( limit )
    SongSortBy.OnDevice, SongSortBy.Downloaded       -> sortFavoritesByTitle() // Handled in-memory
}.map( sortOrder::applyTo ).take( limit )
