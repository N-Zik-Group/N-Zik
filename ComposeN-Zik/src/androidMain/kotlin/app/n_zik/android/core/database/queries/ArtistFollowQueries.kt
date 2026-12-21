package app.n_zik.android.core.database.queries

internal const val TOGGLE_ARTIST_FOLLOW = """
        UPDATE Artist
        SET bookmarkedAt = CASE
            WHEN bookmarkedAt IS NULL THEN strftime('%s', 'now') * 1000
            ELSE NULL
        END,
        lastFetch = CASE
            WHEN bookmarkedAt IS NULL THEN NULL
            ELSE lastFetch
        END
        WHERE id = :artistId
    """

internal const val SET_ARTIST_FOLLOW_STATE = """
        UPDATE Artist
        SET bookmarkedAt = CASE
            WHEN :followState = 1 THEN strftime('%s', 'now') * 1000
            ELSE NULL
        END,
        dislikedAt = CASE
            WHEN :followState = 0 THEN strftime('%s', 'now') * 1000
            ELSE NULL
        END
        WHERE id = :artistId
    """

internal const val ROTATE_ARTIST_LIKE_STATE = """
        UPDATE Artist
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
            END
        WHERE id = :artistId
    """

internal const val TOGGLE_ARTIST_BOOKMARK = """
        UPDATE Artist
        SET bookmarkedAt = CASE
                WHEN bookmarkedAt IS NULL THEN strftime('%s', 'now') * 1000
                ELSE NULL
            END,
            dislikedAt = NULL
        WHERE id = :artistId
    """

internal const val ARTIST_LIKE_STATE = """
        SELECT CASE
            WHEN dislikedAt IS NOT NULL THEN 0
            WHEN bookmarkedAt IS NOT NULL THEN 1
            ELSE NULL
        END
        FROM Artist
        WHERE id = :artistId
    """

internal const val ARTIST_BOOKMARK_STATES = """
        SELECT id as artistId,
            CASE
                WHEN dislikedAt IS NOT NULL THEN 0
                WHEN bookmarkedAt IS NOT NULL THEN 1
                ELSE NULL
            END as bookmarkState
        FROM Artist
        WHERE id IN (:artistIds)
    """
