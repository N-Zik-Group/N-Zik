package app.n_zik.android.app.navigation.tabs.collection

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import app.n_zik.android.feature.library.options.BuiltInPlaylist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.cache.StreamingCacheReaders
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@UnstableApi
class SmartTrashCachedSongsTest {
    private val streamingCache = mockk<Cache>(relaxUnitFun = true)
    private val song = Song(id = "shared", title = "Cached and downloaded", durationText = null, thumbnailUrl = null)

    @Test
    fun `cached trash can clear streaming data when the visible rows are empty`() {
        assertTrue(isGlobalStreamingCleanup(BuiltInPlaylist.Offline, selectionActive = false))
        assertTrue(canUseSmartTrash(BuiltInPlaylist.Offline, selectionActive = false, hasRows = false, hasStreamingData = true))
        assertFalse(canUseSmartTrash(BuiltInPlaylist.Offline, selectionActive = false, hasRows = true, hasStreamingData = false))
    }

    @Test
    fun `selection uses only eligible selected rows even when streaming data exists`() {
        assertFalse(isGlobalStreamingCleanup(BuiltInPlaylist.Offline, selectionActive = true))
        assertFalse(canUseSmartTrash(BuiltInPlaylist.Offline, selectionActive = true, hasRows = false, hasStreamingData = true))
        assertTrue(canUseSmartTrash(BuiltInPlaylist.Offline, selectionActive = true, hasRows = true, hasStreamingData = true))
    }

    @Test
    fun `cached cleanup removes the selected streaming key once`() {
        removeCachedSongs(streamingCache, listOf(song, song))

        verify(exactly = 1) { streamingCache.removeResource(song.id) }
    }

    @Test
    fun `cached cleanup leaves the entire selection alone while one song is being read`() {
        StreamingCacheReaders.acquire(streamingCache, song.id).use {
            assertThrows(IllegalStateException::class.java) {
                removeCachedSongs(streamingCache, listOf(song, song.copy(id = "other")))
            }
        }

        verify(exactly = 0) { streamingCache.removeResource(any()) }
    }
}
