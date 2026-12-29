package app.n_zik.android.feature.library.playlists.actions

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song

class PlaylistPushPolicyTest {
    @Test
    fun `remote copies do not consume another slot at the playlist limit`() {
        val tracks = listOf(Song.makePlaceholder("one"), Song.makePlaceholder("two"))
        assertTrue(fitsYouTubePlaylist(4999, tracks, setOf("one")))
        assertFalse(fitsYouTubePlaylist(4999, tracks, emptySet()))
        assertTrue(fitsYouTubePlaylist(5000, tracks, setOf("one", "two")))
        assertFalse(fitsYouTubePlaylist(5000, tracks, setOf("two")))
    }

    @Test
    fun membershipChecksTrackSourceEvenWhenTheTitleChanges() {
        val link = Playlist(name = "Original", browseId = "PLone", isYoutubePlaylist = true)
        assertTrue(link.hasSameMembershipSource(link.copy(name = "Renamed")))
        assertFalse(link.hasSameMembershipSource(link.copy(browseId = "PLtwo")))
        assertFalse(link.hasSameMembershipSource(link.copy(isYoutubePlaylist = false)))
    }

    @Test
    fun removedOccurrenceOnlyMatchesItsExactRemoteCopy() {
        val removed = mapOf("song" to "copy-1")
        assertTrue(removed.matchesRemovedOccurrence("song", "copy-1"))
        assertFalse(removed.matchesRemovedOccurrence("song", "copy-2"))
        assertFalse(removed.matchesRemovedOccurrence("song", null))
        assertFalse(removed.matchesRemovedOccurrence("other", null))
    }

    @Test
    fun syncDirectionAndPlaylistPreferenceBothGateRemoteAdditions() {
        assertTrue(shouldPushPlaylistChanges(syncEnabled = true, canPush = true, pushPlaylists = true))
        assertFalse(shouldPushPlaylistChanges(syncEnabled = true, canPush = false, pushPlaylists = true))
        assertFalse(shouldPushPlaylistChanges(syncEnabled = true, canPush = true, pushPlaylists = false))
        assertFalse(shouldPushPlaylistChanges(syncEnabled = false, canPush = true, pushPlaylists = true))
    }
}
