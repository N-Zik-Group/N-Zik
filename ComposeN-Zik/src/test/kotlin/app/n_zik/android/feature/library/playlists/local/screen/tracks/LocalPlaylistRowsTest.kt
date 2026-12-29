package app.n_zik.android.feature.library.playlists.local.screen.tracks

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.common.MediaItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import app.n_zik.android.models.Song

@RunWith(RobolectricTestRunner::class)
class LocalPlaylistRowsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `device filtering applies to retained rows and reuses a fresh projection`() {
        val local = Song.makePlaceholder("local:1")
        val mixed = listOf(Song.makePlaceholder("remote"), local)
        val fresh = listOf(local)
        val ready = mutableStateOf(false)
        val deviceOnly = mutableStateOf(true)
        lateinit var displayed: List<Song>
        compose.setContent {
            displayed = rememberDisplayedPlaylistRows(if (ready.value) fresh else mixed, deviceOnly.value, ready.value)
        }
        compose.runOnIdle {
            assertEquals(fresh, displayed)
            deviceOnly.value = false
        }
        compose.runOnIdle {
            assertSame(mixed, displayed)
            deviceOnly.value = true
            ready.value = true
        }
        compose.runOnIdle { assertSame(fresh, displayed) }
    }

    @Test
    fun `stable favorites scan once and react to a new selection in playlist order`() {
        val first = Song.makePlaceholder("0")
        val last = Song.makePlaceholder("999")
        val selected = mutableStateOf<List<Song>?>(listOf(last, first), neverEqualPolicy())
        var reads = 0
        val favorites = object : AbstractList<MediaItem>() {
            override val size = 1_000

            override fun get(index: Int): MediaItem {
                reads++
                return MediaItem.Builder().setMediaId(index.toString()).build()
            }
        }
        lateinit var visible: List<MediaItem>
        compose.setContent { visible = rememberPlaylistFavorites(favorites, selected.value) }
        compose.runOnIdle {
            assertEquals(listOf("0", "999"), visible.map { it.mediaId })
            assertEquals(1_000, reads)
            selected.value = listOf(last, first)
        }
        compose.runOnIdle {
            assertEquals(1_000, reads)
            selected.value = listOf(first)
        }
        compose.runOnIdle {
            assertEquals(listOf("0"), visible.map { it.mediaId })
            assertEquals(2_000, reads)
            selected.value = null
        }
        compose.runOnIdle { assertSame(favorites, visible) }
    }

    @Test
    fun `toolbar targets follow the displayed projection without an empty frame during metadata updates`() {
        val first = Song.makePlaceholder("first")
        val second = Song.makePlaceholder("second")
        val liked = first.copy(likedAt = 42L)
        val source = mutableStateOf<List<Song>?>(listOf(first, second))
        val retained = mutableStateOf(emptyList<Song>())
        val frames = mutableListOf<List<Song>>()
        lateinit var displayed: MutableState<List<Song>>

        compose.setContent {
            displayed = rememberLocalPlaylistRows(source.value, retained)
            val targets = localPlaylistActionSongs(displayed.value, emptyList(), false, false)
            SideEffect { frames.add(targets) }
        }
        compose.runOnIdle { displayed.value = listOf(second, first) }
        compose.runOnIdle {
            assertEquals(listOf(second, first), retained.value)
            frames.clear()
            source.value = listOf(liked, second)
        }
        compose.runOnIdle {
            assertEquals(listOf(listOf(liked, second)), frames.distinct())
            source.value = emptyList()
        }
        compose.runOnIdle {
            assertEquals(emptyList<Song>(), displayed.value)
            assertEquals(emptyList<Song>(), retained.value)
        }
    }
}
