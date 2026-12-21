package app.n_zik.android.feature.home.screen.songs

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.android.data.metadata.EXPLICIT_PREFIX
import app.n_zik.android.data.recommendations.eligibleTopSongs
import app.n_zik.android.data.settings.options.DurationInMinutes
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.feature.library.options.BuiltInPlaylist
import app.n_zik.android.models.Song

class HomeSongsProjectionTest {
    private fun song(id: String, title: String = id, artist: String? = null) =
        Song(id, title, artist, durationText = null, thumbnailUrl = null)

    @Test
    fun `completed downloads update the list without restarting the song query`() = runTest {
        val first = song("first")
        val next = song("next")
        val completed = MutableStateFlow(setOf(first.id))
        val results = Channel<List<Song>>(Channel.UNLIMITED)
        var songQueries = 0
        val songs = flow {
            songQueries++
            emit(listOf(first, next))
            awaitCancellation()
        }
        val collecting = launch {
            songs.filterCompletedDownloads(completed).collect { results.send(it) }
        }
        try {
            assertEquals(listOf(first), results.receive())
            completed.value = setOf(first.id, next.id)
            assertEquals(listOf(first, next), results.receive())
            assertEquals(1, songQueries)
        } finally {
            collecting.cancelAndJoin()
        }
    }

    @Test
    fun `song origin filter is limited to synchronized favorites and disliked songs`() {
        val tabs = BuiltInPlaylist.entries
        assertEquals(
            setOf(BuiltInPlaylist.Favorites, BuiltInPlaylist.Disliked),
            tabs.filter { it.hasSongOriginFilter(youtubeSyncEnabled = true) }.toSet(),
        )
        assertTrue(tabs.none { it.hasSongOriginFilter(youtubeSyncEnabled = false) })
    }

    @Test
    fun `all keeps its sort order while adding only scanned device songs`() {
        val songs = listOf(
            song("remote-played").copy(totalPlayTimeMs = 1L),
            song("local:1"),
            song("remote-hidden"),
            song("local:2"),
        )
        assertEquals(
            listOf("remote-played", "local:1"),
            projectHomeLibrarySongs(songs, setOf("local:1"), excludeHidden = true).map(Song::id),
        )
        assertEquals(
            listOf("remote-played", "remote-hidden"),
            projectHomeLibrarySongs(songs, emptySet()).map(Song::id),
        )
    }

    @Test
    fun `device songs join tabs based on library activity without counting as cached or downloaded`() {
        assertEquals(
            setOf(BuiltInPlaylist.All, BuiltInPlaylist.Favorites, BuiltInPlaylist.Disliked, BuiltInPlaylist.Top, BuiltInPlaylist.History),
            BuiltInPlaylist.entries.filter { it.includesDeviceLibrarySongs() }.toSet(),
        )
    }

    @Test
    fun `preserves sequential clamped insertion and first occurrence before filtering`() = runTest {
        val explicit = song("duplicate", EXPLICIT_PREFIX + "Hidden")
        val input = HomeSongsBaseInput(
            listOf(song("a"), song("duplicate", "Visible"), song("b")), true,
            linkedMapOf(explicit to -8, song("tail") to 100, song("middle") to 2), true,
        )
        assertEquals(listOf("a", "middle", "b", "tail"), projectHomeSongsBase(input).map { it.id })
        assertEquals(listOf("duplicate", "a", "middle", "b", "tail"),
            projectHomeSongsBase(input.copy(parentalControlEnabled = false)).map { it.id })
        assertEquals(listOf("a", "duplicate", "b"),
            projectHomeSongsBase(input.copy(recommendationsEnabled = false)).map { it.id })
    }

    @Test
    fun `parental control removes marked source rows from list and search`() = runTest {
        val songs = listOf(
            song("plain", "e:Example"),
            song("uppercase", "E:Example"),
            song("marked-edit", "modified:e:Example"),
            song("ordinary-edit", "modified:Example"),
        )
        val input = HomeSongsBaseInput(
            songs, recommendationsEnabled = false, recommendations = emptyMap(), parentalControlEnabled = true,
        )

        val projected = projectHomeSongsBase(input)
        assertEquals(listOf("ordinary-edit"), projected.map(Song::id))
        assertEquals(projected, searchHomeSongs(projected, "example"))
        assertEquals(songs, projectHomeSongsBase(input.copy(parentalControlEnabled = false)))
    }

    @Test
    fun `recommendations stay outside the device group in the displayed and playback order`() = runTest {
        val scanned = setOf("local:1", "local:2")
        val library = projectHomeLibrarySongs(
            listOf(song("a"), song("local:1"), song("local:2"), song("local:removed"), song("b")),
            scanned,
        )
        val input = HomeSongsBaseInput(
            library, true, mapOf(song("recommendation") to 2), false, SortOrder.Ascending,
        )
        assertEquals(listOf("local:1", "local:2", "a", "recommendation", "b"), projectHomeSongsBase(input).map(Song::id))
        assertEquals(listOf("a", "recommendation", "b", "local:1", "local:2"),
            projectHomeSongsBase(input.copy(deviceSortOrder = SortOrder.Descending)).map(Song::id))
    }

    @Test
    fun `matches title or artist ignoring case and handles null artists`() = runTest {
        val input = HomeSongsBaseInput(
            listOf(song("a", "HELLO"), song("b", "Other", "Hello artist"), song("c", "Other")),
            false, emptyMap(), false,
        )
        val base = projectHomeSongsBase(input)
        assertEquals(listOf("a", "b"), searchHomeSongs(base, "hello").map { it.id })
        assertTrue(searchHomeSongs(base, "absent").isEmpty())
        assertEquals(3, searchHomeSongs(base, "").size)
    }

    @Test
    fun `projection reads song data off the calling thread`() = runTest {
        val caller = Thread.currentThread()
        val reader = AtomicReference<Thread>()
        val items = object : AbstractList<Song>() {
            override val size = 1
            override fun get(index: Int): Song {
                reader.set(Thread.currentThread())
                return song("a")
            }
        }
        assertEquals(listOf("a"), projectHomeSongsBase(HomeSongsBaseInput(items, false, emptyMap(), false)).map { it.id })
        assertNotEquals(caller, reader.get())
    }

    @Test
    fun `cancelled old projection cannot publish over a newer query`() = runTest {
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val slowItems = object : AbstractList<Song>() {
            override val size = 1
            override fun get(index: Int): Song {
                started.complete(Unit)
                check(release.await(10, TimeUnit.SECONDS))
                return song("old")
            }
        }
        val published = mutableListOf<String>()
        val old = launch {
            searchHomeSongs(slowItems, "old")
            published += "old"
        }
        try {
            started.await()
            old.cancel()
            val latest = searchHomeSongs(listOf(song("new")), "new")
            published += latest.single().id
        } finally {
            release.countDown()
            old.cancelAndJoin()
        }
        assertEquals(listOf("new"), published)
    }

    @Test
    fun `Top fills ten positions after a rescan removes two local leaders`() {
        val remote = (1..10).map { song("remote$it") }
        val candidates = listOf(
            song("local:1"), song("local:2"), song("import").copy(totalPlayTimeMs = 1L), song("blank", " "),
        ) + remote
        fun top(ids: Set<String>) = projectHomeLibrarySongs(candidates, ids)
            .eligibleTopSongs(10, DurationInMinutes.Disabled, false)
        assertEquals(remote, top(emptySet()))
        assertEquals(listOf(candidates.first()) + remote.take(9), top(setOf("local:1")))
        assertEquals(remote.take(2), remote.take(2).eligibleTopSongs(10, DurationInMinutes.Disabled, false))
    }

    @Test
    fun `top filters before limiting and excludes the exact duration boundary`() {
        val titles = listOf("e:explicit", "long", "first", "second", "third")
        val songs = titles.map { song(it).copy(durationText = if (it == "long") "3:00" else "2:59") }
        assertEquals(listOf("first", "second"), songs.eligibleTopSongs(2, DurationInMinutes.`3`, true).map { it.title })
        assertEquals(titles, songs.eligibleTopSongs(5, DurationInMinutes.Disabled, false).map { it.title })
    }
}
