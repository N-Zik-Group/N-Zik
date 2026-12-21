package app.n_zik.android.feature.rewind.data

import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.junit.Assert.assertTrue
import org.junit.Before

import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.data.database.Database
import app.n_zik.android.models.Event
import app.n_zik.android.models.Song
import app.n_zik.android.core.coroutines.NzikDispatchers

internal abstract class RewindPlaylistGenerationTestBase {
    @Before
    fun initDependencies() {
        val app = ApplicationProvider.getApplicationContext<RewindGenerationTestApplication>()
        val mainApplication = mockk<MainApplication>()
        every { mainApplication.applicationContext } returns app
        Dependencies.init(mainApplication)
    }

    protected suspend fun insertSong(id: String) {
        withContext(NzikDispatchers.DATA) {
            Database.songTable.upsert(Song.makePlaceholder(id))
        }
    }

    protected suspend fun insertEvent(songId: String, timestamp: Long, playTimeMs: Long) {
        withContext(NzikDispatchers.DATA) {
            Database.eventTable.insertIgnore(Event(songId = songId, timestamp = timestamp, playTime = playTimeMs))
        }
    }

    protected suspend fun awaitPlaylistContent(name: String, expectedSongs: List<String>): Long {
        val deadline = System.currentTimeMillis() + 10_000
        while (true) {
            val id = Database.playlistTable.findByName(name).first()?.id
            val songs = id?.let { Database.songPlaylistMapTable.allSongsOf(it).first() }?.map { it.id }
                ?: emptyList()
            if (id != null && songs == expectedSongs) return id
            assertTrue(
                "timed out waiting for the rewind playlist content of \"$name\"",
                System.currentTimeMillis() < deadline
            )
            delay(50)
        }
    }

    protected suspend fun playlistIdNow(name: String): Long? =
        Database.playlistTable.findByName(name).first()?.id

    protected suspend fun songsIn(playlistId: Long): List<String> =
        Database.songPlaylistMapTable.allSongsOf(playlistId).first().map { it.id }
}
