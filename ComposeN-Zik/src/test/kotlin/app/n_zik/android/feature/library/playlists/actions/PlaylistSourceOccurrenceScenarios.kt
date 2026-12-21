package app.n_zik.android.feature.library.playlists.actions

import androidx.media3.common.util.UnstableApi
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.mockkStatic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import app.n_zik.android.feature.library.playlists.components.PlaylistRemovalResult
import app.n_zik.android.feature.library.playlists.components.removeStoredPlaylistSongs
import app.n_zik.android.feature.settings.components.accounts.isYouTubeSyncEnabled
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.syncPushPlaylistKey
import app.n_zik.innertube.YtMusic

@UnstableApi
// JUnit callers need synchronous completion of the Room transactions.
internal fun PlaylistSourceRefreshTest.appliesExactRemoval() = runBlocking {
    every { isYouTubeSyncEnabled() } returns true
    mockkStatic(::isNetworkConnected)
    every { isNetworkConnected(context) } returns true
    context.preferences.edit().putBoolean(syncPushPlaylistKey, true).commit()
    val row = saved(editable = true).copy(isYoutubePlaylist = true)
    db.playlistTable.update(row)
    val page = PlaylistSourceTrackFixtures.remotePage(
        PlaylistSourceTrackFixtures.remoteSong("first", "first-exact"), PlaylistSourceTrackFixtures.remoteSong("first", "first-other"),
        PlaylistSourceTrackFixtures.remoteSong("second", "second-first"), PlaylistSourceTrackFixtures.remoteSong("second", "second-other"),
    )
    val owner = requireNotNull(ProfileWorkOwner.capture(context))
    assertTrue(refreshYouTubePlaylistMirror(context, owner, "PLsource", "account", requested = row, load = {
        PlaylistSourceTrackFixtures.remotePage(PlaylistSourceTrackFixtures.remoteSong("first", "first-exact"), PlaylistSourceTrackFixtures.remoteSong("second"))
    }) { current, _ -> current })
    mockkObject(YtMusic)
    coEvery { YtMusic.getPlaylist("PLsource", forceAccount = true) } returns Result.success(page)
    coEvery { YtMusic.removePlaylistOccurrence("PLsource", "first", "first-exact") } returns Result.success(Unit)

    val result = removeStoredPlaylistSongs(row, listOf("first", "second"), owner)
    assertEquals(PlaylistRemovalResult(1, 1), result)
    coVerify(exactly = 1) { YtMusic.removePlaylistOccurrence(any(), any(), any()) }
    assertTrue(refreshYouTubePlaylistMirror(context, owner, "PLsource", "account", requested = row, load = { page }) { current, _ -> current })
    assertEquals(listOf("second"), ids(row))
    val updated = PlaylistSourceTrackFixtures.remotePage(PlaylistSourceTrackFixtures.remoteSong("first", "first-other"), PlaylistSourceTrackFixtures.remoteSong("second", "second-first"))
    assertTrue(refreshYouTubePlaylistMirror(context, owner, "PLsource", "account", requested = row, load = { updated }) { current, _ -> current })
    assertEquals(listOf("second", "first"), ids(row))
    assertEquals("first-other", db.songPlaylistMapTable.findById("first", row.id).first()?.setVideoId)
}

@UnstableApi
internal fun PlaylistSourceRefreshTest.invalidatesRelinkedOccurrences() = runBlocking {
    every { isYouTubeSyncEnabled() } returns true
    mockkStatic(::isNetworkConnected)
    every { isNetworkConnected(context) } returns true
    context.preferences.edit().putBoolean(syncPushPlaylistKey, true).commit()
    val row = saved(editable = true).copy(isYoutubePlaylist = true)
    db.playlistTable.update(row)
    val other = saved("PLother", editable = true)
    val owner = requireNotNull(ProfileWorkOwner.capture(context))
    val originalPage = PlaylistSourceTrackFixtures.remotePage(PlaylistSourceTrackFixtures.remoteSong("track", "original-occurrence"))
    assertTrue(refreshYouTubePlaylistMirror(context, owner, "PLsource", "account", requested = row,
        load = { originalPage }) { current, _ -> current })
    db.songPlaylistMapTable.mapAtPosition("track", other.id, 7, "other-occurrence")

    assertTrue(changeStoredPlaylistBrowseId(row.id, "PLreplacement"))
    val relinked = requireNotNull(db.playlistTable.findById(row.id).first())
    assertTrue(refreshYouTubePlaylistMirror(context, owner, "PLreplacement", "account", requested = relinked,
        load = { PlaylistSourceTrackFixtures.remotePage(PlaylistSourceTrackFixtures.remoteSong("track", "replacement-occurrence")) }) { current, _ -> current })
    val relinkedMapping = requireNotNull(db.songPlaylistMapTable.findById("track", row.id).first())
    assertEquals("replacement-occurrence", relinkedMapping.setVideoId)

    assertTrue(changeStoredPlaylistBrowseId(row.id, row.browseId))
    assertEquals(relinkedMapping.copy(setVideoId = null), db.songPlaylistMapTable.findById("track", row.id).first())
    assertEquals("other-occurrence", db.songPlaylistMapTable.findById("track", other.id).first()?.setVideoId)

    mockkObject(YtMusic)
    coEvery { YtMusic.getPlaylist("PLsource", forceAccount = true) } returns Result.success(originalPage)
    coEvery { YtMusic.removePlaylistOccurrence("PLsource", "track", "original-occurrence") } returns Result.success(Unit)
    assertEquals(PlaylistRemovalResult(1, 0), removeStoredPlaylistSongs(row, listOf("track"), owner))
    coVerify(exactly = 1) { YtMusic.removePlaylistOccurrence("PLsource", "track", "original-occurrence") }
}

@UnstableApi
internal fun PlaylistSourceRefreshTest.rejectsStaleOccurrence() = runBlocking {
    every { isYouTubeSyncEnabled() } returns true
    mockkStatic(::isNetworkConnected)
    every { isNetworkConnected(context) } returns true
    context.preferences.edit().putBoolean(syncPushPlaylistKey, true).commit()
    val row = saved(editable = true).copy(isYoutubePlaylist = true)
    db.playlistTable.update(row)
    val owner = requireNotNull(ProfileWorkOwner.capture(context))
    assertTrue(refreshYouTubePlaylistMirror(context, owner, "PLsource", "account", requested = row,
        load = { PlaylistSourceTrackFixtures.remotePage(PlaylistSourceTrackFixtures.remoteSong("track", "stale-occurrence")) }) { current, _ -> current })
    val currentPage = PlaylistSourceTrackFixtures.remotePage(PlaylistSourceTrackFixtures.remoteSong("track", "current-occurrence"))
    mockkObject(YtMusic)
    coEvery { YtMusic.getPlaylist("PLsource", forceAccount = true) } returns Result.success(currentPage)

    assertEquals(PlaylistRemovalResult(0, 1), removeStoredPlaylistSongs(row, listOf("track"), owner))
    assertEquals(listOf("track"), ids(row))
    coVerify(exactly = 0) { YtMusic.removePlaylistOccurrence(any(), any(), any()) }

    assertTrue(refreshYouTubePlaylistMirror(context, owner, "PLsource", "account", requested = row,
        load = { currentPage }) { current, _ -> current })
    coEvery { YtMusic.removePlaylistOccurrence("PLsource", "track", "current-occurrence") } returns Result.success(Unit)
    assertEquals(PlaylistRemovalResult(1, 0), removeStoredPlaylistSongs(row, listOf("track"), owner))
    coVerify(exactly = 1) { YtMusic.removePlaylistOccurrence("PLsource", "track", "current-occurrence") }
}

@UnstableApi
internal fun PlaylistSourceRefreshTest.publishesInRequestOrder() = runBlocking {
    val row = saved()
    val firstFetchStarted = CompletableDeferred<Unit>()
    val finishFirstFetch = CompletableDeferred<Unit>()
    val secondFetchStarted = CompletableDeferred<Unit>()
    val first = async {
        refreshPlaylistSource(row) {
            firstFetchStarted.complete(Unit)
            finishFirstFetch.await()
            listOf(PlaylistSourceTrackFixtures.media("first"))
        }
    }
    firstFetchStarted.await()
    val second = async {
        refreshPlaylistSource(row) {
            secondFetchStarted.complete(Unit)
            listOf(PlaylistSourceTrackFixtures.media("second"))
        }
    }
    val overlappingFetch = try {
        withTimeoutOrNull(300) { secondFetchStarted.await() } != null
    } finally {
        finishFirstFetch.complete(Unit)
    }

    assertFalse(overlappingFetch)
    assertTrue(first.await())
    assertTrue(second.await())
    assertEquals(listOf("second"), ids(row))
}

@UnstableApi
internal fun PlaylistSourceRefreshTest.preservesSnapshotOnSourceFailure() = runBlocking {
    val row = saved("MPSPopaque")
    Database.mapIgnore(row, PlaylistSourceTrackFixtures.media("old"))
    assertFalse(refreshPlaylistSource(row) { null })
    assertFalse(refreshPlaylistSource(row) { emptyList() })
    try {
        refreshPlaylistSource(row) { error("network failed") }
    } catch (_: IllegalStateException) { }
    assertEquals(listOf("old"), ids(row))
    assertFalse(refreshPlaylistSource(row) { exactId ->
        assertEquals("MPSPopaque", exactId)
        db.playlistTable.update(row.copy(browseId = "MPSPchanged"))
        listOf(PlaylistSourceTrackFixtures.media("new"))
    })
    assertEquals(listOf("old"), ids(row))
}
