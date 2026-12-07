package app.n_zik.android.core.migration

import app.n_zik.android.models.Artist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull

internal object NameConvergenceCandidateCases {
    private fun artist(id: String, name: String) = Artist(id = id, name = name)


    fun exactlyOneLinkedRowWithThatNameIsTheCandidate() {
        val row = artist("UC1", "Aran")
        assertEquals(row, NameConvergence.uniqueCandidate(listOf(artist("UC2", "B"), row), "Aran"))
    }

    fun noLinkedRowWithThatNameMeansNoCandidate() {
        assertNull(NameConvergence.uniqueCandidate(listOf(artist("UC1", "B")), "NoAki"))
        assertNull(NameConvergence.uniqueCandidate(emptyList(), "Aran"))
    }

    fun twoOrMoreLinkedRowsWithThatNameMeansNoCandidate() {
        // ambiguity: in doubt, nothing moves
        assertNull(
            NameConvergence.uniqueCandidate(
                listOf(artist("UC1", "Aran"), artist("UC2", "Aran")),
                "Aran"
            )
        )
    }

    fun candidateMatchIsWholeTokenAndCaseInsensitive() {
        // "Aran" does not match the row "Aran One"
        assertNull(NameConvergence.uniqueCandidate(listOf(artist("UC1", "Aran One")), "Aran"))
        // but case does not matter
        assertEquals(
            artist("UC1", "ARAN"),
            NameConvergence.uniqueCandidate(listOf(artist("UC1", "ARAN")), "aran")
        )
    }

    fun candidateMatchIgnoresTheRowModifiedPrefix() {
        assertEquals(
            artist("UC1", "modified:Aran"),
            NameConvergence.uniqueCandidate(listOf(artist("UC1", "modified:Aran")), "Aran")
        )
    }

    fun candidateMatchIgnoresTrailingSpacesInTheRowName() {
        // the live database has row names with trailing spaces ("RoughSketch  "):
        // the stored name must still match the trimmed copy token
        assertEquals(
            artist("UC1", "Aran  "),
            NameConvergence.uniqueCandidate(listOf(artist("UC1", "Aran  ")), "Aran")
        )
        // a trailing space on the row name must not create ambiguity or a miss
        assertNull(
            NameConvergence.uniqueCandidate(
                listOf(artist("UC1", "Aran"), artist("UC2", "Aran ")),
                "Aran"
            )
        )
    }
}
