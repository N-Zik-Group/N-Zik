package app.n_zik.android.feature.player.menu

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.common.util.UnstableApi
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.toolbar.Clickable
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.toast.Toaster

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlayerWaveformRefreshActionTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `default timeline does not observe downloads for an invisible waveform action`() {
        val menu = mockk<MenuState>(relaxed = true)
        mockkObject(MyDownloadHelper)
        try {
            var action: MenuIcon? = null
            compose.setContent {
                action = rememberItemWaveformRefreshAction(null, "unobserved", menu)
            }
            compose.runOnIdle { assertTrue(action == null) }
            verify(exactly = 0) { MyDownloadHelper.getDownload("unobserved") }
        } finally {
            unmockkObject(MyDownloadHelper)
        }
    }

    @Test
    fun `only item menus warn on a blocked refresh and the action follows download changes`() {
        val state = mutableStateOf(DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED)
        val active = mutableStateOf(false)
        val menu = mockk<MenuState>(relaxed = true)
        lateinit var item: MenuIcon
        lateinit var player: MenuIcon
        mockkObject(Toaster)
        justRun { Toaster.w(R.string.audio_waveform_complete_file_required_message) }
        try {
            compose.setContent {
                item = rememberPlayerWaveformRefreshAction(null, "track", state, active, menu, warnIfUnavailable = true)
                player = rememberPlayerWaveformRefreshAction(null, "track", state, active, menu)
            }
            compose.runOnIdle {
                assertFalse(item.isEnabled)
                (player as Clickable).onShortClick()
                active.value = true
                state.value = DownloadedStateMedia.CACHED
                assertFalse(item.isEnabled)
                (item as Clickable).onShortClick()
                active.value = false
                assertTrue(item.isEnabled)
            }
            verify(exactly = 1) { Toaster.w(R.string.audio_waveform_complete_file_required_message) }
            verify(exactly = 0) { menu.hide() }
        } finally {
            unmockkObject(Toaster)
        }
    }
}
