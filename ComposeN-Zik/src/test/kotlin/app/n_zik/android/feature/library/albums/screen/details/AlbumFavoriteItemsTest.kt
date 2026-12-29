package app.n_zik.android.feature.library.albums.screen.details

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.models.Song

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class AlbumFavoriteItemsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `album download state follows a late list and a replacement snapshot`() {
        val ids = mutableStateOf(emptyList<String>())
        val completed = mutableStateOf(setOf("song-7"))
        lateinit var states: Map<String, DownloadedStateMedia>
        compose.setContent { states = rememberAlbumDownloads(ids.value, completed) }
        compose.runOnIdle {
            assertEquals(emptyMap<String, DownloadedStateMedia>(), states)
            ids.value = List(2_000) { "song-$it" } + "song-7"
        }
        compose.runOnIdle {
            assertEquals(2_000, states.size)
            assertEquals(0, ids.value.count { it !in states })
            assertEquals(DownloadedStateMedia.DOWNLOADED, states["song-7"])
            assertEquals(DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED, states["song-8"])
            completed.value = setOf("song-8")
        }
        compose.runOnIdle {
            assertEquals(DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED, states["song-7"])
            assertEquals(DownloadedStateMedia.DOWNLOADED, states["song-8"])
            ids.value = listOf("other")
        }
        compose.runOnIdle {
            assertEquals(mapOf("other" to DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED), states)
        }
    }

    @Test
    fun `eligible tracks reuse media until the selection or same-id metadata changes`() {
        val first = Song("one", "First", durationText = "1:23", thumbnailUrl = "https://example.org/a.jpg")
        val second = first.copy(id = "two", title = "Second")
        val eligible = mutableStateOf(listOf(first, second), neverEqualPolicy())
        lateinit var items: List<MediaItem>
        compose.setContent { items = rememberAlbumFavoriteItems(eligible.value) }
        val original = compose.runOnIdle {
            assertEquals(listOf("one", "two"), items.map { it.mediaId })
            eligible.value = listOf(first.copy(), second)
            items
        }
        compose.runOnIdle {
            assertSame(original, items)
            eligible.value = listOf(second)
        }
        compose.runOnIdle {
            assertEquals("two", items.single().mediaId)
            eligible.value = listOf(second.copy(title = "Corrected"))
        }
        compose.runOnIdle {
            assertEquals("Corrected", items.single().mediaMetadata.title.toString())
            eligible.value = emptyList()
        }
        compose.runOnIdle { assertEquals(0, items.size) }
    }
}
