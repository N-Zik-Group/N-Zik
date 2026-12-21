package app.n_zik.android.feature.library.artists.menu

import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class LocalArtistItemMenuTest {
    @Test
    fun `device and unlinked artists have no share link`() {
        assertNull(localArtistShareUrl("local:5"))
        assertNull(localArtistShareUrl("LOCAL_ARTIST_DEVICE_123"))
        assertNull(localArtistShareUrl("LOCAL_ARTIST_unlinked"))
    }

    @Test
    fun `linked artists share the channel selected by the user`() {
        val expected = "https://music.youtube.com/channel/UCSelected"
        assertEquals(expected, localArtistShareUrl("UCSelected"))
        assertEquals(expected, localArtistShareUrl("${MODIFIED_PREFIX}UCSelected"))
    }
}
