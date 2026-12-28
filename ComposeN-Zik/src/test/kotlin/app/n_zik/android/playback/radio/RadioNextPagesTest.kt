package app.n_zik.android.playback.radio

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint

class RadioNextPagesTest {
    @Test
    fun onlyAdvancedGeneratedPagesUseSeedBudgetAndBufferedMediaNeverRetry() {
        val cursor = RadioPageCursor(null, "next", setOf("first"), generated = true)
        val buffered = BufferedRadioPage(null, true, emptyList(), cursor)
        val batch = RadioPageBatch(null, emptyList(), cursor, generated = true)
        assertEquals(2, batch.remainingSeedPages(null, 3))
        assertEquals(3, batch.remainingSeedPages(cursor, 3))
        assertEquals(3, batch.remainingSeedPages(buffered, 3))
        assertEquals(3, batch.copy(generated = false).remainingSeedPages(null, 3))
        assertFalse(buffered.shouldRetrySeed(null, true, true, 3))
        assertFalse(cursor.shouldRetrySeed(cursor, true, true, 3))
        assertFalse(cursor.shouldRetrySeed(cursor, false, true, 0))
        assertFalse(cursor.shouldRetrySeed(cursor, false, false, 1))
        assertTrue(cursor.shouldRetrySeed(cursor, false, true, 1))
        assertTrue(cursor.shouldRetrySeed(null, true, false, 0))
        assertTrue(RadioInitialRetry(null).shouldRetrySeed(null, false, false, 0))
        assertTrue(cursor.copy(generated = false).shouldRetrySeed(null, false, false, 0))
    }

    @Test
    fun `only implicit seed panels try a mix and keep the seed once`() = runTest {
        val calls = mutableListOf<String?>()
        val seed = Innertube.NextPage(page("seed", null), "atypical")
        val next = requireNotNull(page("new", null).items).single()
        val first = requireNotNull(seed.itemsPage?.items).single()
        suspend fun load(id: String?) = loadUpNextPages("seed", id, null, initialPage = { requested ->
            calls += requested
            Result.success(if (requested == "RDAMVMseed") {
                Innertube.NextPage(Innertube.ItemsPage(listOf(next, first, first), null), "odd")
            } else seed)
        }) { true }
        assertEquals(listOf("seed", "new"), load(null).songs.map { it.key })
        assertEquals(listOf("seed"), load("PLfixed").songs.map { it.key })
        assertEquals(listOf(null, "RDAMVMseed", "PLfixed"), calls)
    }

    @Test
    fun `a missing panel only triggers a fallback mix for automatic single song playback`() = runTest {
        val calls = mutableListOf<String?>()
        suspend fun load(id: String?, recover: Boolean) = loadUpNextPages(
            "seed", id, null, recoverEmptySeed = recover,
            initialPage = { requested ->
                calls += requested
                Result.success(
                    if (requested == "RDAMVMseed") Innertube.NextPage(page("next", null), requested)
                    else Innertube.NextPage(null, requested)
                )
            },
        ) { true }
        assertEquals(listOf("next"), load(null, true).songs.map { it.key })
        assertTrue(load(null, false).songs.isEmpty())
        assertTrue(load("PLfixed", true).songs.isEmpty())
        assertEquals(listOf(null, "RDAMVMseed", null, "PLfixed"), calls)
    }

    @Test
    fun `an anonymous song after another track is a new occurrence`() = runTest {
        fun song(id: String) = requireNotNull(page(id, null).items).single()
        val initial = Innertube.ItemsPage(listOf(song("A"), song("B")), "next")
        val batch = collectUpNextPages(initial, "PLtest", false, null, { true }) {
            Result.success(Innertube.ItemsPage(listOf(song("C"), song("A")), null))
        }
        assertEquals(listOf("A", "B", "C", "A"), batch.songs.map { it.key })
    }

    @Test
    fun `finite panel keeps repeated occurrences including distinct playlist entries across pages`() = runTest {
        val first = requireNotNull(page("repeat", null).items).single()
        val second = first.copy(setVideoId = "second")
        val initial = Innertube.ItemsPage(listOf(first, first), "next")
        val batch = collectUpNextPages(initial, "PLtest", false, null, { true }) {
            Result.success(Innertube.ItemsPage(listOf(second), null))
        }
        assertEquals(listOf(first, first, second), batch.songs)
    }

    @Test
    fun `finite panel continues past empty and repeated rows and retries the failed token`() = runTest {
        val seen = mutableListOf<String>()
        val batch = collectUpNextPages(page("one", "a"), "PLtest", false, null, { true }) { token ->
            seen += token
            when (token) {
                "a" -> Result.success(page(null, "b"))
                "b" -> Result.success(page("one", "c"))
                "c" -> Result.success(page("two", "d"))
                else -> Result.failure(IllegalStateException("Unavailable"))
            }
        }
        assertEquals(listOf("a", "b", "c", "d"), seen)
        assertTrue(batch.finiteIncomplete)
        assertTrue(batch.songs.isEmpty())
        assertEquals(listOf("one", "two"), batch.cursor?.finitePrefix?.map { it.key })
        assertEquals("d", batch.cursor?.token)

        val resumed = collectUpNextPages(null, batch.playlistId, false, batch.cursor, { true }) { token ->
            assertEquals("d", token)
            Result.success(page("three", null))
        }
        assertEquals(listOf("one", "two", "three"), resumed.songs.map { it.key })
        assertNull(resumed.cursor)
    }

    @Test
    fun `finite panel does not publish an interrupted prefix when a continuation cycles`() = runTest {
        val requested = mutableListOf<String>()
        val batch = collectUpNextPages(page("one", "a"), "PLtest", false, null, { true }) { token ->
            requested += token
            if (token == "a") Result.success(page("two", "b")) else Result.success(page("three", "a"))
        }
        assertEquals(listOf("a", "b"), requested)
        assertTrue(batch.finiteIncomplete)
        assertTrue(batch.songs.isEmpty())
        assertTrue(batch.cursor?.stoppedOnCycle == true)
        val stopped = collectUpNextPages(null, batch.playlistId, false, batch.cursor, { true }) {
            error("A repeated cursor cannot be fetched again")
        }
        assertTrue(stopped.songs.isEmpty())
    }

    @Test
    fun `one generated batch stops after one empty continuation with another token`() = runTest {
        val batch = collectUpNextPages(page(null, "first"), "RDtest", true, null, { true }) { token ->
            assertEquals("first", token)
            Result.success(page(null, "second"))
        }
        assertTrue(batch.songs.isEmpty())
        assertEquals("second", batch.cursor?.token)
    }

    @Test
    fun `generated mix keeps its continuation for a later batch`() = runTest {
        val batch = collectUpNextPages(page("one", "next"), "RDtest", true, null, { true }) {
            error("The queue already has a generated batch available")
        }
        assertEquals(listOf("one"), batch.songs.map { it.key })
        val resumed = collectUpNextPages(null, batch.playlistId, true, batch.cursor, { true }) { token ->
            assertEquals("next", token)
            Result.success(page("two", "later"))
        }
        assertEquals(listOf("two"), resumed.songs.map { it.key })
        assertEquals("later", resumed.cursor?.token)
    }

    private fun page(id: String?, token: String?): Innertube.ItemsPage<Innertube.SongItem> {
        val song = id?.let {
            Innertube.SongItem(
                info = Innertube.Info(it, NavigationEndpoint.Endpoint.Watch(videoId = it)),
                authors = null,
                album = null,
                durationText = null,
                thumbnail = null,
            )
        }
        return Innertube.ItemsPage(listOfNotNull(song), token)
    }
}
