package app.n_zik.android.core.database.queries

internal const val IS_SONG_LIKED = """
        SELECT COALESCE(
            (
                SELECT likedAt IS NOT NULL AND likedAt > 0
                FROM Song${" "}
                WHERE id = :songId
            )
            , 0
        )${" "}
    """

internal const val IS_SONG_LIKED_DIRECT = "SELECT COALESCE(likedAt IS NOT NULL AND likedAt > 0, 0) FROM Song WHERE id = :songId"

internal const val FIND_LIKED_SONG_IDS = "SELECT id FROM Song WHERE id IN (:songIds) AND likedAt > 0"

internal const val SONG_LIKE_STATE = """
        SELECT${" "}
            CASE${" "}
                WHEN likedAt > 0 THEN 1
                WHEN likedAt = -1 THEN 0
                ELSE NULL${" "}
            END${" "}
        FROM Song${" "}
        WHERE id = :songId
    """

internal const val SONG_LIKE_STATES = """
        SELECT id as songId,
            CASE${" "}
                WHEN likedAt > 0 THEN 1
                WHEN likedAt = -1 THEN 0
                ELSE NULL${" "}
            END as likeState
        FROM Song${" "}
        WHERE id IN (:songIds)
    """

internal const val ROTATE_SONG_LIKE_STATE = """
        UPDATE Song${"  "}
        SET likedAt =${" "}
            CASE${"  "}
                WHEN likedAt IS NULL THEN strftime('%s', 'now') * 1000
                WHEN likedAt > 0 THEN -1
                ELSE NULL
            END${"  "}
        WHERE id = :songId
    """

internal const val CLEAR_ALL_DISLIKED_SONGS = "UPDATE Song SET likedAt = NULL WHERE likedAt = -1"

internal const val TOGGLE_SONG_DISLIKE = """
        UPDATE Song
        SET likedAt =${" "}
            CASE
                WHEN likedAt = -1 THEN NULL
                WHEN likedAt IS NULL THEN -1
                ELSE -1
            END
        WHERE id = :songId
    """

internal const val TOGGLE_SONG_LIKE = """
        UPDATE Song
        SET likedAt =${" "}
            CASE${" "}
                WHEN likedAt IS NOT NULL THEN NULL
                ELSE strftime('%s', 'now') * 1000
            END
        WHERE id = :songId
    """

internal const val SET_SONG_LIKE_STATE = """
        UPDATE Song
        SET likedAt =${" "}
            CASE
                WHEN :likeState = 0 THEN -1
                WHEN :likeState = 1 THEN strftime('%s', 'now') * 1000${" "}
                ELSE :likeState${" "}
            END
        WHERE id = :songId
    """

internal const val SET_SONG_LIKED_AT = "UPDATE Song SET likedAt = :likedAt WHERE id = :songId"

internal const val SONG_LIKED_AT = "SELECT likedAt FROM Song WHERE id = :songId"
