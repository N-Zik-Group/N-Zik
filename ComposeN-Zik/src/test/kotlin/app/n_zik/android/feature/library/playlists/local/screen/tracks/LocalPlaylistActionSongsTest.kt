package app.n_zik.android.feature.library.playlists.local.screen.tracks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import app.n_zik.android.data.metadata.PINNED_PREFIX
import app.n_zik.android.feature.library.options.PlaylistSongSortBy
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song

class LocalPlaylistActionSongsTest {
    @Test
    fun positionControlsRequireManualOrderOutsideDeviceAndRewindViews() {
        for (sort in PlaylistSongSortBy.entries) {
            assertEquals(sort == PlaylistSongSortBy.Custom, canEditPlaylistPositions(false, sort, false))
            assertFalse(canEditPlaylistPositions(true, sort, false))
            assertFalse(canEditPlaylistPositions(false, sort, true))
        }
    }

    @Test
    fun matchingCanBeStoppedWhileOfflineButNeverStartsInAReadOnlyView() {
        assertTrue(matchingAvailable(false, true, false, true, false))
        assertTrue(matchingAvailable(false, false, true, false, true))
        assertFalse(matchingAvailable(false, false, false, false, true))
        assertFalse(matchingAvailable(false, false, true, true, true))
        assertFalse(matchingAvailable(false, false, true, false, false))
        assertFalse(matchingAvailable(true, true, true, false, true))
    }

    @Test
    fun generatedRewindPlaylistsKeepTheirStoredTrackOrder() {
        val monthly = Playlist(name = RewindPlaylists.monthlyName(2026, 11))
        val yearly = Playlist(name = RewindPlaylists.yearlyName(2026))
        val allTime = Playlist(name = PINNED_PREFIX + RewindPlaylists.ALLTIME_NAME)

        assertFalse(monthly.allowsTrackReorder())
        assertFalse(yearly.allowsTrackReorder())
        assertFalse(allTime.allowsTrackReorder())
        assertFalse((null as Playlist?).allowsTrackReorder())
        assertTrue(Playlist(name = "Road trip").allowsTrackReorder())
    }

    @Test
    fun shuffleRequiresAMatchedOrLocalSongInTheCurrentView() {
        val unmatched = Song.makePlaceholder("imported")
        val matched = Song.makePlaceholder("abcdefghijk").copy(durationText = "3:20")
        val local = Song.makePlaceholder("local:1")

        assertFalse(localPlaylistHasShuffleTargets(emptyList()))
        assertFalse(localPlaylistHasShuffleTargets(listOf(unmatched)))
        assertTrue(localPlaylistHasShuffleTargets(listOf(unmatched, matched)))
        assertTrue(localPlaylistHasShuffleTargets(listOf(local)))
    }

    @Test
    fun listenOnYouTubeResolvesOnlySupportedExternalTargets() {
        assertEquals("https://music.youtube.com/playlist?list=PL123", localPlaylistListenUrl("MPSPPL123"))
        assertEquals("https://music.youtube.com/playlist?list=PL123", localPlaylistListenUrl("modified:MPSPPL123"))
        assertEquals("https://youtube.com/playlist?list=PL123", localPlaylistListenUrl("modified:VLPL123"))
        assertNull(localPlaylistListenUrl("MPSPopaque"))
        assertNull(localPlaylistListenUrl("SPOTIFY_IMPORT"))
        assertNull(localPlaylistListenUrl(null))
    }

    @Test
    fun localFilterScopesBulkActionsAndDoesNotReplaceHiddenSelections() {
        val remote = Song.makePlaceholder("remote")
        val local = Song.makePlaceholder("local:1")
        val hiddenLocal = Song.makePlaceholder("local:2")
        val visible = listOf(remote, local)

        assertEquals(listOf(local), localPlaylistActionSongs(visible, emptyList(), onDeviceOnly = true, selectionActive = false))
        assertEquals(emptyList<Song>(), localPlaylistActionSongs(visible, emptyList(), onDeviceOnly = true, selectionActive = true))
        assertEquals(listOf(local), localPlaylistActionSongs(visible, listOf(remote, local), onDeviceOnly = true, selectionActive = true))
        assertEquals(emptyList<Song>(), localPlaylistActionSongs(visible, listOf(remote, hiddenLocal), onDeviceOnly = true, selectionActive = true))
        assertEquals(listOf(remote), localPlaylistActionSongs(visible, listOf(remote), onDeviceOnly = false, selectionActive = true))
        assertEquals(emptyList<Song>(), localPlaylistActionSongs(visible, listOf(hiddenLocal), onDeviceOnly = false, selectionActive = true))
    }
}
