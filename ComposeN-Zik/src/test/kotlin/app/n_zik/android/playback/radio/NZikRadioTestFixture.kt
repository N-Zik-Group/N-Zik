package app.n_zik.android.playback.radio

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkInfo
import android.text.TextUtils
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.data.settings.autoLoadSongsInQueueKey
import app.n_zik.android.data.settings.discoverKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.listentogether.session.guest.ListenTogetherGuestGuardPlayer
import app.n_zik.android.playback.services.PlayerServiceModern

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

    private lateinit var radioScope: CoroutineScope

    fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        context = mockk(relaxed = true)
        sharedPreferences = mockk(relaxed = true)
        editor = mockk(relaxed = true)
        binder = mockk(relaxed = true)
        mockPlayer = mockk<ExoPlayer>(relaxed = true)
        every { binder.player } returns mockPlayer
        every { mockPlayer.currentMediaItem } returns null

        // A plain JVM has neither Bundle copy support nor TextUtils for Media3 metadata comparisons.
        mockkStatic(MediaItem::fromSurface)
        every { any<MediaItem>().fromSurface(PlaybackSurface.Radio, null) } answers { firstArg<MediaItem>() }
        mockkStatic(TextUtils::class)
        every { TextUtils.equals(matchNullable<CharSequence> { true }, matchNullable<CharSequence> { true }) } answers {
            firstArg<CharSequence?>()?.toString() == secondArg<CharSequence?>()?.toString()
        }

        // Exercise the fetch path with a validated network.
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

        mockkStatic("app.n_zik.android.data.settings.PreferencesKt")
        every { context.preferences } returns sharedPreferences
        every { sharedPreferences.edit() } returns editor
        every { editor.putBoolean(any(), any()) } returns editor
        every { editor.apply() } just Runs

        // The blocked-op toast throttle is process-wide real-time state; reset it
        // so each guest-lock test starts with a clean 2s window.
        ListenTogetherGuestGuardPlayer.clearUiBlockedOpThrottleForTests()

        mockkObject(Toaster)
        every { Toaster.i(any<Int>()) } just Runs
        every { Toaster.i(any<String>()) } just Runs
        every { Toaster.e(any<Int>()) } just Runs

        radioScope = CoroutineScope(Dispatchers.Unconfined)
        nZikRadio = NZikRadio(context, binder, radioScope) { order ->
            shuffleOrder = order
        }
    }

    fun teardown() {
        nZikRadio.stopRadio()
        radioScope.cancel()
        Dispatchers.resetMain()
        unmockkAll()
    }

    fun createMediaItem(): MediaItem {
        return MediaItem.Builder().setMediaId("test_id").build()
    }


    fun setupState(autoFillEnabled: Boolean, discoverEnabled: Boolean) {
        every { sharedPreferences.getBoolean(autoLoadSongsInQueueKey, true) } returns autoFillEnabled
        every { sharedPreferences.getBoolean(discoverKey, false) } returns discoverEnabled
    }
}
