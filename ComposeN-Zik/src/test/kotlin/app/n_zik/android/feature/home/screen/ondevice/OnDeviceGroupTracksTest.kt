package app.n_zik.android.feature.home.screen.ondevice

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import app.n_zik.android.data.metadata.EXPLICIT_PREFIX
import app.n_zik.android.models.Song

class OnDeviceGroupTracksTest {
    @Test
    fun `only scanned tracks remain in source order after parental filtering`() {
        val first = Song.makePlaceholder("first")
        val restricted = Song.makePlaceholder("restricted").copy(title = EXPLICIT_PREFIX + "Explicit")
        val last = Song.makePlaceholder("last")
        val tracks = listOf(first, Song.makePlaceholder("removed"), restricted, last)
        val eligible = setOf(last.id, restricted.id, first.id)

        assertEquals(listOf(first, last), visibleDeviceGroupTracks(tracks, eligible, parentalControl = true))
        assertEquals(listOf(first, restricted, last), visibleDeviceGroupTracks(tracks, eligible, parentalControl = false))
        assertTrue(visibleDeviceGroupTracks(tracks, emptySet(), parentalControl = false).isEmpty())
        assertTrue(visibleDeviceGroupTracks(null, eligible, parentalControl = false).isEmpty())
    }
}
