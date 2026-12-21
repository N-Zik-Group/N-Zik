package app.n_zik.android.playback.utils

import android.content.Context
import android.content.SharedPreferences
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.core.settings.autoLoadSongsInQueueKey
import app.n_zik.android.utils.isNetworkConnected
import app.n_zik.android.core.settings.preferences
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.nextPage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Offline audit (2026-10-22, F3/F4 + A5a): an offline radio spends no network attempt —
 * Explicit starts reject offline playback before activating Radio and report "No Connection"
 * once. Auto-fill makes no DNS-failing fetch per track
 * transition (F4); the queue fills when the network is back (auto-fill retry). Plus the A5a
 * predicate: offline => "No Connection" instead of the generic fetch-error string (only
 * reachable on a mid-fetch drop, since the offline fetch itself is skipped up front).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NZikRadioOfflineTest {

    private lateinit var context: Context
    private lateinit var sharedPreferences: SharedPreferences
    private lateinit var binder: PlayerServiceModern.Binder
    private lateinit var mockPlayer: ExoPlayer
    private lateinit var nZikRadio: NZikRadio

    @BeforeEach
    fun setup() {
        // The trace/inject paths hop to NzikDispatchers.UI (Dispatchers.Main) — drive them
        // deterministically (same seam as NZikRadioTest).
        Dispatchers.setMain(UnconfinedTestDispatcher())
        context = mockk(relaxed = true)
        sharedPreferences = mockk(relaxed = true)
        binder = mockk(relaxed = true)
        mockPlayer = mockk<ExoPlayer>(relaxed = true)
        every { binder.player } returns mockPlayer
        every { mockPlayer.currentMediaItem } returns null
        every { mockPlayer.mediaItemCount } returns 1

        mockkStatic("app.n_zik.android.core.settings.PreferencesKt")
        every { context.preferences } returns sharedPreferences

        mockkObject(Toaster)
        every { Toaster.i(any<Int>()) } just Runs
        every { Toaster.e(any<Int>()) } just Runs
        every { Toaster.noInternet() } just Runs

        // Offline (the subject of this file)
        mockkStatic("app.n_zik.android.utils.UtilsKt")
        every { isNetworkConnected(context) } returns false

        // Deterministic fetch: the job runs to completion synchronously on the test thread
        // (same seam as NZikRadioTest.setupFetchHarness).
        nZikRadio = NZikRadio(context, binder, CoroutineScope(Dispatchers.Unconfined)) { }
        nZikRadio.fetchDispatcher = UnconfinedTestDispatcher()
        mockkStatic("app.n_zik.innertube.requests.NextPageKt")
    }

    @AfterEach
    fun teardown() {
        unmockkAll()
        Dispatchers.resetMain()
    }

    private fun mediaItem(id: String) = MediaItem.Builder().setMediaId(id).build()

    // --- A5a predicate ---

    @Test
    fun `an empty radio fetch is a network failure while offline`() {
        assertTrue(isRadioFetchNetworkFailure(context))
    }

    @Test
    fun `an empty radio fetch is not a network failure while online`() {
        every { isNetworkConnected(context) } returns true

        assertFalse(isRadioFetchNetworkFailure(context))
    }

    // --- F4: the offline auto-fill spends no network attempt ---

    @Test
    fun `an offline autoFillQueue skips the innertube fetch entirely (F4)`() {
        every { sharedPreferences.getBoolean(autoLoadSongsInQueueKey, true) } returns true
        every { mockPlayer.currentMediaItem } returns mediaItem("A")

        nZikRadio.autoFillQueue()

        coVerify(exactly = 0) { Innertube.nextPage(videoId = "A") }
        coVerify(exactly = 0) { Innertube.nextPage(videoId = "A", playlistId = any()) }
        assertFalse(nZikRadio.isLoading, "the skipped fetch must leave isLoading released for the next transition")
        verify(exactly = 0) { mockPlayer.addMediaItems(any()) }
        verify(exactly = 0) { Toaster.e(any<Int>()) }
    }

    @Test
    fun `offline explicit start leaves radio off and reports no connection once`() {
        nZikRadio.startRadio(mediaItem("Z"), isExplicit = true)

        assertFalse(nZikRadio.isRadioActive)
        assertFalse(nZikRadio.isLoading)
        coVerify(exactly = 0) { Innertube.nextPage(videoId = "Z") }
        coVerify(exactly = 0) { Innertube.nextPage(videoId = "Z", playlistId = any()) }
        verify(exactly = 0) { mockPlayer.prepare() }
        verify(exactly = 0) { Toaster.e(any<Int>()) }
        verify(exactly = 1) { Toaster.noInternet() }
    }

    // --- A5a: the mid-fetch drop (the only path where the offline branch is reachable) ---

    @Test
    fun `an explicit radio fetch that drops mid-fetch reports no connection (A5a)`() {
        // Online at launch (the F4 guard passes), then the network drops before the fetch returns.
        var networkChecks = 0
        every { isNetworkConnected(context) } answers {
            networkChecks++
            networkChecks <= 2
        }
        coEvery { Innertube.nextPage(videoId = "Z") } returns null

        nZikRadio.startRadio(mediaItem("Z"), isExplicit = true)

        verify(exactly = 1) { Toaster.noInternet() }
        verify(exactly = 0) { Toaster.e(any<Int>()) }
    }

    // --- F4 recovery: the skipped fetch runs once the network is back ---

    @Test
    fun `the skipped radio fetch runs once the network is back (F4)`() {
        every { sharedPreferences.getBoolean(autoLoadSongsInQueueKey, true) } returns true
        every { mockPlayer.currentMediaItem } returns mediaItem("A")

        nZikRadio.autoFillQueue()
        coVerify(exactly = 0) { Innertube.nextPage(videoId = "A") }

        // Network back: the auto-fill fetch actually runs (empty page -> silent trace, no toast).
        every { isNetworkConnected(context) } returns true
        coEvery { Innertube.nextPage(videoId = "A") } returns null

        nZikRadio.autoFillQueue()

        coVerify(timeout = 5_000, atLeast = 1) { Innertube.nextPage(videoId = "A") }
        verify(exactly = 0) { Toaster.e(any<Int>()) }
        verify(exactly = 0) { Toaster.noInternet() }
    }
}
