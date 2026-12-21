package app.n_zik.android.feature.history.screen.list

import androidx.media3.common.MediaItem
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
}
