package app.n_zik.android.playback.services.automotive.browse.cache

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AutoCatalogueCheckpointStoreTest {
    private val owner = AutoCatalogueScope("profile", 1L)

    @Test
    fun `retains a partial result for its parent and removes it once complete`() = runTest {
        val store = AutoCatalogueCheckpointStore<String>()
        assertEquals("checkpoint", store.load(owner, "playlist/one", { true }, { it }) {
            assertNull(it)
            "checkpoint"
        })
        assertEquals("other", store.load(owner, "playlist/two", { true }, { null }) {
            assertNull(it)
            "other"
        })
        assertEquals("complete", store.load(owner, "playlist/one", { true }, { null }) {
            assertEquals("checkpoint", it)
            "complete"
        })
        store.load(owner, "playlist/one", { true }, { null }) {
            assertNull(it)
            "new"
        }
    }

    @Test
    fun `inflight old access cannot restore checkpoint after invalidation`() = runTest {
        val store = AutoCatalogueCheckpointStore<String>()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val stale = async {
            store.load(owner, "artist/id/Songs", { true }, { it }) {
                started.complete(Unit)
                release.await()
                "stale"
            }
        }
        started.await()
        store.clear()
        release.complete(Unit)
        assertNull(stale.await())
        val another = owner.copy(browseGeneration = 2L)
        store.load(another, "artist/id/Songs", { true }, { null }) {
            assertNull(it)
            "fresh"
        }
    }
}
