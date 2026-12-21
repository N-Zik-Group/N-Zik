package app.n_zik.android.feature.home.screen.library

import android.app.Application
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.models.Playlist
import app.n_zik.android.data.models.library.PlaylistPreview

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class HomeLibraryPodcastRefreshCallbackTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `retained refresh uses podcast targets after grid becomes ready`() {
        val gridReady = mutableStateOf(false)
        val podcast = PlaylistPreview(Playlist(1, "Podcast", "MPSPPLtest"), 1)
        val refreshes = mutableListOf<List<PlaylistPreview>>()
        lateinit var refresh: () -> Unit

        compose.setContent {
            val ready = gridReady.value
            val (_, callback) = rememberHomeLibraryPodcastRefresh(
                refreshPlaylists = { targets ->
                    refreshes.add(targets)
                    HomeLibraryRefreshResult(0, 0)
                },
                actionTargets = { if (ready) listOf(podcast) else emptyList() },
            )
            SideEffect { refresh = callback }
        }

        lateinit var retainedRefresh: () -> Unit
        compose.runOnIdle {
            retainedRefresh = refresh
            retainedRefresh()
            assertEquals(emptyList<List<PlaylistPreview>>(), refreshes)
            gridReady.value = true
        }
        compose.runOnIdle { retainedRefresh() }
        compose.runOnIdle { assertEquals(listOf(listOf(podcast)), refreshes) }
    }
}
