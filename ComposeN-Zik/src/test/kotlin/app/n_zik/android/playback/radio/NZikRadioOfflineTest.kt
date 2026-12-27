package app.n_zik.android.playback.radio

import android.content.Context
import android.content.SharedPreferences
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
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
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.data.settings.autoLoadSongsInQueueKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.playback.nextPage

/** Verifies offline rejection, mid-fetch disconnects and automatic retries after reconnection. */
@OptIn(ExperimentalCoroutinesApi::class)
class NZikRadioOfflineTest {

    private lateinit var context: Context
    private lateinit var sharedPreferences: SharedPreferences
    private lateinit var binder: PlayerServiceModern.Binder
    private lateinit var mockPlayer: ExoPlayer
    private lateinit var nZikRadio: NZikRadio

    private lateinit var radioScope: CoroutineScope

    @BeforeEach
    fun setup() {
        // Drive UI dispatch synchronously for deterministic assertions.
        Dispatchers.setMain(UnconfinedTestDispatcher())
        context = mockk(relaxed = true)
        sharedPreferences = mockk(relaxed = true)
        binder = mockk(relaxed = true)
        mockPlayer = mockk<ExoPlayer>(relaxed = true)
        every { binder.player } returns mockPlayer
        every { mockPlayer.currentMediaItem } returns null
        every { mockPlayer.mediaItemCount } returns 1

        mockkStatic("app.n_zik.android.data.settings.PreferencesKt")
        every { context.preferences } returns sharedPreferences

        mockkObject(Toaster)
        every { Toaster.i(any<Int>()) } just Runs
        every { Toaster.e(any<Int>()) } just Runs
        every { Toaster.noInternet() } just Runs

        mockkStatic("app.n_zik.android.core.network.connectivity.NetworkStatusKt")
        every { isNetworkConnected(context) } returns false

        radioScope = CoroutineScope(Dispatchers.Unconfined)
        nZikRadio = NZikRadio(context, binder, radioScope) { }
        nZikRadio.fetchDispatcher = UnconfinedTestDispatcher()
        mockkStatic("app.n_zik.innertube.requests.playback.NextPageKt")
    }

    @AfterEach
    fun teardown() {
        if (::radioScope.isInitialized) radioScope.cancel()
        unmockkAll()
        Dispatchers.resetMain()
    }

    private fun mediaItem(id: String) = MediaItem.Builder().setMediaId(id).build()

    @Test
    fun `an empty radio fetch is a network failure while offline`() {
        assertTrue(isRadioFetchNetworkFailure(context))
    }

    @Test
    fun `an empty radio fetch is not a network failure while online`() {
        every { isNetworkConnected(context) } returns true

        assertFalse(isRadioFetchNetworkFailure(context))
    }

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

    @Test
    fun `an explicit radio fetch that drops mid-fetch reports no connection (A5a)`() {
        // Online at launch, then the network drops before the fetch returns.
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
