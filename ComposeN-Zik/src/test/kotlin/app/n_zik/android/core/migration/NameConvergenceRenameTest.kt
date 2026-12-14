package app.n_zik.android.core.migration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NameConvergenceRenameTest {
    @Test
    fun singleTokenChangeIsARename() {
        assertEquals(
            "Aran" to "Aran (UK)",
            NameConvergence.diffSingleRename("Aran", "Aran (UK)")
        )
    }

    @Test
    fun oneChangedTokenAmongSeveralIsARename() {
        assertEquals(
            "Aran" to "Aran (UK)",
            NameConvergence.diffSingleRename("Aran, B", "Aran (UK), B")
        )
    }

    @Test
    fun tokenWithSurroundingSpacesIsTrimmed() {
        assertEquals(
            "Aran" to "Aran (UK)",
            NameConvergence.diffSingleRename(" Aran ", "Aran (UK)")
        )
    }

    @Test
    fun reorganizationIsNotARename() {
        // every token moved: more than one position changed
        assertNull(NameConvergence.diffSingleRename("Aran, B", "B, Aran"))
    }

    @Test
    fun severalTokensChangedIsNotARename() {
        assertNull(NameConvergence.diffSingleRename("Aran, B", "C, D"))
    }

    @Test
    fun tokenAddedIsNotARename() {
        assertNull(NameConvergence.diffSingleRename("Aran", "Aran (UK), B"))
    }

    @Test
    fun tokenRemovedIsNotARename() {
        assertNull(NameConvergence.diffSingleRename("Aran, B", "C"))
    }

    @Test
    fun unchangedTextIsNotARename() {
        assertNull(NameConvergence.diffSingleRename("Aran, B", "Aran, B"))
    }

    @Test
    fun caseOnlyChangeIsNotARename() {
        // zero tokens changed case-insensitively: nothing to rename
        assertNull(NameConvergence.diffSingleRename("Aran", "aran"))
    }

    @Test
    fun blankToNonBlankIsNotARename() {
        assertNull(NameConvergence.diffSingleRename("", "Aran"))
    }

    @Test
    fun blankToBlankIsNotARename() {
        assertNull(NameConvergence.diffSingleRename("", ""))
    }

    @Test
    fun diffIgnoresAModifiedPrefixOnTheOldText() {
        assertEquals(
            "Aran" to "Aran (UK)",
            NameConvergence.diffSingleRename("modified:Aran", "Aran (UK)")
        )
    }

    @Test
    fun matchingTokenIsReplacedKeepingOtherTokensAndOrder() {
        assertEquals(
            "Aran (UK), B",
            NameConvergence.replaceToken("Aran, B", "Aran", "Aran (UK)")
        )
    }

    @Test
    fun modifiedPrefixOfTheCopyIsKeptOnReplace() {
        // matrix: `modified:Aran` -> `modified:Aran (UK)` (token = row name)
        assertEquals(
            "modified:Aran (UK)",
            NameConvergence.replaceToken("modified:Aran", "Aran", "Aran (UK)")
        )
    }

    @Test
    fun divergentModifiedCopyIsLeftAlone() {
        // matrix: `modified:Aran One` stays (token != row name)
        assertNull(NameConvergence.replaceToken("modified:Aran One", "Aran", "Aran (UK)"))
    }

    @Test
    fun wholeTokenOnlySubstringsAreNeverTouched() {
        // "Aran" must never touch "Aran One"
        assertNull(NameConvergence.replaceToken("Aran One", "Aran", "Aran (UK)"))
        assertNull(NameConvergence.replaceToken("Aran One, B", "Aran", "Aran (UK)"))
    }

    @Test
    fun matchIsCaseInsensitiveWithCanonicalCasing() {
        assertEquals("Aran (UK), B", NameConvergence.replaceToken("ARAN, B", "Aran", "Aran (UK)"))
        assertEquals("Aran (UK)", NameConvergence.replaceToken("aran", "Aran", "Aran (UK)"))
    }

    @Test
    fun allOccurrencesOfTheTokenAreReplaced() {
        assertEquals(
            "Aran (UK), Aran (UK)",
            NameConvergence.replaceToken("Aran, Aran", "Aran", "Aran (UK)")
        )
    }

    @Test
    fun unmatchedTokenYieldsNoWrite() {
        assertNull(NameConvergence.replaceToken("Aran", "B", "C"))
    }

    @Test
    fun identicalTokenYieldsNoWrite() {
        // no actual change: no write
        assertNull(NameConvergence.replaceToken("Aran", "Aran", "Aran"))
    }

    @Test
    fun blankTextYieldsNoWrite() {
        assertNull(NameConvergence.replaceToken("", "Aran", "Aran (UK)"))
    }

    @Test
    fun aPrefixedNewTokenIsCleanedBeforeEmbedding() {
        // a prefixed name must never be inserted at a token position: the copy
        // must stay displayable via cleanPrefix
        assertEquals(
            "Hatsune Miku, B",
            NameConvergence.replaceToken("Aran, B", "Aran", "modified:Hatsune Miku")
        )
        assertEquals(
            "modified:Hatsune Miku",
            NameConvergence.replaceToken("modified:Aran", "Aran", "modified:Hatsune Miku")
        )
    }
}
