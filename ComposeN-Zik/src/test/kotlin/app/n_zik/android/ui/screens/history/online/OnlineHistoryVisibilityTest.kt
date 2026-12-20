package app.n_zik.android.ui.screens.history.online

import java.time.LocalDate
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import app.n_zik.android.R
import app.n_zik.android.core.metadata.EXPLICIT_CLEAR_PREFIX
import app.n_zik.android.core.metadata.MODIFIED_PREFIX
import app.n_zik.android.enums.HistoryType
import app.n_zik.android.models.Song
import app.n_zik.android.ui.screens.history.activity.HistoryActivity
import app.n_zik.android.ui.screens.history.activity.displaySourceTitle

@RunWith(RobolectricTestRunner::class)
class OnlineHistoryVisibilityTest {
    @Test
    fun `history and home localize only generated playlist titles`() {
        val context = RuntimeEnvironment.getApplication()
        val row = HistoryActivity("key", LocalDate.of(2026, 9, 1), "playlist", "1",
            "rewind-monthly:202609", null, true, 0L, emptyList())
        val rewind = context.getString(R.string.rewind_title)
        assertEquals("$rewind " + context.getString(R.string.calendar_month_september_with_year, "2026"),
            row.displaySourceTitle(context))
        assertEquals("$rewind 2026", row.displaySourceTitle(context, "rewind-yearly:2026"))
        assertEquals("$rewind " + context.getString(R.string.rewind_alltime_name),
            row.displaySourceTitle(context, "rewind-alltime"))
        assertEquals(rewind, row.displaySourceTitle(context, "rewind-monthly:202613"))
        assertEquals(rewind, row.displaySourceTitle(context, "rewind-yearly:year"))
        assertEquals("My playlist", row.displaySourceTitle(context, "My playlist"))
        assertEquals(row.sourceTitle, row.copy(sourceType = "album").displaySourceTitle(context))
    }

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
    fun `parental history waits for Room and honors explicit and cleared overrides`() {
        fun track(title: String) = MediaItem.Builder().setMediaId("track")
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build()).build()
        fun stored(title: String) = mapOf("track" to Song.makePlaceholder("track").copy(title = title))
        val clean = track("Clean")
        val explicit = track("E:Remote")
        assertFalse(clean.visibleInOnlineHistory(true, null))
        assertTrue(clean.visibleInOnlineHistory(false, null))
        assertTrue(clean.visibleInOnlineHistory(true, emptyMap()))
        assertFalse(clean.visibleInOnlineHistory(true, stored("modified:e:Local")))
        assertFalse(explicit.visibleInOnlineHistory(true, stored("Unmarked")))
        assertTrue(explicit.visibleInOnlineHistory(true, stored(MODIFIED_PREFIX + EXPLICIT_CLEAR_PREFIX + "Local")))
    }
}
