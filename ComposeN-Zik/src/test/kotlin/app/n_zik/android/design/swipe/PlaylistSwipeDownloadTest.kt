package app.n_zik.android.design.swipe

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.common.MediaItem
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewScene
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewSession
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.downloads.utils.MyDownloadHelper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlaylistSwipeDownloadTest {
    @get:Rule val composeRule = createComposeRule()

    @After
    fun restoreHelpers() {
        unmockkObject(MyDownloadHelper, Toaster)
    }

    @Test
    fun `only audio outside preview starts a download and video reports unsupported`() {
        val audio = MediaItem.Builder().setMediaId("abc123def45").build()
        val video = MediaItem.Builder().setMediaId("xyz123def45").build()
        val preview = ThemePreviewSession(ThemePreviewScene.HOME, mockk(relaxed = true))
        mockkObject(MyDownloadHelper, Toaster)
        every { MyDownloadHelper.addDownload(any(), any()) } returns Unit
        every { Toaster.w(R.string.search_video_download_unsupported_message) } returns Unit
        lateinit var downloadAudio: () -> Unit
        lateinit var downloadVideo: () -> Unit
        lateinit var downloadPreview: () -> Unit
        composeRule.setContent {
            downloadAudio = playlistSwipeDownload(audio)
            downloadVideo = playlistSwipeDownload(video, isVideo = true)
            CompositionLocalProvider(LocalThemePreview provides preview) {
                downloadPreview = playlistSwipeDownload(audio)
            }
        }

        composeRule.runOnIdle {
            downloadPreview()
            downloadVideo()
            verify(exactly = 0) { MyDownloadHelper.addDownload(any(), any()) }
            verify(exactly = 1) { Toaster.w(R.string.search_video_download_unsupported_message) }
            downloadAudio()
            verify(exactly = 1) { MyDownloadHelper.addDownload(any(), audio) }
        }
    }
}
