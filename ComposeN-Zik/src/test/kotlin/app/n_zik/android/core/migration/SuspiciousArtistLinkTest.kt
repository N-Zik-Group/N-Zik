package app.n_zik.android.core.migration

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SuspiciousArtistLinkTest {
    @Test
    fun artistNotInSongListIsSuspicious() {
        assertTrue(DbCleanup.isSuspiciousArtistLink("E.T", "Tanchiky, siromaru"))
    }

    @Test
    fun artistInSongListIsNotSuspicious() {
        assertFalse(DbCleanup.isSuspiciousArtistLink("Tanchiky", "Tanchiky, siromaru"))
        assertFalse(DbCleanup.isSuspiciousArtistLink("siromaru", "Tanchiky, siromaru"))
    }

    @Test
    fun comparisonIsCaseInsensitive() {
        assertFalse(DbCleanup.isSuspiciousArtistLink("tanchiky", "Tanchiky, siromaru"))
    }

    @Test
    fun artistNameCarryingDelimiterMatchesRawList() {
        assertFalse(DbCleanup.isSuspiciousArtistLink("COOL&CREATE", "COOL&CREATE"))
        assertFalse(DbCleanup.isSuspiciousArtistLink("cool&create", "COOL&CREATE"))
    }

    @Test
    fun phraseMatchOnlyShieldsWholePhrases() {
        // Neither a whole-phrase match nor a contained fragment -> still stale
        assertTrue(DbCleanup.isSuspiciousArtistLink("CREATE BAND", "COOL&CREATE"))
        assertTrue(DbCleanup.isSuspiciousArtistLink("E.T", "Tanchiky, siromaru"))
    }

    @Test
    fun artistNameContainingConjunctionSubstringIsKept() {
        assertFalse(DbCleanup.isSuspiciousArtistLink("Grand Corps Malade", "Grand Corps Malade, Kimberose"))
        assertFalse(DbCleanup.isSuspiciousArtistLink("Kimberose", "Grand Corps Malade, Kimberose"))
    }

    @Test
    fun conjunctionFragmentsAreStillRemoved() {
        // The junk parts the old split produced out of "Grand Corps Malade" must
        // still be judged stale - the phrase ends are pinned against letters.
        assertTrue(DbCleanup.isSuspiciousArtistLink("G", "Grand Corps Malade, Kimberose"))
        assertTrue(DbCleanup.isSuspiciousArtistLink("r", "Grand Corps Malade, Kimberose"))
        assertTrue(DbCleanup.isSuspiciousArtistLink("and", "Grand Corps Malade, Kimberose"))
    }

    @Test
    fun cjkNamesMatchWithoutWordBoundaries() {
        // CJK characters carry no \b word boundary in Java regex; the letter-only
        // anchors let CJK names match at string start and before a space.
        assertFalse(DbCleanup.isSuspiciousArtistLink("雨良", "雨良 Amala"))
        assertFalse(DbCleanup.isSuspiciousArtistLink("Amala", "雨良 Amala"))
    }

    @Test
    fun nameThatIsAPrefixOfAnotherNameIsStillRemoved() {
        // The trailing letter pin stops partial names from matching inside longer names.
        assertTrue(DbCleanup.isSuspiciousArtistLink("Mik", "MIKA"))
        assertTrue(DbCleanup.isSuspiciousArtistLink("Tanchik", "Tanchiky, siromaru"))
    }

    @Test
    fun accentedNameMatchesWholeAndRejectsFragment() {
        // \p{L} anchors cover accented letters: the full name matches, but a
        // prefix ending before an accented letter is still a fragment.
        assertFalse(DbCleanup.isSuspiciousArtistLink("Grégoire", "Grégoire, X"))
        assertTrue(DbCleanup.isSuspiciousArtistLink("gr", "Grégoire, X"))
    }

    @Test
    fun customArtistNameIsNeverTouched() {
        assertFalse(DbCleanup.isSuspiciousArtistLink("modified:Whatever", "Tanchiky, siromaru"))
    }

    @Test
    fun customSongArtistTextIsNeverTouched() {
        assertFalse(DbCleanup.isSuspiciousArtistLink("E.T", "modified:My Custom List"))
    }

    @Test
    fun blankSongArtistTextKeepsEveryLink() {
        assertFalse(DbCleanup.isSuspiciousArtistLink("E.T", ""))
        assertFalse(DbCleanup.isSuspiciousArtistLink("E.T", null))
    }

    @Test
    fun recognizedPlaceholdersDoNotInvalidateExactLinks() {
        assertFalse(DbCleanup.isSuspiciousArtistLink("Yung Lean", "Unknown Artist"))
        assertFalse(DbCleanup.isSuspiciousArtistLink("Yung Lean", "Artiste inconnu", "Artiste inconnu"))
        assertTrue(DbCleanup.isSuspiciousArtistLink("Yung Lean", "Grand Theft Auto VI"))
    }

    @Test
    fun blankArtistNameKeepsEveryLink() {
        assertFalse(DbCleanup.isSuspiciousArtistLink(null, "Tanchiky, siromaru"))
        assertFalse(DbCleanup.isSuspiciousArtistLink("", "Tanchiky, siromaru"))
    }
}
