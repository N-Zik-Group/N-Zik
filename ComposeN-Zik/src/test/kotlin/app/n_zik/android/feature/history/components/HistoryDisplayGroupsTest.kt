package app.n_zik.android.feature.history.components

import app.n_zik.android.models.Event
import app.n_zik.android.models.Song
import app.n_zik.android.data.database.ext.EventWithSong
import app.n_zik.android.enums.SortOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class HistoryDisplayGroupsTest {
    private fun entry(id: String, title: String, artist: String?) = EventWithSong(
        Event(songId = id, timestamp = 42L, playTime = 1000L),
        Song(id, title, artist, "3:00", null),
    )

    @Test fun `title groups sort visible names and retain original event identity`() {
        val edited = entry("a", "modified:e:Alpha", "Artist")
        val beta = entry("b", "Beta", "Artist")
        val blank = entry("c", "modified:", null)
        val groups = historyTitleGroups(listOf(beta, edited, blank), SortOrder.Ascending)
        assertEquals(listOf("#", "A", "B"), groups.keys.toList())
        assertEquals(listOf("B", "A", "#"), historyTitleGroups(listOf(beta, edited, blank), SortOrder.Descending).keys.toList())
        assertSame(edited, groups.getValue("A").single())
        assertEquals("modified:e:Alpha", edited.song.title)
    }

    @Test fun `missing or blank artists remain separate from an artist named like the fallback`() {
        val missing = entry("a", "Alpha", null)
        val blank = entry("b", "Beta", " ")
        val named = entry("c", "Gamma", "Inconnu")
        val groups = historyArtistGroups(listOf(missing, blank, named), SortOrder.Ascending)
        assertEquals(listOf(missing, blank), groups.getValue(null))
        assertEquals(listOf(named), groups.getValue("Inconnu"))
    }

    @Test fun `artist groups merge displayed names while preserving internal colons and source values`() {
        val edited = entry("a", "Alpha", "modified:Tangerl, Guest")
        val original = entry("b", "Beta", "Tangerl")
        val colon = entry("c", "Gamma", "Artist: Live")
        val groups = historyArtistGroups(listOf(edited, original, colon), SortOrder.Ascending)
        assertEquals(listOf("Artist: Live", "Tangerl"), groups.keys.toList())
        assertEquals(listOf("Tangerl", "Artist: Live"), historyArtistGroups(listOf(edited, original, colon), SortOrder.Descending).keys.toList())
        assertEquals(listOf(original, edited), groups.getValue("Tangerl"))
        assertSame(edited, groups.getValue("Tangerl").last())
        assertEquals("modified:Tangerl, Guest", edited.song.artistsText)
    }
}
