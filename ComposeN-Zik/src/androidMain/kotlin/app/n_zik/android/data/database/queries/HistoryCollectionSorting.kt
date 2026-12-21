package app.n_zik.android.data.database.queries

import androidx.room.Embedded
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import app.n_zik.android.data.database.tables.AlbumListening
import app.n_zik.android.data.database.tables.AlbumTable
import app.n_zik.android.data.database.tables.ArtistListening
import app.n_zik.android.data.database.tables.ArtistTable
import app.n_zik.android.feature.library.options.AlbumSortBy
import app.n_zik.android.feature.library.options.ArtistSortBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.core.formatting.durationTextToMillis

data class HistoryAlbumTrack(val albumId: String, val durationText: String?)

/** Project remote sources without adding a bookmark or writing to the library. */
data class HistoryAlbumRow(
    @Embedded val stored: Album?,
    val originId: String,
    val originTitle: String?,
    val originArtwork: String?,
    val playedAt: Long,
) {
    fun item(): Album? = stored ?: originTitle?.takeIf { it.isNotBlank() }?.let {
        Album(id = originId, title = it, thumbnailUrl = originArtwork, isYoutubeAlbum = true)
    }
}

internal fun AlbumTable.sortHistory(sortBy: AlbumSortBy, order: SortOrder): Flow<List<Album>> {
    val albums = historyAlbums().map { rows -> rows.mapNotNull(HistoryAlbumRow::item) }
    val sorted = when (sortBy) {
        AlbumSortBy.LastPlayed -> albums
        AlbumSortBy.Title, AlbumSortBy.OnDevice -> albums.map { rows -> rows.sortedBy { it.cleanTitle().lowercase() } }
        AlbumSortBy.Artist -> albums.map { rows -> rows.sortedBy { it.cleanAuthorsText().lowercase() } }
        AlbumSortBy.Year -> albums.map { rows -> rows.sortedBy { it.year?.toIntOrNull() } }
        AlbumSortBy.DateAdded -> albums.map { rows -> rows.sortedBy(Album::timestamp) }
        AlbumSortBy.Custom -> albums.map { rows -> rows.sortedBy(Album::position) }
        AlbumSortBy.Songs, AlbumSortBy.Duration -> albums.combine(historyAlbumTracks()) { rows, tracks ->
            val totals = tracks.groupingBy { it.albumId }.fold(0L) { total, track ->
                if (sortBy == AlbumSortBy.Songs) total + 1
                else total + (track.durationText?.let(::durationTextToMillis) ?: 0L).coerceAtLeast(0L)
            }
            rows.sortedBy { totals[it.id] ?: 0L }
        }
        AlbumSortBy.PlayCount, AlbumSortBy.ListeningTime -> albums.combine(historyListeningTotals()) { rows, totals ->
            val byId = totals.associateBy(AlbumListening::albumId)
            if (sortBy == AlbumSortBy.PlayCount) rows.sortedBy { byId[it.id]?.playCount }
            else rows.sortedBy { byId[it.id]?.totalPlayTimeMs }
        }
    }
    return sorted.map(order::applyTo)
}

/** Project remote sources without adding a bookmark or writing to the library. */
data class HistoryArtistRow(
    @Embedded val stored: Artist?,
    val originId: String,
    val originTitle: String?,
    val originArtwork: String?,
    val playedAt: Long,
) {
    fun item(): Artist? = stored ?: originTitle?.takeIf { it.isNotBlank() }?.let {
        Artist(id = originId, name = it, thumbnailUrl = originArtwork, isYoutubeArtist = true)
    }
}

internal fun ArtistTable.sortHistory(sortBy: ArtistSortBy, order: SortOrder): Flow<List<Artist>> {
    val artists = historyArtists().map { rows -> rows.mapNotNull(HistoryArtistRow::item) }
    val sorted = when (sortBy) {
        ArtistSortBy.LastPlayed -> artists
        ArtistSortBy.Name, ArtistSortBy.OnDevice -> artists.map { rows -> rows.sortedBy { it.cleanName().lowercase() } }
        ArtistSortBy.DateAdded -> artists.map { rows -> rows.sortedBy(Artist::timestamp) }
        ArtistSortBy.Custom -> artists.map { rows -> rows.sortedBy(Artist::position) }
        ArtistSortBy.PlayCount, ArtistSortBy.ListeningTime -> artists.combine(historyListeningTotals()) { rows, totals ->
            val byId = totals.associateBy(ArtistListening::artistId)
            if (sortBy == ArtistSortBy.PlayCount) rows.sortedBy { byId[it.id]?.playCount }
            else rows.sortedBy { byId[it.id]?.totalPlayTimeMs }
        }
    }
    return sorted.map(order::applyTo)
}
