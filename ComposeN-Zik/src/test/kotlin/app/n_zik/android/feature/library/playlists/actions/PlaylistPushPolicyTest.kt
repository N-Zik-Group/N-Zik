package app.n_zik.android.feature.library.playlists.actions

import app.n_zik.android.models.Playlist
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PlaylistPushPolicyTest {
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
