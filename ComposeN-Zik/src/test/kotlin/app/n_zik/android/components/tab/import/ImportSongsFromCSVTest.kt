package app.n_zik.android.components.tab.import

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

import app.n_zik.android.core.utils.csv.SongCSV

class ImportSongsFromCSVTest {
    private val rows = listOf("A1", "B1", " ", "A2", "free", "B1").map { id ->
        SongCSV(id, "", id.take(1).takeUnless { id == "free" }.orEmpty(), id, "", "", "")
    }

    @Test
    fun `one destination keeps interleaved rows and leaves duplicates to the importer`() {
        val songs = ImportSongsFromCSV.processSongs(rows, singleTarget = true).values.single()
        assertEquals(listOf("A1", "B1", "A2", "free", "B1"), songs.map { it.id })
    }

    @Test
    fun `multiple destinations retain playlist groups and unassigned songs`() {
        val groups = ImportSongsFromCSV.processSongs(rows, singleTarget = false)
        assertEquals(
            mapOf(("A" to "") to listOf("A1", "A2"), ("B" to "") to listOf("B1", "B1"), ("" to "") to listOf("free")),
            groups.mapValues { entry -> entry.value.map { it.id } },
        )
    }
}
