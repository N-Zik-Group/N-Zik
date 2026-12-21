package app.n_zik.android.feature.library.songs.dialog.update

import kotlinx.coroutines.runBlocking

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.slot
import io.mockk.verify
import org.junit.Assert.assertEquals

import app.n_zik.android.data.database.tables.ArtistTable
import app.n_zik.android.data.database.tables.SongArtistMapTable
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.models.SongArtistMap
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.playback.song

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class SongUpdateArtistReconciliationScenarios(
    private val songTable: SongTable,
    private val artistTable: ArtistTable,
    private val mapTable: SongArtistMapTable,
    private val binder: PlayerServiceModern.Binder,
    private val entry: Song,
    private val storedRow: Song,
) {

    fun authorsBoxReplacesArtistsTextAndReconcilesTheLinks() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow
        val item = SongUpdateProviderFixtures.songItem(
            "Fetched title",
            listOf(SongUpdateProviderFixtures.author("Tanchiky", "UC_A"), SongUpdateProviderFixtures.author("siromaru", "UC_B"))
        )

        // Wait for the suspend song update before checking the artist mappings.
        runBlocking {
            coEvery { Innertube.song("video_00001") } returns SongUpdateProviderFixtures.fetchResult(Result.success(item))
            runSongUpdate(binder, entry, SongUpdateSelection(authors = true))
        }

        val updated = slot<Song>()
        coVerify(exactly = 1) { songTable.updateReplace(capture(updated)) }
        // artistsText follows the fresh entry names (asSong join)
        assertEquals("Tanchiky, siromaru", updated.captured.artistsText)
        assertEquals("Stored title", updated.captured.title)

        // the complete list re-links inside the same transaction
        coVerify(exactly = 1) { mapTable.deleteBySongId("video_00001") }
        coVerify(exactly = 1) { mapTable.insertIgnore(SongArtistMap("video_00001", "UC_A")) }
        coVerify(exactly = 1) { mapTable.insertIgnore(SongArtistMap("video_00001", "UC_B")) }
        val artists = slot<List<Artist>>()
        coVerify(exactly = 1) { artistTable.upsert(capture(artists)) }
        assertEquals(setOf("Tanchiky", "siromaru"), artists.captured.map { it.name }.toSet())
        verify(exactly = 1) { Toaster.done() }
    }

    fun existingChannelRowKeepsItsStoredNameInTheReconcile() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow
        coEvery { artistTable.findByIdDirect("UC_A") } returns Artist(id = "UC_A", name = "Stored Name A")
        coEvery { artistTable.findByIdDirect("UC_B") } returns null
        val item = SongUpdateProviderFixtures.songItem(
            "Fetched title",
            listOf(SongUpdateProviderFixtures.author("Entry A", "UC_A"), SongUpdateProviderFixtures.author("Entry B", "UC_B"))
        )

        // Wait for the suspend song update before checking the artist mappings.
        runBlocking {
            coEvery { Innertube.song("video_00001") } returns SongUpdateProviderFixtures.fetchResult(Result.success(item))
            runSongUpdate(binder, entry, SongUpdateSelection(authors = true))
        }

        val artists = slot<List<Artist>>()
        coVerify(exactly = 1) { artistTable.upsert(capture(artists)) }
        assertEquals(2, artists.captured.size)
        // the existing channel row keeps its stored name, the missing row
        // starts from the entry name
        assertEquals("Stored Name A", artists.captured.first { it.id == "UC_A" }.name)
        assertEquals("Entry B", artists.captured.first { it.id == "UC_B" }.name)
        coVerify(exactly = 1) { mapTable.insertIgnore(SongArtistMap("video_00001", "UC_A")) }
        coVerify(exactly = 1) { mapTable.insertIgnore(SongArtistMap("video_00001", "UC_B")) }
    }

    fun incompleteAuthorListUpdatesArtistsTextButLeavesLinksUntouched() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow
        coEvery { artistTable.findByNameDirect("LocalArtist") } returns
            Artist(id = "LOCAL_1", name = "LocalArtist")
        val item = SongUpdateProviderFixtures.songItem(
            "Fetched title",
            listOf(SongUpdateProviderFixtures.author("Tanchiky", "UC_A"), SongUpdateProviderFixtures.author("LocalArtist", null))
        )

        // Wait for the suspend song update before checking the artist mappings.
        runBlocking {
            coEvery { Innertube.song("video_00001") } returns SongUpdateProviderFixtures.fetchResult(Result.success(item))
            runSongUpdate(binder, entry, SongUpdateSelection(authors = true))
        }

        val updated = slot<Song>()
        coVerify(exactly = 1) { songTable.updateReplace(capture(updated)) }
        assertEquals("Tanchiky, LocalArtist", updated.captured.artistsText)
        // a names-only entry can't back the list: the mapping is never erased
        coVerify(exactly = 0) { mapTable.deleteBySongId(any()) }
        coVerify(exactly = 0) { mapTable.insertIgnore(any<SongArtistMap>()) }
    }

    fun junkAuthorEntriesAreSkippedConsistentlyByTextAndLinks() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow
        val item = SongUpdateProviderFixtures.songItem(
            "Fetched title",
            listOf(
                SongUpdateProviderFixtures.author("&", "UC_SEP"),   // pure separator carrying a browse id
                SongUpdateProviderFixtures.author("and", "UC_AND"), // standalone conjunction with a browse id
                SongUpdateProviderFixtures.author("  ", null),      // blank name
                SongUpdateProviderFixtures.author("Tanchiky", "UC_A"),
                SongUpdateProviderFixtures.author("siromaru", "UC_B")
            )
        )

        // Wait for the suspend song update before checking the artist mappings.
        runBlocking {
            coEvery { Innertube.song("video_00001") } returns SongUpdateProviderFixtures.fetchResult(Result.success(item))
            runSongUpdate(binder, entry, SongUpdateSelection(authors = true))
        }

        // The stored artistsText is written from the asSong copy of the entry
        // rules, the links from ArtistMappingReconcile.parseAuthorEntries:

        // both copies must skip the same junk entries, so the displayed text
        // and the re-linked artists describe the same artists.
        val updated = slot<Song>()
        coVerify(exactly = 1) { songTable.updateReplace(capture(updated)) }
        assertEquals("Tanchiky, siromaru", updated.captured.artistsText)

        val artists = slot<List<Artist>>()
        coVerify(exactly = 1) { artistTable.upsert(capture(artists)) }
        assertEquals(setOf("Tanchiky", "siromaru"), artists.captured.map { it.name }.toSet())
        coVerify(exactly = 1) { mapTable.insertIgnore(SongArtistMap("video_00001", "UC_A")) }
        coVerify(exactly = 1) { mapTable.insertIgnore(SongArtistMap("video_00001", "UC_B")) }
        // the junk entries end up in neither copy
        coVerify(exactly = 0) { mapTable.insertIgnore(SongArtistMap("video_00001", "UC_SEP")) }
        coVerify(exactly = 0) { mapTable.insertIgnore(SongArtistMap("video_00001", "UC_AND")) }
    }

    fun modifiedStoredArtistsTextIsResetAndReconciled() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow.copy(artistsText = "modified:Custom")
        val item = SongUpdateProviderFixtures.songItem("Fetched title", listOf(SongUpdateProviderFixtures.author("Tanchiky", "UC_A")))

        // Wait for the suspend song update before checking the artist mappings.
        runBlocking {
            coEvery { Innertube.song("video_00001") } returns SongUpdateProviderFixtures.fetchResult(Result.success(item))
            runSongUpdate(binder, entry, SongUpdateSelection(authors = true))
        }

        val updated = slot<Song>()
        coVerify(exactly = 1) { songTable.updateReplace(capture(updated)) }
        // Explicit update replaces the custom artist value.
        assertEquals("Tanchiky", updated.captured.artistsText)
        // The complete provider list also replaces its links.
        coVerify(exactly = 1) { mapTable.deleteBySongId("video_00001") }
        coVerify(exactly = 1) { mapTable.insertIgnore(SongArtistMap("video_00001", "UC_A")) }
    }

    fun blankFetchedArtistsKeepTheStoredValue() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow
        // the video queue fetch returns an empty author list (the channel
        // byline is filtered out): fetched artistsText is ""
        val item = SongUpdateProviderFixtures.songItem("Fetched title", emptyList())

        // Wait for the suspend song update before checking the artist mappings.
        runBlocking {
            coEvery { Innertube.song("video_00001") } returns SongUpdateProviderFixtures.fetchResult(Result.success(item))
            runSongUpdate(binder, entry, SongUpdateSelection(authors = true))
        }

        val updated = slot<Song>()
        coVerify(exactly = 1) { songTable.updateReplace(capture(updated)) }
        // the stored value survives the blank fetch
        assertEquals("Stored artist", updated.captured.artistsText)
        assertEquals("Stored title", updated.captured.title)
        // an empty list reconciles nothing
        coVerify(exactly = 0) { mapTable.deleteBySongId(any()) }
        coVerify(exactly = 0) { mapTable.insertIgnore(any<SongArtistMap>()) }
        coVerify(exactly = 0) { artistTable.upsert(any<List<Artist>>()) }
    }

    fun nonBlankFetchedArtistsStillOverwriteTheStoredValue() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow
        val item = SongUpdateProviderFixtures.songItem("Fetched title", listOf(SongUpdateProviderFixtures.author("Tanchiky", "UC_A")))

        // Wait for the suspend song update before checking the artist mappings.
        runBlocking {
            coEvery { Innertube.song("video_00001") } returns SongUpdateProviderFixtures.fetchResult(Result.success(item))
            runSongUpdate(binder, entry, SongUpdateSelection(authors = true))
        }

        val updated = slot<Song>()
        coVerify(exactly = 1) { songTable.updateReplace(capture(updated)) }
        // the blank-fetch guard must not fire on a real fetch
        assertEquals("Tanchiky", updated.captured.artistsText)
        coVerify(exactly = 1) { mapTable.deleteBySongId("video_00001") }
        coVerify(exactly = 1) { mapTable.insertIgnore(SongArtistMap("video_00001", "UC_A")) }
    }

    fun modifiedStoredArtistsTextSurvivesABlankFetch() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow.copy(artistsText = "modified:Custom")
        val item = SongUpdateProviderFixtures.songItem("Fetched title", emptyList())

        // Wait for the suspend song update before checking the artist mappings.
        runBlocking {
            coEvery { Innertube.song("video_00001") } returns SongUpdateProviderFixtures.fetchResult(Result.success(item))
            runSongUpdate(binder, entry, SongUpdateSelection(authors = true))
        }

        val updated = slot<Song>()
        coVerify(exactly = 1) { songTable.updateReplace(capture(updated)) }
        // the custom value is authoritative even against a blank fetch
        assertEquals("modified:Custom", updated.captured.artistsText)
        coVerify(exactly = 0) { mapTable.deleteBySongId(any()) }
        coVerify(exactly = 0) { mapTable.insertIgnore(any<SongArtistMap>()) }
    }

    fun `artist reset removes linked custom row name and propagates agreeing copies`() {
        val artist = Artist("UC_A", "modified:Tangerl", bookmarkedAt = 123L)
        coEvery { songTable.findByIdDirect(entry.id) } returns storedRow.copy(artistsText = "modified:Tangerl")
        coEvery { artistTable.findByIdDirect(artist.id) } returns artist
        coEvery { mapTable.findArtistsOfDirect(entry.id) } returns listOf(artist)
        coEvery { mapTable.allSongsByDirect(artist.id) } returns listOf(
            storedRow.copy(id = "linked_0001", artistsText = "Tangerl"),
            storedRow.copy(id = "custom_0001", artistsText = "modified:Different"),
        )
        // Wait for the suspend song update before checking the artist mappings.
        runBlocking {
            coEvery { Innertube.song(entry.id) } returns SongUpdateProviderFixtures.fetchResult(Result.success(SongUpdateProviderFixtures.songItem("Fresh", listOf(SongUpdateProviderFixtures.author("Tanger", "UC_A")))))
            runSongUpdate(binder, entry, SongUpdateSelection(authors = true))
        }
        coVerify { artistTable.upsert(match<List<Artist>> { it.single() == artist.copy(name = "Tanger") }) }
        coVerify { songTable.updateArtists("linked_0001", "Tanger") }
        coVerify(exactly = 0) { songTable.updateArtists("custom_0001", any()) }
        coVerify { songTable.updateReplace(match { it.artistsText == "Tanger" }) }
    }

    fun `artist reset preserves custom rows not previously linked to the target`() {
        val artist = Artist("UC_A", "modified:Other custom")
        coEvery { songTable.findByIdDirect(entry.id) } returns storedRow
        coEvery { artistTable.findByIdDirect(artist.id) } returns artist
        coEvery { mapTable.findArtistsOfDirect(entry.id) } returns emptyList()
        // Wait for the suspend song update before checking the artist mappings.
        runBlocking {
            coEvery { Innertube.song(entry.id) } returns SongUpdateProviderFixtures.fetchResult(Result.success(SongUpdateProviderFixtures.songItem("Fresh", listOf(SongUpdateProviderFixtures.author("Tanger", "UC_A")))))
            runSongUpdate(binder, entry, SongUpdateSelection(authors = true))
        }
        coVerify { artistTable.upsert(listOf(artist)) }
        coVerify(exactly = 0) { mapTable.allSongsByDirect(any()) }
    }
}
