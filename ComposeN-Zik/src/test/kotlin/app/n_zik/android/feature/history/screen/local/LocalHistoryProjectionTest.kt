package app.n_zik.android.feature.history.screen.local

import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test
import app.n_zik.android.design.menu.sort.Sort
import app.n_zik.android.data.database.ext.EventWithSong
import app.n_zik.android.feature.library.options.HistorySortOrder
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Event
import app.n_zik.android.models.Song

class LocalHistoryProjectionTest {
    @Test
    fun `parental song history excludes modified and uppercase markers before device grouping`() {
        val safe = play(first.copy(title = "Clean"), 1)
        val events = listOf(safe, play(second.copy(title = "E:Hidden"), 2), play(second.copy(title = "modified:e:Hidden"), 3))
        val sort = mockk<Sort<HistorySortOrder>> {
            every { sortBy } returns HistorySortOrder.OnDevice
            every { sortOrder } returns SortOrder.Ascending
        }
        fun visible(parental: Boolean) = projectLocalHistory(mockk(), events, emptySet(), sort, parental).values.flatten()
        assertEquals(listOf(safe), visible(true))
        assertEquals(events, visible(false))
    }

    private val first = Song.makePlaceholder("one")
    private val second = Song.makePlaceholder("two")

    private fun play(song: Song, time: Long, playlist: String? = "p") = EventWithSong(
        Event(songId = song.id, timestamp = time, playTime = 5000,
            sourceType = playlist?.let { "playlist" }, sourceId = playlist),
        song,
    )
}
