package app.n_zik.android.feature.library.albums.menu

import app.n_zik.android.data.metadata.EXPLICIT_PREFIX
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.models.Song
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class AlbumMenuPlaybackSongsTest {
    @Test
    fun `parental control filters the action tracks while retaining the album snapshot`() {
        val explicit = Song.makePlaceholder("explicit").copy(title = "${MODIFIED_PREFIX}${EXPLICIT_PREFIX}Track")
        val regular = Song.makePlaceholder("regular")
        val albumSongs = listOf(explicit, regular)

        assertEquals(listOf(regular), albumMenuPlaybackSongs(albumSongs, parentalControlEnabled = true))
        assertEquals(emptyList<Song>(), albumMenuPlaybackSongs(listOf(explicit), parentalControlEnabled = true))
        assertEquals(albumSongs, albumMenuPlaybackSongs(albumSongs, parentalControlEnabled = false))
        assertEquals(listOf(explicit, regular), albumSongs)
        assertNull(albumMenuPlaybackSongs(null, parentalControlEnabled = true))
    }
}
