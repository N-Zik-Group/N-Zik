package app.n_zik.android.playback.services.automotive.session.library

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

import android.os.Looper
import androidx.media3.session.SessionError
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.robolectric.Shadows.shadowOf

import app.n_zik.android.playback.services.automotive.session.callback.AutoSessionBrowseRequests
import app.n_zik.android.playback.services.automotive.session.callback.AutoSessionCallback
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.data.database.tables.ArtistTable
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.browse.AutoBrowseTree

private fun AutoOfflineNavigationTest.artistsWithEmptySources(): ArtistTable = mockk<ArtistTable>().also { artists ->
    every { database.artistTable } returns artists
    every { artists.sortInLibrary(any(), any(), any(), any()) } returns flowOf(emptyList())
    every { artists.sortFollowing(any(), any(), any(), any()) } returns flowOf(emptyList())
    every { artists.allDisliked() } returns flowOf(emptyList())
}

private fun AutoOfflineNavigationTest.browseArtists() = callback.onGetChildren(session, controller, PlayerServiceModern.ARTIST, 0, 20, null)
    .get(15, TimeUnit.SECONDS)

internal fun AutoOfflineNavigationTest.assertColdArtistPageSurvivesNetworkObservation(roundTrip: Boolean) {
    val artists = artistsWithEmptySources()
    val entered = CountDownLatch(1)
    val release = CompletableDeferred<Unit>()
    every { artists.sortInLibrary(any(), any(), any(), any()) } returns flow {
        entered.countDown()
        release.await()
        emit(emptyList())
    }
    val connection = MutableStateFlow(true)
    mockkObject(NetworkQualityHelper)
    every { NetworkQualityHelper.observeConnection(app) } returns connection
    callback.release()
    val playbackReady = CompletableDeferred<Unit>()
    callback = AutoSessionCallback(app, database, downloads, playbackReady)
    val pending = callback.onGetChildren(session, controller, PlayerServiceModern.ARTIST, 0, 20, null)
    try {
        assertFalse(pending.isDone)
        playbackReady.complete(Unit)
        assertTrue("First artist source did not reach gate", entered.await(15, TimeUnit.SECONDS))
        callback.observeRepository(session) {}
        val mainLooper = shadowOf(Looper.getMainLooper())
        mainLooper.idle()
        verify(exactly = 0) { session.notifyChildrenChanged(PlayerServiceModern.ARTIST, Int.MAX_VALUE, null) }

        if (roundTrip) {
            setPhysicalOnline(false)
            connection.value = false
            mainLooper.idle()
            setPhysicalOnline(true)
            connection.value = true
            mainLooper.idle()
            verify(exactly = 2) { session.notifyChildrenChanged(PlayerServiceModern.ARTIST, Int.MAX_VALUE, null) }
        }

        release.complete(Unit)
        val result = pending.get(15, TimeUnit.SECONDS)
        assertEquals(0, result.resultCode)
        assertTrue(result.value.orEmpty().any { it.mediaId == AutoSessionConstants.ID_ARTISTS_LIBRARY })
        verify(exactly = if (roundTrip) 2 else 1) { artists.sortInLibrary(any(), any(), any(), any()) }
    } finally {
        release.complete(Unit)
        pending.cancel(true)
    }
}

internal fun AutoOfflineNavigationTest.previouslyBrowsedCategories() {
    artistsWithEmptySources()
    val count = browseArtists().value.orEmpty().size
    assertTrue("Actual artist category handler must publish a known nonzero count", count > 0)
    callback.refreshArtwork(session)
    verify(exactly = 1) { session.notifyChildrenChanged(PlayerServiceModern.ARTIST, count, null) }
    clearMocks(session, answers = false)

    setPhysicalOnline(false)
    callback.invalidateAccess(session)
    callback.refreshArtwork(session)
    verify(exactly = 2) { session.notifyChildrenChanged(PlayerServiceModern.ARTIST, Int.MAX_VALUE, null) }
    verify(exactly = 0) { session.notifyChildrenChanged(PlayerServiceModern.ARTIST, count, null) }
    verify(exactly = 0) { session.notifyChildrenChanged(PlayerServiceModern.ARTIST, 0, null) }
}

internal fun AutoOfflineNavigationTest.delayedBrowseAfterInvalidation() {
    val artists = artistsWithEmptySources()
    val count = browseArtists().value.orEmpty().size
    assertTrue(count > 0)
    val entered = CountDownLatch(1)
    val release = CompletableDeferred<Unit>()
    every { artists.sortInLibrary(any(), any(), any(), any()) } returns flow {
        entered.countDown()
        release.await()
        emit(emptyList())
    }
    val pending = callback.onGetChildren(session, controller, PlayerServiceModern.ARTIST, 0, 20, null)
    try {
        assertTrue("Artist source did not reach gate", entered.await(15, TimeUnit.SECONDS))
        assertFalse(pending.isDone)
        setPhysicalOnline(false)
        callback.invalidateAccess(session)
        verify { session.notifyChildrenChanged(PlayerServiceModern.ARTIST, Int.MAX_VALUE, null) }
        // Return online before completing the old source; this also proves that
        // a policy round trip does not restore the old request's publication rights.
        setPhysicalOnline(true)
        callback.invalidateAccess(session)
        release.complete(Unit)
        val rejected = pending.get(15, TimeUnit.SECONDS)
        assertEquals(SessionError.ERROR_BAD_VALUE, rejected.resultCode)
        assertEquals(null, rejected.value)
        clearMocks(session, answers = false)
        callback.refreshArtwork(session)
        verify(exactly = 1) { session.notifyChildrenChanged(PlayerServiceModern.ARTIST, Int.MAX_VALUE, null) }
        verify(exactly = 0) { session.notifyChildrenChanged(PlayerServiceModern.ARTIST, 0, null) }

        assertEquals(count, browseArtists().value.orEmpty().size)
        clearMocks(session, answers = false)
        callback.refreshArtwork(session)
        verify(exactly = 1) { session.notifyChildrenChanged(PlayerServiceModern.ARTIST, count, null) }
    } finally {
        release.complete(Unit)
        pending.cancel(true)
    }
}

internal fun AutoOfflineNavigationTest.firstInflightParent() {
    val artists = artistsWithEmptySources()
    val entered = CountDownLatch(1)
    val release = CompletableDeferred<Unit>()
    every { artists.sortInLibrary(any(), any(), any(), any()) } returns flow {
        entered.countDown()
        release.await()
        emit(emptyList())
    }
    val pending = callback.onGetChildren(session, controller, PlayerServiceModern.ARTIST, 0, 20, null)
    try {
        // Registration is synchronous at callback invocation, before source success.
        callback.refreshArtwork(session)
        verify { session.notifyChildrenChanged(PlayerServiceModern.ARTIST, Int.MAX_VALUE, null) }
        assertTrue("First artist source did not reach gate", entered.await(15, TimeUnit.SECONDS))
        clearMocks(session, answers = false)
        callback.invalidateAccess(session)
        verify(exactly = 1) { session.notifyChildrenChanged(PlayerServiceModern.ARTIST, Int.MAX_VALUE, null) }
        release.complete(Unit)
        val rejected = pending.get(15, TimeUnit.SECONDS)
        assertEquals(SessionError.ERROR_BAD_VALUE, rejected.resultCode)
        assertEquals(null, rejected.value)
        clearMocks(session, answers = false)
        callback.refreshArtwork(session)
        verify(exactly = 1) { session.notifyChildrenChanged(PlayerServiceModern.ARTIST, Int.MAX_VALUE, null) }
        verify(exactly = 0) { session.notifyChildrenChanged(PlayerServiceModern.ARTIST, 0, null) }

        val count = browseArtists().value.orEmpty().size
        assertTrue(count > 0)
        clearMocks(session, answers = false)
        callback.refreshArtwork(session)
        verify(exactly = 1) { session.notifyChildrenChanged(PlayerServiceModern.ARTIST, count, null) }
    } finally {
        release.complete(Unit)
        pending.cancel(true)
    }
}

internal fun AutoOfflineNavigationTest.publishedRowsAfterAccessChange() {
    artistsWithEmptySources()
    val requests = AutoSessionCallback::class.java.getDeclaredField("browseRequests")
        .apply { isAccessible = true }.get(callback) as AutoSessionBrowseRequests
    val treeField = AutoSessionBrowseRequests::class.java.getDeclaredField("autoBrowseTree").apply { isAccessible = true }
    val tree = treeField.get(requests) as AutoBrowseTree
    val gatedTree = mockk<AutoBrowseTree>()
    every { gatedTree.savedPlaylistRevision(PlayerServiceModern.ARTIST) } returns null
    every { gatedTree.searchOwnerForParent(PlayerServiceModern.ARTIST) } returns tree.searchOwnerForParent(PlayerServiceModern.ARTIST)
    every { gatedTree.selectionStore } returns tree.selectionStore
    val entered = CountDownLatch(1)
    val release = CompletableDeferred<Unit>()
    coEvery { gatedTree.getChildren(PlayerServiceModern.ARTIST, -1, null, controller, retainVisible = false) } coAnswers {
        // Complete the actual handler, snapshot capture and pagination first,
        // then hold the already published nonempty result at the callback boundary.
        val loaded = tree.getChildren(PlayerServiceModern.ARTIST, -1, null, controller, retainVisible = false)
        assertTrue(loaded.isNotEmpty())
        entered.countDown()
        release.await()
        loaded
    }
    treeField.set(requests, gatedTree)
    val pending = callback.onGetChildren(session, controller, PlayerServiceModern.ARTIST, 0, 20, null)
    try {
        assertTrue("Real tree did not publish its nonempty result", entered.await(15, TimeUnit.SECONDS))
        callback.invalidateAccess(session)
        verify { session.notifyChildrenChanged(PlayerServiceModern.ARTIST, Int.MAX_VALUE, null) }
        release.complete(Unit)
        val rejected = pending.get(15, TimeUnit.SECONDS)
        assertEquals(SessionError.ERROR_BAD_VALUE, rejected.resultCode)
        assertEquals(null, rejected.value)
        clearMocks(session, answers = false)
        callback.refreshArtwork(session)
        verify(exactly = 1) { session.notifyChildrenChanged(PlayerServiceModern.ARTIST, Int.MAX_VALUE, null) }
        verify(exactly = 0) { session.notifyChildrenChanged(PlayerServiceModern.ARTIST, 0, null) }
    } finally {
        release.complete(Unit)
        pending.cancel(true)
        treeField.set(requests, tree)
    }
}
