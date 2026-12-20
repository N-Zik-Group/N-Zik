package app.n_zik.android.ui.screens.history.activity

import java.time.ZoneOffset
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import app.n_zik.android.components.menu.sort.Sort
import app.n_zik.android.core.database.ext.EventWithSong
import app.n_zik.android.core.database.ext.HistoryAdditionWithSong
import app.n_zik.android.enums.HistorySortOrder
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Event
import app.n_zik.android.models.HistoryAddition
import app.n_zik.android.models.Song
import app.n_zik.android.ui.screens.history.local.projectLocalHistory

class HistoryActivityTest {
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

    @Test
    fun `parental activity checks songs additions and source names before grouping`() {
        val safe = first.copy(title = "Clean")
        val modified = second.copy(title = "modified:e:Hidden")
        val upper = first.copy(title = "E:Hidden")
        val hiddenSource = play(safe, 4, "q").let { it.copy(event = it.event.copy(sourceTitle = "modified:e:List")) }
        val events = listOf(play(safe, 1), play(modified, 2), hiddenSource)
        val additions = listOf(HistoryAdditionWithSong(HistoryAddition(1, upper.id, 3L, "playlist", "p"), upper))

        assertEquals(listOf(safe), historyActivities(events, additions, parental = true).single().songs)
        assertEquals(3, historyActivities(events, additions, parental = false).size)
    }

    @Test
    fun `repeated song keeps the latest origin without splitting the playlist`() {
        fun listen(time: Long, page: String) = EventWithSong(
            Event(songId = first.id, timestamp = time, playTime = 5000,
                sourceType = "playlist", sourceId = "p", sourcePage = page),
            first,
        )
        val activity = historyActivities(listOf(listen(1, "Home"), listen(2, "Songs")), emptyList()).single()
        assertEquals(1, activity.songs.size)
        assertEquals("Songs", activity.origins[first.id]?.page)
    }

    private val first = Song.makePlaceholder("one")
    private val second = Song.makePlaceholder("two")

    private fun play(song: Song, time: Long, playlist: String? = "p") = EventWithSong(
        Event(songId = song.id, timestamp = time, playTime = 5000,
            sourceType = playlist?.let { "playlist" }, sourceId = playlist),
        song,
    )

    @Test
    fun `same song in different contexts and additions are separate even on the same day`() {
        val added = HistoryAdditionWithSong(HistoryAddition(1, first.id, 9L, "playlist", "p"), first)
        val rows = historyActivities(
            listOf(play(first, 1), play(first, 2), play(second, 3), play(first, 4, "q"), play(first, 5, null)),
            listOf(added), ZoneOffset.UTC,
        )
        assertEquals(4, rows.size)
        assertEquals(true, rows.first().added)
        assertNull(rows[1].sourceType)
        assertEquals("q", rows[2].sourceId)
        assertEquals(listOf(second, first), rows.last().songs)
    }

    @Test
    fun `legacy rewind and playlist share a group only for the same day and id`() {
        val rewind = EventWithSong(
            Event(songId = second.id, timestamp = 2L, playTime = 5000,
                sourceType = "rewindPlaylist", sourceId = "p", sourceTitle = "Rewind"),
            second,
        )
        val rows = historyActivities(
            listOf(play(first, 1), rewind, play(first, 3, "q"), play(second, 86_400_000L)),
            emptyList(), ZoneOffset.UTC,
        )
        assertEquals(3, rows.size)
        assertEquals("playlist", rows.last().sourceType)
        assertEquals("Rewind", rows.last().sourceTitle)
        assertEquals(listOf(second, first), rows.last().songs)
    }

    @Test
    fun `day boundaries use the local zone`() {
        val events = listOf(play(first, 0), play(second, 86_399_999))
        assertEquals(1, historyActivities(events, emptyList(), ZoneOffset.UTC).size)
        assertEquals(2, historyActivities(events, emptyList(), ZoneOffset.ofHours(1)).size)
    }
}
