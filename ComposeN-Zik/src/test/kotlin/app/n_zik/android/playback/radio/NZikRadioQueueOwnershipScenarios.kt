package app.n_zik.android.playback.radio

import android.os.Bundle
import androidx.core.os.bundleOf
import androidx.media3.common.MediaItem
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.core.media.EXPLICIT_BUNDLE_TAG
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.data.metadata.renamedSongTitle
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.models.Song
import app.n_zik.android.playback.radio.NZikRadioResponseFixtures.stubRadioFetch
import app.n_zik.android.playback.utils.Shuffler
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.playback.nextPage

@OptIn(ExperimentalCoroutinesApi::class)
internal fun NZikRadioTest.rejectsStaleSeedOccurrence() {
    setupFetchHarness()
    val previous = mediaItem("previous")
    val next = mediaItem("next")
    val seed = mediaItem("tapped")
    val queue = mutableListOf(previous, next)
    stubQueue(queue)
    modelForcePlayReplacesQueue(queue)
    var currentIndex = 0
    every { mockPlayer.currentMediaItemIndex } answers { currentIndex }
    every { mockPlayer.currentMediaItem } answers { queue[currentIndex] }
    every { sharedPreferences.getBoolean(parentalControlEnabledKey, false) } returns true
    val markers = CompletableDeferred<List<Song>>()
    val songs = Database.songTable
    coEvery { songs.findByIdsDirect(listOf(seed.mediaId)) } coAnswers { markers.await() }

    nZikRadio.startRadio(seed, isExplicit = true)
    assertTrue(nZikRadio.isLoading)
    currentIndex = 1
    markers.complete(emptyList())

    assertSame(next, mockPlayer.currentMediaItem)
    assertEquals(listOf(previous, next), queue)
    assertFalse(nZikRadio.isLoading)
    assertFalse(nZikRadio.isRadioActive)
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun NZikRadioTest.permitsRetryAfterTerminalReads() {
    setupFetchHarness()
    setupState(autoFillEnabled = false, discoverEnabled = false)
    val seed = mediaItem("seed")
    val queue = mutableListOf(seed)
    stubQueue(queue)
    every { mockPlayer.currentMediaItem } returns seed
    every { sharedPreferences.getBoolean(parentalControlEnabledKey, false) } returns true
    stubRadioFetch("seed", "PL_retry", listOf("allowed"))
    var failId: String? = seed.mediaId
    val songs = Database.songTable
    coEvery { songs.findByIdsDirect(any()) } answers {
        if (firstArg<List<String>>() == listOf(failId)) error("Room unavailable")
        emptyList()
    }

    nZikRadio.startRadio(seed, append = true)
    assertFalse(nZikRadio.isLoading)
    assertEquals(listOf(seed), queue)
    coVerify(exactly = 0) { Innertube.nextPage(videoId = seed.mediaId) }

    failId = "allowed"
    nZikRadio.startRadio(seed, append = true)
    assertFalse(nZikRadio.isLoading)
    assertEquals(listOf(seed), queue)

    failId = null
    nZikRadio.startRadio(seed, append = true)
    assertFalse(nZikRadio.isLoading)
    assertEquals(listOf("seed", "allowed"), queue.map(MediaItem::mediaId))
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun NZikRadioTest.protectsRoomQueue() {
    setupFetchHarness()
    val previous = mediaItem("previous")
    val item = mediaItem("provider-clean")
    val queue = mutableListOf(previous)
    modelForcePlayReplacesQueue(queue)
    every { mockPlayer.currentMediaItem } returns previous
    every { sharedPreferences.getBoolean(parentalControlEnabledKey, false) } returns true
    val songs = mockk<SongTable>(relaxed = true)
    every { Database.songTable } returns songs
    coEvery { songs.findByIdsDirect(listOf(item.mediaId)) } returns listOf(
        Song.makePlaceholder(item.mediaId).copy(title = "modified:e:Manually marked"),
    )

    nZikRadio.startRadio(item, isExplicit = true)

    assertEquals(listOf(previous), queue)
    assertFalse(nZikRadio.isRadioActive)
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun NZikRadioTest.preservesAllowedRecommendationOrder() {
    setupFetchHarness()
    setupState(autoFillEnabled = true, discoverEnabled = false)
    val seed = mediaItem("seed")
    val queue = mutableListOf(seed)
    stubQueue(queue)
    every { mockPlayer.currentMediaItem } returns seed
    every { sharedPreferences.getBoolean(parentalControlEnabledKey, false) } returns true
    mockkObject(Shuffler)
    every { Shuffler.shuffle(any<List<MediaItem>>()) } answers { firstArg<List<MediaItem>>().reversed() }
    every { bundleOf(*anyVararg<Pair<String, Any?>>()) } answers {
        val marked = firstArg<Array<Pair<String, Any?>>>().any { (key, value) ->
            key == EXPLICIT_BUNDLE_TAG && value == true
        }
        mockk<Bundle>(relaxed = true) {
            every { getBoolean(EXPLICIT_BUNDLE_TAG) } returns marked
        }
    }
    val candidates = listOf("first", "absent", "placeholder", "known", "legacy", "cleared", "manual", "last")
    stubRadioFetch("seed", "RDAMVMseed", candidates, explicitIds = setOf("absent", "placeholder", "legacy", "cleared"))
    val songs = mockk<SongTable>(relaxed = true)
    every { Database.songTable } returns songs
    coEvery { songs.findByIdsDirect(any()) } returns listOf(
        Song("placeholder", "", null, durationText = null, thumbnailUrl = null),
        Song("known", "e:Previously marked by the provider", null, durationText = null, thumbnailUrl = null),
        Song("legacy", "modified:explicit-clear:Legacy literal title", null, durationText = null, thumbnailUrl = null),
        Song(
            "cleared",
            renamedSongTitle("e:Original", "Cleared by the user", explicitChoice = false),
            null,
            durationText = null,
            thumbnailUrl = null,
        ),
        Song("manual", "modified:e:Marked by the user", null, durationText = null, thumbnailUrl = null),
    )

    nZikRadio.startRadio(seed, append = true)

    assertEquals(listOf("seed", "last", "cleared", "first"), queue.map(MediaItem::mediaId))
    assertFalse(nZikRadio.isLoading)
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun NZikRadioTest.vetoesQueueWriteAfterPolicyChange() {
    setupFetchHarness()
    setupState(autoFillEnabled = true, discoverEnabled = false)
    val seed = mediaItem("seed")
    val queue = mutableListOf(seed, mediaItem("existing"))
    stubQueue(queue)
    every { mockPlayer.currentMediaItem } returns seed
    var parentalControl = false
    every { sharedPreferences.getBoolean(parentalControlEnabledKey, false) } answers { parentalControl }
    val gate = CompletableDeferred<Unit>()
    stubRadioFetch("seed", "PL_protected", listOf("blocked"), gate = gate)
    val songs = mockk<SongTable>(relaxed = true)
    every { Database.songTable } returns songs
    coEvery { songs.findByIdsDirect(any()) } returns listOf(
        Song("blocked", "e:Blocked", null, durationText = null, thumbnailUrl = null),
    )

    nZikRadio.startRadio(seed)
    parentalControl = true
    gate.complete(Unit)

    assertEquals(listOf("seed", "existing"), queue.map(MediaItem::mediaId))
    assertFalse(nZikRadio.isLoading)
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun NZikRadioTest.dropsCancelledFetch() {
    setupState(autoFillEnabled = true, discoverEnabled = false)
    setupFetchHarness()

    // Record the Timber output of the (stale) fetch job - the observable effect of
    // traceEmptyRadioFetch running without the guard.
    val logs = mutableListOf<String>()
    val recorder = object : Timber.Tree() {
        override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
            logs.add((tag ?: "") + " | " + message)
        }
    }
    Timber.plant(recorder)
    try {
        // Probe: the recorder must actually receive logs - fail loudly if the plumbing does
        // not, instead of passing silently (which would turn this into a fake pin).
        Timber.tag("NZikRadio").e("harness probe %s", "ok")
        assertTrue(logs.any { it.contains("harness probe ok") }, "the Timber recorder must capture the probe log")

        val queue = mutableListOf(mediaItem("A"), mediaItem("B"))
        stubQueue(queue)
        every { mockPlayer.currentMediaItem } returns mediaItem("A")
        every { mockPlayer.currentMediaItemIndex } returns 0

        // Gate the in-flight fetch: the seed call suspends until [gate] completes, and the
        // await is wrapped in NonCancellable so it survives stopRadio()'s cancel.

        // (`coAnswers` - the suspend variant - because MockK's plain `answers` is not a
        // suspend lambda.)
        val gate = CompletableDeferred<Unit>()
        coEvery { Innertube.nextPage(videoId = "A") } coAnswers {
            withContext(NonCancellable) { gate.await() }
            null
        }

        nZikRadio.startRadio(mediaItem("A"), isExplicit = true)
        // The fetch is in flight at the gate. Stopping the radio cancels the fetch job.
        nZikRadio.stopRadio(showToast = true)
        // Resume the stale job - it must be dropped at the liveness guard.
        gate.complete(Unit)

        verify { Toaster.i(R.string.radio_stopped_message) }
        verify(exactly = 0) { Toaster.e(R.string.radio_fetch_empty_queue_preserved_message) }
        verify(exactly = 0) { mockPlayer.addMediaItems(any<List<MediaItem>>()) }
        verify(exactly = 0) { mockPlayer.removeMediaItems(any<Int>(), any<Int>()) }
        verify(exactly = 0) { mockPlayer.moveMediaItem(any(), any()) }
        assertFalse(nZikRadio.isRadioActive, "the radio is OFF after the stop")
        assertFalse(nZikRadio.isLoading, "isLoading stays released - the stale job must not touch it")
        assertEquals(listOf("A", "B"), queue.map { it.mediaId }, "the queue must be untouched")
        assertFalse(
            logs.any { it.startsWith("NZikRadio |") && it.contains("Radio fetch is empty") },
            "without the liveness guard the stale canceled job reaches traceEmptyRadioFetch and logs the empty-fetch trace - no such log may exist"
        )
    } finally {
        Timber.uproot(recorder)
    }
}
