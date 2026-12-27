package app.n_zik.android.app.navigation.graph

import app.n_zik.android.models.Playlist
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LibraryBrowseDestinationTest {
    @Test
    fun `a repeated alias is resolved once even across batches with missing rows`() = runTest {
        val calls = mutableListOf<Int>()
        val target = Playlist(501L, "local")
        val ids = (1L..501L).toList() + 501L
        assertEquals(target, uniquePlaylistAlias(ids) { batch ->
            calls.add(batch.size)
            listOf(target).filter { it.id in batch }
        })
        assertEquals(listOf(500, 1), calls)
        assertNull(uniquePlaylistAlias(emptyList()) { error("No query for empty input") })
        assertNull(uniquePlaylistAlias(ids) { emptyList() })
    }

    @Test
    fun `ambiguous aliases stop lookup within a batch or across batches`() = runTest {
        val ids = (1L..1500L).toList()
        for (second in listOf(2L, 501L)) {
            var queries = 0
            val matches = listOf(Playlist(1L, "one"), Playlist(second, "two"))
            assertNull(uniquePlaylistAlias(ids) { batch ->
                queries++
                matches.filter { it.id in batch }
            })
            assertEquals(if (second == 2L) 1 else 2, queries)
        }
    }

    @Test
    fun `an explicit edited origin resolves exact IDs without matching a similar name or ID`() {
        val entries = mapOf(
            "old_browse_id_modified:MPREnew" to "MPREoriginal",
            "old_browse_id_modified:MPREprevious" to "MPREoriginal",
            "old_browse_id_modified:MPREother" to "MPREoriginal-other",
            "unrelated" to "MPREoriginal",
        )

        assertEquals(
            setOf("modified:MPREnew", "modified:MPREprevious"),
            editedBrowseCandidates("MPREoriginal", entries).toSet(),
        )
        assertEquals(
            setOf("modified:MPREnew", "modified:MPREprevious"),
            editedBrowseCandidates("modified:MPREprevious", entries).toSet(),
        )
        assertTrue(editedBrowseCandidates("MPREorigi", entries).isEmpty())
    }

    @Test
    fun `playlist origins match YouTube's raw and VL forms but keep podcast identities distinct`() {
        val entries = mapOf(
            "playlist_original_browse_id_4" to "VLPLsample",
            "playlist_original_browse_id_7" to "MPSPPLsample",
            "playlist_original_browse_id_8" to "",
            "playlist_original_browse_id_bad" to "VLPLsample",
        )

        assertEquals(listOf(4L), editedPlaylistRows("PLsample", entries))
        assertEquals(listOf(4L), editedPlaylistRows("VLPLsample", entries))
        assertEquals(listOf(7L), editedPlaylistRows("MPSPPLsample", entries))
    }
}
