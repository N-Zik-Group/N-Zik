package app.n_zik.android.feature.home.screen.songs.recommendations

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.feature.library.options.BuiltInPlaylist
import app.n_zik.android.integration.bridge.library.SongRecommendations
import app.n_zik.android.models.Song
import app.n_zik.innertube.Innertube

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class HomeSmartShuffleTest {
    @get:Rule val compose = createComposeRule()
    private val loader = "app.n_zik.android.feature.home.screen.songs.recommendations.HomeSongRecommendationsKt"

    @After fun restore() {
        unmockkStatic(loader)
        unmockkObject(Innertube)
        SongRecommendations.clear()
    }

    @Test fun `local sources and toggles cannot restore previous positions or Bridge results`() {
        val source = mutableStateOf(listOf(Song.makePlaceholder("remote")))
        val enabled = mutableStateOf(true)
        val suggestion = Song.makePlaceholder("suggestion")
        val sessions = MutableStateFlow(1L)
        mockkObject(Innertube)
        every { Innertube.browseSessionGeneration } returns sessions
        val generation = mutableStateOf(1L)
        val loading = mutableStateOf(false)
        val displayed = mutableStateListOf(source.value.single())
        val ids = mutableStateOf(emptySet<String>())
        var positions = emptyMap<Song, Int>()
        mockkStatic(loader)
        coEvery { loadHomeSongRecommendations(any(), any(), any(), any(), any()) } returns listOf(suggestion)
        compose.setContent {
            positions = rememberHomeSongRecommendations(
                builtInPlaylist = BuiltInPlaylist.All,
                generation = generation.value,
                isRecommendationEnabled = enabled.value,
                items = source.value,
                itemsOnDisplay = displayed,
                recommendationsOnDisplay = ids,
                isLoading = loading.value,
                parentalControlEnabled = false,
                onRecommendationsLoadingChange = {},
                onRecommendationLoadFinished = {},
            )
            BasicText("Count ${ids.value.size}")
        }
        compose.runOnIdle {
            assertEquals(listOf(suggestion), positions.keys.toList())
            assertEquals(suggestion, SongRecommendations.current().items.single().song)
            displayed.add(suggestion)
            ids.value = setOf(suggestion.id)
        }
        compose.onNodeWithText("Count 1").assertIsDisplayed()
        compose.runOnIdle {
            // Bridge must reject the old generation even before lifecycle collection resumes.
            sessions.value = 2L
            assertTrue(SongRecommendations.current().items.isEmpty())
            generation.value = 2L
            loading.value = true
        }
        compose.onNodeWithText("Count 0").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(source.value, displayed.toList())
            assertTrue(ids.value.isEmpty())
            assertTrue(positions.isEmpty())
            loading.value = false
        }
        compose.runOnIdle {
            assertEquals(suggestion, SongRecommendations.current().items.single().song)
            displayed.add(suggestion)
            ids.value = setOf(suggestion.id)
            source.value = listOf(Song.makePlaceholder("local:42"))
        }
        compose.onNodeWithText("Count 0").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(listOf("remote"), displayed.map(Song::id))
            assertTrue(positions.isEmpty())
            assertTrue(SongRecommendations.current().items.isEmpty())
            enabled.value = false
        }
        compose.runOnIdle { enabled.value = true }
        compose.runOnIdle {
            assertTrue(positions.isEmpty())
            assertTrue(SongRecommendations.current().items.isEmpty())
        }
    }

    @Test fun `old Bridge cleanup cannot clear an identical newer publication`() {
        val positions = mapOf(Song.makePlaceholder("same") to 0)
        val release = SongRecommendations.publish(BuiltInPlaylist.All, positions)
        SongRecommendations.publish(BuiltInPlaylist.All, positions)
        release()
        assertEquals("same", SongRecommendations.current().items.single().song.id)
    }
}
