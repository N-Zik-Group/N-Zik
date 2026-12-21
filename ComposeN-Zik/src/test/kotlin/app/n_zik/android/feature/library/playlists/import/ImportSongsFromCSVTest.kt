package app.n_zik.android.feature.library.playlists.import

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

import app.n_zik.android.core.csv.SongCSV

class ImportSongsFromCSVTest {
    private val rows = listOf("A1", "B1", " ", "A2", "free", "B1").map { id ->
        SongCSV(id, "", id.take(1).takeUnless { id == "free" }.orEmpty(), id, "", "", "")
    }

    @Test
    fun `one destination keeps interleaved rows and leaves duplicates to the importer`() {
        val songs = processSongs(rows, singleTarget = true).values.single()
        assertEquals(listOf("A1", "B1", "A2", "free", "B1"), songs.map { it.id })
    }

    @Test
    fun `multiple destinations retain playlist groups and unassigned songs`() {
        val groups = processSongs(rows, singleTarget = false)
        assertEquals(
            mapOf(("A" to "") to listOf("A1", "A2"), ("B" to "") to listOf("B1", "B1"), ("" to "") to listOf("free")),
            groups.mapValues { entry -> entry.value.map { it.id } },
        )
    }

    @Test
    fun `interleaved local sources keep file order without merging remote playlists`() {
        val sources = listOf("SPOTIFY_IMPORT", "RIPLAY_IMPORT", "SPOTIFY_IMPORT", "VLPL123", "PL456")
        val interleaved = sources.mapIndexed { index, source ->
            rows.first().copy(songId = index.toString(), playlistName = "Mix", playlistBrowseId = source)
        }

        val groups = processSongs(interleaved, singleTarget = false)
        assertEquals(
            mapOf(
                ("Mix" to "") to listOf("0", "1", "2"),
                ("Mix" to "VLPL123") to listOf("3"),
                ("Mix" to "PL456") to listOf("4"),
            ),
            groups.mapValues { (_, songs) -> songs.map { it.id } },
        )
    }
}
