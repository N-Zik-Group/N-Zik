package app.n_zik.android.feature.library.songs.menu

import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.ondevice.DEVICE_ARTIST_PREFIX
import app.n_zik.android.models.Artist
import app.n_zik.android.data.models.library.Info
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TrackMenuArtistsTest {
    @Test
    fun `device track and album artists keep their exact labels and links`() {
        val trackArtist = Artist("${DEVICE_ARTIST_PREFIX}track", "Alice, Bob")
        val albumArtist = Artist("${DEVICE_ARTIST_PREFIX}album", "Various Artists")
        val importedArtist = Artist("UC1234567890", "Provider artist")

        assertEquals(
            listOf(
                Info(trackArtist.id, "Alice, Bob"),
                Info(albumArtist.id, "Various Artists"),
                Info("${DEVICE_ARTIST_PREFIX}named", "Unknown Artist"),
            ),
            deviceTrackMenuArtists(
                listOf(
                    trackArtist, albumArtist, importedArtist, trackArtist,
                    Artist("${DEVICE_ARTIST_PREFIX}missing", "<unknown>"),
                    Artist("${DEVICE_ARTIST_PREFIX}named", "Unknown Artist"),
                ),
            ),
        )
    }

    @Test
    fun `edited link replaces its provider credit while unlinked artists remain selectable`() {
        val edited = Info("${MODIFIED_PREFIX}UC_artist", "${MODIFIED_PREFIX}New artist name")
        val original = Info("UC_artist", "Original artist name")

        val credits = mergeTrackMenuArtistCredits(
            resolvedLinks = listOf(edited),
            sourceLinks = listOf(original),
            sourceNames = listOf("original artist name", "Guest musician"),
        )

        assertEquals(listOf(edited, Info("", "Guest musician")), credits)
    }

    @Test
    fun `unlinked artist names omit duplicate and unusable fallback actions`() {
        assertEquals(
            listOf("Alice", "Bob", "${MODIFIED_PREFIX}Release - Topic"),
            unlinkedTrackMenuArtistNames(
                listOf("Alice", "alice", "Bob", " ", "Unknown Artist", "Release - Topic", "${MODIFIED_PREFIX}Release - Topic"),
            ),
        )
    }

    @Test
    fun `duplicate fallback names do not merge distinct artist links`() {
        val linkedArtists = listOf(Info("UC_one", "Alice"), Info("UC_two", "Alice"))
        assertEquals(
            linkedArtists + Info("", "Bob"),
            mergeTrackMenuArtistCredits(
                resolvedLinks = linkedArtists,
                sourceLinks = emptyList(),
                sourceNames = listOf("alice", "Bob", "Bob", "Unknown Artist", ""),
            ),
        )
    }
}
