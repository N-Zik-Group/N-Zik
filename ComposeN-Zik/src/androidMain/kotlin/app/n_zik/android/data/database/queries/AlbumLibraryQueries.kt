package app.n_zik.android.data.database.queries

internal const val ALL_BOOKMARKED_ALBUMS = """
        SELECT DISTINCT *
        FROM Album
        WHERE bookmarkedAt IS NOT NULL
        ORDER BY ROWID
        LIMIT :limit
    """

internal const val ALL_LIBRARY_ALBUMS = """
        SELECT DISTINCT A.*
        FROM Album A
        JOIN SongAlbumMap sam ON sam.albumId = A.id
        JOIN Song S ON S.id = sam.songId
        WHERE S.totalPlayTimeMs >= 1 OR S.likedAt IS NOT NULL OR S.id LIKE 'local:%'
        ORDER BY A.ROWID
        LIMIT :limit
    """

internal const val ALL_TRACKS_IN_LIBRARY_ALBUMS = """
        SELECT DISTINCT S.*
        FROM SongAlbumMap sam
        JOIN Album A ON A.id = sam.albumId
        JOIN Song S ON S.id = sam.songId
        WHERE A.id IN (
            SELECT DISTINCT A2.id
            FROM Album A2
            JOIN SongAlbumMap sam2 ON sam2.albumId = A2.id
            JOIN Song S2 ON S2.id = sam2.songId
            WHERE S2.totalPlayTimeMs >= 1 OR S2.likedAt IS NOT NULL OR S2.id LIKE 'local:%'
        )
        ORDER BY S.ROWID
        LIMIT :limit
    """

internal const val ALBUMS_WITHOUT_MUSICBRAINZ_DATA = """
        SELECT DISTINCT *
        FROM Album
        WHERE mbId IS NULL
        AND title IS NOT NULL
        AND authorsText IS NOT NULL
        AND (
            bookmarkedAt IS NOT NULL
            OR id IN (
                SELECT DISTINCT A2.id
                FROM Album A2
                JOIN SongAlbumMap sam2 ON sam2.albumId = A2.id
                JOIN Song S2 ON S2.id = sam2.songId
                WHERE S2.totalPlayTimeMs >= 1 OR S2.likedAt IS NOT NULL OR S2.id LIKE 'local:%'
            )
        )
        ORDER BY
            CASE WHEN bookmarkedAt IS NULL THEN 1 ELSE 0 END ASC,
            bookmarkedAt DESC
        LIMIT :limit
    """
