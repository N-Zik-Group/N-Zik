package app.n_zik.android.playback.utils

import androidx.media3.common.MediaItem
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue

import app.n_zik.android.R
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.SongPlaylistMapTable
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.playback.utils.NZikRadioResponseFixtures.stubEmptyFetch
import app.n_zik.android.playback.utils.NZikRadioResponseFixtures.stubRadioFetch
import app.n_zik.android.playback.utils.NZikRadioResponseFixtures.stubSeedOkButPlaylistNull
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.playback.nextPage

internal fun NZikRadioTest.keepsTappedQueueAfterEmptySeed() {
    setupState(autoFillEnabled = true, discoverEnabled = false)
    setupFetchHarness()
    val queue = mutableListOf(mediaItem("A"), mediaItem("B"))
    stubQueue(queue)
    every { mockPlayer.currentMediaItem } returns mediaItem("A")
    every { mockPlayer.currentMediaItemIndex } returns 0
    modelForcePlayReplacesQueue(queue)
    stubEmptyFetch("Z")

    nZikRadio.startRadio(mediaItem("Z"), isExplicit = true)

    // forcePlay already replaced the queue with [Z]; the empty fetch must not trim or inject
    assertEquals(listOf("Z"), queue.map { it.mediaId }, "the queue must stay exactly [tapped song]")
    assertTrue(nZikRadio.isRadioActive, "the radio stays ON after an empty fetch (a transition-driven retry only happens while the queue has >1 item)")
    assertFalse(nZikRadio.isLoading, "isLoading must be released after an empty fetch, or every future auto-fill is silently disabled")
    verify { Toaster.e(R.string.radio_fetch_empty_queue_preserved_message) }
    verify(exactly = 0) { mockPlayer.addMediaItems(any<List<MediaItem>>()) }
    verify(exactly = 0) { mockPlayer.removeMediaItems(any<Int>(), any<Int>()) }
    verify(exactly = 0) { mockPlayer.moveMediaItem(any(), any()) }
}

internal fun NZikRadioTest.keepsTappedQueueAfterDislikeFiltering() {
    setupState(autoFillEnabled = true, discoverEnabled = false)
    setupFetchHarness()
    val queue = mutableListOf(mediaItem("A"), mediaItem("B"))
    stubQueue(queue)
    every { mockPlayer.currentMediaItem } returns mediaItem("A")
    every { mockPlayer.currentMediaItemIndex } returns 0
    modelForcePlayReplacesQueue(queue)
    stubRadioFetch("Z", "PL_880_f", listOf("r1", "r2"))

    // The dislike filter removes every fetched song
    val songTable = mockk<SongTable>(relaxed = true)
    every { Database.songTable } returns songTable
    coEvery { songTable.getAllDislikedIds() } returns listOf("r1", "r2")

    nZikRadio.startRadio(mediaItem("Z"), isExplicit = true)

    // Same outcome as FETCH_FAILED: queue intact, nothing injected, radio ON, traced
    assertEquals(listOf("Z"), queue.map { it.mediaId }, "the queue must stay exactly [tapped song]")
    assertTrue(nZikRadio.isRadioActive, "the radio stays ON when the filters remove every song")
    assertFalse(nZikRadio.isLoading, "isLoading must be released when the filters empty the list, or every future auto-fill is silently disabled")
    verify { Toaster.e(R.string.radio_fetch_empty_queue_preserved_message) }
    verify(exactly = 0) { mockPlayer.addMediaItems(any<List<MediaItem>>()) }
    verify(exactly = 0) { mockPlayer.removeMediaItems(any<Int>(), any<Int>()) }
    verify(exactly = 0) { mockPlayer.moveMediaItem(any(), any()) }
}

internal fun NZikRadioTest.keepsTappedQueueAfterMissingPlaylist() {
    setupState(autoFillEnabled = true, discoverEnabled = false)
    setupFetchHarness()
    val queue = mutableListOf(mediaItem("A"), mediaItem("B"))
    stubQueue(queue)
    every { mockPlayer.currentMediaItem } returns mediaItem("A")
    every { mockPlayer.currentMediaItemIndex } returns 0
    modelForcePlayReplacesQueue(queue)
    stubSeedOkButPlaylistNull("Z", "PL_880_j")
    every { mockPlayer.playWhenReady } returns true

    nZikRadio.startRadio(mediaItem("Z"), isExplicit = true)

    assertEquals(listOf("Z"), queue.map { it.mediaId }, "the queue must stay exactly [tapped song]")
    assertTrue(nZikRadio.isRadioActive, "the radio stays ON after an empty fetch")
    assertFalse(nZikRadio.isLoading)
    verify(exactly = 1) { Toaster.e(R.string.radio_queue_incomplete) }
    verify(exactly = 0) { mockPlayer.addMediaItems(any<List<MediaItem>>()) }
    verify(exactly = 0) { mockPlayer.removeMediaItems(any<Int>(), any<Int>()) }
    verify(exactly = 0) { mockPlayer.moveMediaItem(any(), any()) }
    // Both lines were exercised: the seed succeeded, the playlist call came back null
    coVerify(exactly = 1) { Innertube.nextPage(videoId = "Z") }
    coVerify(exactly = 2) { Innertube.nextPage(videoId = "Z", playlistId = "PL_880_j") }
}

internal fun NZikRadioTest.keepsTappedQueueAfterDiscoverFiltering() {
    setupState(autoFillEnabled = true, discoverEnabled = true)
    setupFetchHarness()
    val queue = mutableListOf(mediaItem("A"), mediaItem("B"))
    stubQueue(queue)
    every { mockPlayer.currentMediaItem } returns mediaItem("A")
    every { mockPlayer.currentMediaItemIndex } returns 0
    modelForcePlayReplacesQueue(queue)
    stubRadioFetch("Z", "PL_880_k", listOf("r1", "r2"))

    // r1 is in a playlist only, and r2 is a favorite only.
    val mapTable = mockk<SongPlaylistMapTable>(relaxed = true)
    every { Database.songPlaylistMapTable } returns mapTable
    every { mapTable.songsInPlaylists(listOf("r1", "r2")) } returns flowOf(listOf("r1"))
    val songTable = mockk<SongTable>(relaxed = true)
    every { Database.songTable } returns songTable
    coEvery { songTable.findLikedIdsDirect(listOf("r2")) } returns listOf("r2")

    nZikRadio.startRadio(mediaItem("Z"), isExplicit = true)

    assertEquals(listOf("Z"), queue.map { it.mediaId }, "the queue must stay exactly [tapped song]")
    assertTrue(nZikRadio.isRadioActive, "the radio stays ON when the discover filter removes every song")
    verify(exactly = 1) { mapTable.songsInPlaylists(listOf("r1", "r2")) }
    coVerify(exactly = 1) { songTable.findLikedIdsDirect(listOf("r2")) }
    assertFalse(nZikRadio.isLoading)
    verify { Toaster.e(R.string.radio_fetch_empty_queue_preserved_message) }
    verify(exactly = 0) { mockPlayer.addMediaItems(any<List<MediaItem>>()) }
    verify(exactly = 0) { mockPlayer.removeMediaItems(any<Int>(), any<Int>()) }
    verify(exactly = 0) { mockPlayer.moveMediaItem(any(), any()) }
}

internal fun NZikRadioTest.replacesQueueAndAppendsRecommendations() {
    setupState(autoFillEnabled = true, discoverEnabled = false)
    setupFetchHarness()
    val queue = mutableListOf(mediaItem("A"), mediaItem("B"))
    stubQueue(queue)
    every { mockPlayer.currentMediaItem } returns mediaItem("A")
    every { mockPlayer.currentMediaItemIndex } returns 0
    modelForcePlayReplacesQueue(queue)
    stubRadioFetch("Z", "PL_880_l", listOf("r1", "r2"))

    nZikRadio.startRadio(mediaItem("Z"), isExplicit = true)

    assertTrue(nZikRadio.isRadioActive)
    assertFalse(nZikRadio.isLoading)
    // forcePlay ran exactly once, replacing the queue with [Z]...
    verify(exactly = 1) { mockPlayer.setMediaItem(any<MediaItem>(), any<Boolean>()) }
    // ...and the successful fetch appended the radio songs to that 1-item queue. The
    // replace-branch is skipped at count 1, so no trim of the queue
    assertEquals(3, queue.size)
    assertEquals("Z", queue[0].mediaId, "the tapped song must stay at the front")
    assertEquals(setOf("Z", "r1", "r2"), queue.map { it.mediaId }.toSet(), "final queue is exactly [tapped song, r1, r2]")
    verify(exactly = 0) { mockPlayer.removeMediaItems(any<Int>(), any<Int>()) }
    verify(exactly = 0) { mockPlayer.moveMediaItem(any(), any()) }
}
