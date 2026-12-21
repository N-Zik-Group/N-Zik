package app.n_zik.android.playback.services.streaming

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity

@RunWith(RobolectricTestRunner::class)
class PlaybackDataStoreTest {
    @Test
    fun `bounded clients belong to one profile generation and ignore legacy rows`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("playback_data", Context.MODE_PRIVATE).edit()
            .putString("stream_client_old", "other").apply()
        val owner = ProfileStorageIdentity("one", "generation")
        val memory = playbackMetadataCache<String>()
        repeat(PLAYBACK_METADATA_LIMIT + 10) {
            memory["video$it"] = "client"
            PlaybackDataStore.save(context, owner, "video$it", "client")
        }
        assertEquals(PLAYBACK_METADATA_LIMIT, memory.size)
        assertFalse("video0" in memory)
        assertEquals(memory.keys, PlaybackDataStore.loadStreamClients(context, owner).keys)
        assertTrue(PlaybackDataStore.loadStreamClients(context, owner.copy(id = "two")).isEmpty())
        assertTrue(PlaybackDataStore.loadStreamClients(context, owner.copy(generation = "new")).isEmpty())
    }
}
