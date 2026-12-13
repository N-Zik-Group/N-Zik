package app.n_zik.android.components.ui.screens.home.quickpicks

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.android.EXPLICIT_PREFIX

class HomeShortcutConfigTest {
    private val artists = (1..10).map { HomeShortcut("artist", "$it", "Artist $it") }
    private val downloads = HomeShortcut("downloaded", "", "Downloaded")
    private val manual = ShortcutConfig(mode = ShortcutMode.Manual)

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
