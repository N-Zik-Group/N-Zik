package app.n_zik.android.feature.podcast.screen

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.core.media.hasHistorySource
import app.n_zik.android.core.media.historyEvent
import app.n_zik.innertube.Innertube
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class PodcastMediaReuseTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `episode mapping follows the podcast title identity and current episode selection`() {
        val episode = Innertube.Podcast.EpisodeItem("Episode", "Host", null, emptyList(), null, "4:02", "one")
        val source = mutableStateOf(listOf(episode), neverEqualPolicy())
        val title = mutableStateOf<String?>(null)
        val id = mutableStateOf("feed")
        lateinit var items: List<MediaItem>
        compose.setContent { items = rememberPodcastItems(id.value, title.value, source.value) }
        val original = compose.runOnIdle {
            assertTrue(items.single().hasHistorySource("podcast", "feed"))
            source.value = listOf(episode.copy())
            items
        }
        compose.runOnIdle {
            assertSame(original, items)
            title.value = "Complete feed"
        }
        compose.runOnIdle {
            assertEquals("Complete feed", items.single().historyEvent("one", 0L, 1L, false).sourceTitle)
            id.value = "another"
        }
        compose.runOnIdle {
            assertTrue(items.single().hasHistorySource("podcast", "another"))
            source.value = listOf(episode.copy(videoId = "two"), episode)
        }
        compose.runOnIdle { assertEquals(listOf("two", "one"), items.map { it.mediaId }) }
    }
}
