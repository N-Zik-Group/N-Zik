package app.n_zik.android.data.database.queries

import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.models.Album
import app.n_zik.android.models.Song
import app.n_zik.android.models.SongAlbumMap

internal object SongOrderQueries {
    const val SORT_ALL_BY_POSITION = """
        SELECT DISTINCT * 
        FROM Song 
        WHERE CASE WHEN :dislikedOnly THEN likedAt < 0 ELSE totalPlayTimeMs >= :excludeHidden END
        ORDER BY 
            CASE WHEN position = -1 THEN 1 ELSE 0 END ASC,
            CASE WHEN position = -1 THEN ROWID ELSE position END ASC
        LIMIT :limit
    """

    const val SORT_ALL_BY_PLAY_COUNT = """
        SELECT DISTINCT S.id, S.title, S.artistsText, S.durationText, S.thumbnailUrl, S.likedAt, S.totalPlayTimeMs, S.position, S.isYoutubeSong, S.podcastBrowseId, COUNT(E.songId) as playCount
        FROM Song S
        LEFT JOIN Event E ON E.songId = S.id
        WHERE CASE WHEN :dislikedOnly THEN S.likedAt < 0 ELSE S.totalPlayTimeMs >= :excludeHidden END
        GROUP BY S.id
        ORDER BY playCount ASC
        LIMIT :limit
    """

    const val SORT_ALL_BY_DATE_PLAYED = """
        SELECT DISTINCT S.* 
        FROM Song S 
        LEFT JOIN Event E ON E.songId = S.id 
        WHERE CASE WHEN :dislikedOnly THEN S.likedAt < 0 ELSE S.totalPlayTimeMs >= :excludeHidden END
        ORDER BY E.timestamp ASC
        LIMIT :limit
    """

    const val SORT_ALL_BY_ALBUM_NAME = """
        SELECT DISTINCT S.*
        FROM Song S
        LEFT JOIN SongAlbumMap sam ON sam.songId = S.id
        LEFT JOIN Album A ON A.id = sam.albumId
        WHERE CASE WHEN :dislikedOnly THEN S.likedAt < 0 ELSE S.totalPlayTimeMs >= :excludeHidden END
        ORDER BY 
            CASE 
                WHEN A.title LIKE '$MODIFIED_PREFIX%' THEN SUBSTR(A.title, LENGTH('$MODIFIED_PREFIX') + 1)
                ELSE A.title
            END
        LIMIT :limit
    """

    const val SORT_FAVORITES_BY_POSITION = """
        SELECT DISTINCT * 
        FROM Song 
        WHERE likedAt IS NOT NULL AND likedAt > 0
        ORDER BY 
            CASE WHEN position = -1 THEN 1 ELSE 0 END ASC,
            CASE WHEN position = -1 THEN ROWID ELSE position END ASC
        LIMIT :limit
    """

    const val SORT_FAVORITES_BY_PLAY_COUNT = """
        SELECT DISTINCT S.id, S.title, S.artistsText, S.durationText, S.thumbnailUrl, S.likedAt, S.totalPlayTimeMs, S.position, S.isYoutubeSong, S.podcastBrowseId, COUNT(E.songId) as playCount
        FROM Song S
        LEFT JOIN Event E ON E.songId = S.id
        WHERE S.likedAt IS NOT NULL AND S.likedAt > 0
        GROUP BY S.id
        ORDER BY playCount ASC
        LIMIT :limit
    """

    const val SORT_FAVORITES_BY_DATE_PLAYED = """
        SELECT DISTINCT S.* 
        FROM Song S 
        LEFT JOIN Event E ON E.songId = S.id 
        WHERE likedAt IS NOT NULL AND likedAt > 0
        ORDER BY E.timestamp ASC
        LIMIT :limit
    """

    const val SORT_FAVORITES_BY_ALBUM_NAME = """
        SELECT DISTINCT S.*
        FROM Song S
        LEFT JOIN SongAlbumMap sam ON sam.songId = S.id
        LEFT JOIN Album A ON A.id = sam.albumId
        WHERE likedAt IS NOT NULL AND likedAt > 0
        ORDER BY 
            CASE 
                WHEN A.title LIKE '$MODIFIED_PREFIX%' THEN SUBSTR(A.title, LENGTH('$MODIFIED_PREFIX') + 1)
                ELSE A.title
            END
        LIMIT :limit
    """
}
