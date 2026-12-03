package app.n_zik.android.playback.services

/** Identifies missing metadata and records when a session label was generated for a local song. */
object SessionMetadataFallbacks {
    internal const val LOCAL_TITLE_FALLBACK_EXTRA = "app.n_zik.android.session.LOCAL_TITLE_FALLBACK"
    internal const val LOCAL_ARTIST_FALLBACK_EXTRA = "app.n_zik.android.session.LOCAL_ARTIST_FALLBACK"

    /** Treats the legacy literal null as missing alongside absent and blank text. */
    fun needsFallback(text: CharSequence?): Boolean =
        text.isNullOrBlank() || text.toString() == "null"
}
