package app.n_zik.android.data.profiles.storage

import android.content.Context
import java.io.File

import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.isProfileIdSafe

internal const val PLAYLIST_THUMBNAIL_ROOT = "playlist-thumbnails"
internal const val LEGACY_PLAYLIST_THUMBNAIL_DIR = "thumbnail"
internal val playlistThumbnailName = Regex("playlist_[0-9]+")

internal fun playlistThumbnailProfile(context: Context): String =
    boundProcessStorageIdentity()?.id ?: getActiveProfile(context)

internal fun playlistThumbnailDir(context: Context, profile: String): File {
    require(profile.isNotBlank() && isProfileIdSafe(profile))
    return context.filesDir.canonicalFile.resolve("$PLAYLIST_THUMBNAIL_ROOT/$profile").also {
        require(it.canonicalFile == it) { "Invalid playlist thumbnail directory" }
    }
}

internal fun ownedPlaylistThumbnail(context: Context, profile: String, name: String): File {
    require(playlistThumbnailName.matches(name))
    return playlistThumbnailDir(context, profile).resolve(name).also {
        require(it.canonicalFile == it) { "Invalid playlist thumbnail path" }
    }
}

/** A zero-byte scoped file records removal and suppresses the unowned legacy fallback. */
internal fun findPlaylistThumbnail(
    context: Context,
    playlistId: Long,
    profile: String = playlistThumbnailProfile(context),
): File? = runCatching {
    val name = "playlist_$playlistId"
    val owned = ownedPlaylistThumbnail(context, profile, name)
    if (owned.exists()) {
        owned.takeIf { it.isFile && it.length() > 0L }
    } else {
        val legacy = context.filesDir.canonicalFile.resolve("$LEGACY_PLAYLIST_THUMBNAIL_DIR/$name")
        legacy.takeIf { it.canonicalFile == it && it.isFile && it.length() > 0L }
    }
}.getOrNull()
