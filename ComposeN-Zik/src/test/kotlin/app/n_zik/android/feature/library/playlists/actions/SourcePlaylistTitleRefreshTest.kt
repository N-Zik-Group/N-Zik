package app.n_zik.android.feature.library.playlists.actions

import java.util.concurrent.ConcurrentLinkedQueue

import android.app.Application
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.media.withPodcastSource
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.sync.snapshot
import app.n_zik.android.data.sync.writePlaylistSourceState
import app.n_zik.android.design.image.PosixAtomicFileShadow
import app.n_zik.android.feature.library.playlists.components.PlaylistRemovalResult
import app.n_zik.android.feature.library.playlists.components.removeStoredPlaylistSongs
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, shadows = [PosixAtomicFileShadow::class])
class SourcePlaylistTitleRefreshTest {
    private val fixture = PlaylistSourceRefreshFixture()
    private val db get() = fixture.db
    private lateinit var playlist: Playlist
    private val statements = ConcurrentLinkedQueue<String>()

    @Before fun setup() {
        fixture.setup { statements.add(it.replace("`", "")) }
        playlist = fixture.saved(id = "MPSPPLpodcast")
    }

    @After fun cleanup() = fixture.cleanup()

    private fun media(id: String, title: String?, occurrence: String? = null): MediaItem {
        val extras = occurrence?.let { Bundle().apply { putString("setVideoId", it) } }
        return MediaItem.Builder().setMediaId(id)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setExtras(extras).build()).build()
    }

    // JUnit 4 needs a synchronous entry point to await Room transactions and their assertions.
    private fun roomTest(block: suspend () -> Unit) = runBlocking { block() }

    private suspend fun seed(id: String, title: String): Song {
        val song = Song(id = id, title = title, artistsText = "Local artist", durationText = "4:20",
            thumbnailUrl = "https://example.test/local-cover", likedAt = 456L, totalPlayTimeMs = 98765L,
            position = 12, isYoutubeSong = true).also { it.playCount = 17 }
        db.songTable.insertIgnore(song)
        db.songPlaylistMapTable.map(songId = id, playlistId = playlist.id)
        return song
    }

    @Test fun `aliases share one membership and occurrences while local edits survive source reordering`() = roomTest {
        playlist = fixture.saved("PLaliases", editable = true)
        val custom = seed("keep", "modified:My title")
        assertTrue(refreshPlaylistSource(playlist) {
            listOf(
                media("prefix/x", "Alias", "first"),
                media("prefix/drop", "To remove"),
                media("x", "Canonical", "first"),
                media("prefix/keep", "Replacement"),
            )
        })
        suspend fun mappings() = db.songPlaylistMapTable.mappingsByPosition(playlist.id)
        val initial = mappings()
        assertEquals(listOf("keep", "x", "drop"), initial.map { it.songId })
        assertEquals("first", initial[1].setVideoId)
        assertEquals("Canonical", db.songTable.findByIdDirect("x")?.title)
        assertNull(db.songTable.findByIdDirect("prefix/x"))
        val owner = requireNotNull(ProfileWorkOwner.capture(fixture.context))
        assertEquals(PlaylistRemovalResult(1, 0), removeStoredPlaylistSongs(playlist, listOf("drop"), owner))
        assertTrue(refreshPlaylistSource(playlist) {
            listOf(
                media("nested/new", "New"),
                media("x", "Updated", "second"),
                media("other/x", "Alias", "first"),
                media("new/drop", "Do not restore"),
                media("keep", "Still protected"),
            )
        })
        val rows = mappings()
        assertEquals(listOf("keep", "x", "new"), rows.map { it.songId })
        assertEquals("first", rows[1].setVideoId)
        assertEquals(custom, db.songTable.findByIdDirect("keep"))
        assertEquals("Updated", db.songTable.findByIdDirect("x")?.title)
        val state = requireNotNull(db.playlistSourceStateTable.find(playlist.id)).snapshot()
        assertEquals(setOf("new", "x", "drop", "keep"), state.songIds)
        assertEquals(setOf("drop"), state.localRemovals)
    }

    @Test fun `confirmed addition wins over stale occurrences until the source catches up`() = roomTest {
        playlist = fixture.saved("PLpending", editable = true)
        assertTrue(refreshPlaylistSource(playlist) { listOf(media("x", "Old", "old")) })
        val state = requireNotNull(db.playlistSourceStateTable.find(playlist.id))
        Database.transaction {
            writePlaylistSourceState(state, state.snapshot().withAdditions(setOf("x"), remote = true, occurrence = "new"))
        }
        val old = media("alias/x", "Alias", "old")
        for (current in listOf("old", "new")) {
            assertTrue(refreshPlaylistSource(playlist) { listOf(old, media("x", "Canonical", current)) })
            val row = db.songPlaylistMapTable.mappingsByPosition(playlist.id).single()
            assertEquals("new", row.setVideoId)
            assertEquals("Canonical", db.songTable.findByIdDirect("x")?.title)
            val snapshot = requireNotNull(db.playlistSourceStateTable.find(playlist.id)).snapshot()
            assertEquals(if (current == "old") mapOf("x" to "new") else emptyMap(), snapshot.confirmedAdditions)
        }
    }

    @Test fun `empty normalized and device identities reject the whole source before writes`() = roomTest {
        val before = seed("keep", "Original")
        for (invalid in listOf("prefix/", "prefix/  ", "prefix/local:42", "local:42/remote")) {
            statements.clear()
            assertFalse(refreshPlaylistSource(playlist) {
                listOf(media("keep", "Ignored"), media(invalid, "Invalid"), media("new", "Skipped"))
            })
            assertFalse(statements.any { it.startsWith("INSERT") || it.startsWith("UPDATE") || it.startsWith("DELETE") })
            assertEquals(before, db.songTable.findByIdDirect("keep"))
            assertEquals(listOf("keep"), db.songPlaylistMapTable.mappingsByPosition(playlist.id).map { it.songId })
            assertNull(db.playlistSourceStateTable.find(playlist.id))
        }
    }

    @Test fun `source rename updates existing title without changing statistics likes or other metadata`() = roomTest {
        val before = seed("episode", "Old source title")
        assertTrue(refreshPlaylistSource(playlist) { listOf(media("episode", "New source title")) })
        val after = requireNotNull(db.songTable.findByIdDirect("episode"))
        assertEquals(before.copy(title = "New source title"), after)
        assertEquals(17, after.playCount)
        assertEquals(listOf("episode"), db.songPlaylistMapTable.songsByPositionDirect(playlist.id).map { it.id })
    }

    @Test fun `repeat refresh skips redundant episode writes while keeping prior sources and first occurrences`() =
        roomTest {
            val episodes = List(600) { media("ep-$it", "Title $it").withPodcastSource("MPSPnew") }
            val source = episodes + episodes.take(300).map { media(it.mediaId, "Duplicate").withPodcastSource("MPSPother") }
            val saved = episodes.take(400).mapIndexed { index, item ->
                item.asSong.copy(podcastBrowseId = if (index < 200) "MPSPoriginal" else null)
            }
            fun counts() = listOf(
                statements.count { it.startsWith("UPDATE Song SET podcastBrowseId") },
                statements.count { it.startsWith("INSERT OR IGNORE INTO Song ") },
            )
            db.songTable.insertMissingSongs(saved)
            statements.clear()
            Database.transaction {
                val songs = source.distinctBy(MediaItem::mediaId).map(MediaItem::asSong)
                for (song in songs) songTable.setPodcastSourceIfMissing(song.id, checkNotNull(song.podcastBrowseId))
                for (song in songs) songTable.insertIgnore(song)
            }
            assertEquals(listOf(600, 600), counts())
            val ids = episodes.map(MediaItem::mediaId)
            val reference = db.songTable.findByIdsDirect(ids).associateBy(Song::id)
            db.songTable.deleteAll()
            db.songTable.insertMissingSongs(saved)
            for (expected in listOf(listOf(200, 200), listOf(0, 0))) {
                statements.clear()
                assertTrue(refreshPlaylistSource(playlist) { source })
                assertEquals(expected, counts())
                assertEquals(2, statements.count { it.startsWith("SELECT DISTINCT * FROM Song WHERE id IN") })
                assertEquals(0, statements.count { it.startsWith("UPDATE Song SET title") })
                val rows = db.songPlaylistMapTable.songsByPositionDirect(playlist.id)
                assertEquals(ids, rows.map(Song::id))
                assertEquals(reference, rows.associateBy(Song::id))
            }
        }

    @Test fun `custom modified titles and blank missing source titles remain unchanged`() = roomTest {
        val titles = mapOf("custom" to "modified:My custom title", "upper" to "MODIFIED:Another custom title",
            "blank" to "Retain on blank", "missing" to "Retain on missing", "literal" to "Retain on null string")
        titles.forEach { (id, title) -> seed(id, title) }
        assertTrue(refreshPlaylistSource(playlist) { listOf(media("custom", "Remote replacement"),
            media("upper", "Remote replacement"), media("blank", "  "), media("missing", null), media("literal", "null")) })
        titles.forEach { (id, title) ->
            val stored = requireNotNull(db.songTable.findByIdDirect(id))
            assertEquals(title, stored.title)
            assertEquals(17, stored.playCount)
        }
    }

    @Test fun `failed or rejected source does not update existing title`() = roomTest {
        val before = seed("episode", "Keep old title")
        assertFalse(refreshPlaylistSource(playlist) { null })
        assertFalse(refreshPlaylistSource(playlist) { emptyList() })
        assertFalse(refreshPlaylistSource(playlist) {
            db.playlistTable.update(playlist.copy(browseId = "PLdifferent"))
            listOf(media("episode", "Must not apply"))
        })
        val stored = db.songTable.findByIdDirect("episode")
        assertEquals(before, stored)
        assertEquals(17, stored?.playCount)
    }
}
