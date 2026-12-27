package app.n_zik.android.playback.services.automotive.browse.collections

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AutoCollectionActionFilterTest {
    private fun row(id: String, folder: Boolean = false) = MediaItem.Builder().setMediaId(id)
        .setMediaMetadata(MediaMetadata.Builder().setIsBrowsable(folder).build()).build()

    @Test
    fun availabilityIsSharedOnlyWithinOnePublication() = runTest {
        val albums = AutoSessionConstants.ID_ALBUMS_LIBRARY
        val artists = AutoSessionConstants.ID_ARTISTS_LIBRARY
        val folder = row("folder", true)
        val rows = listOf(row("${albums}_PLAY_ALL"), row("${albums}_SHUFFLE"), row("${artists}_PLAY_ALL"), folder)
        val calls = mutableListOf<String>()
        val first = rows.filterCollectionActions { calls.add(it); it == artists }
        assertEquals(listOf(rows[2], folder), first)
        assertEquals(listOf(albums, artists), calls)
        calls.clear()
        assertEquals(rows, rows.filterCollectionActions { calls.add(it); true })
        assertEquals(listOf(albums, artists), calls)
    }

    @Test
    fun missingFoldersSkipQueriesAndKeepRegularRows() = runTest {
        val track = row("track")
        val rows = listOf(row(AutoSessionConstants.ID_ALBUMS_LIBRARY_SHUFFLE), track)
        assertEquals(listOf(track), rows.filterCollectionActions { error("Unexpected lookup") })
    }
}
