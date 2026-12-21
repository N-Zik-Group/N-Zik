package app.n_zik.android.data.downloads.utils.manager

import app.n_zik.android.data.downloads.utils.submission.prepareDownloadMetadataResume

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.test.core.app.ApplicationProvider
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.feature.player.components.lyrics.download.downloadSyncedLyrics
import app.n_zik.android.data.downloads.utils.MyDownloadHelper

/** Scheduling failures must still surface the download error without a Room connection. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MyDownloadHelperScheduleFailureToastTest {

    @Before
    fun initDependencies() {
        // MainApplication is final, so Dependencies.application is a mock wired to this
        // app's context (same pattern as MyDownloadHelperInitS1OffMainTest).
        val mainApplication = mockk<MainApplication>()
        every { mainApplication.applicationContext } returns ApplicationProvider.getApplicationContext<Context>()
        Dependencies.init(mainApplication)
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun `a failed download scheduling shows the download-domain toast`() {
        mockkObject(Toaster)
        mockkStatic("app.n_zik.android.feature.player.components.lyrics.download.SyncedLyricsDownloadKt")
        coEvery { downloadSyncedLyrics(any(), any()) } just Runs

        lateinit var rejected: DownloadRequest
        val original = MyDownloadHelper.scheduleDownloadRequest
        try {
            MyDownloadHelper.scheduleDownloadRequest = { _, _, request ->
                rejected = request
                Result.failure(IllegalStateException("schedule failed"))
            }
            // runBlocking: JUnit 4 has no coroutine runner - drives the suspend core synchronously.
            runBlocking {
                MyDownloadHelper.addDownloadInternal(
                    ApplicationProvider.getApplicationContext(),
                    MediaItem.Builder()
                        .setMediaId("abc123def45")
                        .setMediaMetadata(
                            MediaMetadata.Builder()
                                .setTitle("Test Title")
                                .setArtist("Test Artist")
                                .build()
                        )
                        .build()
                )
            }
            verify(exactly = 1) { Toaster.e(R.string.downloads_failed) }
            val owner = checkNotNull(ProfileDownloadCommands.capture(ApplicationProvider.getApplicationContext<Context>()))
            assertFalse(prepareDownloadMetadataResume(owner, rejected, restored = false))
        } finally {
            MyDownloadHelper.scheduleDownloadRequest = original
        }
    }

    @Test
    fun `throwing schedule cannot leave pending metadata for a reconnect`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val owner = checkNotNull(ProfileDownloadCommands.capture(context))
        val item = MediaItem.Builder().setMediaId("throwing-id")
            .setMediaMetadata(MediaMetadata.Builder().setArtist("Artist").setTitle("Track").build()).build()
        val failure = IllegalStateException("schedule failed")
        lateinit var rejected: DownloadRequest
        val original = MyDownloadHelper.scheduleDownloadRequest
        try {
            MyDownloadHelper.scheduleDownloadRequest = { _, _, request ->
                rejected = request
                throw failure
            }
            val result = runCatching { MyDownloadHelper.addDownloadInternal(context, item) }
            val error = result.exceptionOrNull()
            // Coroutine stack-trace recovery may copy the exception with the original as its cause.
            assertSame(failure, if (error is IllegalStateException) error.cause ?: error else error)
            assertFalse(prepareDownloadMetadataResume(owner, rejected, restored = false))
        } finally {
            MyDownloadHelper.scheduleDownloadRequest = original
        }
    }
}
