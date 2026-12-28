package app.n_zik.android.playback.services.automotive.browse.handlers

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.data.settings.filterByKey
import app.n_zik.android.data.settings.homeAlbumsOrderKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.showFavoritesAlbumKey
import app.n_zik.android.data.settings.showHistoryAlbumsKey
import app.n_zik.android.data.settings.showOnDeviceAlbumsKey
import app.n_zik.android.feature.library.options.FilterBy
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AutoHomeCategoriesTest {

    private lateinit var context: Context

    private val songsDefaultOrder = listOf("all", "favorites", "disliked", "cached", "downloaded", "top", "on_device")

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun `missing stored order falls back to the default order`() {
        assertEquals(songsDefaultOrder, homeCategoryOrder(context, "homeSongsOrder", songsDefaultOrder))
    }

    @Test
    fun `stored order is honored and missing ids are appended in default order`() {
        context.preferences.edit().putString("homeSongsOrder", """["top", "all", "disliked"]""").apply()
        assertEquals(listOf("top", "all", "disliked", "favorites", "cached", "downloaded", "on_device"), homeCategoryOrder(context, "homeSongsOrder", songsDefaultOrder))
    }

    @Test
    fun `unknown stored ids are dropped`() {
        context.preferences.edit().putString("homeSongsOrder", """["bogus", "top"]""").apply()
        assertEquals(listOf("top", "all", "favorites", "disliked", "cached", "downloaded", "on_device"), homeCategoryOrder(context, "homeSongsOrder", songsDefaultOrder))
    }

    @Test
    fun `corrupted stored value falls back to the default order`() {
        context.preferences.edit().putString("homeSongsOrder", "not json").apply()
        assertEquals(songsDefaultOrder, homeCategoryOrder(context, "homeSongsOrder", songsDefaultOrder))
    }

    @Test
    fun `origin counts classify each occurrence once and preserve the selected folder first`() {
        val category = AutoSessionConstants.ID_ALBUMS_LIBRARY
        context.preferences.edit().putString(filterByKey, FilterBy.Local.name).apply()
        val seen = mutableListOf<Int>()
        val folders = autoOriginFolders(context, category, listOf(1, 2, 1, 3)) {
            seen.add(it)
            it == 2
        }
        assertEquals(listOf(1, 2, 1, 3), seen)
        assertEquals(
            listOf(FilterBy.Local, FilterBy.All, FilterBy.YoutubeLibrary),
            folders.map { autoOriginSelection(it.mediaId) },
        )
        assertEquals(listOf("3", "4", "1"), folders.map { it.mediaMetadata.subtitle.toString() })
        val empty = autoOriginFolders<Int>(context, category, emptyList()) { error("No items") }
        assertEquals(listOf("0", "0", "0"), empty.map { it.mediaMetadata.subtitle.toString() })
    }

    @Test
    fun `album folders keep display order without querying hidden collections`() = runTest {
        context.preferences.edit()
            .putString(homeAlbumsOrderKey, """["history","all","favorites"]""")
            .putBoolean(showFavoritesAlbumKey, false)
            .putBoolean(showOnDeviceAlbumsKey, false)
            .putBoolean(showHistoryAlbumsKey, true)
            .apply()
        val queries = mutableListOf<String>()
        val folders = AutoCollectionFolders.ALBUMS.children(
            context,
            deviceCount = { error("Hidden device collection") },
            count = { id ->
                queries.add(id)
                if (id == AutoSessionConstants.ID_ALBUMS_HISTORY) error("Count unavailable")
                4
            },
        )
        assertEquals(AutoSessionConstants.ID_ALBUMS_LIBRARY, queries.first())
        assertEquals(AutoSessionConstants.ID_ALBUMS_HISTORY, queries.last())
        assertEquals(false, AutoSessionConstants.ID_ALBUMS_FAVORITES in queries)
        assertEquals(AutoSessionConstants.ID_ALBUMS_HISTORY, folders.first().mediaId)
        assertEquals(AutoSessionConstants.ID_ALBUMS_LIBRARY, folders[1].mediaId)
        assertEquals(queries.toSet(), folders.map { it.mediaId }.toSet())
    }
}
