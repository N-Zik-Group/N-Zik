package app.n_zik.android.feature.home.screen.shortcuts

import java.time.LocalDate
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
import app.n_zik.android.feature.home.screen.activity.HomeActivityData
import app.n_zik.android.feature.home.screen.activity.homeShortcuts
import app.n_zik.android.feature.home.screen.activity.indicatorPlayer
import app.n_zik.android.feature.home.screen.activity.isCurrentTrack
import app.n_zik.android.feature.home.screen.activity.resolvePins
import app.n_zik.android.feature.home.screen.feed.state.HomeShelfMemory
import app.n_zik.android.feature.home.screen.loading.HomeAccountIdentity
import app.n_zik.android.data.metadata.EXPLICIT_PREFIX
import app.n_zik.android.models.Song
import app.n_zik.android.feature.history.screen.activity.HistoryActivity
import app.n_zik.android.components.ui.screens.home.shortcuts.HomeShortcut
import app.n_zik.android.components.ui.screens.home.shortcuts.QUICK_ACCESS_SIZE
import app.n_zik.android.components.ui.screens.home.shortcuts.ShortcutConfig
import app.n_zik.android.components.ui.screens.home.shortcuts.ShortcutMode
import app.n_zik.android.components.ui.screens.home.shortcuts.currentPin
import app.n_zik.android.components.ui.screens.home.shortcuts.decodeShortcuts
import app.n_zik.android.components.ui.screens.home.shortcuts.forOwner
import app.n_zik.android.components.ui.screens.home.shortcuts.shortcutCollections
import app.n_zik.android.components.ui.screens.home.shortcuts.shortcutDestinations

class HomeShortcutConfigTest {
    private val artists = (1..10).map { HomeShortcut("artist", "$it", "Artist $it") }
    private val downloads = HomeShortcut("downloaded", "", "Downloaded")
    private val manual = ShortcutConfig(mode = ShortcutMode.Manual)

    @Test
    fun `automatic keeps eight dormant pins until the user picks a slot or reactivates a pin`() {
        val saved = manual.copy(pins = artists.take(8), hidden = listOf(downloads.key))
        val automatic = saved.copy(mode = ShortcutMode.Automatic)
        assertTrue(automatic.dormantFull)
        assertSame(automatic, automatic.pin(artists[8]))
        assertEquals(saved.copy(mode = ShortcutMode.Mixed), automatic.pin(artists[3]))
        val replaced = automatic.pin(artists[8], artists[3].key)
        assertEquals(ShortcutMode.Mixed, replaced.mode)
        assertEquals(saved.pins.toMutableList().apply { set(3, artists[8]) }, replaced.pins)
        assertEquals(saved.hidden, replaced.hidden)
        assertFalse(replaced.dormantFull)
        assertEquals(artists.take(8), automatic.pins)
    }

    @Test
    fun `restore options include accessible history sources but never searches or offline remote items`() {
        val album = HomeShortcut("album", "a", "Recent", "cover")
        val activity = HistoryActivity("key", LocalDate.of(2026, 1, 1), album.type, album.id, album.title,
            album.artwork, false, 1L, emptyList())
        val data = HomeActivityData(recent = listOf(
            activity, activity.copy(sourceType = "search", sourceTitle = "Query"),
            activity.copy(sourceId = "unsafe", sourceTitle = EXPLICIT_PREFIX + "Explicit"),
        ))
        fun options(source: HomeActivityData, online: Boolean) =
            source.shortcutOptions(emptyList(), emptyList(), emptyList(), true, online).items
        assertEquals(listOf(album), options(data, true))
        assertTrue(options(data, false).isEmpty())
        assertTrue(options(HomeActivityData(), true).isEmpty())
        val hidden = manual.pin(album).remove(album.key)
        assertEquals(manual.pin(album), hidden.restore(setOf(album.key), options(data, true).associateBy { it.key }))
    }

    @Test
    fun `YouTube history cannot supply a private playlist title or artwork to shortcuts`() {
        val old = HomeShortcut("youtubePlaylist", "p", "Private", "private-cover")
        val activity = HistoryActivity(
            "key", LocalDate.of(2026, 1, 1), old.type, old.id, old.title, old.artwork, false, 1L, emptyList(),
        )
        val data = HomeActivityData(recent = listOf(activity))
        val current = old.copy(title = "Current", artwork = null)
        val suggestions = listOf(current)
        assertTrue(data.selection(manual.pin(old), emptyList(), emptyList(), true, false).isEmpty())
        assertTrue(data.shortcutOptions(emptyList(), emptyList(), emptyList(), false).items.isEmpty())
        assertTrue(homeShortcuts(data, suggestions, false, false).isEmpty())
        assertEquals(suggestions, homeShortcuts(data, suggestions, true, false))
        val local = data.copy(library = suggestions)
        assertEquals(suggestions, homeShortcuts(local, emptyList(), false, false))
        assertEquals(suggestions, local.shortcutOptions(emptyList(), emptyList(), emptyList(), false).items)
    }

    @Test
    fun `chained replacements preserve other slots and do not reuse an earlier exclusion`() {
        val favorites = HomeShortcut("favorites", "", "Favorites")
        fun page(vararg ids: Int) = ShortcutConfig().resolve(
            artists, artists, false, destinations = listOf(favorites),
            replaced = ids.mapTo(linkedSetOf()) { artists[it - 1].key },
        )
        val expected = listOf(favorites, artists[9], artists[8]) + artists.subList(2, 7)
        assertEquals(expected, page(1, 2, 8))
        assertEquals(expected, page(8, 2, 1))
    }

    @Test
    fun `remote pin fallback requires verified ownership and current metadata takes precedence`() {
        val first = HomeAccountIdentity("session-one", true, "channel-one", "0")
        val owner = requireNotNull(first.shortcutOwner())
        val other = HomeAccountIdentity("session-two", true, "channel-two", "0").shortcutOwner()
        val remote = HomeShortcut("youtubePlaylist", "p", "Private", "old-cover")
        val pin = remote.forOwner(owner)
        val raw = Json.encodeToString(manual.pin(pin))
        assertFalse(raw.contains("session-one") || raw.contains("channel-one"))
        val config = decodeShortcuts(raw)
        assertEquals(listOf(pin), config.resolve(artists, artists, false, owner = owner))
        assertTrue(config.resolve(artists, artists, false, owner = other).isEmpty())
        assertNull(pin.currentPin(emptyMap(), other))
        assertTrue(manual.pin(remote).resolve(artists, artists, false, owner = owner).isEmpty())
        val current = remote.copy(title = "Current", artwork = null)
        assertEquals(listOf(current), config.resolve(emptyList(), listOf(current), false, owner = other))
        assertEquals(current, pin.currentPin(mapOf(current.key to current), other))
    }

    @Test
    fun `pull after replacing the first suggestion avoids all seven actual visible suggestions`() {
        val favorites = HomeShortcut("favorites", "", "Favorites")
        val pool = (1..14).map { HomeShortcut("artist", "$it", "Artist $it") }
        val memory = HomeShelfMemory()
        val config = ShortcutConfig()
        fun page(revision: Int): List<HomeShortcut> {
            memory.forRevision(revision)
            return HomeActivityData().selection(
                config, listOf(favorites), pool, true, false, revision,
                memory.replacedShortcuts.value, memory.previousShortcuts,
            ).also { memory.recordShortcuts(config, it) }
        }
        val initial = page(0)
        memory.replacedShortcuts.value += initial[1].key
        val visible = page(0)
        assertEquals(pool[7], visible[1])
        val next = page(1)
        assertEquals(favorites, next.first())
        assertEquals(8, next.size)
        assertEquals(setOf(favorites), visible.intersect(next.toSet()))
        assertEquals(next, page(1))
    }

    @Test
    fun `only available pins consume restore capacity and legacy exclusions stay selectable`() {
        val full = artists.take(8).fold(manual) { config, item -> config.pin(item) }
        val a = artists[0].key
        val b = artists[1].key
        val legacy = "album:legacy"
        val draft = full.remove(a).remove(b).remove(legacy).pin(downloads)
        val known = artists.associateBy { it.key }
        assertEquals(setOf(b), draft.blockedRestores(known - b, emptySet()))
        assertTrue(draft.blockedRestores(known, setOf(legacy)).isEmpty())
        assertEquals(setOf(b), draft.blockedRestores(known, setOf(a, legacy)))
        val applied = draft.restore(setOf(a, legacy), known)
        assertEquals(listOf(b), applied.hidden)
        assertEquals(setOf(b), applied.blockedRestores(known, emptySet()))
        val freed = applied.applyRemovals(setOf(downloads.key))
        assertFalse(b in freed.blockedRestores(known, emptySet()))
        assertEquals(listOf(a, b, legacy), draft.hidden)
    }

    @Test
    fun `manual and mixed pins return to their slots with current safe labels in either order`() {
        val old = artists[0].copy(title = "Private name", artwork = "private-cover")
        val current = listOf(downloads, artists[0], artists[1], artists[2])
        val available = current.associateBy { it.key }
        for (mode in listOf(ShortcutMode.Manual, ShortcutMode.Mixed)) {
            val original = ShortcutConfig(mode).pin(downloads).pin(old).pin(artists[1]).pin(artists[2])
            val encoded = Json.encodeToString(original.remove(old.key).remove(artists[1].key))
            assertFalse(encoded.contains("Private name") || encoded.contains("private-cover"))
            val hidden = decodeShortcuts(encoded)
            val partial = hidden.restore(setOf(artists[1].key), available)
            assertEquals(current - artists[0], partial.pins)
            assertEquals(current, partial.restore(setOf(old.key), available).pins)
            val restored = hidden.restore(hidden.hidden.toSet(), available)
            assertEquals(ShortcutConfig(mode, current), restored)
            assertEquals(current, restored.resolve(artists, current, true).take(4))
        }
    }

    @Test
    fun `restoration never evicts a pin or restores unavailable and unsafe content from stale data`() {
        val hidden = manual.pin(downloads).pin(artists.first()).remove(artists.first().key)
        val unsafe = artists.first().copy(title = EXPLICIT_PREFIX + "Hidden")
        val keys = hidden.hidden.toSet()
        assertEquals(hidden, hidden.restore(keys))
        assertEquals(hidden, hidden.restore(keys, mapOf(unsafe.key to unsafe), parental = true))
        val full = artists.drop(1).fold(hidden) { config, item -> config.pin(item) }
        assertEquals(full, full.restore(keys, artists.associateBy { it.key }))
        assertTrue(hidden.pin(artists.first()).hiddenPinPositions.isEmpty())
    }

    @Test
    fun `legacy hidden keys survive unlimited additions and individual restoration without losing pins`() {
        val original = decodeShortcuts("""{"hidden":["favorites:","album:unknown","favorites:"]}""")
        val edited = (1..150).fold(original.pin(downloads)) { config, id -> config.remove("artist:$id") }
        val loaded = decodeShortcuts(Json.encodeToString(edited))
        assertEquals(152, loaded.hidden.size)
        assertEquals(listOf(downloads), loaded.resolve(artists, artists + downloads, false))
        val draft = loaded.restore(setOf("artist:4"))
        assertEquals(listOf(downloads, artists[3]), draft.resolve(artists, artists + downloads, false))
        assertTrue("artist:4" in loaded.hidden)
        assertTrue("album:unknown" in draft.hidden)
        val favorites = HomeShortcut("favorites", "", "Favoris")
        val automatic = draft.copy(mode = ShortcutMode.Automatic)
        assertEquals(listOf(artists[3]), automatic.resolve(artists, artists, false, destinations = listOf(favorites)))
        val restored = automatic.restore(setOf(favorites.key))
        assertEquals(listOf(favorites, artists[3]), restored.resolve(artists, artists, false, destinations = listOf(favorites)))
    }

    @Test
    fun `temporary replacements survive returns and expire with the manual revision`() {
        val memory = HomeShelfMemory()
        memory.forRevision(1)
        val config = ShortcutConfig().remove(artists[2].key)
        fun page() = config.resolve(artists, artists, false, 1, replaced = memory.replacedShortcuts.value)
        val before = page()
        memory.replacedShortcuts.value += before[3].key
        memory.forRevision(1)
        val after = page()
        assertTrue(before[3] !in after)
        assertEquals(before.filterIndexed { i, _ -> i != 3 }, after.filterIndexed { i, _ -> i != 3 })
        memory.forRevision(2)
        assertTrue(memory.replacedShortcuts.value.isEmpty())
        assertEquals(before, page())
        assertFalse(artists[2] in page())
    }

    @Test
    fun `temporary exclusions never displace pins or reveal unsafe or offline suggestions`() {
        val favorites = HomeShortcut("favorites", "", "Favoris")
        val unsafe = artists.last().copy(title = EXPLICIT_PREFIX + "Hidden")
        val data = HomeActivityData(library = listOf(artists.first(), unsafe))
        val destinations = listOf(favorites, downloads)
        val replaced = setOf(favorites.key, downloads.key, artists.first().key)
        for (config in listOf(ShortcutConfig(), manual.pin(downloads), ShortcutConfig().pin(downloads))) {
            val page = data.selection(config, destinations, artists.drop(1), false, true, replaced = replaced)
            assertEquals(listOf(if (config.mode == ShortcutMode.Automatic) favorites else downloads), page)
        }
    }

    @Test
    fun `localized favorites lead automatic pages until removed and return on reset`() {
        val favorites = HomeShortcut("favorites", "", "Favoris")
        val destinations = listOf(downloads, favorites)
        val data = HomeActivityData(library = artists + favorites.copy(title = "Favorites"))
        fun page(config: ShortcutConfig, revision: Int) =
            data.selection(config, destinations, emptyList(), false, false, revision)

        assertEquals(listOf(favorites), HomeActivityData().selection(
            ShortcutConfig(), destinations, emptyList(), false, false,
        ))
        val config = ShortcutConfig()
        assertEquals(listOf(favorites) + artists.take(7), page(config, 0))
        assertEquals(listOf(favorites) + artists.drop(7) + artists.take(4), page(config, 1))
        val removed = config.remove(favorites.key)
        assertFalse(page(removed, 1).any { it.key == favorites.key })
        assertEquals(favorites, page(decodeShortcuts(""), 1).first())
        assertEquals(listOf(downloads), page(manual.pin(downloads), 1))
        val mixed = config.pin(downloads).pin(favorites)
        assertEquals(mixed.pins, page(mixed, 1).take(2))
        assertEquals(1, page(mixed, 1).count { it.key == favorites.key })
    }

    @Test
    fun `manual refresh advances all automatic slots and the same revision stays stable`() {
        val pool = (1..18).map { HomeShortcut("artist", "$it", "Artist $it") }
        val data = HomeActivityData(library = pool)
        fun page(revision: Int) = data.selection(ShortcutConfig(), emptyList(), emptyList(), false, false, revision)
        assertEquals(pool.take(8), page(0))
        assertEquals(pool.subList(8, 16), page(1))
        assertEquals(pool.takeLast(2) + pool.take(6), page(2))
        assertEquals(page(1), page(1))
    }

    @Test
    fun `mixed refresh rotates only eligible alternatives and manual pins never move`() {
        val config = ShortcutConfig().pin(downloads).pin(artists.first()).remove(artists[1].key)
        val unsafe = artists.last().copy(id = "explicit", title = EXPLICIT_PREFIX + "Hidden")
        val pool = artists + artists + unsafe
        val available = artists + downloads
        val before = config.resolve(pool, available, parental = true)
        val after = config.resolve(pool, available, parental = true, manualRevision = 1)
        assertEquals(config.pins, after.take(2))
        assertEquals(8, after.distinctBy { it.key }.size)
        assertEquals(2, after.count { it !in before })
        assertFalse(unsafe in after || artists[1] in after)
        assertEquals(config.pins, config.copy(mode = ShortcutMode.Manual).resolve(pool, available, true, 1))
    }

    @Test
    fun `full and short pools rotate their order without padding or duplicates`() {
        for (size in listOf(0, 1, 4, QUICK_ACCESS_SIZE)) {
            val pool = artists.take(size)
            assertEquals(pool.drop(1) + pool.take(1), ShortcutConfig().resolve(pool, pool, false, 1))
        }
    }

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
