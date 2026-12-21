package app.n_zik.android.feature.library.playlists.actions

import androidx.compose.foundation.layout.size
import io.mockk.every
import io.mockk.mockkObject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import app.n_zik.android.data.sync.bindCreatedYouTubePlaylistMirror
import app.n_zik.android.data.sync.verifiedPlaylistMirrorAccountKey
import app.n_zik.android.feature.library.playlists.components.PlaylistBookmarkRequest
import app.n_zik.android.feature.library.playlists.components.toggleOnlinePlaylistBookmark
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.findMusicBookmarkByBrowseId
import app.n_zik.android.data.database.mappings.findMusicBookmarkRows
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.models.Playlist
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.session.YouTubeSession
import app.n_zik.innertube.requests.playlist.PlaylistPage

@androidx.media3.common.util.UnstableApi
// JUnit callers need synchronous completion of the Room transactions.
internal class PlaylistAccountMirrorScenarios(
    private val fixture: PlaylistSourceRefreshFixture,
) {

    // The synchronous scenario waits for the mirror transaction before checking local copies.
    fun `account sync stages the mirror and never adopts either local copy of the same source`() = runBlocking {
        val first = fixture.saved("PLsource", editable = true)
        val second = fixture.saved("VLPLsource", editable = true)
        val legacyBookmark = fixture.saved("VLPLsource", editable = true).copy(isYoutubePlaylist = true)
        db.playlistTable.update(legacyBookmark)
        Database.mapIgnore(legacyBookmark, PlaylistSourceTrackFixtures.media("legacy-bookmark"))
        Database.mapIgnore(first, PlaylistSourceTrackFixtures.media("first"))
        Database.mapIgnore(second, PlaylistSourceTrackFixtures.media("second"))
        val owner = requireNotNull(ProfileWorkOwner.capture(context))

        val incomplete = PlaylistSourceTrackFixtures.remotePage(PlaylistSourceTrackFixtures.remoteSong("partial"), continuation = "next")
        assertFalse(refreshYouTubePlaylistMirror(context, owner, "VLPLsource", "account", load = { incomplete }) { row, _ ->
            row.copy(name = "Remote", isEditable = true)
        })
        assertEquals(setOf(first.id, second.id, legacyBookmark.id), db.playlistTable.getAll().map(Playlist::id).toSet())
        assertEquals(listOf("first"), fixture.readPlaylistIds(first))
        assertEquals(listOf("second"), fixture.readPlaylistIds(second))

        val complete = PlaylistSourceTrackFixtures.remotePage(PlaylistSourceTrackFixtures.remoteSong("published", "occurrence"))
        assertTrue(refreshYouTubePlaylistMirror(context, owner, "VLPLsource", "account", load = { complete }) { row, _ ->
            row.copy(name = "Remote", isEditable = true)
        })
        val mirror = requireNotNull(db.playlistSourceStateTable.findMirror("account", "PLsource"))
        assertEquals(listOf("published"), fixture.readPlaylistIds(mirror))
        assertEquals("occurrence", db.songPlaylistMapTable.findById("published", mirror.id).first()?.setVideoId)
        assertEquals(listOf("first"), fixture.readPlaylistIds(first))
        assertEquals(listOf("second"), fixture.readPlaylistIds(second))
        assertEquals(listOf("legacy-bookmark"), fixture.readPlaylistIds(legacyBookmark))
        assertNull(db.playlistSourceStateTable.find(legacyBookmark.id))
    }

    // The synchronous scenario waits for each suspend sync attempt before checking the switch.
    fun `automatic library sync discovers new mirrors and respects their switch before and after loading`() = runBlocking {
        val owner = requireNotNull(ProfileWorkOwner.capture(context))
        suspend fun sync(automatic: Boolean, load: suspend () -> PlaylistPage) = syncYouTubePlaylistMirror(
            context, owner, "VLPLsource", "account", load = { load() }, automatic = automatic,
        ) { row, _ -> row.copy(name = "Mirror", isEditable = true) }

        assertEquals(PlaylistMirrorSyncResult.Refreshed, sync(automatic = true) { PlaylistSourceTrackFixtures.remotePage(PlaylistSourceTrackFixtures.remoteSong("first")) })
        val mirror = requireNotNull(db.playlistSourceStateTable.findMirror("account", "PLsource"))
        assertFalse(mirror.isAutoSync)
        assertEquals(PlaylistMirrorSyncResult.Skipped, sync(automatic = true) { error("Mirror should not be loaded") })
        assertEquals(listOf("first"), fixture.readPlaylistIds(mirror))

        assertEquals(PlaylistMirrorSyncResult.Refreshed, sync(automatic = false) { PlaylistSourceTrackFixtures.remotePage(PlaylistSourceTrackFixtures.remoteSong("manual")) })
        assertEquals(listOf("manual"), fixture.readPlaylistIds(mirror))

        db.playlistTable.toggleAutoSync(mirror.id)
        assertEquals(PlaylistMirrorSyncResult.Refreshed, sync(automatic = true) { PlaylistSourceTrackFixtures.remotePage(PlaylistSourceTrackFixtures.remoteSong("enabled")) })
        assertEquals(listOf("enabled"), fixture.readPlaylistIds(mirror))

        assertEquals(PlaylistMirrorSyncResult.Skipped, sync(automatic = true) {
            db.playlistTable.toggleAutoSync(mirror.id)
            PlaylistSourceTrackFixtures.remotePage(PlaylistSourceTrackFixtures.remoteSong("disabled-during-load"))
        })
        assertEquals(listOf("enabled"), fixture.readPlaylistIds(mirror))
        assertFalse(requireNotNull(db.playlistSourceStateTable.findMirror("account", "PLsource")).isAutoSync)
    }

    // Wait for each suspend refresh before checking the mirror identity across relinks.
    fun `verified mirror survives bookmark changes and reserves its original identity during relink`() = runBlocking {
        val owner = requireNotNull(ProfileWorkOwner.capture(context))
        suspend fun sync(accountKey: String, songId: String) = refreshYouTubePlaylistMirror(
            context, owner, "VLPLsource", accountKey, load = { PlaylistSourceTrackFixtures.remotePage(PlaylistSourceTrackFixtures.remoteSong(songId)) },
        ) { row, _ -> row.copy(name = "Mirror", isEditable = true) }

        assertTrue(sync("first-account", "before-bookmark"))
        val mirror = requireNotNull(db.playlistSourceStateTable.findMirror("first-account", "PLsource"))
        db.playlistTable.update(mirror.copy(isYoutubePlaylist = false))
        assertTrue(sync("first-account", "after-bookmark"))
        val unbookmarked = requireNotNull(db.playlistSourceStateTable.findMirror("first-account", "PLsource"))
        assertEquals(mirror.id, unbookmarked.id)
        assertFalse(unbookmarked.isYoutubePlaylist)
        assertEquals(listOf("after-bookmark"), fixture.readPlaylistIds(unbookmarked))

        assertTrue(changeStoredPlaylistBrowseId(mirror.id, "PLother"))
        assertTrue(sync("first-account", "unwanted"))
        assertEquals(listOf("after-bookmark"), fixture.readPlaylistIds(unbookmarked))
        assertEquals(mirror.id, db.playlistSourceStateTable.findMirror("first-account", "PLsource")?.id)
        assertTrue(sync("second-account", "other-account-song"))
        val otherMirror = requireNotNull(db.playlistSourceStateTable.findMirror("second-account", "PLsource"))
        assertEquals(listOf("other-account-song"), fixture.readPlaylistIds(otherMirror))
        assertEquals(2, db.playlistTable.getAll().size)

        assertTrue(changeStoredPlaylistBrowseId(mirror.id, "VLPLsource"))
        assertTrue(sync("first-account", "resumed"))
        assertEquals(listOf("after-bookmark", "resumed"), fixture.readPlaylistIds(unbookmarked))
    }

    // Wait for the suspend bookmark writes before checking each account's stored rows.
    fun `online bookmark retains the active mirror and leaves another account and legacy copies intact`() = runBlocking {
        val firstSession = YouTubeSession("SAPISID=first", null, "first-account", "0")
        val secondSession = YouTubeSession("SAPISID=second", null, "second-account", "0")
        val firstAccount = requireNotNull(verifiedPlaylistMirrorAccountKey(firstSession))
        val secondAccount = requireNotNull(verifiedPlaylistMirrorAccountKey(secondSession))
        mockkObject(Innertube)
        var active = firstSession
        every { Innertube.youtubeSessionSnapshot() } answers { active }
        val foreign = fixture.saved("VLPLsource").copy(isYoutubePlaylist = true)
        val owned = fixture.saved("PLsource").copy(isYoutubePlaylist = true)
        val copy = fixture.saved("VLPLsource", editable = true).copy(isYoutubePlaylist = true)
        val unrelatedMirror = fixture.saved("VLPLsource").copy(isYoutubePlaylist = true)
        db.playlistTable.update(foreign)
        db.playlistTable.update(owned)
        db.playlistTable.update(copy)
        db.playlistTable.update(unrelatedMirror)
        Database.transaction {
            bindCreatedYouTubePlaylistMirror(foreign, secondAccount)
            bindCreatedYouTubePlaylistMirror(owned, firstAccount)
            bindCreatedYouTubePlaylistMirror(unrelatedMirror.copy(browseId = "VLPLother"), firstAccount)
        }
        Database.mapIgnore(foreign, PlaylistSourceTrackFixtures.media("foreign"))
        Database.mapIgnore(owned, PlaylistSourceTrackFixtures.media("owned"))
        Database.mapIgnore(copy, PlaylistSourceTrackFixtures.media("legacy"))
        Database.mapIgnore(unrelatedMirror, PlaylistSourceTrackFixtures.media("relinked"))

        val request = requireNotNull(PlaylistBookmarkRequest.capture(context))
        val candidates = db.playlistTable.findMusicBookmarkRows("VLPLsource", firstAccount).first()
        assertEquals(listOf(owned.id, copy.id), candidates.map { it.playlist.id })
        val draft = Playlist(name = "Source", browseId = "VLPLsource")
        assertEquals(owned.copy(isYoutubePlaylist = false), toggleOnlinePlaylistBookmark(request, draft, true)?.playlist)
        assertNull(db.playlistTable.findMusicBookmarkByBrowseId("VLPLsource", firstAccount).first())
        assertEquals(owned, toggleOnlinePlaylistBookmark(request, draft, false)?.playlist)

        active = secondSession
        assertNull(toggleOnlinePlaylistBookmark(request, draft, true))
        assertEquals(foreign, db.playlistTable.findMusicBookmarkByBrowseId("VLPLsource", secondAccount).first())
        assertEquals(copy, db.playlistTable.findById(copy.id).first())
        assertEquals(unrelatedMirror, db.playlistTable.findById(unrelatedMirror.id).first())
        assertEquals(listOf("foreign"), fixture.readPlaylistIds(foreign))
        assertEquals(listOf("owned"), fixture.readPlaylistIds(owned))
        assertEquals(listOf("legacy"), fixture.readPlaylistIds(copy))
        assertEquals(listOf("relinked"), fixture.readPlaylistIds(unrelatedMirror))
        assertEquals(4, db.playlistTable.getAll().size)
    }

    // Wait for the suspend bookmark operations before reading the legacy row again.
    fun `unbookmark and rebookmark reuse a legacy read only row without claiming it`() = runBlocking {
        val row = fixture.saved().copy(isYoutubePlaylist = true)
        db.playlistTable.update(row)
        Database.mapIgnore(row, PlaylistSourceTrackFixtures.media("original"))
        val request = requireNotNull(PlaylistBookmarkRequest.capture(context))
        val draft = Playlist(name = "Source", browseId = "VLPLsource")

        assertEquals(row.copy(isYoutubePlaylist = false), toggleOnlinePlaylistBookmark(request, draft, true)?.playlist)
        assertNull(db.playlistTable.findMusicBookmarkByBrowseId("PLsource").first())
        assertEquals(row, toggleOnlinePlaylistBookmark(request, draft, false)?.playlist)
        assertEquals(listOf(row), db.playlistTable.getAll())
        assertEquals(listOf("original"), fixture.readPlaylistIds(row))
        assertNull(db.playlistSourceStateTable.find(row.id))
    }

    // Wait for the suspend bookmark write before querying the stored track order.
    fun `a bookmark of loaded tracks saves the membership in source order`() = runBlocking {
        val request = requireNotNull(PlaylistBookmarkRequest.capture(context))
        val draft = Playlist(name = "Source", browseId = "VLPLnewsource")
        val bookmark = requireNotNull(toggleOnlinePlaylistBookmark(
            request, draft, wasBookmarked = false,
            completeTracks = listOf(PlaylistSourceTrackFixtures.media("second"), PlaylistSourceTrackFixtures.media("first")),
        ))

        assertEquals(listOf("second", "first"), fixture.readPlaylistIds(bookmark.playlist))
    }

    private val context get() = fixture.context
    private val db get() = fixture.db
}

// Both cohorts need the same synchronous snapshot of the Room query.
internal fun PlaylistSourceRefreshFixture.readPlaylistIds(playlist: Playlist) = runBlocking {
    db.songPlaylistMapTable.songsByPositionDirect(playlist.id).map { it.id }
}
