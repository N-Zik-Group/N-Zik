package app.n_zik.android.feature.library.albums.screen.details

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.models.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class AlbumFavoriteItemsTest {
    @get:Rule val compose = createComposeRule()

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
