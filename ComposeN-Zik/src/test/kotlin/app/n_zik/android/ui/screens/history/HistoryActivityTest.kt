package app.n_zik.android.ui.screens.history

import java.time.ZoneOffset

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

import app.n_zik.android.core.database.ext.EventWithSong
import app.n_zik.android.core.database.ext.HistoryAdditionWithSong
import app.n_zik.android.models.Event
import app.n_zik.android.models.HistoryAddition
import app.n_zik.android.models.Song

class HistoryActivityTest {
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
