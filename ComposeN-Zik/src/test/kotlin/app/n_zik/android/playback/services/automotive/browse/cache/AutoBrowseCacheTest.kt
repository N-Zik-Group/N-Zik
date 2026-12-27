package app.n_zik.android.playback.services.automotive.browse.cache

import androidx.media3.common.MediaItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class AutoBrowseCacheTest {
    private var time = 0L
    private val cache = AutoBrowseCache { time }

    @Test
    fun unrelatedReadDropsExpiredPagesWithoutDiscardingTheExactTtlBoundary() {
        repeat(512) { cache.put("stale-$it", emptyList()) }
        time = 1L
        val live = ArrayList<MediaItem>()
        cache.put("live", live)
        time = 30_001L
        assertNull(cache.get("miss"))
        assertSame(live, cache.get("live"))
        val visited = mutableListOf<List<MediaItem>>()
        cache.refreshArtwork {
            visited.add(it)
            it
        }
        assertEquals(1, visited.size)
        assertSame(live, visited.single())
        time++
        assertNull(cache.get("live"))
    }

    @Test
    fun replacementRestartsTtlAndArtworkRefreshDoesNot() {
        cache.put("replaced", emptyList())
        cache.put("other", emptyList())
        time = 20_000L
        val fresh = ArrayList<MediaItem>()
        cache.put("replaced", fresh)
        time = 31_000L
        val updated = ArrayList<MediaItem>()
        var count = 0
        cache.refreshArtwork {
            assertSame(fresh, it)
            count++
            updated
        }
        assertEquals(1, count)
        assertSame(updated, cache.get("replaced"))
        time = 50_001L
        cache.put("last", emptyList())
        assertNull(cache.get("replaced"))
        cache.clear()
        assertNull(cache.get("last"))
    }
}
