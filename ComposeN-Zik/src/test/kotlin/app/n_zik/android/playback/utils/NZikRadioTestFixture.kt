package app.n_zik.android.playback.utils

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkInfo
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.listentogether.ListenTogetherGuestGuardPlayer
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.utils.autoLoadSongsInQueueKey
import app.n_zik.android.utils.discoverKey
import app.n_zik.android.utils.preferences
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
internal class NZikRadioTestFixture {
    lateinit var context: Context
        private set
    lateinit var sharedPreferences: SharedPreferences
        private set
    lateinit var editor: SharedPreferences.Editor
        private set
    lateinit var binder: PlayerServiceModern.Binder
        private set
    lateinit var mockPlayer: ExoPlayer
        private set
    lateinit var nZikRadio: NZikRadio
        private set
    var shuffleOrder: IntArray? = null
        private set

    fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        context = mockk(relaxed = true)
        sharedPreferences = mockk(relaxed = true)
        editor = mockk(relaxed = true)
        // Mock binder and player
        binder = mockk(relaxed = true)
        mockPlayer = mockk<ExoPlayer>(relaxed = true)
        every { binder.player } returns mockPlayer
        every { mockPlayer.currentMediaItem } returns null

        // F4 (offline audit, 2026-10-22): the fetch guard in `fetchAndInject` reads the REAL
        // isNetworkConnected — model an ONLINE context (validated network) so the fetch tests

        // exercise the fetch itself, not the offline skip (a mocked context reads offline).
        val connectivity = mockk<ConnectivityManager>()
        val capabilities = mockk<NetworkCapabilities>()
        every { context.getSystemService(Context.CONNECTIVITY_SERVICE) } returns connectivity
        every { connectivity.activeNetwork } returns mockk(relaxed = true)
        every { connectivity.getNetworkCapabilities(any()) } returns capabilities
        every { capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) } returns true
        every { capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) } returns true
        val networkInfo = mockk<NetworkInfo>()
        every { connectivity.activeNetworkInfo } returns networkInfo
        every { networkInfo.isConnected } returns true

        // Mock static extension property Context.preferences
        mockkStatic("app.n_zik.android.utils.PreferencesKt")
        every { context.preferences } returns sharedPreferences
        every { sharedPreferences.edit() } returns editor
        every { editor.putBoolean(any(), any()) } returns editor
        every { editor.apply() } just Runs

        // The blocked-op toast throttle is process-wide real-time state; reset it
        // so each guest-lock test starts with a clean 2s window.
        ListenTogetherGuestGuardPlayer.clearUiBlockedOpThrottleForTests()

        // Mock Toaster object
        mockkObject(Toaster)
        every { Toaster.i(any<Int>()) } just Runs
        every { Toaster.i(any<String>()) } just Runs
        every { Toaster.e(any<Int>()) } just Runs

        nZikRadio = NZikRadio(context, binder, CoroutineScope(Dispatchers.Unconfined)) { order ->
            shuffleOrder = order
        }
    }

    fun teardown() {
        nZikRadio.stopRadio()
        // Restores the real Main dispatcher (no-op when setupFetchHarness was never used).
        Dispatchers.resetMain()
        unmockkAll()
    }

    fun createMediaItem(): MediaItem {
        return MediaItem.Builder().setMediaId("test_id").build()
    }

    // --- ISSUE #880 DETERMINISTIC HARNESS ---

    fun setupState(autoFillEnabled: Boolean, discoverEnabled: Boolean) {
        every { sharedPreferences.getBoolean(autoLoadSongsInQueueKey, true) } returns autoFillEnabled
        every { sharedPreferences.getBoolean(discoverKey, false) } returns discoverEnabled
    }
}
