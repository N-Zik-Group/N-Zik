package app.n_zik.android.components.ui.screens.home.quickpicks

import androidx.media3.common.Player
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.android.EXPLICIT_PREFIX
import app.n_zik.android.models.Song

class HomeShortcutConfigTest {
    private val artists = (1..10).map { HomeShortcut("artist", "$it", "Artist $it") }
    private val downloads = HomeShortcut("downloaded", "", "Downloaded")
    private val manual = ShortcutConfig(mode = ShortcutMode.Manual)

    @Test
    fun `Home and widget shortcuts apply the same parental markers to automatic and pinned tracks`() {
        val clean = HomeShortcut("track", "one", "Clean")
        val tracks = listOf(clean, clean.copy(id = "two", title = "modified:e:Hidden"), clean.copy(id = "three", title = "E:Hidden"))
        val data = HomeActivityData(library = tracks, pinnedSongs = tracks)
        val pins = manual.copy(pins = tracks)
        assertEquals(listOf(clean), homeShortcuts(data, emptyList(), online = false, parental = true))
        assertEquals(listOf(clean), data.selection(pins, emptyList(), emptyList(), online = false, parental = true))
        assertEquals(tracks, data.selection(pins, emptyList(), emptyList(), online = false, parental = false))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `shortcut edits keep the old grid until the matching tracks arrive and ignore stale results`() = runTest {
        val shortcut = HomeShortcut("track", "one", "One")
        val configs = MutableStateFlow(manual.pin(downloads))
        val one = MutableSharedFlow<List<Song>>()
        val two = MutableSharedFlow<List<Song>>()
        val visible = mutableListOf<Pair<ShortcutConfig, List<Song>>>()
        backgroundScope.launch {
            configs.resolvePins { if (it.single() == "one") one else two }.collect { visible.add(it) }
        }
        runCurrent()
        configs.value = manual.pin(shortcut)
        runCurrent()
        configs.value = manual.pin(shortcut.copy(id = "two"))
        runCurrent()
        one.emit(emptyList())
        runCurrent()
        assertEquals(listOf(manual.pin(downloads) to emptyList<Song>()), visible)
        val resolved = listOf(Song("two", "Two", durationText = null, thumbnailUrl = null))
        two.emit(resolved)
        runCurrent()
        assertEquals(2, visible.size)
        assertEquals(configs.value to resolved, visible.last())
    }

    @Test
    fun `parental playlist mosaics omit explicit songs and blank covers`() {
        val safe = Song("one", "Safe", durationText = null, thumbnailUrl = "cover")
        val hidden = safe.copy(id = "two", title = EXPLICIT_PREFIX + "Hidden", thumbnailUrl = "hidden")
        val empty = safe.copy(id = "three", thumbnailUrl = " ")
        assertEquals(listOf("cover"), parentalShortcutCovers(listOf(hidden, safe, empty)))
        assertTrue(parentalShortcutCovers(listOf(hidden, empty)).isEmpty())
    }

    @Test
    fun `YouTube cover aliases work both ways while exact artwork and keys take priority`() {
        val plain = HomeShortcut("youtubePlaylist", "PLmix", "Local")
        val prefixed = plain.copy(id = "VLPLmix")
        for ((item, alias) in listOf(plain to prefixed, prefixed to plain)) {
            val data = HomeActivityData(library = listOf(item), linkedPlaylistIds = mapOf(item.key to 51L))
            val remote = alias.copy(artwork = "alias")
            val options = data.shortcutOptions(emptyList(), listOf(remote), emptyList(), parental = false)
            assertEquals(listOf(item, remote), options.items)
            assertEquals(51L, remote.coverPlaylistId(options))
            assertEquals("alias", item.coverUrl(options))
            val both = data.copy(linkedPlaylistIds = data.linkedPlaylistIds + (alias.key to 52L))
                .shortcutOptions(emptyList(), listOf(remote, item.copy(artwork = "exact")), emptyList(), parental = false)
            assertEquals(51L, item.coverPlaylistId(both))
            assertEquals("exact", item.coverUrl(both))
            assertEquals(52L, alias.coverPlaylistId(both))
            assertEquals("alias", alias.coverUrl(both))
        }
    }

    @Test
    fun `the cover keeps the paused player and follows a replacement for the same track`() {
        val track = HomeShortcut("track", "42", "Song")
        val paused = mockk<Player> { every { isPlaying } returns false }
        val replacement = mockk<Player>()
        assertSame(paused, track.indicatorPlayer(paused, "42"))
        assertSame(replacement, track.indicatorPlayer(replacement, "42"))
        assertNull(track.indicatorPlayer(null, "42"))
        assertNull(track.indicatorPlayer(replacement, "new"))
        assertNull(track.copy(type = "album").indicatorPlayer(replacement, "42"))
    }

    @Test
    fun `linked covers and suggested images never change the selected shortcut`() {
        val playlist = HomeShortcut("youtubePlaylist", "PLmix", "Local name")
        val podcast = HomeShortcut("podcast", "MPSPshow", "Show")
        val local = HomeShortcut("playlist", "51", "Mix")
        val rewind = HomeShortcut("rewindPlaylist", "52", "Rewind")
        val data = HomeActivityData(
            library = listOf(playlist, podcast, local, rewind),
            linkedPlaylistIds = mapOf(playlist.key to 51L, podcast.key to 53L),
        )
        val suggestions = listOf(
            playlist.copy(title = "Other name", artwork = "mix-cover"),
            podcast.copy(title = EXPLICIT_PREFIX + "Hidden", artwork = "hidden-cover"),
        )
        val options = data.shortcutOptions(listOf(downloads), suggestions, listOf(downloads), parental = true)
        assertEquals(data.library, options.items)
        assertEquals(listOf(51L, 53L, 51L, 52L), options.items.map { it.coverPlaylistId(options) })
        assertEquals("mix-cover", playlist.coverUrl(options))
        assertNull(podcast.coverUrl(options))
        val selected = manual.pin(downloads).pin(options.items.first(), downloads.key)
        assertEquals(manual.pin(playlist), decodeShortcuts(Json.encodeToString(selected)))
    }

    @Test
    fun `collection images are type specific and built in destinations always use icons`() {
        val types = listOf("album", "artist", "track", "episode", "youtubePlaylist", "podcast")
        val items = types.map { HomeShortcut(it, "1", it, "image-$it") }
        val options = HomeActivityData().shortcutOptions(emptyList(), items, emptyList(), parental = false)
        for (item in items) {
            assertEquals(item.artwork, item.coverUrl(null))
            assertEquals(item.artwork, item.copy(artwork = " ").coverUrl(options))
            assertNull(item.copy(artwork = " ").coverUrl(null))
            assertNull(item.coverPlaylistId(options))
        }
        for (type in shortcutDestinations.keys) {
            val destination = HomeShortcut(type, "", type, "ignored")
            assertNull(destination.coverUrl(options))
            assertNull(destination.coverPlaylistId(options))
        }
    }

    @Test
    fun `only the current track or episode highlights even when ids collide`() {
        for (type in shortcutCollections.keys) {
            val item = HomeShortcut(type, "42", type)
            assertEquals(type == "track" || type == "episode", item.isCurrentTrack("42"))
            assertFalse(item.isCurrentTrack("43"))
            assertFalse(item.isCurrentTrack(null))
        }
        assertFalse(downloads.isCurrentTrack(""))
    }

    @Test
    fun `automatic ignores saved pins and mixed fills only the unused slots`() {
        val pinned = ShortcutConfig().pin(downloads).pin(artists[3])
        assertEquals(ShortcutMode.Mixed, pinned.mode)
        assertEquals(
            listOf(downloads, artists[3]) + artists.take(7).filterNot { it == artists[3] },
            pinned.resolve(artists, listOf(downloads), false),
        )
        assertEquals(
            artists.take(8),
            pinned.copy(mode = ShortcutMode.Automatic).resolve(artists, listOf(downloads), false),
        )
        assertTrue(manual.resolve(artists, artists, false).isEmpty())
    }

    @Test
    fun `unchecked pins follow their keys through reorder until apply`() {
        val original = artists.fold(manual) { config, item -> config.pin(item) }
        val moved = original.move(0, 4)
        val changed = moved.applyRemovals(setOf(artists.first().key)).pin(downloads)
        assertEquals(QUICK_ACCESS_SIZE, changed.pins.size)
        assertEquals(original.pins.drop(1) + downloads, changed.pins)
        assertEquals(listOf(artists.first().key), changed.hidden)
        assertEquals(original, original.applyRemovals(emptySet()))
    }

    @Test
    fun `manual order survives serialization and replacement at capacity`() {
        val full = artists.fold(manual) { config, item -> config.pin(item) }
        assertEquals(artists.take(8), full.pins)
        val changed = full.move(2, -1).pin(downloads, artists[1].key)
        assertEquals(listOf(artists[0], artists[2], downloads) + artists.subList(3, 8), changed.pins)
        assertEquals(changed, decodeShortcuts(Json.encodeToString(changed)))
        assertEquals(changed, changed.move(0, -1))
        assertEquals(changed, changed.move(7, 1))
        assertEquals(8, changed.pin(downloads).pins.size)
    }

    @Test
    fun `removing a mixed pin hides its suggestion until pinned again`() {
        val removed = ShortcutConfig().pin(artists[1]).remove(artists[1].key)
        assertEquals(artists[8], removed.resolve(artists, artists, false)[1])
        assertEquals(artists[1], removed.pin(artists[1]).resolve(artists, artists, false).first())
    }

    @Test
    fun `deleted local items and parental exclusions cannot reappear through saved titles`() {
        val local = HomeShortcut("playlist", "1", "Old")
        val song = HomeShortcut("episode", "song", "Episode")
        val config = manual.pin(local).pin(song).pin(downloads)
        val current = listOf(local.copy(title = EXPLICIT_PREFIX + "Hidden"), downloads.copy(title = "Translated"))
        assertEquals(listOf(current.last()), config.resolve(artists, current, true))
        assertEquals(current, config.resolve(artists, current, false))
    }

    @Test
    fun `invalid and duplicate shortcut identities are discarded`() {
        val invalid = listOf(HomeShortcut("playlist", "bad", "Mix"), HomeShortcut("unknown", "1", "Hidden"))
        val encoded = Json.encodeToString(manual.copy(pins = invalid + downloads + downloads + artists))
        assertEquals(listOf(downloads) + artists.take(7), decodeShortcuts(encoded).pins)
    }
}
