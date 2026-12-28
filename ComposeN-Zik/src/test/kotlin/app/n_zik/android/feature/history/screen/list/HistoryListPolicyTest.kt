package app.n_zik.android.feature.history.screen.list

import androidx.media3.common.MediaItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import app.n_zik.android.feature.library.options.HistoryType
import app.n_zik.android.models.Song
import app.n_zik.android.feature.history.screen.online.visibleInOnlineHistory

@RunWith(RobolectricTestRunner::class)
class HistoryListPolicyTest {
    @Test
    fun `only the local history offers sorting`() {
        assertTrue(HistoryType.History.showsHistorySort())
        assertFalse(HistoryType.YTMHistory.showsHistorySort())
    }

    @Test
    fun `all hidden rows show empty only after loading and outside errors or search`() {
        val noRows = listOf(MediaItem.Builder().setMediaId("track").build()).none {
            it.visibleInOnlineHistory(true, mapOf("track" to Song.makePlaceholder("track").copy(title = "modified:e:Local")))
        }
        assertTrue(showEmptyHistory(false, false, false, noRows))
        assertFalse(showEmptyHistory(true, false, false, noRows))
        assertFalse(showEmptyHistory(false, true, false, noRows))
        assertFalse(showEmptyHistory(false, false, true, noRows))
    }

    @Test
    fun `local loading ends on both success and failure`() {
        assertEquals(HistoryLoadStatus(loading = true, failed = false), localHistoryStatus(null))
        assertEquals(HistoryLoadStatus(loading = false, failed = false), localHistoryStatus(Result.success(Unit)))
        val failure = Result.failure<Unit>(IllegalStateException())
        assertEquals(HistoryLoadStatus(loading = false, failed = true), localHistoryStatus(failure))
    }

    @Test
    fun `cached history survives refresh and failure but still waits for parental markers`() {
        val cached = onlineHistoryStatus(hasPage = true, refreshing = false, failed = true, waitingForMarkers = false)
        assertTrue(cached.cached)
        assertTrue(cached.failed)
        assertFalse(cached.loading)
        val retry = onlineHistoryStatus(hasPage = true, refreshing = true, failed = true, waitingForMarkers = false)
        assertFalse(retry.loading)
        assertFalse(retry.failed)
        val blocked = onlineHistoryStatus(hasPage = true, refreshing = false, failed = false, waitingForMarkers = true)
        assertTrue(blocked.loading)
    }

    @Test
    fun `a first page stays pending until an actual failure and retries hide that failure`() {
        val initial = onlineHistoryStatus(hasPage = false, refreshing = false, failed = false, waitingForMarkers = false)
        assertTrue(initial.loading)
        val failed = onlineHistoryStatus(hasPage = false, refreshing = false, failed = true, waitingForMarkers = false)
        assertFalse(failed.loading)
        assertFalse(failed.cached)
        assertTrue(failed.failed)
        val retry = onlineHistoryStatus(hasPage = false, refreshing = true, failed = true, waitingForMarkers = false)
        assertTrue(retry.loading)
        assertFalse(retry.failed)
    }
}
