package app.n_zik.android.data.migration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Covers the agreement and rewrite rules used by the linked-name sweep. */
class NameConvergenceTest {
    @Test
    fun duetAndDuplicateCreditsPreserveFirstSpellingAndLinkOrder() {
        val names = listOf("Mika", "MIKA", "Ana")
        assertEquals("Mika, Ana", NameConvergence.convergeText("ana & mika", names))
        assertEquals(listOf("Extra"), NameConvergence.uncoveredTokens("ana & mika, Extra", names))
    }

    @Test
    fun normalizeTextKeepsACleanList() {
        assertEquals("Aran (UK)", NameConvergence.normalizeText("Aran (UK)"))
    }

    @Test
    fun normalizeTextStripsALeadingModifiedPrefix() {
        assertEquals("Aran, B", NameConvergence.normalizeText("modified:Aran, B"))
    }

    @Test
    fun normalizeTextStripsMultiplePrefixes() {
        // anti double-prefix modified:modified:
        assertEquals("Aran", NameConvergence.normalizeText("modified:modified:Aran"))
    }

    @Test
    fun normalizeTextTrimsEveryToken() {
        assertEquals("Aran, B", NameConvergence.normalizeText("  Aran ,\tB  "))
    }

    @Test
    fun normalizeTextCleansAMidStringLeak() {
        assertEquals(
            "Yunosuke, Hatsune Miku",
            NameConvergence.normalizeText("Yunosuke, modified:Hatsune Miku")
        )
    }

    @Test
    fun normalizeTextOnBlankInputIsEmpty() {
        assertEquals("", NameConvergence.normalizeText("   "))
    }

    @Test
    fun caseDriftConvergesToTheRowName() {
        // matrix: copy "ARAN", linked row "Aran" (post-merge) -> copy "Aran"
        assertEquals("Aran", NameConvergence.convergeText("ARAN", listOf("Aran")))
    }

    @Test
    fun rowNameWithModifiedPrefixIsCleanedBeforeTheMatch() {
        // the copy agrees with the row modulo case: the modified: prefix of the
        // row name is cleaned before the comparison
        assertEquals("Aran (UK)", NameConvergence.convergeText("aran (uk)", listOf("modified:Aran (UK)")))
    }

    @Test
    fun aNameWithoutALinkedRowSkipsTheWholeCopy() {
        // matrix: "Aran, NoAki" with only the Aran link -> the copy is skipped
        // (the playback reconcile repairs the link later), unchanged
        assertNull(NameConvergence.convergeText("Aran, NoAki", listOf("Aran")))
        // same for a single name the linked rows do not carry
        assertNull(NameConvergence.convergeText("Aran", listOf("Aran (UK)")))
    }

    @Test
    fun theRewrittenListFollowsTheLinkOrder() {
        // the copy's own token order is discarded: the full list is written in
        // link order
        assertEquals("Aran, B", NameConvergence.convergeText("b, aRaN", listOf("Aran", "B")))
    }

    @Test
    fun aPartialListIsCompletedWithTheMissingLinkedName() {
        // matrix: copy "Aran", links "Aran" + "B" (both valid) -> "Aran, B"
        assertEquals("Aran, B", NameConvergence.convergeText("Aran", listOf("Aran", "B")))
    }

    @Test
    fun aMidStringPrefixLeakIsRepaired() {
        // matrix: copy "Yunosuke, modified:Hatsune Miku", links "Yunosuke" +
        // "modified:Hatsune Miku" -> the leaked token is cleaned, full list written
        assertEquals(
            "Yunosuke, Hatsune Miku",
            NameConvergence.convergeText(
                "Yunosuke, modified:Hatsune Miku",
                listOf("Yunosuke", "modified:Hatsune Miku")
            )
        )
    }

    @Test
    fun customCopyIsNeverTouchedByTheSweep() {
        // matrix: `modified:...` stays whatever the linked rows say
        assertNull(NameConvergence.convergeText("modified:Aran", listOf("Aran (UK)")))
    }

    @Test
    fun copyWithoutLinkedRowsIsUntouched() {
        // matrix: non-empty copy, 0 links -> unchanged (same for rows whose names
        // clean down to nothing)
        assertNull(NameConvergence.convergeText("Aran", emptyList()))
        assertNull(NameConvergence.convergeText("Aran", listOf("")))
    }

    @Test
    fun blankCopyYieldsNoWrite() {
        assertNull(NameConvergence.convergeText("", listOf("Aran")))
    }

    @Test
    fun recognizedPlaceholderRecoversOnlyUsableLinkedNames() {
        assertEquals("Yung Lean", NameConvergence.convergeText("Unknown Artist", listOf("Yung Lean")))
        assertNull(NameConvergence.convergeText("Grand Theft Auto VI", listOf("Yung Lean")))
        assertNull(NameConvergence.convergeText("Unknown Artist", listOf("null", "Unknown Artist")))
        assertNull(NameConvergence.convergeText("modified:Unknown Artist", listOf("Yung Lean")))
    }

    @Test
    fun alreadyConvergedCopyYieldsNoWrite() {
        assertNull(NameConvergence.convergeText("Aran", listOf("Aran")))
        // idempotence: a second sweep over the converged text writes nothing
        assertNull(NameConvergence.convergeText("Aran (UK)", listOf("modified:Aran (UK)")))
    }

    @Test
    fun aCoveredDuetIsWipedAndReplacedByTheCommaList() {
        assertEquals(
            "Miyamori Bungaku, Hatsune Miku",
            NameConvergence.convergeText(
                "Miyamori Bungaku & Hatsune Miku",
                listOf("Miyamori Bungaku", "modified:Hatsune Miku")
            )
        )
    }

    @Test
    fun aDuetWithAnUnbackedPartSkipsTheWholeCopy() {
        assertNull(
            NameConvergence.convergeText("Miyamori Bungaku & Kagamine Len", listOf("Miyamori Bungaku"))
        )
    }

    @Test
    fun aBareAmpersandIsNotADuetSeparator() {
        // "COOL&CREATE" has no spaces around the "&": it stays ONE whole token,
        // covered by the row of the same name; the full list is written
        assertEquals(
            "COOL&CREATE, Create",
            NameConvergence.convergeText("COOL&CREATE", listOf("COOL&CREATE", "Create"))
        )
    }

    @Test
    fun duplicatedLinkedRowsYieldTheNameOnce() {
        // a song linked to two rows both named "BlackY" displays the name once:
        // an already-polluted copy is repaired down to the single name
        assertEquals("BlackY", NameConvergence.convergeText("BlackY, BlackY", listOf("BlackY", "BlackY")))
        // ...and a converged copy yields no write
        assertNull(NameConvergence.convergeText("BlackY", listOf("BlackY", "BlackY")))
    }

    @Test
    fun theDistinctListKeepsTheFirstOccurrenceInLinkOrder() {
        // case-insensitive distinct: "SIRIUS" and "SiriuS" are the same name,
        // the first occurrence in link order wins
        assertEquals("SIRIUS", NameConvergence.convergeText("SiriuS", listOf("SIRIUS", "SiriuS")))
    }

    @Test
    fun rowNamesAreTrimmedWhereTheyAreCleaned() {
        // the live database has row names with trailing spaces ("RoughSketch  "):
        // trimmed before the match, so an already-equal copy yields no write...
        assertNull(NameConvergence.convergeText("RoughSketch", listOf("RoughSketch   ")))
        // ...and a copy with trailing spaces is repaired to the trimmed name
        assertEquals("RoughSketch", NameConvergence.convergeText("RoughSketch ", listOf("RoughSketch   ")))
    }

    @Test
    fun uncoveredTokensNamesOnlyTheTokensWithoutALinkedRow() {
        // "Aran (UK)" is backed, "Nobody" is not
        assertEquals(
            listOf("Nobody"),
            NameConvergence.uncoveredTokens("Aran (UK), Nobody", listOf("Aran (UK)"))
        )
        // whole-token match only: "Aran" is NOT backed by the row "Aran (UK)"
        assertEquals(
            listOf("Aran", "Nobody"),
            NameConvergence.uncoveredTokens("Aran, Nobody", listOf("Aran (UK)"))
        )
    }

    @Test
    fun uncoveredTokensIsCaseInsensitiveAndCleansRowNames() {
        // row "modified:Aran (UK)" backs the token "aran (uk)"
        assertTrue(NameConvergence.uncoveredTokens("Aran (UK)", listOf("modified:Aran (UK)")).isEmpty())
        // row name with trailing spaces still backs the trimmed token
        assertTrue(NameConvergence.uncoveredTokens("RoughSketch", listOf("RoughSketch   ")).isEmpty())
    }

    @Test
    fun uncoveredTokensReportsADuetWhenOnePartIsUnbacked() {
        // both parts backed: covered
        assertTrue(NameConvergence.uncoveredTokens("Aran & B", listOf("Aran", "B")).isEmpty())
        // one part unbacked: the WHOLE duet token is reported
        assertEquals(
            listOf("Miyamori Bungaku & Kagamine Len"),
            NameConvergence.uncoveredTokens("Miyamori Bungaku & Kagamine Len", listOf("Miyamori Bungaku"))
        )
    }

    @Test
    fun uncoveredTokensIsEmptyForCustomCopiesBlankCopiesAndMissingRows() {
        assertTrue(NameConvergence.uncoveredTokens("modified:Aran", listOf("Aran")).isEmpty())
        assertTrue(NameConvergence.uncoveredTokens("", listOf("Aran")).isEmpty())
        assertTrue(NameConvergence.uncoveredTokens("Aran", emptyList()).isEmpty())
        assertTrue(NameConvergence.uncoveredTokens("Aran", listOf("")).isEmpty())
    }

    @Test
    fun albumCountMismatchFlagsOnlyNameCountDrift() {
        assertTrue(NameConvergence.albumCountMismatch("Aran", listOf("Aran", "B")))
        assertTrue(NameConvergence.albumCountMismatch("Aran, B", listOf("Aran")))
        assertFalse(NameConvergence.albumCountMismatch("Aran", listOf("Aran")))
        assertFalse(NameConvergence.albumCountMismatch("Aran, B", listOf("Aran", "B")))
        // blank shared names do not count
        assertFalse(NameConvergence.albumCountMismatch("Aran", listOf("Aran", "")))
    }

    @Test
    fun nameCountCountsTheCopyTokensWithTheSharedConvention() {
        assertEquals(1, NameConvergence.nameCount("Aran"))
        assertEquals(2, NameConvergence.nameCount("Aran, B"))
        // a leaked prefix inside a token is cleaned, not a new token
        assertEquals(2, NameConvergence.nameCount("Aran, modified:B"))
        assertEquals(0, NameConvergence.nameCount("  "))
    }

    @Test
    fun albumCaseDriftConvergesToTheRowName() {
        assertEquals("Aran", NameConvergence.convergeAlbumText("ARAN", listOf("Aran")))
    }

    @Test
    fun albumRefreshesFromTheSharedRowSetAfterANameDiverged() {
        // matrix: album "Aran", every song linked to the row "Aran (UK)" ->
        // the copy is refreshed from the links
        assertEquals("Aran (UK)", NameConvergence.convergeAlbumText("Aran", listOf("Aran (UK)")))
    }

    @Test
    fun albumNeverGainsAName() {
        // one token in the copy, two shared names: the second must not be added
        assertNull(NameConvergence.convergeAlbumText("Aran", listOf("Aran (UK)", "B")))
    }

    @Test
    fun albumNeverLosesAName() {
        // two tokens in the copy, one shared name: the copy would lose a name
        assertNull(NameConvergence.convergeAlbumText("Aran, B", listOf("Aran (UK)")))
    }

    @Test
    fun albumCaseFixKeepsTheUserTokenOrder() {
        // same names modulo case: re-cased in place, order preserved
        assertEquals("B, Aran", NameConvergence.convergeAlbumText("b, ARAN", listOf("Aran", "B")))
    }

    @Test
    fun albumAlreadyConvergedYieldsNoWrite() {
        assertNull(NameConvergence.convergeAlbumText("Aran (UK)", listOf("Aran (UK)")))
    }

    @Test
    fun blankAlbumTextYieldsNoWrite() {
        assertNull(NameConvergence.convergeAlbumText("", listOf("Aran")))
    }

    @Test
    fun exactlyOneLinkedRowWithThatNameIsTheCandidate() = NameConvergenceCandidateCases.exactlyOneLinkedRowWithThatNameIsTheCandidate()

    @Test
    fun noLinkedRowWithThatNameMeansNoCandidate() = NameConvergenceCandidateCases.noLinkedRowWithThatNameMeansNoCandidate()

    @Test
    fun twoOrMoreLinkedRowsWithThatNameMeansNoCandidate() = NameConvergenceCandidateCases.twoOrMoreLinkedRowsWithThatNameMeansNoCandidate()

    @Test
    fun candidateMatchIsWholeTokenAndCaseInsensitive() = NameConvergenceCandidateCases.candidateMatchIsWholeTokenAndCaseInsensitive()

    @Test
    fun candidateMatchIgnoresTheRowModifiedPrefix() = NameConvergenceCandidateCases.candidateMatchIgnoresTheRowModifiedPrefix()

    @Test
    fun candidateMatchIgnoresTrailingSpacesInTheRowName() = NameConvergenceCandidateCases.candidateMatchIgnoresTrailingSpacesInTheRowName()

}
