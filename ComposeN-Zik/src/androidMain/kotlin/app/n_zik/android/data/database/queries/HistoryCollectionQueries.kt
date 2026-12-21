package app.n_zik.android.data.database.queries

import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import app.n_zik.android.data.database.tables.AlbumListening
import app.n_zik.android.data.database.tables.ArtistListening

/** Listening history grouped by the original album source, including deleted entries. */
interface AlbumHistoryQueries {
    @Query("""
        SELECT A.*, E.sourceId AS originId, E.sourceTitle AS originTitle,
            E.sourceThumbnail AS originArtwork, MAX(E.timestamp) AS playedAt
        FROM Event E LEFT JOIN Album A ON A.id = E.sourceId
        WHERE E.sourceType = 'album' AND TRIM(E.sourceId) != ''
        GROUP BY E.sourceId
        ORDER BY playedAt, E.sourceId DESC
    """)
    fun historyAlbums(): Flow<List<HistoryAlbumRow>>

    @Query("""
        SELECT sourceId AS albumId, COUNT(*) AS playCount, SUM(playTime) AS totalPlayTimeMs
        FROM Event WHERE sourceType = 'album' AND TRIM(sourceId) != ''
        GROUP BY sourceId
    """)
    fun historyListeningTotals(): Flow<List<AlbumListening>>

    @Query("""
        SELECT M.albumId, S.durationText FROM SongAlbumMap M
        JOIN Song S ON S.id = M.songId
        WHERE M.albumId IN (SELECT sourceId FROM Event WHERE sourceType = 'album')
    """)
    fun historyAlbumTracks(): Flow<List<HistoryAlbumTrack>>
}

/** Listening history grouped by the original artist source, including deleted entries. */
interface ArtistHistoryQueries {
    @Query("""
        SELECT A.*, E.sourceId AS originId, E.sourceTitle AS originTitle,
            E.sourceThumbnail AS originArtwork, MAX(E.timestamp) AS playedAt
        FROM Event E LEFT JOIN Artist A ON A.id = E.sourceId
        WHERE E.sourceType = 'artist' AND TRIM(E.sourceId) != ''
        GROUP BY E.sourceId
        ORDER BY playedAt, E.sourceId DESC
    """)
    fun historyArtists(): Flow<List<HistoryArtistRow>>

    @Query("""
        SELECT sourceId AS artistId, COUNT(*) AS playCount, SUM(playTime) AS totalPlayTimeMs
        FROM Event WHERE sourceType = 'artist' AND TRIM(sourceId) != ''
        GROUP BY sourceId
    """)
    fun historyListeningTotals(): Flow<List<ArtistListening>>
}
