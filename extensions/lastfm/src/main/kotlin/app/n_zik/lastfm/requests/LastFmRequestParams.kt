// Keep the JVM owner used by callers of the top-level builders.
@file:JvmName("LastFmKt")

package app.n_zik.lastfm.requests

/** Assembles unsigned Now Playing form fields before session authentication. */
fun nowPlayingParams(
    artist: String,
    track: String,
    album: String?,
    duration: Long,
    apiKey: String
): MutableMap<String, String> =
    mutableMapOf(
        "method" to "track.updateNowPlaying",
        "artist" to artist,
        "track" to track,
        "api_key" to apiKey,
        "format" to "json"
    ).apply {
        album?.takeIf { it.isNotBlank() }?.let { this["album"] = it }
        if (duration > 0L) this["duration"] = duration.toString()
    }

/** Assembles unsigned scrobble form fields before session authentication. */
fun scrobbleParams(
    artist: String,
    track: String,
    timestamp: Long,
    album: String?,
    duration: Long,
    apiKey: String
): MutableMap<String, String> =
    mutableMapOf(
        "method" to "track.scrobble",
        "artist[0]" to artist,
        "track[0]" to track,
        "timestamp[0]" to timestamp.toString(),
        "api_key" to apiKey,
        "format" to "json"
    ).apply {
        album?.takeIf { it.isNotBlank() }?.let { this["album[0]"] = it }
        if (duration > 0L) this["duration[0]"] = duration.toString()
    }
