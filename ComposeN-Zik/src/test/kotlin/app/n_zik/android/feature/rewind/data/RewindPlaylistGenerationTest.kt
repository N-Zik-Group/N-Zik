package app.n_zik.android.feature.rewind.data

import java.time.LocalDate
import java.time.ZoneId
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.R
import app.n_zik.android.data.database.Database
import app.n_zik.android.feature.rewind.data.RewindPlaylists.rewindDisplayName
import app.n_zik.android.models.Playlist
import app.n_zik.android.core.coroutines.NzikDispatchers

class RewindGenerationTestApplication : Application()

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = RewindGenerationTestApplication::class)
internal class RewindPlaylistGenerationTest : RewindPlaylistGenerationTestBase() {
    // Pure contract: names, windows, display names

    @Test
    fun monthlyNameZeroPadsTheMonth() {
        assertEquals("rewind-monthly:202602", RewindPlaylists.monthlyName(2026, 2))
        assertEquals("rewind-monthly:202612", RewindPlaylists.monthlyName(2026, 12))
    }

    @Test
    fun yearlyNameBuildsTheYearlyName() {
        assertEquals("rewind-yearly:2026", RewindPlaylists.yearlyName(2026))
    }

    @Test
    fun windowForDerivesTheWholeMonth() {
        val zone = ZoneId.systemDefault()
        val start = LocalDate.of(2026, 2, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = LocalDate.of(2026, 3, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        assertEquals(start to end, RewindPlaylists.windowFor("rewind-monthly:202602", now = 0L))
    }

    @Test
    fun windowForDerivesTheWholeYear() {
        val zone = ZoneId.systemDefault()
        val start = LocalDate.of(2026, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = LocalDate.of(2027, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        assertEquals(start to end, RewindPlaylists.windowFor("rewind-yearly:2026", now = 0L))
    }

    @Test
    fun windowForAlltimeCoversTheWholeHistory() {
        val now = 1_750_000_000_000L
        assertEquals(0L to now, RewindPlaylists.windowFor("rewind-alltime", now = now))
    }

    @Test
    fun windowForReturnsNullForForeignAndMalformedNames() {
        assertNull(RewindPlaylists.windowFor("my playlists"))
        // the legacy "monthly:" prefix is a different feature and must not resolve
        assertNull(RewindPlaylists.windowFor("monthly:202602"))
        assertNull(RewindPlaylists.windowFor("rewind-monthly:20262")) // 5-digit tail
        assertNull(RewindPlaylists.windowFor("rewind-monthly:202613")) // month 13
        assertNull(RewindPlaylists.windowFor("rewind-yearly:202")) // 3-digit year
        // a user-created playlist can carry a prefix-shaped but non-numeric tail:
        // "anything else" must resolve to null, never an exception
        assertNull(RewindPlaylists.windowFor("rewind-monthly:2026ab"))
        assertNull(RewindPlaylists.windowFor("rewind-monthly:ab2602"))
        assertNull(RewindPlaylists.windowFor("rewind-yearly:abcd"))
    }

    @Test
    fun rewindClassification() {
        assertTrue(RewindPlaylists.isRewind("rewind-monthly:202602"))
        assertTrue(RewindPlaylists.isRewind("rewind-yearly:2026"))
        assertTrue(RewindPlaylists.isRewind("rewind-alltime"))
        assertTrue(RewindPlaylists.isAlltime("REWIND-ALLTIME")) // ignoreCase
        assertTrue(RewindPlaylists.isRewind("REWIND-ALLTIME"))
        // the legacy monthly: prefix (different feature) is not a rewind name
        assertFalse(RewindPlaylists.isRewind("monthly:202602"))
        assertFalse(RewindPlaylists.isAlltime("rewind-alltimex"))
    }

    @Test
    fun rewindDisplayNameFormatsMonthlyWithTheLocalizedMonth() {
        val app = ApplicationProvider.getApplicationContext<RewindGenerationTestApplication>()
        val expected = app.getString(R.string.rewind_title) + " " +
            String.format(app.getString(R.string.calendar_month_february_with_year), "2026")
        assertEquals(expected, app.rewindDisplayName("rewind-monthly:202602"))
    }

    @Test
    fun rewindDisplayNameFormatsYearlyWithTheYear() {
        val app = ApplicationProvider.getApplicationContext<RewindGenerationTestApplication>()
        assertEquals(
            app.getString(R.string.rewind_title) + " 2026",
            app.rewindDisplayName("rewind-yearly:2026")
        )
    }

    @Test
    fun rewindDisplayNameFormatsAlltime() {
        val app = ApplicationProvider.getApplicationContext<RewindGenerationTestApplication>()
        assertEquals(
            app.getString(R.string.rewind_title) + " " + app.getString(R.string.rewind_alltime_name),
            app.rewindDisplayName("rewind-alltime")
        )
    }

    @Test
    fun rewindDisplayNameIsANoOpForForeignNames() {
        val app = ApplicationProvider.getApplicationContext<RewindGenerationTestApplication>()
        assertEquals("My Playlist", app.rewindDisplayName("My Playlist"))
    }

    // JUnit 4 needs runBlocking to await the real Room transactions before each test returns.

    @Test
    fun creationWritesTheWindowTopSongsToPositionsInTopOrder() = runBlocking {
        val from = 1_750_000_000_000L
        val to = from + 86_400_000L
        insertSong("gen_song_a")
        insertSong("gen_song_b")
        insertSong("gen_song_c")
        insertEvent("gen_song_a", from + 1_000, 100_000)
        insertEvent("gen_song_b", from + 2_000, 50_000)
        insertEvent("gen_song_c", from + 3_000, 10_000)

        val count = generateRewindPlaylist("rewind-gen-order", from, to, GenerateMode.CreateIfMissing)

        assertEquals(3, count)
        val id = awaitPlaylistContent("rewind-gen-order", listOf("gen_song_a", "gen_song_b", "gen_song_c"))
        val mapped = listOf("gen_song_a", "gen_song_b", "gen_song_c").map { songId ->
            withContext(NzikDispatchers.DATA) {
                Database.songPlaylistMapTable.findPositionOf(songId, id)
            }
        }
        // The ranked snapshot is read back by sortSongsByPosition.
        assertEquals(listOf(0, 1, 2), mapped)
    }

    @Test
    fun repeatedEventsProduceOneRankedRowPerSongWithoutGaps() = runBlocking {
        val from = 1_755_000_000_000L
        val name = "rewind-repeat-order"
        insertSong("repeat_a")
        insertSong("repeat_b")
        insertEvent("repeat_a", from + 1_000, 40_000)
        insertEvent("repeat_b", from + 2_000, 60_000)
        insertEvent("repeat_a", from + 3_000, 40_000)

        assertEquals(2, generateRewindPlaylist(name, from, from + 4_000, GenerateMode.CreateIfMissing))
        val id = awaitPlaylistContent(name, listOf("repeat_a", "repeat_b"))
        withContext(NzikDispatchers.DATA) {
            assertEquals(0, Database.songPlaylistMapTable.findPositionOf("repeat_a", id))
            assertEquals(1, Database.songPlaylistMapTable.findPositionOf("repeat_b", id))
        }
    }

    @Test
    fun createIfMissingLeavesAnExistingPlaylistUntouched() = runBlocking {
        val from = 1_760_000_000_000L
        val to = from + 86_400_000L
        insertSong("gen_skip_old")
        insertSong("gen_skip_new")
        insertEvent("gen_skip_new", from + 1_000, 100_000)
        val existingId = withContext(NzikDispatchers.DATA) {
            Database.playlistTable.insert(Playlist(name = "rewind-gen-skip"))
        }
        withContext(NzikDispatchers.DATA) {
            Database.songPlaylistMapTable.map("gen_skip_old", existingId)
        }

        val count = generateRewindPlaylist("rewind-gen-skip", from, to, GenerateMode.CreateIfMissing)

        assertEquals("an existing playlist must be skipped, not rewritten", 0, count)
        // the skip path enqueues no write: an immediate read is deterministic
        assertEquals(existingId, playlistIdNow("rewind-gen-skip"))
        assertEquals(
            "the pre-existing content must stay, and the window songs must not be added",
            listOf("gen_skip_old"),
            songsIn(existingId)
        )
    }

    @Test
    fun regenerateReplacesTheExistingContent() = runBlocking {
        val from = 1_770_000_000_000L
        val to = from + 86_400_000L
        insertSong("gen_regen_old")
        insertSong("gen_regen_new")
        insertEvent("gen_regen_old", from + 1_000, 100_000)

        val first = generateRewindPlaylist("rewind-gen-regen", from, to, GenerateMode.CreateIfMissing)
        assertEquals(1, first)
        val oldId = awaitPlaylistContent("rewind-gen-regen", listOf("gen_regen_old"))

        // the window now has a new top song
        insertEvent("gen_regen_new", from + 2_000, 200_000)

        val second = generateRewindPlaylist("rewind-gen-regen", from, to, GenerateMode.Regenerate)
        assertEquals(2, second)
        // poll the settled content: Regenerate deletes and recreates, so the row id changes
        // and only the current window top list remains, in top order
        val newId = awaitPlaylistContent("rewind-gen-regen", listOf("gen_regen_new", "gen_regen_old"))
        assertTrue("Regenerate deletes and recreates the playlist (new row id)", oldId != newId)
    }

    @Test
    fun regenerationPreservesAnUnmarkedPlaylistWithTheSameName() = runBlocking {
        val name = RewindPlaylists.yearlyName(1989)
        val from = 1_735_689_600_000L
        val oldSong = "rewind-collision-user-song"
        val generatedSong = "rewind-collision-generated-song"
        insertSong(oldSong)
        insertSong(generatedSong)
        insertEvent(generatedSong, from + 1_000, 60_000)
        val original = withContext(NzikDispatchers.DATA) {
            val id = Database.playlistTable.insert(Playlist(name = name))
            Database.songPlaylistMapTable.map(oldSong, id)
            id
        }

        assertEquals(1, generateRewindPlaylist(name, from, from + 2_000, GenerateMode.Regenerate))
        val generated = requireNotNull(Database.playlistTable.findByBrowseId(RewindPlaylists.generatedSourceId(name)).first())
        assertTrue(original != generated.id)
        assertEquals(listOf(oldSong), songsIn(original))
        assertEquals(listOf(generatedSong), songsIn(generated.id))
    }

    @Test
    fun emptyWindowCreatesNothing() = runBlocking {
        val from = 1_780_000_000_000L
        val to = from + 86_400_000L
        // a song exists but has no event inside the window
        insertSong("gen_empty")

        val count = generateRewindPlaylist("rewind-gen-empty", from, to, GenerateMode.CreateIfMissing)

        assertEquals(0, count)
        // count == 0 means no write was ever enqueued for this name: an immediate read
        // is deterministic (nothing is in flight)
        assertEquals(
            "an empty window must not create a playlist",
            null,
            Database.playlistTable.findByName("rewind-gen-empty").first()
        )
    }

    @Test
    fun emptyWindowLeavesAnExistingPlaylistIntact() = runBlocking {
        val from = 1_790_000_000_000L
        val to = from + 86_400_000L
        insertSong("gen_empty_keep")
        val existingId = withContext(NzikDispatchers.DATA) {
            Database.playlistTable.insert(Playlist(name = "rewind-gen-empty-keep"))
        }
        withContext(NzikDispatchers.DATA) {
            Database.songPlaylistMapTable.map("gen_empty_keep", existingId)
        }

        val count = generateRewindPlaylist("rewind-gen-empty-keep", from, to, GenerateMode.Regenerate)

        assertEquals(0, count)
        // the empty window enqueues no write: an immediate read is deterministic
        assertEquals(
            "the Regenerate path must NOT delete the playlist on an empty window",
            existingId,
            playlistIdNow("rewind-gen-empty-keep")
        )
        assertEquals(listOf("gen_empty_keep"), songsIn(existingId))
    }

}
