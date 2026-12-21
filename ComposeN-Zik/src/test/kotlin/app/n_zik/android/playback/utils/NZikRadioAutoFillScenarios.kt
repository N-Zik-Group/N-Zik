@file:OptIn(ExperimentalCoroutinesApi::class)

package app.n_zik.android.playback.utils

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue

import app.n_zik.android.R
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.playback.utils.NZikRadioResponseFixtures.stubEmptyFetch
import app.n_zik.android.playback.utils.NZikRadioResponseFixtures.stubFiniteSeed
import app.n_zik.android.playback.utils.NZikRadioResponseFixtures.stubInitialFailure
import app.n_zik.android.playback.utils.NZikRadioResponseFixtures.stubRadioContinuation
import app.n_zik.android.playback.utils.NZikRadioResponseFixtures.stubRadioFetch
import app.n_zik.android.data.settings.maxSongsInQueueKey
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.playback.nextPage
import app.n_zik.innertube.requests.playback.nextPageContinuation

internal fun NZikRadioTest.retriesFiniteSeedContinuationOnPlayback() {
    setupState(autoFillEnabled = true, discoverEnabled = false)
    setupFetchHarness()
    val seed = mediaItem("seed")
    val queue = mutableListOf(seed)
    stubQueue(queue)
    every { mockPlayer.currentMediaItem } returns seed
    every { mockPlayer.currentMediaItemIndex } returns 0
    every { mockPlayer.playWhenReady } returns false
    stubFiniteSeed(seed.mediaId, "PLfinite", "pending")

    nZikRadio.startRadio(seed)
    nZikRadio.retrySeedContinuation()
    coVerify(exactly = 1) { Innertube.nextPageContinuation("pending") }
    assertEquals(listOf("seed"), queue.map { it.mediaId })

    every { mockPlayer.playWhenReady } returns true
    stubRadioContinuation("pending", "second")
    nZikRadio.retrySeedContinuation()
    nZikRadio.retrySeedContinuation()

    coVerify(exactly = 1) { Innertube.nextPage(videoId = seed.mediaId) }
    coVerify(exactly = 2) { Innertube.nextPageContinuation("pending") }
    assertEquals(listOf("seed", "second"), queue.map { it.mediaId })
}

internal fun NZikRadioTest.continuesGeneratedRadioPastSeedOnlyPages() {
    setupState(autoFillEnabled = false, discoverEnabled = false)
    setupFetchHarness()
    val seed = mediaItem("seed")
    val queue = mutableListOf(seed)
    stubQueue(queue)
    every { mockPlayer.currentMediaItem } returns seed
    every { mockPlayer.currentMediaItemIndex } returns 0
    every { mockPlayer.playWhenReady } returns true
    stubFiniteSeed(seed.mediaId, "RDgenerated", "next")
    stubRadioContinuation("next", seed.mediaId, continuation = "later")
    stubRadioContinuation("later", "second")

    nZikRadio.startRadio(seed, isExplicit = true)

    coVerify(exactly = 1) { Innertube.nextPageContinuation("next") }
    coVerify(exactly = 1) { Innertube.nextPageContinuation("later") }
    coVerifyOrder {
        Innertube.nextPage(videoId = seed.mediaId)
        Innertube.nextPageContinuation("next")
        Innertube.nextPageContinuation("later")
    }
    assertEquals(listOf("seed", "second"), queue.map { it.mediaId })
}

internal fun NZikRadioTest.stopsAutomaticSeedLookaheadAfterFourFilteredContinuations() {
    setupState(autoFillEnabled = false, discoverEnabled = false)
    setupFetchHarness()
    val seed = mediaItem("seed")
    val queue = mutableListOf(seed)
    stubQueue(queue)
    every { mockPlayer.currentMediaItem } returns seed
    every { mockPlayer.currentMediaItemIndex } returns 0
    every { mockPlayer.playWhenReady } returns true
    val songTable = mockk<SongTable>(relaxed = true)
    every { Database.songTable } returns songTable
    coEvery { songTable.getAllDislikedIds() } returns listOf("disliked")
    stubFiniteSeed(seed.mediaId, "RDgenerated", "page-1")
    for (number in 1..5) {
        stubRadioContinuation("page-$number", "disliked", continuation = "page-${number + 1}")
    }

    nZikRadio.startRadio(seed, isExplicit = true)
    nZikRadio.retrySeedContinuation()

    coVerifyOrder {
        Innertube.nextPageContinuation("page-1")
        Innertube.nextPageContinuation("page-2")
        Innertube.nextPageContinuation("page-3")
        Innertube.nextPageContinuation("page-4")
    }
    coVerify(exactly = 4) { Innertube.nextPageContinuation(any()) }
    assertEquals(listOf(seed.mediaId), queue.map(MediaItem::mediaId))
    assertTrue(nZikRadio.isRadioActive)
    assertFalse(nZikRadio.isLoading)

    nZikRadio.stopRadio(showToast = true)
    stubRadioContinuation("page-5", "eligible")
    nZikRadio.startRadio(seed, isExplicit = true)
    coVerify(exactly = 1) { Innertube.nextPageContinuation("page-5") }
    coVerify(exactly = 1) { Innertube.nextPage(videoId = seed.mediaId) }
    assertEquals(listOf(seed.mediaId, "eligible"), queue.map(MediaItem::mediaId))
}

internal fun NZikRadioTest.retriesFirstRequestOnlyOnce() {
    setupState(autoFillEnabled = false, discoverEnabled = false)
    setupFetchHarness()
    val seed = mediaItem("seed")
    val queue = mutableListOf(seed)
    stubQueue(queue)
    every { mockPlayer.currentMediaItem } returns seed
    every { mockPlayer.currentMediaItemIndex } returns 0
    every { mockPlayer.playWhenReady } returns false
    stubInitialFailure(seed.mediaId)

    nZikRadio.startRadio(seed, isExplicit = true)
    nZikRadio.retrySeedContinuation()
    coVerify(exactly = 1) { Innertube.nextPage(videoId = seed.mediaId) }

    every { mockPlayer.playWhenReady } returns true
    nZikRadio.retrySeedContinuation()
    nZikRadio.retrySeedContinuation()
    coVerify(exactly = 2) { Innertube.nextPage(videoId = seed.mediaId) }
    assertEquals(listOf("seed"), queue.map(MediaItem::mediaId))
    assertTrue(nZikRadio.isRadioActive)
    assertFalse(nZikRadio.isLoading)
}

internal fun NZikRadioTest.retriesTheDiscoveredPlaylistRequest() {
    setupState(autoFillEnabled = false, discoverEnabled = false)
    setupFetchHarness()
    val seed = mediaItem("seed")
    val queue = mutableListOf(seed)
    stubQueue(queue)
    every { mockPlayer.currentMediaItem } returns seed
    every { mockPlayer.currentMediaItemIndex } returns 0
    every { mockPlayer.playWhenReady } returns false
    stubRadioFetch(seed.mediaId, "PLdiscovered", listOf("second"))
    stubInitialFailure(seed.mediaId, "PLdiscovered")
    nZikRadio.startRadio(seed, isExplicit = true)

    every { mockPlayer.playWhenReady } returns true
    stubRadioFetch(seed.mediaId, "PLdiscovered", listOf("second"))
    nZikRadio.retrySeedContinuation()

    coVerify(exactly = 1) { Innertube.nextPage(videoId = seed.mediaId) }
    coVerify(exactly = 2) { Innertube.nextPage(videoId = seed.mediaId, playlistId = "PLdiscovered") }
    assertEquals(listOf("seed", "second"), queue.map(MediaItem::mediaId))
}

internal fun NZikRadioTest.fillsGeneratedRadioWithinCapacityAndResumesItsCursorWhenSpaceReturns() {
    setupState(autoFillEnabled = true, discoverEnabled = false)
    setupFetchHarness()
    val seed = mediaItem("seed")
    val queue = mutableListOf(seed)
    stubQueue(queue)
    var index = 0
    every { mockPlayer.currentMediaItem } answers { queue[index] }
    every { mockPlayer.currentMediaItemIndex } answers { index }
    every { mockPlayer.playWhenReady } returns true
    val ids = (1..60).map { "track$it" }
    stubRadioFetch(seed.mediaId, "RDgenerated", ids, continuation = "next")
    stubRadioContinuation("next", "continued")

    every { sharedPreferences.getString(maxSongsInQueueKey, null) } returns "50"
    nZikRadio.startRadio(seed)
    assertEquals("seed", queue.first().mediaId)
    assertEquals(50, queue.size)
    index = queue.lastIndex
    nZikRadio.autoFillQueue()
    coVerify(exactly = 0) { Innertube.nextPageContinuation("next") }

    val firstRemoved = queue.removeAt(1)
    index = queue.lastIndex
    val retained = queue.toList()
    every { mockPlayer.playWhenReady } returns false
    nZikRadio.retryWhenQueueHasSpace()
    coVerify(exactly = 0) { Innertube.nextPageContinuation("next") }

    every { mockPlayer.playWhenReady } returns true
    nZikRadio.retryWhenQueueHasSpace()
    coVerify(exactly = 0) { Innertube.nextPageContinuation("next") }
    assertEquals(retained, queue.take(retained.size))
    assertEquals(50, queue.size)
    val delivered = queue.drop(1).mapTo(mutableSetOf(), MediaItem::mediaId)
    assertTrue(delivered.add(firstRemoved.mediaId))
    assertEquals(50, delivered.size)

    index = queue.lastIndex
    nZikRadio.autoFillQueue()
    queue.subList(1, 11).clear()
    index = queue.lastIndex
    nZikRadio.retryWhenQueueHasSpace()
    assertEquals(50, queue.size)
    assertTrue(queue.takeLast(10).all { delivered.add(it.mediaId) })
    assertEquals(ids.toSet(), delivered)
    coVerify(exactly = 0) { Innertube.nextPageContinuation("next") }

    index = queue.lastIndex
    nZikRadio.autoFillQueue()
    queue.removeAt(1)
    index = queue.lastIndex
    nZikRadio.retryWhenQueueHasSpace()
    coVerify(exactly = 1) { Innertube.nextPageContinuation("next") }
    assertEquals("continued", queue.last().mediaId)

    queue.subList(1, queue.size).clear()
    index = 0
    every { sharedPreferences.getString(maxSongsInQueueKey, null) } returns "Unlimited"
    nZikRadio.startRadio(seed)
    assertEquals("seed", queue.first().mediaId)
    assertEquals(ids.toSet(), queue.drop(1).map(MediaItem::mediaId).toSet())
    assertEquals(61, queue.size)
}

internal fun NZikRadioTest.recoversAfterRadioCycle() {
    setupState(autoFillEnabled = true, discoverEnabled = false)
    setupFetchHarness()
    val seed = mediaItem("seed")
    val queue = mutableListOf(seed)
    stubQueue(queue)
    every { mockPlayer.currentMediaItem } returns seed
    every { mockPlayer.currentMediaItemIndex } returns 0
    every { mockPlayer.playWhenReady } returns true
    every { mockPlayer.isPlaying } returns true
    stubFiniteSeed(seed.mediaId, "PLfinite", "cycle")
    stubRadioContinuation("cycle", "incomplete", continuation = "cycle")
    nZikRadio.startRadio(seed)
    coVerify(exactly = 1) { Innertube.nextPage(videoId = seed.mediaId) }
    assertEquals(listOf(seed), queue)

    stubRadioFetch(seed.mediaId, "RDfresh", listOf("fresh"))
    nZikRadio.onPlaybackStarted()
    coVerify(exactly = 1) { Innertube.nextPageContinuation("cycle") }
    assertEquals(listOf("seed", "fresh"), queue.map(MediaItem::mediaId))
}

internal fun NZikRadioTest.retriesFiniteSeedContinuationOnRestart() {
    setupState(autoFillEnabled = false, discoverEnabled = false)
    setupFetchHarness()
    val seed = mediaItem("seed")
    val queue = mutableListOf(seed)
    stubQueue(queue)
    every { mockPlayer.currentMediaItem } returns seed
    every { mockPlayer.currentMediaItemIndex } returns 0
    every { mockPlayer.playWhenReady } returns true
    stubRadioFetch(seed.mediaId, "PLfinite", listOf("first"), continuation = "pending")
    coEvery { Innertube.nextPageContinuation("pending") } returns null

    nZikRadio.startRadio(seed, isExplicit = true)
    nZikRadio.retrySeedContinuation()
    coVerify(exactly = 2) { Innertube.nextPageContinuation("pending") }
    assertFalse(nZikRadio.isLoading)
    assertEquals(listOf("seed"), queue.map { it.mediaId })
    verify(exactly = 1) { Toaster.e(R.string.radio_queue_incomplete) }

    nZikRadio.stopRadio(showToast = true)
    stubRadioContinuation("pending", "second")
    nZikRadio.startRadio(seed, isExplicit = true)

    coVerify(exactly = 1) { Innertube.nextPage(videoId = seed.mediaId) }
    coVerify(exactly = 3) { Innertube.nextPageContinuation("pending") }
    assertEquals(listOf("seed", "first", "second"), queue.map { it.mediaId })
}

internal fun NZikRadioTest.startsWithTenTracks() {
    setupState(autoFillEnabled = true, discoverEnabled = false)
    setupFetchHarness()
    val queue = (0..11).map { mediaItem("track$it") }.toMutableList()
    stubQueue(queue)
    var index = 0
    every { mockPlayer.currentMediaItemIndex } answers { index }
    every { mockPlayer.currentMediaItem } answers { queue[index] }
    val gate = CompletableDeferred<Unit>()
    stubRadioFetch("track1", "PL_threshold", listOf("r1", "r2"), gate)
    nZikRadio.autoFillQueue()
    coVerify(exactly = 0) { Innertube.nextPage(videoId = "track0") }
    index = 1
    nZikRadio.autoFillQueue()
    index = 2
    nZikRadio.autoFillQueue()
    gate.complete(Unit)
    assertEquals(setOf("r1", "r2"), queue.drop(12).map { it.mediaId }.toSet())
    index = 3
    nZikRadio.autoFillQueue()
    index = 11
    nZikRadio.autoFillQueue()
    coVerify(exactly = 1) { Innertube.nextPage(videoId = any()) }
}

internal fun NZikRadioTest.skipsRepeat() {
    setupState(autoFillEnabled = true, discoverEnabled = false)
    setupFetchHarness()
    val queue = mutableListOf(mediaItem("A"), mediaItem("B"))
    stubQueue(queue)
    every { mockPlayer.currentMediaItemIndex } returns 1
    every { mockPlayer.currentMediaItem } returns queue[1]
    every { mockPlayer.repeatMode } returns Player.REPEAT_MODE_ONE

    nZikRadio.autoFillQueue()

    coVerify(exactly = 0) { Innertube.nextPage(videoId = any()) }
    assertEquals(listOf("A", "B"), queue.map { it.mediaId })
}

internal fun NZikRadioTest.appendsAtShuffleTail() {
    setupState(autoFillEnabled = true, discoverEnabled = false)
    setupFetchHarness()
    val queue = mutableListOf(mediaItem("A"), mediaItem("B"), mediaItem("C"))
    stubQueue(queue)
    every { mockPlayer.currentMediaItemIndex } returns 1
    every { mockPlayer.currentMediaItem } returns queue[1]
    every { mockPlayer.shuffleModeEnabled } returns true
    val timeline = mockk<Timeline>()
    every { mockPlayer.currentTimeline } returns timeline
    every { timeline.getFirstWindowIndex(true) } returns 2
    every { timeline.getNextWindowIndex(2, Player.REPEAT_MODE_OFF, true) } returns 0
    every { timeline.getNextWindowIndex(0, Player.REPEAT_MODE_OFF, true) } returns 1
    every { timeline.getNextWindowIndex(1, Player.REPEAT_MODE_OFF, true) } answers { if (queue.size > 3) 3 else -1 }
    every { timeline.getNextWindowIndex(3, Player.REPEAT_MODE_OFF, true) } returns 4
    every { timeline.getNextWindowIndex(4, Player.REPEAT_MODE_OFF, true) } returns -1
    stubRadioFetch("B", "PL_shuffle", listOf("r1", "r2"))

    nZikRadio.autoFillQueue()
    nZikRadio.autoFillQueue()

    coVerify(exactly = 1) { Innertube.nextPage(videoId = "B") }
    assertEquals(listOf("A", "B", "C"), queue.take(3).map { it.mediaId })
    assertEquals(setOf("r1", "r2"), queue.drop(3).map { it.mediaId }.toSet())
    assertArrayEquals(intArrayOf(2, 0, 1, 3, 4), shuffleOrder)
}

internal fun NZikRadioTest.noDuplicateDuringExtension() {
    setupState(autoFillEnabled = true, discoverEnabled = false)
    setupFetchHarness()
    val queue = mutableListOf(mediaItem("A"), mediaItem("B"))
    stubQueue(queue)
    every { mockPlayer.currentMediaItemIndex } returns 1
    every { mockPlayer.currentMediaItem } returns queue[1]
    val gate = CompletableDeferred<Unit>()
    stubRadioFetch("B", "PL_late", listOf("r1", "r2"), gate)

    nZikRadio.autoFillQueue()
    assertTrue(nZikRadio.isLoading)
    nZikRadio.autoFillQueue()
    queue.add(mediaItem("C"))
    gate.complete(Unit)

    coVerify(exactly = 1) { Innertube.nextPage(videoId = "B") }
    assertEquals(listOf("A", "B", "C"), queue.map { it.mediaId })
    assertFalse(nZikRadio.isLoading)
}

/** After an empty explicit start, AutoFill can retry silently when the queue reaches its tail. */

internal fun NZikRadioTest.retriesAfterEmptyFetch() {
    setupState(autoFillEnabled = true, discoverEnabled = false)
    setupFetchHarness()
    val queue = mutableListOf(mediaItem("A"))
    stubQueue(queue)
    every { mockPlayer.currentMediaItem } returns mediaItem("A")
    every { mockPlayer.currentMediaItemIndex } returns 0
    stubEmptyFetch("A")

    nZikRadio.startRadio(mediaItem("A"), isExplicit = true)

    assertTrue(nZikRadio.isRadioActive, "the radio stays ON after an empty fetch")
    assertEquals(listOf("A"), queue.map { it.mediaId }, "nothing is injected after the empty fetch")

    // The next track transition retries the fetch, which now succeeds
    stubRadioFetch("A", "PL_880_g", listOf("r1", "r2"))
    nZikRadio.autoFillQueue()

    assertTrue(nZikRadio.isRadioActive)
    assertEquals(3, queue.size)
    assertEquals(setOf("A", "r1", "r2"), queue.map { it.mediaId }.toSet(), "the retry must fill the queue")
    // Exactly one error toast (the explicit start), the successful auto-fill stays silent
    verify(exactly = 1) { Toaster.e(R.string.radio_fetch_empty_queue_preserved_message) }
}

/** Implicit empty-fetch silence ("Silent fetch (No toast)"): an `autoFillQueue()` whose fetch comes back empty must NOT show `state_radio_fetch_error`, deleting the `if (isExplicit)` gate in `traceEmptyRadioFetch` makes this test red. */

internal fun NZikRadioTest.silentEmptyFetch() {
    setupState(autoFillEnabled = true, discoverEnabled = false)
    setupFetchHarness()
    val queue = mutableListOf(mediaItem("A"))
    stubQueue(queue)
    every { mockPlayer.currentMediaItem } returns mediaItem("A")
    every { mockPlayer.currentMediaItemIndex } returns 0
    stubRadioFetch("A", "PL_880_i", listOf("r1", "r2"))

    // Start the radio (successful fetch -> radio ON, queue filled)
    nZikRadio.startRadio(mediaItem("A"), isExplicit = true)
    assertTrue(nZikRadio.isRadioActive)

    // The next track transition: the fetch comes back empty, the auto-fill must stay silent
    stubEmptyFetch("A")
    nZikRadio.autoFillQueue()

    assertTrue(nZikRadio.isRadioActive, "the radio stays ON after a silent empty auto-fill")
    assertFalse(nZikRadio.isLoading, "isLoading must be released after the empty auto-fill")
    assertEquals(setOf("A", "r1", "r2"), queue.map { it.mediaId }.toSet(), "the queue must stay intact")
    verify(exactly = 0) { Toaster.e(R.string.radio_fetch_empty_queue_preserved_message) }
}

/** RETRY, empty again: when the second `autoFillQueue()` retry comes back empty again, the queue stays intact, the radio stays ON, `isLoading` is released (so the following transition can retry again), and the error toast fired exactly once in total, only for the explicit start, never for the implicit retry. */

internal fun NZikRadioTest.silentEmptyRetry() {
    setupState(autoFillEnabled = true, discoverEnabled = false)
    setupFetchHarness()
    val queue = mutableListOf(mediaItem("A"))
    stubQueue(queue)
    every { mockPlayer.currentMediaItem } returns mediaItem("A")
    every { mockPlayer.currentMediaItemIndex } returns 0
    stubEmptyFetch("A")

    nZikRadio.startRadio(mediaItem("A"), isExplicit = true)

    assertTrue(nZikRadio.isRadioActive, "the radio stays ON after the empty start fetch")
    assertEquals(listOf("A"), queue.map { it.mediaId })

    // The next transition retries, and the fetch comes back empty again
    nZikRadio.autoFillQueue()

    assertTrue(nZikRadio.isRadioActive, "the radio stays ON across empty retries")
    assertFalse(nZikRadio.isLoading, "isLoading must be released, or the following transitions stop retrying")
    assertEquals(listOf("A"), queue.map { it.mediaId }, "the queue must stay intact after the empty retry")
    // Exactly one error toast in total (the explicit start), the implicit retry is silent
    verify(exactly = 1) { Toaster.e(R.string.radio_fetch_empty_queue_preserved_message) }
}
