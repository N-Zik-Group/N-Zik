package app.n_zik.android.data.database.queries

internal const val ALBUMS_BY_ARTIST = """
        SELECT DISTINCT A.*
        FROM Album A
        JOIN SongAlbumMap sam ON sam.albumId = A.id
        JOIN Song S ON S.id = sam.songId
        JOIN SongArtistMap saa ON saa.songId = sam.songId
        WHERE saa.artistId = :artistId
          AND S.totalPlayTimeMs >= 1
        ORDER BY A.ROWID
    """

internal const val TOP_ALBUMS_BY_ARTIST = """
        SELECT A.*
        FROM Album A
        JOIN SongAlbumMap sam ON sam.albumId = A.id
        JOIN SongArtistMap saa ON saa.songId = sam.songId
        LEFT JOIN Event E ON E.songId = sam.songId
        WHERE saa.artistId = :artistId
        GROUP BY A.id
        HAVING IFNULL(SUM(E.playtime), 0) >= 1
        ORDER BY IFNULL(SUM(E.playtime), 0) DESC
        LIMIT :limit
    """

internal const val BOOKMARKED_ALBUM_COUNT_BY_ARTIST = """
        SELECT COUNT(DISTINCT A.id)
        FROM Album A
        JOIN SongAlbumMap sam ON sam.albumId = A.id
        JOIN SongArtistMap saa ON saa.songId = sam.songId
        WHERE saa.artistId = :artistId
          AND A.bookmarkedAt IS NOT NULL
    """

internal const val TOP_SONGS_BY_ARTIST = """
        SELECT DISTINCT S.*
        FROM SongArtistMap sam
        JOIN Song S ON S.id = sam.songId
        WHERE sam.artistId = :artistId
        ORDER BY S.totalPlayTimeMs DESC
        LIMIT :limit
    """
