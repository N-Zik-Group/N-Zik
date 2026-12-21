package app.n_zik.android.playback.utils

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import io.mockk.coVerify
import io.mockk.every
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import app.n_zik.android.R
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.playback.utils.NZikRadioResponseFixtures.stubEmptyFetch
import app.n_zik.android.playback.utils.NZikRadioResponseFixtures.stubRadioFetch
import app.n_zik.android.data.settings.maxSongsInQueueKey
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.playback.nextPage

@OptIn(ExperimentalCoroutinesApi::class)
class NZikRadioTest {
    private val fixture = NZikRadioTestFixture()
    internal val sharedPreferences get() = fixture.sharedPreferences
    internal val mockPlayer get() = fixture.mockPlayer
    internal val nZikRadio get() = fixture.nZikRadio
    internal val shuffleOrder get() = fixture.shuffleOrder

    @BeforeEach
    fun setup() = fixture.setup()

    @AfterEach
    fun teardown() = fixture.teardown()

    internal fun setupState(autoFillEnabled: Boolean, discoverEnabled: Boolean) =
        fixture.setupState(autoFillEnabled, discoverEnabled)

    internal fun createMediaItem() = fixture.createMediaItem()

    internal fun mediaItem(id: String) = MediaItem.Builder().setMediaId(id).build()

    @Test
    fun `playback fills a single track without a skip and preserves collection order`() {
        setupState(autoFillEnabled = true, discoverEnabled = false)
        setupFetchHarness()
        val seed = mediaItem("seed")
        val queue = mutableListOf(seed)
        stubQueue(queue)
        every { mockPlayer.currentMediaItem } returns seed
        every { mockPlayer.currentMediaItemIndex } returns 0
        every { mockPlayer.playWhenReady } returns true
        stubRadioFetch("seed", "RDseed", listOf("next"))
        nZikRadio.onPlaybackStarted()
        nZikRadio.onPlaybackStarted()
        assertEquals(listOf("seed", "next"), queue.map(MediaItem::mediaId))
        coVerify(exactly = 1) { Innertube.nextPage(videoId = "seed") }

        nZikRadio.stopRadio()
        queue[1] = mediaItem("instrumental")
        nZikRadio.onPlaybackStarted()
        assertEquals(listOf("seed", "instrumental", "next"), queue.map(MediaItem::mediaId))
    }

    @Test
    fun `generated up next follows two exact tokens when the first pages only contain the seed`() =
        continuesGeneratedRadioPastSeedOnlyPages()
    @Test
    fun `seed only generated radio stops automatically after four filtered continuation pages`() =
        stopsAutomaticSeedLookaheadAfterFourFilteredContinuations()

    @Test
    fun `the first failed next request waits for playback and retries only once`() =
        retriesFirstRequestOnlyOnce()

    @Test
    fun `a failed discovered playlist request retries the exact playlist`() =
        retriesTheDiscoveredPlaylistRequest()

    @Test
    fun `a cycle stops once and a later playback request can start a fresh radio`() = recoversAfterRadioCycle()

    @Test
    fun `generated radio drains its buffered tracks before fetching another page`() =
        fillsGeneratedRadioWithinCapacityAndResumesItsCursorWhenSpaceReturns()

    @Test
    fun `finite up next preserves the selected song and applies its queue limit after loading`() {
        setupState(autoFillEnabled = false, discoverEnabled = false)
        setupFetchHarness()
        val selected = mediaItem("selected")
        val queue = mutableListOf(selected)
        stubQueue(queue)
        every { mockPlayer.currentMediaItem } returns selected
        every { mockPlayer.currentMediaItemIndex } returns 0

        val ids = (1..60).map { "track$it" }
        stubRadioFetch(selected.mediaId, "PLfinite", ids)
        every { sharedPreferences.getString(maxSongsInQueueKey, null) } returns "50"
        nZikRadio.startRadio(selected)
        assertEquals(listOf(selected.mediaId) + ids.take(49), queue.map(MediaItem::mediaId))

        every { sharedPreferences.getString(maxSongsInQueueKey, null) } returns "Unlimited"
        queue.subList(1, queue.size).clear()
        nZikRadio.startRadio(selected)
        assertEquals(listOf(selected.mediaId) + ids, queue.map(MediaItem::mediaId))
    }

    @Test
    fun `finite up next waits for resumed playback before retrying a seed only queue`() =
        retriesFiniteSeedContinuationOnPlayback()

    @Test
    fun `finite up next retries once automatically then resumes its cursor on explicit restart`() =
        retriesFiniteSeedContinuationOnRestart()

    @Test
    fun `a pending tapped seed cannot replace a newer playback occurrence`() =
        rejectsStaleSeedOccurrence()

    @Test
    fun `terminal seed and recommendation reads both release loading for a radio retry`() =
        permitsRetryAfterTerminalReads()

    @Test
    fun `a room marked seed cannot replace the protected queue`() =
        protectsRoomQueue()

    @Test
    fun `protected recommendations use committed overrides without changing the order of allowed tracks`() =
        preservesAllowedRecommendationOrder()

    @Test
    fun `enabling protection during the fetch leaves the queue in place when every recommendation is blocked`() =
        vetoesQueueWriteAfterPolicyChange()

    @Test
    fun `starting radio from the paused current track resumes that track`() {
        setupState(autoFillEnabled = false, discoverEnabled = false)
        setupFetchHarness()
        val seed = mediaItem("A")
        stubQueue(mutableListOf(seed))
        stubRadioFetch("A", "PL_resume", listOf("R"))
        every { mockPlayer.currentMediaItem } returns seed
        every { mockPlayer.playbackState } returns Player.STATE_READY
        every { mockPlayer.playWhenReady } returns false
        every { mockPlayer.isCommandAvailable(Player.COMMAND_PLAY_PAUSE) } returns true

        nZikRadio.startRadio(seed, isExplicit = true)

        verify(exactly = 1) { mockPlayer.play() }
    }

    // 1: ON, ON, ON -> Radio started (Discoveries only)
    @Test
    fun `case 1 - startRadio with Radio ON, AutoFill ON, Discover ON`() = startWithAutoFillAndDiscovery()

    // 2: ON, ON, OFF -> Radio started (Includes known songs)
    @Test
    fun `case 2 - startRadio with Radio ON, AutoFill ON, Discover OFF`() = startWithAutoFillAndClassic()

    // 3: ON, OFF, ON -> Radio started (Discoveries only)
    @Test
    fun `case 3 - startRadio with Radio ON, AutoFill OFF, Discover ON`() = startWithDiscoveryWithoutAutoFill()

    // 4: ON, OFF, OFF -> Radio started (Includes known songs)
    @Test
    fun `case 4 - startRadio with Radio ON, AutoFill OFF, Discover OFF`() = startClassicWithoutAutoFill()

    @Test
    fun `radio ON stops on the first tap from another song menu`() {
        setupState(autoFillEnabled = true, discoverEnabled = false)
        setupFetchHarness()
        val queue = mutableListOf(mediaItem("A"))
        stubQueue(queue)
        every { mockPlayer.currentMediaItem } returns mediaItem("A")
        every { mockPlayer.currentMediaItemIndex } returns 0
        stubRadioFetch("A", "PL_880_a", listOf("r1", "r2"))

        // Start the radio on the current song (successful fetch -> queue gains the radio songs)
        nZikRadio.startRadio(mediaItem("A"), isExplicit = true)
        assertTrue(nZikRadio.isRadioActive)

        // The "Stop radio" entry of another song's menu: the FIRST tap must stop it
        nZikRadio.startRadio(mediaItem("B"), isExplicit = true)

        assertFalse(nZikRadio.isRadioActive, "the radio must stop on the very first tap")
        verify { Toaster.i(R.string.radio_stopped_message) }
        // No forcePlay for the tapped song...
        verify(exactly = 0) { mockPlayer.setMediaItem(any<MediaItem>(), any<Boolean>()) }
        coVerify(exactly = 1) { Innertube.nextPage(videoId = "A") }
        coVerify(exactly = 1) { Innertube.nextPage(videoId = "A", playlistId = "PL_880_a") }
        coVerify(exactly = 0) { Innertube.nextPage(videoId = "B") }
        coVerify(exactly = 0) { Innertube.nextPage(videoId = "B", playlistId = any()) }
        // The queue is untouched by the stop
        assertEquals(3, queue.size)
    }

    @Test
    fun `radio ON stops on the first tap when currentMediaItem is null`() {
        setupState(autoFillEnabled = true, discoverEnabled = false)
        setupFetchHarness()
        val queue = mutableListOf<MediaItem>()
        stubQueue(queue)
        every { mockPlayer.currentMediaItem } returns null
        every { mockPlayer.currentMediaItemIndex } returns 0
        modelForcePlayReplacesQueue(queue)
        stubRadioFetch("A", "PL_880_b", listOf("r1", "r2"))

        // Start: currentMediaItem is null -> forcePlay(A) replaces the (empty) queue
        nZikRadio.startRadio(mediaItem("A"), isExplicit = true)
        assertTrue(nZikRadio.isRadioActive)
        assertEquals(3, queue.size) // [A, r?, r?]

        // "Stop radio" from another song's menu - first tap stops
        nZikRadio.startRadio(mediaItem("B"), isExplicit = true)

        assertFalse(nZikRadio.isRadioActive, "the radio must stop on the first tap even when currentMediaItem is null")
        verify { Toaster.i(R.string.radio_stopped_message) }
        // forcePlay happened exactly once (the initial start) - the stop tap did not (re)play
        verify(exactly = 1) { mockPlayer.setMediaItem(any<MediaItem>(), any<Boolean>()) }
        coVerify(exactly = 1) { Innertube.nextPage(videoId = "A") }
        coVerify(exactly = 1) { Innertube.nextPage(videoId = "A", playlistId = "PL_880_b") }
    }

    /** Canonical stop flow (AC "chanson courante ou non"): "Stop radio" from the CURRENT song's own entry point must stop the radio on the first tap. */
    @Test
    fun `radio ON stops on the first tap when the tapped song is the current song`() {
        setupState(autoFillEnabled = true, discoverEnabled = false)
        setupFetchHarness()
        val queue = mutableListOf(mediaItem("A"))
        stubQueue(queue)
        every { mockPlayer.currentMediaItem } returns mediaItem("A")
        every { mockPlayer.currentMediaItemIndex } returns 0
        stubRadioFetch("A", "PL_880_c", listOf("r1", "r2"))

        nZikRadio.startRadio(mediaItem("A"), isExplicit = true)
        assertTrue(nZikRadio.isRadioActive)

        // "Stop radio" from the current song's own entry point - first tap stops
        nZikRadio.startRadio(mediaItem("A"), isExplicit = true)

        assertFalse(nZikRadio.isRadioActive, "tapping the current song while the radio is active must stop it")
        verify { Toaster.i(R.string.radio_stopped_message) }
        verify(exactly = 0) { mockPlayer.setMediaItem(any<MediaItem>(), any<Boolean>()) }
        coVerify(exactly = 1) { Innertube.nextPage(videoId = "A") }
    }

    @Test
    fun `start from the middle of a queue keeps only the current song plus the radio songs`() {
        setupState(autoFillEnabled = true, discoverEnabled = false)
        setupFetchHarness()
        val queue = mutableListOf(mediaItem("A"), mediaItem("B"), mediaItem("C"), mediaItem("D"))
        stubQueue(queue)
        every { mockPlayer.currentMediaItem } returns mediaItem("B")
        every { mockPlayer.currentMediaItemIndex } returns 1
        stubRadioFetch("B", "PL_880_d", listOf("r1", "r2"))

        // Explicit start on the CURRENT song (no forcePlay -> the replace branch is exercised)
        nZikRadio.startRadio(mediaItem("B"), isExplicit = true)

        assertTrue(nZikRadio.isRadioActive)
        assertEquals(3, queue.size)
        assertEquals("B", queue[0].mediaId, "the current song must stay at the front")
        assertEquals(setOf("B", "r1", "r2"), queue.map { it.mediaId }.toSet(), "only the current song + the radio songs survive")
    }

    @Test
    fun `empty fetch on explicit start keeps the queue intact, radio ON and shows the error toast`() = keepsTappedQueueAfterEmptySeed()

    @Test
    fun `list emptied by the dislike filter keeps the queue intact, nothing injected, same trace as an empty fetch`() = keepsTappedQueueAfterDislikeFiltering()

    @Test
    fun `autoFillQueue starts with ten tracks left and waits for the new batch on later skips`() = startsWithTenTracks()

    @Test
    fun `autoFillQueue skips the queue when repeat is enabled`() = skipsRepeat()

    @Test
    fun `autoFillQueue appends after the final shuffled track and waits for the new tail`() = appendsAtShuffleTail()

    @Test
    fun `autoFillQueue does not duplicate a fetch or append after the queue is extended during the fetch`() =
        noDuplicateDuringExtension()

    @Test
    fun `after an empty fetch the next autoFillQueue with a successful fetch fills the queue`() = retriesAfterEmptyFetch()

    @Test
    fun `autoFillQueue with an empty fetch is silent (no toast, queue intact, radio ON)`() = silentEmptyFetch()

    @Test
    fun `after an empty fetch an empty autoFillQueue retry keeps the queue intact and stays silent`() =
        silentEmptyRetry()

    @Test
    fun `seed success with a null playlist fetch keeps the queue intact, radio ON and shows the error toast`() = keepsTappedQueueAfterMissingPlaylist()

    /** A song in a playlist or in favorites is enough for Discover to exclude it. */
    @Test
    fun `list emptied by the discover filter keeps the queue intact, nothing injected, same trace as an empty fetch`() = keepsTappedQueueAfterDiscoverFiltering()

    @Test
    fun `successful explicit start on a non-current song replaces the queue then appends the radio songs`() = replacesQueueAndAppendsRecommendations()

    @Test
    fun `implicit start with an empty fetch is fully silent and leaves the radio OFF`() {
        setupState(autoFillEnabled = true, discoverEnabled = false)
        setupFetchHarness()
        val queue = mutableListOf(mediaItem("A"))
        stubQueue(queue)
        every { mockPlayer.currentMediaItem } returns mediaItem("A")
        every { mockPlayer.currentMediaItemIndex } returns 0
        modelForcePlayReplacesQueue(queue)
        stubEmptyFetch("Z")

        nZikRadio.startRadio(mediaItem("Z"), isExplicit = false)

        assertFalse(nZikRadio.isRadioActive, "an implicit start never activates the radio (it stops it first)")
        assertFalse(nZikRadio.isLoading, "isLoading must be released after an implicit empty fetch")
        assertEquals(listOf("Z"), queue.map { it.mediaId }, "the queue must stay exactly [tapped song]")
        verify(exactly = 0) { Toaster.i(R.string.radio_classic_started_message) }
        verify(exactly = 0) { Toaster.i(R.string.radio_discover_started_message) }
        verify(exactly = 0) { Toaster.e(R.string.radio_fetch_empty_queue_preserved_message) }
    }

    @Test
    fun `a fetch canceled by stopRadio is dropped at the liveness guard (no stale trace, toast or injection)`() =
        dropsCancelledFetch()
}
