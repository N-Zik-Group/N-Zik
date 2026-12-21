package app.n_zik.android.feature.profiles.screen

import java.io.File
import java.io.IOException

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import timber.log.Timber

import app.n_zik.android.design.glass.profile.GlassProfilePreferences
import app.n_zik.android.design.image.keepsOriginalArtwork
import app.n_zik.android.design.image.writeOwnedImageAtomically
import app.n_zik.android.data.backup.archive.ProfileStateArchive
import app.n_zik.android.data.profiles.preferences.clearProfileShareFlags
import app.n_zik.android.data.profiles.storage.coilImageCacheDir
import app.n_zik.android.data.profiles.storage.coversDir
import app.n_zik.android.data.profiles.storage.downloadsDir
import app.n_zik.android.data.profiles.storage.mediaCacheDir
import app.n_zik.android.data.profiles.storage.totalDirectorySize
import app.n_zik.android.core.rescue.files.RescueFiles
import app.n_zik.android.playback.services.automotive.models.artwork.ArtworkRevisions
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID

/** Directory of a profile's own files (its custom face photo lives at `<dir>/avatar.jpg`). */
fun profileDataDir(context: Context, profileId: String): File =
    File(context.filesDir, "profiles/${profileId}")

/** The custom face photo file of a profile (`filesDir/profiles/<id>/avatar.jpg`). */
fun profileAvatarFile(context: Context, profileId: String): File =
    File(profileDataDir(context, profileId), "avatar.jpg")

/** Absolute path of the profile's custom photo, null when it was never set. */
fun Context.profileAvatarSource(profileId: String): String? =
    profileAvatarFile(this, profileId).takeIf { it.exists() }?.absolutePath

/** Purges the profile's own files (profile deletion). */
fun deleteProfileAvatar(context: Context, profileId: String) {
    runCatching { profileDataDir(context, profileId).deleteRecursively() }
        .onFailure { Timber.tag("ProfileCard").w(it, "Could not purge the profile files of %s", profileId) }
}

/** Purges the profile's separate stores and sharing flags while preserving the shared base stores. */
fun purgeProfileData(context: Context, profileId: String) {
    if (profileId != DEFAULT_PROFILE_ID) GlassProfilePreferences.delete(context, profileId)
    RescueFiles.deleteProfileDataFiles(context, profileId)
    context.clearProfileShareFlags(profileId)
}

/** Removes the custom photo while preserving the profile's other files. */
fun removeProfileAvatarFile(context: Context, profileId: String) {
    val removed = runCatching { profileAvatarFile(context, profileId).delete() }
        .onFailure { Timber.tag("ProfileCard").w(it, "Could not remove the profile photo of %s", profileId) }
    if (removed.getOrNull() == true) profileFaceUpdateTrigger++
}

/** Longest side of a re-encoded face photo in pixels. */
const val AVATAR_MAX_SIDE_PX = 512

/** JPEG quality of the re-encoded face photo. */
const val AVATAR_JPEG_QUALITY = 85

/** Saves a gallery photo for backup. Call on the DATA dispatcher. Returns false on read, decode, or write failure. */
suspend fun saveProfileAvatarFromUri(context: Context, profileId: String, uri: Uri): Boolean =
    runCatching {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IOException("Cannot open the picked image")
        val file = profileAvatarFile(context, profileId)
        if (keepsOriginalArtwork(context, profileId)) {
            require(ProfileStateArchive.isValidAvatar(bytes)) { "Image exceeds profile backup limits or uses an unsupported format" }
            writeOwnedImageAtomically(file) { it.write(bytes) }
            ArtworkRevisions.invalidateFile(file)
            profileFaceUpdateTrigger++
            return@runCatching
        }
        val source = decodeLimitedBitmap(bytes, AVATAR_MAX_SIDE_PX)
            ?: throw IOException("Cannot decode the picked image")
        try {
            writeOwnedImageAtomically(file) { output ->
                check(source.compress(Bitmap.CompressFormat.JPEG, AVATAR_JPEG_QUALITY, output))
            }
            ArtworkRevisions.invalidateFile(file)
            profileFaceUpdateTrigger++
        } finally {
            source.recycle()
        }
    }.onFailure { Timber.tag("ProfileCard").e(it, "Could not save the profile avatar of %s", profileId) }
        .isSuccess

/** Bounds the output via sampled decode and exact scaling. Returns null for invalid images. */
internal fun decodeLimitedBitmap(bytes: ByteArray, maxSide: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val width = bounds.outWidth
    val height = bounds.outHeight
    if (width <= 0 || height <= 0) return null
    val longest = maxOf(width, height)
    var sampleSize = 1
    while (longest / (sampleSize * 2) >= maxSide) sampleSize *= 2
    val decoded = BitmapFactory.decodeByteArray(
        bytes, 0, bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sampleSize }
    ) ?: return null
    if (decoded.width <= maxSide && decoded.height <= maxSide) return decoded
    val scale = maxSide.toFloat() / maxOf(decoded.width, decoded.height)
    val scaled = Bitmap.createScaledBitmap(
        decoded,
        (decoded.width * scale).toInt().coerceAtLeast(1),
        (decoded.height * scale).toInt().coerceAtLeast(1),
        true
    ) ?: return decoded
    decoded.recycle()
    return scaled
}

/** Plain prefs of a profile: `preferences` for the base, `preferences_<id>` otherwise. */
internal fun plainProfilePrefs(context: Context, profileId: String): SharedPreferences =
    context.getSharedPreferences(
        if (profileId == DEFAULT_PROFILE_ID) "preferences" else "preferences_$profileId",
        Context.MODE_PRIVATE,
    )

/** The plain prefs file of a profile on disk (`shared_prefs/preferences[_<id>].xml`). */
fun profilePrefsFile(context: Context, profileId: String): File =
    File(context.applicationInfo.dataDir, "shared_prefs/preferences${profileFileSuffix(profileId)}.xml")

private fun profileFileSuffix(profileId: String): String =
    if (profileId == DEFAULT_PROFILE_ID) "" else "_$profileId"

/** Cache and download sizes in bytes, with null for disabled or empty stores. */
data class ProfileDataSizes(
    val imagesBytes: Long?,
    val songCacheBytes: Long?,
    val downloadsBytes: Long?,
)

/** Walks the configured profile stores without starting the DownloadManager. Call on the DATA dispatcher. */
fun profileDataSizes(context: Context, profileId: String): ProfileDataSizes {
    val app = context.applicationContext
    return ProfileDataSizes(
        imagesBytes = runCatching {
            totalDirectorySize(coilImageCacheDir(app, profileId)) +
                totalDirectorySize(coversDir(app, profileId))
        }.getOrNull()?.takeIf { it > 0L },
        songCacheBytes = runCatching {
            mediaCacheDir(app, profileId)?.let { totalDirectorySize(it) }
        }.getOrNull()?.takeIf { it > 0L },
        downloadsBytes = runCatching {
            downloadsDir(app, profileId)?.let { totalDirectorySize(it) }
        }.getOrNull()?.takeIf { it > 0L },
    )
}
