package app.n_zik.android.data.database.writes

import app.n_zik.android.models.Song
import timber.log.Timber
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import app.n_zik.android.data.database.writes.InsertIgnoreReconcileTestFixtures.existingSong
import app.n_zik.android.core.media.ARTIST_LINKED_NAMES_EXTRA
import app.n_zik.android.core.media.asSong
import io.mockk.every
import io.mockk.mockkStatic

internal object InsertIgnoreReconcileTestFixtures {
    fun existingSong() = Song(id = "s1", title = "Song", durationText = null, thumbnailUrl = null)

    fun existingSongWithArtists(artistsText: String) = Song(
        id = "s1", title = "Song", artistsText = artistsText,
        durationText = null, thumbnailUrl = null
    )

    class DatabaseCaptureTree(val captured: MutableList<String>) : Timber.Tree() {
        override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
            if (tag == "Database") captured += message
        }
    }

    fun mediaItemWithAuthors(extras: Bundle, names: List<String>, ids: List<String>): MediaItem {
        every { extras.getStringArrayList("artistNames") } returns ArrayList(names)
        every { extras.getStringArrayList("artistIds") } returns ArrayList(ids)
        every { extras.getStringArrayList(ARTIST_LINKED_NAMES_EXTRA) } returns null
        // Platform-type default of a relaxed Bundle mock is "" (not null) - pin it so
        // the album branch stays out of the test
        every { extras.getString("albumId") } returns null
        val metadata = MediaMetadata.Builder()
            .setExtras(extras)
            .build()
        mockkStatic("app.n_zik.android.core.media.MediaModelConversionsKt")
        every { any<MediaItem>().asSong } returns existingSong()
        return MediaItem.Builder()
            .setMediaId("s1")
            .setMediaMetadata(metadata)
            .build()
    }

    fun mediaItemWithNamesOnly(extras: Bundle, names: List<String>): MediaItem {
        every { extras.getStringArrayList("artistNames") } returns ArrayList(names)
        // No browse IDs: forces the names-only branch
        every { extras.getStringArrayList("artistIds") } returns null
        every { extras.getStringArrayList(ARTIST_LINKED_NAMES_EXTRA) } returns null
        every { extras.getString("albumId") } returns null
        val metadata = MediaMetadata.Builder()
            .setExtras(extras)
            .build()
        mockkStatic("app.n_zik.android.core.media.MediaModelConversionsKt")
        every { any<MediaItem>().asSong } returns existingSong()
        return MediaItem.Builder()
            .setMediaId("s1")
            .setMediaMetadata(metadata)
            .build()
    }
}
