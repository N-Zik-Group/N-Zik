@file:OptIn(ExperimentalCoroutinesApi::class)

package app.n_zik.android.playback.utils

import androidx.media3.common.Player
import androidx.media3.common.Timeline
import io.mockk.coVerify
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
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.playback.utils.NZikRadioResponseFixtures.stubEmptyFetch
import app.n_zik.android.playback.utils.NZikRadioResponseFixtures.stubRadioFetch
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.nextPage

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
