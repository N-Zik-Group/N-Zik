package app.n_zik.android.playback.services.automotive.session

import android.content.Context
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import app.n_zik.android.playback.services.isLocal
import timber.log.Timber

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
