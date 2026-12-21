package app.n_zik.android.data.database.queries

import app.n_zik.android.data.ondevice.DEVICE_ARTIST_PREFIX
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song

internal object ArtistOrderQueries {
    const val SORT_FOLLOWING_BY_POSITION = """
        SELECT DISTINCT * 
        FROM Artist
        WHERE bookmarkedAt IS NOT NULL
        ORDER BY 
            CASE WHEN position = -1 THEN 1 ELSE 0 END ASC,
            CASE WHEN position = -1 THEN ROWID ELSE position END ASC
        LIMIT :limit
    """

    const val SORT_FOLLOWING_BY_LISTENING_TIME = """
        SELECT DISTINCT A.*
        FROM Artist A
        JOIN SongArtistMap SAM ON SAM.artistId = A.id
        LEFT JOIN Event E ON E.songId = SAM.songId
        WHERE A.bookmarkedAt IS NOT NULL
            AND (E.id IS NOT NULL OR (:includeDeviceGroups AND (A.id GLOB '$DEVICE_ARTIST_PREFIX*' OR A.id LIKE 'local:%')))
        GROUP BY A.id
        ORDER BY COALESCE(SUM(E.playtime), 0) ASC
        LIMIT :limit
    """

    const val SORT_FOLLOWING_BY_PLAY_COUNT = """
        SELECT DISTINCT A.*
        FROM Artist A
        JOIN SongArtistMap SAM ON SAM.artistId = A.id
        LEFT JOIN Event E ON E.songId = SAM.songId
        WHERE A.bookmarkedAt IS NOT NULL
            AND (E.id IS NOT NULL OR (:includeDeviceGroups AND (A.id GLOB '$DEVICE_ARTIST_PREFIX*' OR A.id LIKE 'local:%')))
        GROUP BY A.id
        ORDER BY COUNT(E.id) ASC
        LIMIT :limit
    """

    const val SORT_IN_LIBRARY_BY_POSITION = """
        SELECT DISTINCT A.*
        FROM Artist A
        JOIN SongArtistMap sam ON sam.artistId = A.id
        JOIN Song S ON S.id = sam.songId
        WHERE S.totalPlayTimeMs >= 1 OR S.likedAt IS NOT NULL
            OR (:includeDeviceGroups AND (A.id GLOB '$DEVICE_ARTIST_PREFIX*' OR A.id LIKE 'local:%') AND S.id LIKE 'local:%')
        ORDER BY 
            CASE WHEN A.position = -1 THEN A.ROWID ELSE A.position END ASC
        LIMIT :limit
    """

    const val SORT_IN_LIBRARY_BY_LISTENING_TIME = """
        SELECT DISTINCT A.*
        FROM Artist A
        JOIN SongArtistMap sam ON sam.artistId = A.id
        JOIN Song S ON S.id = sam.songId
        LEFT JOIN Event E ON E.songId = sam.songId
        WHERE ((S.totalPlayTimeMs >= 1 OR S.likedAt IS NOT NULL) AND E.id IS NOT NULL)
            OR (:includeDeviceGroups AND (A.id GLOB '$DEVICE_ARTIST_PREFIX*' OR A.id LIKE 'local:%') AND S.id LIKE 'local:%')
        GROUP BY A.id
        ORDER BY COALESCE(SUM(E.playtime), 0) ASC
        LIMIT :limit
    """

    const val SORT_IN_LIBRARY_BY_PLAY_COUNT = """
        SELECT DISTINCT A.*
        FROM Artist A
        JOIN SongArtistMap sam ON sam.artistId = A.id
        JOIN Song S ON S.id = sam.songId
        LEFT JOIN Event E ON E.songId = sam.songId
        WHERE ((S.totalPlayTimeMs >= 1 OR S.likedAt IS NOT NULL) AND E.id IS NOT NULL)
            OR (:includeDeviceGroups AND (A.id GLOB '$DEVICE_ARTIST_PREFIX*' OR A.id LIKE 'local:%') AND S.id LIKE 'local:%')
        GROUP BY A.id
        ORDER BY COUNT(E.id) ASC
        LIMIT :limit
    """
}
