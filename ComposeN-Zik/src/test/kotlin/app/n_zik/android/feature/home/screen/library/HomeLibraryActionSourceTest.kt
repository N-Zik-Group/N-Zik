package app.n_zik.android.feature.home.screen.library

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.R
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.feature.library.options.PlaylistsType
import app.n_zik.android.models.Playlist
import app.n_zik.android.data.models.library.PlaylistPreview
import app.n_zik.android.models.Song
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.core.media.historyEvent
import app.n_zik.android.feature.home.screen.HomeSongAction
import app.n_zik.android.feature.home.screen.hasHomeLibraryGroupTracks
import app.n_zik.android.feature.home.screen.queueHomeCollection
import app.n_zik.android.feature.home.screen.rememberHomeSongAction
import app.n_zik.android.feature.home.screen.captureHomeShuffle

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
class HomeLibraryActionSourceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `playback skips unresolved imports while playlist edits retain the same source rows`() {
        val playlist = Playlist(id = 3, name = "Imported")
        val unresolved = Song.makePlaceholder("spotify:track:pending").copy(totalPlayTimeMs = 1L) to playlist
        val resolved = Song.makePlaceholder("dQw4w9WgXcQ") to playlist
        val local = Song.makePlaceholder("local:314") to playlist
        val rows = listOf(unresolved, local, resolved)
        assertEquals(listOf(local, resolved), homeLibraryActionSongs(rows, forPlayback = true))
        assertEquals(rows, homeLibraryActionSongs(rows, forPlayback = false))
    }

    // The JUnit assertion waits for the captured media conversion on the data dispatcher.
    @Test fun `only playback carries the originating playlist for each track`() = runBlocking {
        val action = HomeSongAction<Pair<Song, Playlist?>>("HomeLibrary") {
            {
                listOf(
                    Song.makePlaceholder("dQw4w9WgXcQ").copy(thumbnailUrl = "https://example.test/cover.jpg") to Playlist(3, "Imported"),
                    Song.makePlaceholder("9bZkp7q19f0").copy(thumbnailUrl = "https://example.test/cover.jpg") to Playlist(4, "Second"),
                )
            }
        }
        suspend fun events(playback: Boolean) = requireNotNull(action.captureHomeLibraryMediaItems(playback))
            .invoke().orEmpty().map { it.historyEvent(it.mediaId, 1L, 5000L, false) }
        assertEquals(listOf("3", "4"), events(true).map { it.sourceId })
        assertTrue(events(false).all { it.sourceType == null })
    }

    @Test fun `playlist count follows the displayed device and search filters down to zero`() {
        val catalog = listOf(
            PlaylistPreview(Playlist(id = 1, name = "Train"), songCount = 2),
            PlaylistPreview(Playlist(id = 2, name = "Radio"), songCount = 3),
        )
        val scope = mutableStateOf(HomeLibraryPlaylistScope(
            PlaylistsType.Playlist, YouTubeLibraryFilter.All, "", true, true, RewindPlaylists.Filter.All,
        ))
        compose.setContent {
            val shape = RoundedCornerShape(0.dp)
            CompositionLocalProvider(LocalAppearance provides Appearance(
                ColorPalette.fallback, Typography.fallback, shape, shape, shape,
            )) {
                val displayed = scope.value.visible(catalog, setOf(1L))
                Row { HomeLibraryPlaylistCount(displayed) }
            }
        }
        compose.onNodeWithText("2").assertExists()
        compose.runOnIdle { scope.value = scope.value.copy(type = PlaylistsType.OnDevice) }
        compose.onNodeWithText("1").assertExists()
        compose.runOnIdle { scope.value = scope.value.copy(query = "Radio") }
        compose.onNodeWithText("0").assertExists()
    }

    @Test fun `group actions require tracks from the matching device or non-device source`() {
        val nonDeviceGroups = setOf("populated", "device-stale")
        val deviceGroups = setOf("device-populated", "unloaded")
        fun hasTracks(vararg ids: String) = hasHomeLibraryGroupTracks(
            ids.asSequence(), nonDeviceGroups, deviceGroups, { it.startsWith("device-") },
        )

        assertFalse(hasTracks())
        assertFalse(hasTracks("unloaded", "device-stale"))
        assertTrue(hasTracks("unloaded", "populated"))
        assertTrue(hasTracks("unloaded", "device-populated"))
    }

    // Run each deferred snapshot after changing the visible selection.
    @Test fun `shuffle keeps selection and source decisions from the tap and propagates a failed read`() = runBlocking {
        val track = MediaItem.Builder().setMediaId("selected").build()
        val extra = MediaItem.Builder().setMediaId("extra").build()
        var visible = listOf(track)
        var mixes = 0
        fun capture(): suspend () -> List<MediaItem> {
            val snapshot = visible
            return { snapshot }
        }
        fun mix(items: List<MediaItem>): List<MediaItem> {
            mixes++
            return items + extra
        }
        val selection = requireNotNull(captureHomeShuffle(true, ::capture, ::mix))
        val full = requireNotNull(captureHomeShuffle(false, ::capture, ::mix))
        visible = emptyList()
        assertEquals(listOf(track), selection())
        assertEquals(0, mixes)
        assertEquals(listOf(track, extra), full())
        assertNull(captureHomeShuffle(false, { null }, ::mix))
        val failed = requireNotNull(captureHomeShuffle(false, { suspend { null } }, ::mix))
        assertNull(failed())
        assertEquals(1, mixes)
    }

    // runBlocking executes the captured suspend read for synchronous JUnit assertions.
    @Test fun `a failed queue source read reports only the load error`() = runBlocking {
        mockkObject(Toaster)
        every { Toaster.e(R.string.common_load_failed, duration = any()) } just Runs
        try {
            val load = requireNotNull(HomeSongAction<MediaItem>("HomeLibrary") { { error("Read failed") } }.snapshot())

            assertFalse(queueHomeCollection(load) { error("A failed read must skip queue edits") })
            verify(exactly = 1) { Toaster.e(R.string.common_load_failed, duration = any()) }
            verify(exactly = 0) { Toaster.i(R.string.player_no_song_found, duration = any()) }
        } finally {
            unmockkObject(Toaster)
        }
    }

    // runBlocking executes the suspend loader and queue action for synchronous JUnit assertions.
    @Test fun `an empty queue source reports no songs and a populated source forwards its items`() = runBlocking {
        mockkObject(Toaster)
        every { Toaster.i(R.string.player_no_song_found, duration = any()) } just Runs
        try {
            assertFalse(queueHomeCollection({ emptyList() }) { error("An empty source must skip queue edits") })
            val tracks = listOf(MediaItem.Builder().setMediaId("track").build())
            assertTrue(queueHomeCollection({ tracks }) { items ->
                assertEquals(tracks, items)
                true
            })
            verify(exactly = 1) { Toaster.i(R.string.player_no_song_found, duration = any()) }
            verify(exactly = 0) { Toaster.e(R.string.common_load_failed, duration = any()) }
        } finally {
            unmockkObject(Toaster)
        }
    }

    // runBlocking executes the captured suspend read for synchronous JUnit assertions.
    @Test fun `cancelling a playlist source read propagates without reporting an error`() = runBlocking {
        val cancelled = CancellationException("Read cancelled")
        mockkObject(Toaster)
        try {
            val load = requireNotNull(HomeSongAction<Song>("HomeLibrary") { { throw cancelled } }.snapshot())

            assertSame(cancelled, runCatching { load() }.exceptionOrNull())
            verify(exactly = 0) { Toaster.e(R.string.common_load_failed, duration = any()) }
        } finally {
            unmockkObject(Toaster)
        }
    }

    @Test fun `playlist tile exposes selection only while selecting`() {
        val selection = mutableStateOf<Boolean?>(null)
        compose.setContent {
            Box(
                Modifier.size(48.dp).testTag("playlist")
                    .playlistSelectionSemantics(selection.value)
                    .clickable { selection.value = selection.value?.not() },
            )
        }
        val tile = compose.onNodeWithTag("playlist")
        tile.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Selected))
        compose.runOnIdle { selection.value = false }
        tile.assertIsNotSelected()
        tile.performClick()
        tile.assertIsSelected()
    }

    // runBlocking bridges retained playback callbacks to synchronous JUnit assertions.
    @Test fun `retained toolbar resolves current targets once only when invoked`() = runBlocking {
        val targetId = mutableStateOf("first")
        val reads = mutableListOf<String>()
        lateinit var source: HomeSongAction<Song>
        var initialized = false
        compose.setContent {
            val id = targetId.value
            val action = rememberHomeSongAction("HomeLibrary") {
                if (id == "pending") null else {
                    { reads.add(id); listOf(Song.makePlaceholder(id)) }
                }
            }
            SideEffect {
                if (initialized) assertSame(source, action) else {
                    source = action
                    initialized = true
                }
            }
        }
        lateinit var first: suspend () -> List<Song>?
        compose.runOnIdle {
            first = requireNotNull(source.snapshot())
            targetId.value = "second"
        }
        compose.waitForIdle()
        lateinit var second: suspend () -> List<Song>?
        compose.runOnIdle { second = requireNotNull(source.snapshot()) }
        assertEquals(emptyList<String>(), reads)
        assertEquals(listOf("first"), first()?.map { it.id })
        assertEquals(listOf("second"), second()?.map { it.id })
        assertEquals(listOf("first", "second"), reads)
        compose.runOnIdle { targetId.value = "pending" }
        compose.waitForIdle()
        compose.runOnIdle { assertNull(source.snapshot()) }
    }
}
