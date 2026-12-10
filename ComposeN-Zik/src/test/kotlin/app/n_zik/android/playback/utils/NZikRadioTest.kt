package app.n_zik.android.playback.utils

import android.net.Uri
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.R
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.SongPlaylistMapTable
import app.n_zik.android.core.database.SongTable
import androidx.core.os.bundleOf
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.verify
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.nextPage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import app.n_zik.android.playback.utils.NZikRadioResponseFixtures.stubEmptyFetch
import app.n_zik.android.playback.utils.NZikRadioResponseFixtures.stubRadioFetch
import app.n_zik.android.playback.utils.NZikRadioResponseFixtures.stubSeedOkButPlaylistNull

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

    private fun createMediaItem() = fixture.createMediaItem()

    internal fun mediaItem(id: String) = MediaItem.Builder().setMediaId(id).build()

    /**
     * Makes the relaxed [ExoPlayer] mock behave like a live queue backed by [queue].
     *
     * The media3 `Player` interface DOES declare `getMediaItems()`, but nothing in [NZikRadio]
     * reads it: `discoverFilter` uses the legacy extension `Player.mediaItems`, which is an
     * `AbstractList` over `mediaItemCount`/`getMediaItemAt`, and `injectIntoPlayer` reads
     * `mediaItemCount` directly — so stubbing exactly those two members (plus the mutating
     * `addMediaItems`/`removeMediaItems`/`moveMediaItem`) is what actually drives the queue in
     * both code paths and in the assertions below.
     */
    internal fun stubQueue(queue: MutableList<MediaItem>) {
        every { mockPlayer.mediaItemCount } answers { queue.size }
        every { mockPlayer.getMediaItemAt(any()) } answers { queue[firstArg<Int>()] }
        every { mockPlayer.addMediaItems(any<List<MediaItem>>()) } answers {
            queue.addAll(firstArg())
            Unit
        }
        every { mockPlayer.removeMediaItems(any<Int>(), any<Int>()) } answers {
            queue.subList(firstArg<Int>(), secondArg<Int>()).clear()
            Unit
        }
        every { mockPlayer.moveMediaItem(any<Int>(), any<Int>()) } answers {
            queue.add(secondArg<Int>(), queue.removeAt(firstArg<Int>()))
            Unit
        }
    }

    @Test
    fun `a pending tapped seed cannot replace a newer playback occurrence`() =
        rejectsStaleSeedOccurrence()

    @Test
    fun `terminal seed and recommendation reads both release loading for a radio retry`() =
        permitsRetryAfterTerminalReads()

    @Test
    fun `a room marked seed cannot replace the protected queue`() =
        protectsRoomQueue()

    /**
     * Deterministic fetch harness for the issue #880 tests:
     *
     * - [NZikRadio.fetchDispatcher] is swapped for an [UnconfinedTestDispatcher] (same seam
     *   pattern as `ShufflerTest`/`Shuffler.backgroundDispatcher`) so the fetch job runs to
     *   completion synchronously on the test thread — assertions right after `startRadio` /
     *   `autoFillQueue` are deterministic; no wall-clock polling, no `verify(timeout = ...)`.
     * - `Dispatchers.Main` (== `NzikDispatchers.UI`) is likewise an [UnconfinedTestDispatcher],
     *   because `fetchAndInject` hops to it for the queue read and the injection.
     * - `Innertube.nextPage` (top-level suspend extension in `NextPageKt`) is static-mocked;
     *   see [nextPageResult] for the double-wrap.
     * - [Database] is object-mocked: `asyncTransaction` is a no-op (its block — the
     *   `insertIgnore` writes — never runs) and `songTable` is a relaxed child mock whose
     *   dislike lookups come back empty, so the filters keep every fetched song.
     * - The real `SongItem.asMediaItem` (legacy, read-only) calls `Uri.parse` and
     *   `androidx.core.os.BundleKt.bundleOf`, which are unavailable on the JVM — both are
     *   static-mocked with relaxed stand-ins here and released by `unmockkAll()` in [teardown].
     */
    internal fun setupFetchHarness() {
        nZikRadio.fetchDispatcher = UnconfinedTestDispatcher()

        mockkStatic("app.n_zik.innertube.requests.NextPageKt")
        mockkObject(Database)
        every { Database.asyncTransaction(any(), any()) } just Runs
        coEvery { Database.awaitWriteBatch<Boolean>(any(), any()) } coAnswers {
            secondArg<suspend Database.() -> Boolean>()(Database)
        }
        every { Database.songTable } returns mockk<SongTable>(relaxed = true)
        // `asMediaItem` calls `Uri.parse(...)` and `bundleOf(...)` per song — the returned
        // mocks are only ever stored by the MediaItem/MediaMetadata builders.
        mockkStatic(Uri::class)
        every { Uri.parse(any()) } returns mockk(relaxed = true)
        mockkStatic("androidx.core.os.BundleKt")
        // the vararg signature of `bundleOf` requires the spread syntax
        every { bundleOf(*anyVararg<Pair<String, Any?>>()) } returns mockk(relaxed = true)
    }

    /**
     * Models production `forcePlay` = `setMediaItem(item, true)`, which replaces the WHOLE
     * queue with the tapped song. Faithful to the real Player semantics: the replace-branch of
     * `injectIntoPlayer` (`mediaItemCount > 1`) is therefore NOT exercised after a forcePlay —
     * only the "mid-queue" test (tapped == current, no forcePlay) exercises it.
     */
    internal fun modelForcePlayReplacesQueue(queue: MutableList<MediaItem>) {
        every { mockPlayer.setMediaItem(any<MediaItem>(), any<Boolean>()) } answers {
            queue.clear()
            queue.add(firstArg())
            Unit
        }
    }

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

    // --- MATRIX CASES ---

    // 1: ON, ON, ON -> Radio started (Discoveries only)
    @Test
    fun `case 1 - startRadio with Radio ON, AutoFill ON, Discover ON`() {
        setupState(autoFillEnabled = true, discoverEnabled = true)
        // Run the fetch through the deterministic harness (no real Innertube network job on the
        // IO pool) with a SUCCESSFUL fetch, so no stray empty-fetch error toast fires and the

        // case stays focused on the start toast it asserts.
        setupFetchHarness()
        stubRadioFetch("test_id", "PL_880_matrix", listOf("r1", "r2"))

        nZikRadio.startRadio(createMediaItem(), isExplicit = true)

        verify { Toaster.i(R.string.radio_discover_started_message) }
        assertTrue(nZikRadio.isRadioActive)
    }

    // 2: ON, ON, OFF -> Radio started (Includes known songs)
    @Test
    fun `case 2 - startRadio with Radio ON, AutoFill ON, Discover OFF`() {
        setupState(autoFillEnabled = true, discoverEnabled = false)
        setupFetchHarness()
        stubRadioFetch("test_id", "PL_880_matrix", listOf("r1", "r2"))

        nZikRadio.startRadio(createMediaItem(), isExplicit = true)

        verify { Toaster.i(R.string.radio_classic_started_message) }
    }

    // 3: ON, OFF, ON -> Radio started (Discoveries only)
    @Test
    fun `case 3 - startRadio with Radio ON, AutoFill OFF, Discover ON`() {
        setupState(autoFillEnabled = false, discoverEnabled = true)
        setupFetchHarness()
        stubRadioFetch("test_id", "PL_880_matrix", listOf("r1", "r2"))

        nZikRadio.startRadio(createMediaItem(), isExplicit = true)

        verify { Toaster.i(R.string.radio_discover_started_message) }
    }

    // 4: ON, OFF, OFF -> Radio started (Includes known songs)
    @Test
    fun `case 4 - startRadio with Radio ON, AutoFill OFF, Discover OFF`() {
        setupState(autoFillEnabled = false, discoverEnabled = false)
        setupFetchHarness()
        stubRadioFetch("test_id", "PL_880_matrix", listOf("r1", "r2"))

        nZikRadio.startRadio(createMediaItem(), isExplicit = true)

        verify { Toaster.i(R.string.radio_classic_started_message) }
    }

    // --- AUTO-CORRECTION AND ERROR CASES ---

    // --- ISSUE #880: reliable stop on the first tap + queue that really gets replaced ---

    /**
     * STOP_FROM_OTHER_SONG — regression for #880 scene 2: the "Stop radio" entry from ANOTHER
     * song's menu must stop the radio on the very first tap. The old mediaId equality check
     * re-started the radio on the tapped song instead (the first tap "did nothing").
     */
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
        // ...and no re-fetch: the initial start's seed + playlist calls exactly once, and NOT a
        // single fetch for the tapped song "B" (a re-fetch would only hit the strict static mock

        // on the IO thread and stay invisible without this assertion)
        coVerify(exactly = 1) { Innertube.nextPage(videoId = "A") }
        coVerify(exactly = 1) { Innertube.nextPage(videoId = "A", playlistId = "PL_880_a") }
        coVerify(exactly = 0) { Innertube.nextPage(videoId = "B") }
        coVerify(exactly = 0) { Innertube.nextPage(videoId = "B", playlistId = any()) }
        // The queue is untouched by the stop
        assertEquals(3, queue.size)
    }

    /** STOP_NO_CURRENT: an explicit stop tap while `currentMediaItem` is null must stop the radio on the first tap (the old check `currentMediaItem?.mediaId == mediaItem.mediaId` could never match a null current item, so the tap re-started the radio instead). */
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

        // "Stop radio" from another song's menu — first tap stops
        nZikRadio.startRadio(mediaItem("B"), isExplicit = true)

        assertFalse(nZikRadio.isRadioActive, "the radio must stop on the first tap even when currentMediaItem is null")
        verify { Toaster.i(R.string.radio_stopped_message) }
        // forcePlay happened exactly once (the initial start) — the stop tap did not (re)play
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

        // "Stop radio" from the current song's own entry point — first tap stops
        nZikRadio.startRadio(mediaItem("A"), isExplicit = true)

        assertFalse(nZikRadio.isRadioActive, "tapping the current song while the radio is active must stop it")
        verify { Toaster.i(R.string.radio_stopped_message) }
        verify(exactly = 0) { mockPlayer.setMediaItem(any<MediaItem>(), any<Boolean>()) }
        coVerify(exactly = 1) { Innertube.nextPage(videoId = "A") }
    }

    /** START_FROM_LIST (issue #880 scene 1): an explicit start on a song in the MIDDLE of a list queue must leave a queue of only [current] + the radio songs — the list songs before AND after the current one are gone (the old `removeMediaItems(curIndex + 1, endIndex)` left the songs BEFORE the current one, so they played before the radio). */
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

    /**
     * FETCH_FAILED (explicit start on a NON-CURRENT song): an empty Innertube fetch must leave
     * the queue intact, keep the radio ON, and show `state_radio_fetch_error`.
     *
     * Fidelity: `forcePlay` = `setMediaItem(item, true)` replaces the WHOLE queue in
     * production, so the "intact" queue here is exactly [tapped song] (count 1) — and the
     * replace-branch of `injectIntoPlayer` cannot run, so `moveMediaItem`/`removeMediaItems`
     * must be verified absent (that branch is only exercised by the "mid-queue" test).
     */
    @Test
    fun `empty fetch on explicit start keeps the queue intact, radio ON and shows the error toast`() {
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

    /** EMPTY_AFTER_FILTERS (explicit start on a NON-CURRENT song): a successful fetch whose list is emptied by the dislike filter must get the SAME treatment as an empty fetch — queue intact, nothing injected, radio ON, `state_radio_fetch_error` toast. */
    @Test
    fun `list emptied by the dislike filter keeps the queue intact, nothing injected, same trace as an empty fetch`() {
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

    /** FETCH_FAILED via the seed-success / playlist-null line: the seed call succeeds and returns a playlistId, but the playlist fetch comes back null — same pre-filter empty outcome as a fully null seed, reached through `if (!playlistId.isNullOrBlank())`. */
    @Test
    fun `seed success with a null playlist fetch keeps the queue intact, radio ON and shows the error toast`() {
        setupState(autoFillEnabled = true, discoverEnabled = false)
        setupFetchHarness()
        val queue = mutableListOf(mediaItem("A"), mediaItem("B"))
        stubQueue(queue)
        every { mockPlayer.currentMediaItem } returns mediaItem("A")
        every { mockPlayer.currentMediaItemIndex } returns 0
        modelForcePlayReplacesQueue(queue)
        stubSeedOkButPlaylistNull("Z", "PL_880_j")

        nZikRadio.startRadio(mediaItem("Z"), isExplicit = true)

        assertEquals(listOf("Z"), queue.map { it.mediaId }, "the queue must stay exactly [tapped song]")
        assertTrue(nZikRadio.isRadioActive, "the radio stays ON after an empty fetch")
        assertFalse(nZikRadio.isLoading)
        verify { Toaster.e(R.string.radio_fetch_empty_queue_preserved_message) }
        verify(exactly = 0) { mockPlayer.addMediaItems(any<List<MediaItem>>()) }
        verify(exactly = 0) { mockPlayer.removeMediaItems(any<Int>(), any<Int>()) }
        verify(exactly = 0) { mockPlayer.moveMediaItem(any(), any()) }
        // Both lines were exercised: the seed succeeded, the playlist call came back null
        coVerify(exactly = 1) { Innertube.nextPage(videoId = "Z") }
        coVerify(exactly = 1) { Innertube.nextPage(videoId = "Z", playlistId = "PL_880_j") }
    }

    /** A song in a playlist or in favorites is enough for Discover to exclude it. */
    @Test
    fun `list emptied by the discover filter keeps the queue intact, nothing injected, same trace as an empty fetch`() {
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

    /** START_ON_OTHER — the most common production start flow: an explicit start on a song that differs from `currentMediaItem` runs `forcePlay` (= `setMediaItem(item, true)`), which replaces the WHOLE queue with [tapped song] in production — so a successful fetch simply appends the radio songs to a 1-item queue, and the replace-branch of `injectIntoPlayer` (`mediaItemCount > 1`) is skipped. */
    @Test
    fun `successful explicit start on a non-current song replaces the queue then appends the radio songs`() {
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
        // ...and the successful fetch appended the radio songs to that 1-item queue — the
        // replace-branch is skipped at count 1, so no trim of the queue
        assertEquals(3, queue.size)
        assertEquals("Z", queue[0].mediaId, "the tapped song must stay at the front")
        assertEquals(setOf("Z", "r1", "r2"), queue.map { it.mediaId }.toSet(), "final queue is exactly [tapped song, r1, r2]")
        verify(exactly = 0) { mockPlayer.removeMediaItems(any<Int>(), any<Int>()) }
        verify(exactly = 0) { mockPlayer.moveMediaItem(any(), any()) }
    }

    /** Implicit start (quick picks, search — `isExplicit = false`) with an empty fetch: the silent contract — no "Radio ON" toast, no `state_radio_fetch_error` toast, the radio is OFF afterwards (the implicit branch stops the radio first), isLoading released, and the queue intact (forcePlay already replaced it with [tapped song]). */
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

    /**
     * LIVENESS GUARD (pre-filter branch): a stopRadio() cancel that lands while the fetch is in
     * flight must not let the stale job trace, toast, or inject after the stop.
     *
     * The in-flight fetch is gated by a [CompletableDeferred] whose await is wrapped in
     * `withContext(NonCancellable)`: a plain `gate.await()` does NOT work — the job's
     * cancellation is then delivered at the suspending await itself (CancellationException
     * thrown inside `nextPage`), the guard is never reached, and the test would be green even
     * with the guard removed (a fake pin). With NonCancellable, the fetch survives
     * stopRadio()'s cancel, resumes with the pending cancellation, and reaches the isActive
     * check (false) with no suspension point in between — exactly the branch the guard covers.
     *
     * Discriminator: the stale toast itself cannot fire even without the guard — the pending
     * cancellation is absorbed by the `withContext(UI)` hop inside `traceEmptyRadioFetch` before
     * `Toaster.e` runs — so the test additionally records the Timber output: without the guard,
     * the stale job reaches `traceEmptyRadioFetch` and logs the "Radio fetch is empty" trace, which
     * the last assertion catches (acceptance check: removing the pre-filter guard makes this
     * test red).
     */
    @Test
    fun `a fetch canceled by stopRadio is dropped at the liveness guard (no stale trace, toast or injection)`() =
        dropsCancelledFetch()
}
