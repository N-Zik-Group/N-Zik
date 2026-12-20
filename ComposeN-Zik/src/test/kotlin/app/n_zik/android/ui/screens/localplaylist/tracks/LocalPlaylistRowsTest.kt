package app.n_zik.android.ui.screens.localplaylist.tracks

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import app.n_zik.android.models.Song
import app.n_zik.android.ui.screens.localplaylist.localPlaylistActionSongs

@RunWith(RobolectricTestRunner::class)
class LocalPlaylistRowsTest {
    @get:Rule val compose = createComposeRule()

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
