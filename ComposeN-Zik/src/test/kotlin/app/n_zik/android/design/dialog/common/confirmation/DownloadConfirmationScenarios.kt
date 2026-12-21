package app.n_zik.android.design.dialog.common.confirmation

import java.util.concurrent.atomic.AtomicBoolean
import android.app.Application
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.test.core.app.ApplicationProvider
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.feature.library.media.dialog.runAdmittedDownloadBatch
import app.n_zik.android.design.dialog.common.downloads.DeleteAllDownloadedSongsDialog
import app.n_zik.android.design.dialog.common.downloads.DownloadAllSongsDialog
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.LocalAppearance

internal class DownloadConfirmationScenarios(
    private val composeRule: ComposeContentTestRule,
    private val appearance: Appearance,
) {

    @androidx.annotation.OptIn(UnstableApi::class)
    fun `download all caller keeps a short heading count question and download action`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val songs = listOf(Song.makePlaceholder("title-test-1"), Song.makePlaceholder("title-test-2"))
        val pendingSongs = mutableStateOf<List<Song>?>(songs)
        val dialog = DownloadAllSongsDialog(pendingSongs, { songs }, null)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                dialog.Render()
            }
        }
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.waitForIdle()
        val header = composeRule.onNodeWithTag("dialogFrameHeader").getBoundsInRoot()
        val body = composeRule.onNodeWithTag("dialogFrameBody").getBoundsInRoot()
        val title = composeRule.onNodeWithText(context.getString(R.string.downloads_download_dialog_title)).assertIsDisplayed().getBoundsInRoot()
        val question = composeRule.onNodeWithText(context.getString(R.string.downloads_download_all_count_confirmation, 2)).assertIsDisplayed().getBoundsInRoot()
        assertTrue(title.top >= header.top && title.bottom <= header.bottom)
        assertTrue(question.top >= body.top && question.bottom <= body.bottom)
        composeRule.onNodeWithText(context.getString(R.string.downloads_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_action_confirm)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.common_action_cancel)).performClick()
        composeRule.runOnIdle { assertEquals(null, pendingSongs.value) }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    fun `batch confirms only retryable songs and rechecks the captured targets before starting`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val failed = Song.makePlaceholder("failed")
        val excluded = listOf(Download.STATE_COMPLETED, Download.STATE_QUEUED, Download.STATE_DOWNLOADING,
            Download.STATE_RESTARTING, Download.STATE_REMOVING).associateBy { "state-$it" }
        val songs = listOf(failed) + excluded.keys.map { Song.makePlaceholder(it) }
        val pendingSongs = mutableStateOf<List<Song>?>(null)
        val dialog = DownloadAllSongsDialog(pendingSongs, { songs }, null)
        val previousDownloads = MyDownloadHelper.downloads.value
        MyDownloadHelper.downloads.value = excluded.mapValues { (id, state) -> download(id, state) } +
            (failed.id to download(failed.id, Download.STATE_FAILED))
        mockkStatic(::appContext)
        mockkObject(NetworkQualityHelper, Toaster, ProfileDownloadCommands.Companion)
        every { appContext() } returns context
        val profile = ProfileStorageIdentity("profile", "generation")
        every { ProfileDownloadCommands.capture(context) } returns ProfileDownloadCommands(profile, profile)
        every { NetworkQualityHelper.isNetworkConnected(context) } returns true
        every { Toaster.i(R.string.downloads_empty_message) } just Runs
        try {
            dialog.onShortClick()
            assertEquals(listOf(failed), pendingSongs.value)
            composeRule.setContent {
                CompositionLocalProvider(LocalAppearance provides appearance) {
                    dialog.Render()
                }
            }

            composeRule.onNodeWithText(
                context.getString(R.string.downloads_download_all_count_confirmation, 1)
            ).assertIsDisplayed()
            MyDownloadHelper.downloads.value += (failed.id to download(failed.id, Download.STATE_QUEUED))
            assertTrue(!dialog.isEnabled)
            composeRule.runOnIdle { dialog.onConfirm() }
            assertEquals(null, pendingSongs.value)
            io.mockk.verify(exactly = 1) { Toaster.i(R.string.downloads_empty_message) }
        } finally {
            unmockkObject(NetworkQualityHelper, Toaster, ProfileDownloadCommands.Companion)
            unmockkStatic(::appContext)
            MyDownloadHelper.downloads.value = previousDownloads
        }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    fun `download retries retain the opening songs until accepted and discard a changed owner`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val original = Song.makePlaceholder("retry-original")
        val replacement = Song.makePlaceholder("retry-replacement")
        val selection = mutableStateOf(listOf(original))
        val service = mutableStateOf<PlayerServiceModern.Binder?>(null)
        val binder = mockk<PlayerServiceModern.Binder>(relaxed = true)
        val profile = ProfileStorageIdentity("profile", "generation")
        val owner = ProfileDownloadCommands(profile, profile)
        var currentOwner = owner
        var network = false
        val admitted = AtomicBoolean(false)
        lateinit var dialog: DownloadAllSongsDialog

        mockkStatic(::appContext, ::runAdmittedDownloadBatch)
        mockkObject(ProfileDownloadCommands.Companion, NetworkQualityHelper, Toaster, MyDownloadHelper)
        try {
            every { appContext() } returns context
            every { MyDownloadHelper.downloads } returns kotlinx.coroutines.flow.MutableStateFlow(emptyMap())
            every { ProfileDownloadCommands.capture(context) } answers { currentOwner }
            every { NetworkQualityHelper.isNetworkConnected(context) } answers { network }
            every { Toaster.noInternet() } just Runs
            every { Toaster.e(R.string.common_error_title) } just Runs
            every { MyDownloadHelper.startBatchDownload(any()) } just Runs
            coEvery { runAdmittedDownloadBatch(context, listOf(original), owner, online = true) } coAnswers {
                admitted.set(true)
            }
            composeRule.setContent {
                CompositionLocalProvider(LocalAppearance provides appearance, LocalPlayerServiceBinder provides service.value) {
                    dialog = DownloadAllSongsDialog { selection.value }
                    dialog.Render()
                }
            }
            composeRule.runOnIdle { dialog.onShortClick(); selection.value = listOf(replacement) }
            val confirm = composeRule.onNodeWithText(context.getString(R.string.downloads_title))
            confirm.performClick()
            confirm.assertIsDisplayed()
            io.mockk.verify(exactly = 1) { Toaster.noInternet() }

            network = true
            confirm.performClick()
            confirm.assertIsDisplayed()
            io.mockk.verify(exactly = 1) { Toaster.e(R.string.common_error_title) }
            io.mockk.verify(exactly = 0) { MyDownloadHelper.startBatchDownload(any()) }

            composeRule.runOnIdle { service.value = binder }
            confirm.performClick()
            composeRule.waitUntil(5_000) { admitted.get() }
            composeRule.runOnIdle { assertTrue(!dialog.isActive); dialog.onShortClick() }
            currentOwner = owner.copy(owner = profile.copy(generation = "recreated"))
            confirm.performClick()
            composeRule.runOnIdle { assertTrue(!dialog.isActive) }
            io.mockk.verify(exactly = 1) { MyDownloadHelper.startBatchDownload(1) }
            coVerify(exactly = 1) { runAdmittedDownloadBatch(any(), any(), any(), any()) }
        } finally {
            unmockkObject(ProfileDownloadCommands.Companion, NetworkQualityHelper, Toaster, MyDownloadHelper)
            unmockkStatic(::appContext, ::runAdmittedDownloadBatch)
        }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    fun `artist download keeps failed and stopped targets through network loss without clearing cache or format`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val failed = Song.makePlaceholder("failed-artist-track")
        val stopped = Song.makePlaceholder("stopped-artist-track")
        val completed = Song.makePlaceholder("completed-artist-track")
        val selected = mutableStateOf(listOf(failed, stopped, completed))
        val profile = ProfileStorageIdentity("profile", "generation")
        val owner = ProfileDownloadCommands(profile, profile)
        val requests = kotlinx.coroutines.flow.MutableStateFlow(mapOf(
            failed.id to download(failed.id, Download.STATE_FAILED),
            stopped.id to download(stopped.id, Download.STATE_STOPPED),
            completed.id to download(completed.id, Download.STATE_COMPLETED),
        ))
        var online = false
        val admitted = AtomicBoolean(false)
        lateinit var dialog: DownloadAllSongsDialog
        mockkStatic(::appContext, ::runAdmittedDownloadBatch)
        mockkObject(ProfileDownloadCommands.Companion, NetworkQualityHelper, Toaster, MyDownloadHelper)
        try {
            every { appContext() } returns context
            every { ProfileDownloadCommands.capture(context) } returns owner
            every { MyDownloadHelper.downloads } returns requests
            every { NetworkQualityHelper.isNetworkConnected(context) } answers { online }
            every { Toaster.noInternet() } just Runs
            every { MyDownloadHelper.startBatchDownload(2) } just Runs
            coEvery { runAdmittedDownloadBatch(context, listOf(failed, stopped), owner, online = true) } coAnswers {
                admitted.set(true)
            }
            composeRule.setContent {
                CompositionLocalProvider(LocalAppearance provides appearance, LocalPlayerServiceBinder provides null) {
                    dialog = DownloadAllSongsDialog(requirePlayer = false) { selected.value }
                    dialog.Render()
                }
            }
            composeRule.runOnIdle {
                assertTrue(dialog.isEnabled)
                dialog.onShortClick()
                selected.value = listOf(completed)
            }
            val confirm = composeRule.onNodeWithText(context.getString(R.string.downloads_title))
            confirm.performClick()
            confirm.assertIsDisplayed()
            io.mockk.verify(exactly = 1) { Toaster.noInternet() }
            io.mockk.verify(exactly = 0) { MyDownloadHelper.startBatchDownload(any()) }
            coVerify(exactly = 0) { runAdmittedDownloadBatch(any(), any(), any(), any()) }

            online = true
            confirm.performClick()
            composeRule.waitUntil(5_000) { admitted.get() }
            coVerify(exactly = 1) { runAdmittedDownloadBatch(context, listOf(failed, stopped), owner, online = true) }
        } finally {
            unmockkObject(ProfileDownloadCommands.Companion, NetworkQualityHelper, Toaster, MyDownloadHelper)
            unmockkStatic(::appContext, ::runAdmittedDownloadBatch)
        }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    fun `download removal confirms the captured target after selection clears`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val selected = Song.makePlaceholder("selected-in-progress")
        val unselected = Song.makePlaceholder("unselected-completed")
        var selection = listOf(selected, unselected)
        val pendingSongs = mutableStateOf<List<Song>?>(null)
        var downloads = mapOf(
            selected.id to download(selected.id, Download.STATE_DOWNLOADING),
        )
        val dialog = DeleteAllDownloadedSongsDialog(pendingSongs, { selection }, null) { downloads.keys }
        val profile = ProfileStorageIdentity("profile", "generation")
        val owner = ProfileDownloadCommands(profile, profile)
        val completed = AtomicBoolean(false)
        mockkStatic(::appContext)
        every { appContext() } returns context
        mockkObject(MyDownloadHelper, ProfileDownloadCommands.Companion, Toaster)
        every { ProfileDownloadCommands.capture(context) } returns owner
        coEvery { MyDownloadHelper.requestDownloadRemoval(context, any(), owner) } just Runs
        every { Toaster.s(R.string.library_cleanup_download_removal_requested) } answers { completed.set(true) }
        try {
            dialog.onShortClick()
            composeRule.setContent {
                CompositionLocalProvider(LocalAppearance provides appearance) {
                    dialog.Render()
                }
            }
            composeRule.runOnIdle {
                selection = listOf(unselected)
                downloads += unselected.id to download(unselected.id, Download.STATE_COMPLETED)
            }
            composeRule.onNodeWithText(
                context.getString(R.string.downloads_delete_all_count_confirmation, 1)
            ).assertIsDisplayed()
            composeRule.onNodeWithText(context.getString(R.string.common_action_delete)).performClick()

            composeRule.waitUntil(5_000) { completed.get() }
            coVerify(exactly = 1) {
                MyDownloadHelper.requestDownloadRemoval(context, match { it.mediaId == selected.id }, owner)
            }
            coVerify(exactly = 1) { MyDownloadHelper.requestDownloadRemoval(any(), any(), any()) }
            composeRule.runOnIdle { assertEquals(null, pendingSongs.value) }
        } finally {
            unmockkObject(MyDownloadHelper, ProfileDownloadCommands.Companion, Toaster)
            unmockkStatic(::appContext)
        }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private fun download(id: String, state: Int): Download = Download(
        DownloadRequest.Builder(id, Uri.parse("https://example.test/$id")).build(),
        state,
        0L,
        0L,
        0L,
        Download.STOP_REASON_NONE,
        if (state == Download.STATE_FAILED) Download.FAILURE_REASON_UNKNOWN else Download.FAILURE_REASON_NONE,
    )
}
