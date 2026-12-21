package app.n_zik.android.core.database.queries

import app.n_zik.android.core.ondevice.DEVICE_ALBUM_PREFIX
import app.n_zik.android.models.Album
import app.n_zik.android.models.Song

internal object AlbumOrderQueries {
    const val SORT_BOOKMARKED_BY_POSITION = """
        SELECT DISTINCT *
        FROM Album
        WHERE bookmarkedAt IS NOT NULL
        ORDER BY 
            CASE WHEN position = -1 THEN 1 ELSE 0 END ASC,
            CASE WHEN position = -1 THEN ROWID ELSE position END ASC
        LIMIT :limit
    """

    const val SORT_BOOKMARKED_BY_SONGS_COUNT = """
        SELECT DISTINCT A.* 
        FROM Album A
        JOIN SongAlbumMap sam ON sam.albumId = A.id 
        WHERE A.bookmarkedAt IS NOT NULL
        GROUP BY A.id
        ORDER BY COUNT(sam.songId) ASC
        LIMIT :limit
    """

    const val SORT_BOOKMARKED_BY_LISTENING_TIME = """
        SELECT DISTINCT A.*
        FROM Album A
        JOIN SongAlbumMap sam ON sam.albumId = A.id
        LEFT JOIN Event E ON E.songId = sam.songId
        WHERE A.bookmarkedAt IS NOT NULL
            AND (E.id IS NOT NULL OR (:includeDeviceGroups AND A.id GLOB '$DEVICE_ALBUM_PREFIX*'))
        GROUP BY A.id
        ORDER BY COALESCE(SUM(E.playtime), 0) ASC
        LIMIT :limit
    """

    const val SORT_BOOKMARKED_BY_PLAY_COUNT = """
        SELECT DISTINCT A.*
        FROM Album A
        JOIN SongAlbumMap sam ON sam.albumId = A.id
        LEFT JOIN Event E ON E.songId = sam.songId
        WHERE A.bookmarkedAt IS NOT NULL
            AND (E.id IS NOT NULL OR (:includeDeviceGroups AND A.id GLOB '$DEVICE_ALBUM_PREFIX*'))
        GROUP BY A.id
        ORDER BY COUNT(E.id) ASC
        LIMIT :limit
    """

    const val SORT_BOOKMARKED_BY_DURATION = """
        SELECT DISTINCT A.*
        FROM Album A
        JOIN SongAlbumMap sam ON sam.albumId = A.id
        JOIN Song S ON S.id = sam.songId
        WHERE A.bookmarkedAt IS NOT NULL
        GROUP BY A.id
        ORDER BY SUM(
            CASE 
                WHEN S.durationText LIKE '%:%:%' THEN (
                    (SUBSTR(S.durationText, 1, INSTR(S.durationText, ':') - 1) * 3600) + 
                    (SUBSTR(S.durationText, INSTR(S.durationText, ':') + 1, INSTR(SUBSTR(S.durationText, INSTR(S.durationText, ':') + 1), ':') - 1) * 60) + 
                    SUBSTR(S.durationText, INSTR(S.durationText, ':') + INSTR(SUBSTR(S.durationText, INSTR(S.durationText, ':') + 1), ':') + 1)
                )
                ELSE (
                    (SUBSTR(S.durationText, 1, INSTR(S.durationText, ':') - 1) * 60) + 
                    (SUBSTR(S.durationText, INSTR(S.durationText, ':') + 1))
                )
            END 
        ) ASC
        LIMIT :limit
    """

    const val SORT_IN_LIBRARY_BY_POSITION = """
        SELECT DISTINCT A.*
        FROM Album A
        JOIN SongAlbumMap sam ON sam.albumId = A.id
        JOIN Song S ON S.id = sam.songId
        WHERE S.totalPlayTimeMs >= 1 OR S.likedAt IS NOT NULL
            OR (:includeDeviceGroups AND A.id GLOB '$DEVICE_ALBUM_PREFIX*' AND S.id LIKE 'local:%')
        ORDER BY 
            CASE WHEN A.position = -1 THEN A.ROWID ELSE A.position END ASC
        LIMIT :limit
    """

    const val SORT_IN_LIBRARY_BY_SONGS_COUNT = """
        SELECT DISTINCT A.*
        FROM Song S
        JOIN SongAlbumMap sam ON sam.songId = S.id
        JOIN Album A ON A.id = sam.albumId
        WHERE S.totalPlayTimeMs >= 1 OR S.likedAt IS NOT NULL
            OR (:includeDeviceGroups AND A.id GLOB '$DEVICE_ALBUM_PREFIX*' AND S.id LIKE 'local:%')
        GROUP BY A.id
        ORDER BY COUNT(sam.songId) ASC
        LIMIT :limit
    """

    const val SORT_IN_LIBRARY_BY_LISTENING_TIME = """
        SELECT DISTINCT A.*
        FROM Album A
        JOIN SongAlbumMap sam ON sam.albumId = A.id
        JOIN Song S ON S.id = sam.songId
        LEFT JOIN Event E ON E.songId = sam.songId
        WHERE ((S.totalPlayTimeMs >= 1 OR S.likedAt IS NOT NULL) AND E.id IS NOT NULL)
            OR (:includeDeviceGroups AND A.id GLOB '$DEVICE_ALBUM_PREFIX*' AND S.id LIKE 'local:%')
        GROUP BY A.id
        ORDER BY COALESCE(SUM(E.playtime), 0) ASC
        LIMIT :limit
    """

    const val SORT_IN_LIBRARY_BY_PLAY_COUNT = """
        SELECT DISTINCT A.*
        FROM Album A
        JOIN SongAlbumMap sam ON sam.albumId = A.id
        JOIN Song S ON S.id = sam.songId
        LEFT JOIN Event E ON E.songId = sam.songId
        WHERE ((S.totalPlayTimeMs >= 1 OR S.likedAt IS NOT NULL) AND E.id IS NOT NULL)
            OR (:includeDeviceGroups AND A.id GLOB '$DEVICE_ALBUM_PREFIX*' AND S.id LIKE 'local:%')
        GROUP BY A.id
        ORDER BY COUNT(E.id) ASC
        LIMIT :limit
    """

    const val SORT_IN_LIBRARY_BY_DURATION = """
        SELECT DISTINCT A.*
        FROM Song S
        JOIN SongAlbumMap sam ON sam.songId = S.id
        JOIN Album A ON A.id = sam.albumId
        WHERE S.totalPlayTimeMs >= 1 OR S.likedAt IS NOT NULL
            OR (:includeDeviceGroups AND A.id GLOB '$DEVICE_ALBUM_PREFIX*' AND S.id LIKE 'local:%')
        GROUP BY A.id
        ORDER BY SUM(
            CASE 
                WHEN S.durationText LIKE '%:%:%' THEN (
                    (SUBSTR(S.durationText, 1, INSTR(S.durationText, ':') - 1) * 3600) + 
                    (SUBSTR(S.durationText, INSTR(S.durationText, ':') + 1, INSTR(SUBSTR(S.durationText, INSTR(S.durationText, ':') + 1), ':') - 1) * 60) + 
                    SUBSTR(S.durationText, INSTR(S.durationText, ':') + INSTR(SUBSTR(S.durationText, INSTR(S.durationText, ':') + 1), ':') + 1)
                )
                ELSE (
                    (SUBSTR(S.durationText, 1, INSTR(S.durationText, ':') - 1) * 60) + 
                    (SUBSTR(S.durationText, INSTR(S.durationText, ':') + 1))
                )
            END 
        ) ASC
        LIMIT :limit
    """
}
