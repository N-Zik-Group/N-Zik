package app.n_zik.android.integration.discord.presence

import java.util.Collections
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import io.mockk.unmockkAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.resetMain
import org.junit.jupiter.api.AfterEach

@OptIn(ExperimentalCoroutinesApi::class)
internal abstract class DiscordPresenceMainThreadTestBase {
    protected val managers = mutableListOf<DiscordPresenceManager>()
    protected val ioScopes = mutableListOf<CoroutineScope>()

    protected val providerThreads = Collections.synchronizedList(mutableListOf<Thread>())

    @AfterEach
    fun tearDown() {
        managers.forEach { it.onStop() }
        managers.clear()
        ioScopes.forEach { it.cancel() }
        ioScopes.clear()
        providerThreads.clear()
        Dispatchers.resetMain()
        unmockkAll()
    }

    protected fun drainUntil(mainScheduler: TestCoroutineScheduler, calls: Int) {
        val deadline = System.currentTimeMillis() + DRAIN_BUDGET_MS
        while (providerThreads.size < calls && System.currentTimeMillis() < deadline) {
            mainScheduler.runCurrent()
            Thread.sleep(5)
        }
    }

    companion object {
        /** Wall-clock budget per drain - generous enough for a loaded CI runner. */
        const val DRAIN_BUDGET_MS = 15_000L
    }

    protected fun mediaItem(
        id: String = "dQw4w9WgXcQ",
        title: String = "Song",
        artist: String = "Artist",
        album: String = "Album",
    ): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .build()
        )
        .build()
}
