package app.n_zik.android.playback.services.automotive.session.selection

import android.content.Context
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.data.ondevice.scanDeviceLibrary
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.automotive.browse.handlers.autoOriginParent
import app.n_zik.android.playback.services.automotive.models.access.AutoAccessPolicy
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import app.n_zik.android.playback.services.isLocal
import timber.log.Timber

/** These home categories publish local rows only while they belong to the profile scan. */
internal fun usesScannedAutoTracks(parent: String): Boolean = when (autoOriginParent(parent)) {
    AutoSessionConstants.ID_SONGS_ALL, AutoSessionConstants.ID_SONGS_ONDEVICE,
    AutoSessionConstants.ID_SONGS_FAVORITES, AutoSessionConstants.ID_SONGS_DISLIKED,
    AutoSessionConstants.ID_SONGS_TOP, AutoSessionConstants.ID_SONGS_HISTORY,
    AutoSessionConstants.ID_QUICK_PICKS -> true
    else -> false
}

internal suspend fun retainScannedAutoSongs(context: Context, songs: List<Song>): List<Song> {
    if (songs.none { it.isLocal }) return songs
    val present = context.scanDeviceLibrary().songIds
    return songs.filter { !it.isLocal || it.id in present }
}

internal suspend fun retainScannedAutoTracks(context: Context, items: List<IndexedValue<MediaItem>>): List<IndexedValue<MediaItem>> {
    if (items.none { AutoAccessPolicy.canonicalId(it.value).startsWith(LOCAL_KEY_PREFIX) }) return items
    val present = context.scanDeviceLibrary().songIds
    return items.filter { (_, item) ->
        val id = AutoAccessPolicy.canonicalId(item)
        !id.startsWith(LOCAL_KEY_PREFIX) || id in present
    }
}

/** Album and playlist details may contain local tracks outside the profile's scanned folders. */
internal fun retainAvailableLocalTracks(
    context: Context,
    items: List<IndexedValue<MediaItem>>,
): List<IndexedValue<MediaItem>> {
    val localIds = items.asSequence().map { it.value }.filter { it.isLocal }
        .map { it.mediaId.removePrefix(LOCAL_KEY_PREFIX) }.distinct().toList()
    if (localIds.isEmpty()) return items

    val availableIds = hashSetOf<String>()
    val column = MediaStore.Audio.Media._ID
    try {
        for (batch in localIds.chunked(500)) {
            val placeholders = batch.joinToString(",") { "?" }
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, arrayOf(column),
                "$column IN ($placeholders)", batch.toTypedArray(), null,
            )?.use { cursor ->
                while (cursor.moveToNext()) availableIds.add(LOCAL_KEY_PREFIX + cursor.getLong(0))
            }
        }
    } catch (error: SecurityException) {
        Timber.tag("AutoLocalTracks").w(error, "Audio access denied during queue selection")
        return items.filterNot { it.value.isLocal }
    }
    return items.filter { (_, item) -> !item.isLocal || item.mediaId in availableIds }
}
