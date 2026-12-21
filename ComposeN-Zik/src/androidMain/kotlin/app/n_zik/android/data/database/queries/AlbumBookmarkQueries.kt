package app.n_zik.android.data.database.queries

internal const val IS_ALBUM_BOOKMARKED = """
        SELECT${" "}
            CASE
                WHEN bookmarkedAt IS NOT NULL THEN 1${"   "}
                ELSE 0
            END
        FROM Album
        WHERE id = :albumId${" "}
    """

internal const val TOGGLE_ALBUM_BOOKMARK = """
        UPDATE Album
        SET bookmarkedAt =${" "}
            CASE${" "}
                WHEN bookmarkedAt IS NULL THEN strftime('%s', 'now') * 1000
                ELSE NULL
            END,
            lastFetch =${" "}
            CASE${" "}
                WHEN bookmarkedAt IS NULL THEN NULL
                ELSE lastFetch
            END
        WHERE id = :albumId
    """

internal const val SET_ALBUM_BOOKMARK_STATE = """
        UPDATE Album
        SET bookmarkedAt =${" "}
            CASE${" "}
                WHEN :bookmarked = 1 THEN strftime('%s', 'now') * 1000
                ELSE NULL
            END,
            dislikedAt =${" "}
            CASE${" "}
                WHEN :bookmarked = 1 THEN NULL
                ELSE dislikedAt
            END,
            lastFetch =${" "}
            CASE${" "}
                WHEN :bookmarked = 1 AND bookmarkedAt IS NULL THEN NULL
                ELSE lastFetch
            END
        WHERE id = :albumId
    """

internal const val SET_ALBUM_LIKE_STATE = """
        UPDATE Album
        SET bookmarkedAt =
            CASE
                WHEN :bookmarked = 1 THEN strftime('%s', 'now') * 1000
                ELSE NULL
            END,
            dislikedAt =
            CASE
                WHEN :disliked = 1 THEN strftime('%s', 'now') * 1000
                ELSE NULL
            END
        WHERE id = :albumId
    """

internal const val ROTATE_ALBUM_LIKE_STATE = """
        UPDATE Album
        SET
            bookmarkedAt = CASE
                WHEN dislikedAt IS NULL AND bookmarkedAt IS NULL THEN strftime('%s', 'now') * 1000
                WHEN dislikedAt IS NULL THEN NULL
                ELSE NULL
            END,
            dislikedAt = CASE
                WHEN dislikedAt IS NULL AND bookmarkedAt IS NOT NULL THEN strftime('%s', 'now') * 1000
                WHEN dislikedAt IS NOT NULL THEN NULL
                ELSE NULL
            END,
            lastFetch = CASE
                WHEN dislikedAt IS NULL AND bookmarkedAt IS NULL THEN NULL
                ELSE lastFetch
            END
        WHERE id = :albumId
    """

internal const val ALBUM_LIKE_STATE = """
        SELECT CASE
            WHEN dislikedAt IS NOT NULL THEN 0
            WHEN bookmarkedAt IS NOT NULL THEN 1
            ELSE NULL
        END
        FROM Album
        WHERE id = :albumId
    """

internal const val ALBUM_BOOKMARK_STATES = """
        SELECT id as albumId,
            CASE
                WHEN dislikedAt IS NOT NULL THEN 0
                WHEN bookmarkedAt IS NOT NULL THEN 1
                ELSE NULL
            END as bookmarkState
        FROM Album
        WHERE id IN (:albumIds)
    """
