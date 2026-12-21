package app.n_zik.android.components.menu.player

import android.app.Application
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.models.Song
import app.n_zik.android.core.metadata.renamedSongTitle
import app.n_zik.android.utils.media.isExplicit
import app.n_zik.android.utils.media.podcastBrowseId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class PlayerMenuMediaItemTest {
    @Test
    fun `committed song replaces display fields while preserving playback configuration and extras`() {
        val original = MediaItem.Builder().setMediaId("queue/occurrence")
            .setUri("https://provider/playback").setCustomCacheKey("canonical-song")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Stale title")
                .setAlbumTitle("Provider album").setArtworkData(byteArrayOf(1, 2), null)
                .setExtras(Bundle().apply { putString("providerToken", "session"); putBoolean("is_explicit", true) }).build())
            .build()
        val song = Song("canonical-song", "modified:New title", "New artist", "4:00", "https://provider/new-cover")
        val current = playerMenuMediaItem(original, song)
        assertEquals(song.id, playerMenuSongId(original))
        assertEquals(song.id, current.mediaId)
        assertEquals(original.localConfiguration, current.localConfiguration)
        assertEquals("New title", current.mediaMetadata.title)
        assertEquals("New artist", current.mediaMetadata.artist)
        assertEquals("Provider album", current.mediaMetadata.albumTitle)
        assertEquals(Uri.parse(song.thumbnailUrl), current.mediaMetadata.artworkUri)
        assertNull(current.mediaMetadata.artworkData)
        assertEquals("session", current.mediaMetadata.extras?.getString("providerToken"))
        assertTrue(current.isExplicit)
        val cleared = song.copy(title = renamedSongTitle(song.title, "New title", explicitChoice = false))
        val manuallyCleared = playerMenuMediaItem(current, cleared)
        assertFalse(manuallyCleared.isExplicit)
        assertTrue(playerMenuMediaItem(manuallyCleared, song).isExplicit)
    }
    @Test
    fun `menu playback retains official video flags and provider identity`() {
        val artistId = "UC0000000000000000000000"
        val extras = Bundle().apply {
            putBoolean("isVideo", true)
            putBoolean("isOfficialMusicVideo", true)
            putString("albumId", "MPREbExample")
            putString("podcastBrowseId", "MPSPexample")
            putStringArrayList("artistIds", arrayListOf(artistId))
        }
        val provider = MediaItem.Builder().setMediaId("abcdefghijk").setUri("abcdefghijk")
            .setMediaMetadata(MediaMetadata.Builder().setExtras(extras).build())
            .build()

        val current = playerMenuMediaItem(provider, Song("abcdefghijk", "Video", "Artist", "2:00", null))

        assertTrue(current.mediaMetadata.extras?.getBoolean("isVideo") == true)
        assertTrue(current.mediaMetadata.extras?.getBoolean("isOfficialMusicVideo") == true)
        assertEquals("MPREbExample", current.mediaMetadata.extras?.getString("albumId"))
        assertEquals("MPSPexample", current.podcastBrowseId)
        assertEquals(listOf(artistId), current.mediaMetadata.extras?.getStringArrayList("artistIds"))
    }

}
