package app.n_zik.android.feature.library.playlists.actions

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.media3.common.MediaItem
import androidx.test.core.app.ApplicationProvider
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import app.n_zik.android.core.network.offline.fullOfflineModeKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.downloads.utils.startPlaylistRowDownload

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class PlaylistRowDownloadTest {
    @Test
    fun `swiping to download in full offline mode is rejected by the download helper`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val connectivity = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNetwork = checkNotNull(connectivity.activeNetwork)
        val capabilities = ShadowNetworkCapabilities.newInstance()
        with(shadowOf(capabilities)) {
            addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }
        shadowOf(connectivity).setNetworkCapabilities(activeNetwork, capabilities)

        val song = MediaItem.Builder().setMediaId("abc123def45").build()
        mockkObject(Toaster)
        try {
            every { Toaster.noInternet() } just Runs
            app.preferences.edit().putBoolean(fullOfflineModeKey, true).commit()
            startPlaylistRowDownload(app, song)
            verify(timeout = 5_000, exactly = 1) { Toaster.noInternet() }
        } finally {
            app.preferences.edit().remove(fullOfflineModeKey).commit()
            unmockkObject(Toaster)
        }
    }
}
