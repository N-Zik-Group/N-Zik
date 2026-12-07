package app.n_zik.android.playback.services

import android.net.Uri
import android.os.Bundle
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.models.QueuedMediaItem
import app.n_zik.android.core.database.Database
import app.n_zik.android.playback.services.automotive.models.SessionMediaItemMapper.ORIGINAL_ARTWORK_SOURCE_EXTRA
import kotlinx.coroutines.runBlocking
import org.robolectric.Robolectric

@UnstableApi
internal object PersistentQueueTestFixtures {
    fun savedQueueAfterWrites(): List<QueuedMediaItem> = runBlocking { Database.readSavedQueue() }

    fun service(player: ExoPlayer) = Robolectric.buildService(PlayerServiceModern::class.java).get().apply {
        this.player = player
        setField("isPersistentQueueEnabled", true)
    }

    fun PlayerServiceModern.setField(name: String, value: Any) {
        PlayerServiceModern::class.java.getDeclaredField(name).apply {
            isAccessible = true
            set(this@setField, value)
        }
    }

    fun row(mediaId: String, position: Long? = null, id: Long = 0) =
        QueuedMediaItem(id = id, mediaItem = mediaItem(mediaId), position = position)

    fun providerUri(path: String) = Uri.parse("content://${ArtworkContentProvider.AUTHORITY}/$path")

    fun mediaItem(
        id: String,
        artwork: Uri? = null,
        original: String? = null,
        modified: Boolean = false,
        albumId: String? = null,
    ): MediaItem =
        MediaItem.Builder().setMediaId(id).setMediaMetadata(MediaMetadata.Builder()
            .setTitle(id)
            .setArtworkUri(artwork)
            .setExtras(Bundle().apply {
                putString(ORIGINAL_ARTWORK_SOURCE_EXTRA, original)
                putBoolean("isCoverModified", modified)
                putString("albumId", albumId)
            })
            .build()).build()
}
