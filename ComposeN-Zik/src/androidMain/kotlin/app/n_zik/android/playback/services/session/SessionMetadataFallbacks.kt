package app.n_zik.android.playback.services.session

import androidx.media3.common.MediaMetadata

/** Tracks the provenance of generated session labels. */
object SessionMetadataFallbacks {
    internal const val LOCAL_TITLE_FALLBACK_EXTRA = "app.n_zik.android.session.LOCAL_TITLE_FALLBACK"
    internal const val LOCAL_ARTIST_FALLBACK_EXTRA = "app.n_zik.android.session.LOCAL_ARTIST_FALLBACK"

    internal val MediaMetadata.playbackTitleTag: String?
        get() = playbackTag(title, extras?.getBoolean(LOCAL_TITLE_FALLBACK_EXTRA) == true)

    internal val MediaMetadata.playbackArtistTag: String?
        get() = playbackTag(artist, extras?.getBoolean(LOCAL_ARTIST_FALLBACK_EXTRA) == true)

    internal fun playbackTag(text: CharSequence?, generated: Boolean): String? =
        text?.toString()?.takeUnless { generated || needsFallback(it) }

    /** Treats the legacy literal null as missing alongside absent and blank text. */
    fun needsFallback(text: CharSequence?): Boolean =
        text.isNullOrBlank() || text.toString() == "null"
}
