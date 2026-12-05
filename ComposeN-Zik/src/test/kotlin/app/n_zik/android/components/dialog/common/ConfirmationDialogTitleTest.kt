package app.n_zik.android.components.dialog.common

import android.app.Application
import android.net.Uri
import android.os.Looper
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.appContext
import app.n_zik.android.components.dialog.media.runAdmittedDownloadBatch
import app.n_zik.android.components.dialog.tab.DeleteAllDownloadedSongsDialog
import app.n_zik.android.components.dialog.tab.DownloadAllSongsDialog
import app.n_zik.android.components.dialog.tab.DeleteSongDialog
import app.n_zik.android.components.tab.SmartTrash
import app.n_zik.android.core.database.Database
import app.n_zik.android.components.ui.screens.home.likedSongsSyncButton
import app.n_zik.android.ui.components.tab.toolbar.MenuIcon
import app.n_zik.android.utils.LikedSongsImportOwner
import app.n_zik.android.core.database.SongTable
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import app.n_zik.android.core.profiles.ProfileWorkOwner
import app.n_zik.android.core.network.utils.NetworkQualityHelper
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.download.services.ProfileDownloadCommands
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.enums.BuiltInPlaylist
import app.n_zik.android.enums.FontType
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.ui.components.LocalMenuState
import app.n_zik.android.ui.components.MenuState
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.typographyOf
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
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class ConfirmationDialogTitleTest {
    @get:Rule val composeRule = createComposeRule()
    private val appearance = Appearance(
        colorPalette = DefaultDarkColorPalette,
        typography = typographyOf(Color.White, true, false, FontType.Rubik),
        thumbnailShape = CircleShape, uiRoundnessShape = CircleShape, artistThumbnailShape = CircleShape,
    )

    @Test fun `clear confirmation exposes a centered heading and keeps callbacks separate`() {
        var confirmed = 0
        var dismissed = 0
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                ConfirmationDialog(
                    title = "Clear permission activity history",
                    text = "Delete all recorded permission events?",
                    confirmText = "Clear",
                    cancelText = "Cancel",
                    onConfirm = { confirmed++ },
                    onDismiss = { dismissed++ },
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.waitForIdle()
        val header = composeRule.onNodeWithTag("dialogFrameHeader").getBoundsInRoot()
        val title = composeRule.onNodeWithText("Clear permission activity history").assertIsDisplayed().getBoundsInRoot()
        val body = composeRule.onNodeWithText("Delete all recorded permission events?").assertIsDisplayed().getBoundsInRoot()
        composeRule.onNodeWithTag("dialogFrameTitle").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        composeRule.onNodeWithText("Clear").assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        assertEquals((header.left.value + header.right.value) / 2, (title.left.value + title.right.value) / 2, 1f)
        assertTrue(title.bottom <= header.bottom)
        assertTrue(body.top >= header.bottom)
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.runOnIdle {
            assertEquals(0, confirmed)
            assertEquals(1, dismissed)
        }
        composeRule.onNodeWithText("Clear").performClick()
        composeRule.runOnIdle {
            assertEquals(1, confirmed)
            assertEquals(2, dismissed)
        }
    }

    @Test fun `liked songs long press waits for confirmation and keeps the initiating owner`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val owner = mockk<LikedSongsImportOwner>()
        var currentOwner = owner
        val applied = java.util.concurrent.CopyOnWriteArrayList<Pair<LikedSongsImportOwner?, Boolean>>()
        lateinit var button: MenuIcon
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                button = likedSongsSyncButton({ currentOwner }) { captured, remove ->
                    applied.add(captured to remove)
                }
            }
        }
        composeRule.runOnIdle { checkNotNull(button.menuLongClick).invoke() }
        composeRule.onNodeWithText(context.getString(R.string.sync_likes_remove_local_confirmation)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_action_cancel)).performClick()
        composeRule.runOnIdle {
            assertTrue(applied.isEmpty())
            checkNotNull(button.menuLongClick).invoke()
        }
        composeRule.onNodeWithText(context.getString(R.string.sync_likes_remove_local_confirmation)).assertIsDisplayed()
        currentOwner = mockk()
        composeRule.onNodeWithText(context.getString(R.string.common_action_remove)).performClick()
        composeRule.waitUntil { applied.size == 1 }
        assertEquals(owner to true, applied.single())
        composeRule.runOnIdle { button.onShortClick() }
        composeRule.waitUntil { applied.size == 2 }
        assertEquals(currentOwner to false, applied.last())
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    @Test fun `song confirmation keeps the captured local track when the binder changes`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val local = Song.makePlaceholder("local:2").copy(title = "Local recording")
        val replacement = Song.makePlaceholder("replacement").copy(title = "Another song")
        val binder = mutableStateOf<PlayerServiceModern.Binder?>(null)
        val menuState = MenuState()
        lateinit var dialog: DeleteSongDialog

        composeRule.setContent {
            CompositionLocalProvider(
                LocalAppearance provides appearance,
                LocalMenuState provides menuState,
                LocalPlayerServiceBinder provides binder.value,
            ) {
                dialog = DeleteSongDialog { if (binder.value == null) local else replacement }
                dialog.Render()
            }
        }
        composeRule.runOnIdle { dialog.onShortClick() }
        composeRule.runOnIdle { binder.value = mockk() }

        composeRule.onNodeWithText(
            context.getString(R.string.song_delete_local_target_confirmation, "Local recording"),
        ).assertIsDisplayed()

        composeRule.onNodeWithText(context.getString(R.string.common_action_cancel)).performClick()
        composeRule.runOnIdle { dialog.onShortClick() }
        composeRule.onNodeWithText(
            context.getString(
                R.string.song_delete_target_confirmation,
                replacement.title,
                context.getString(R.string.song_delete_confirmation),
            ),
        ).assertIsDisplayed()
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    @Test fun `library cleanup confirms the opening selection and reports done after its batch`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val first = Song.makePlaceholder("first")
        var songs = listOf(first)
        var collection = BuiltInPlaylist.Favorites
        var selectionActive = true
        lateinit var dialog: SmartTrash
        val owner = ProfileStorageIdentity("profile", "generation")
        val removed = AtomicReference<List<String>>()
        val completed = AtomicBoolean(false)
        val finishWrite = CompletableDeferred<Unit>()
        val songTable = mockk<SongTable>()
        coEvery { songTable.unlikeByIds(any()) } coAnswers {
            removed.set(firstArg())
            finishWrite.await()
            1
        }
        mockkStatic(::appContext)
        every { appContext() } returns context
        mockkObject(Database, Toaster, ProfileWorkOwner)
        every { ProfileWorkOwner.capture(context) } returns owner
        every { ProfileWorkOwner.isBound(context, owner) } returns true
        every { Database.songTable } returns songTable
        coEvery { Database.awaitWriteBatch<Unit>(any(), any()) } coAnswers {
            secondArg<suspend Database.() -> Unit>().invoke(Database)
        }
        coEvery { Database.transaction(any()) } coAnswers {
            firstArg<suspend Database.() -> Unit>().invoke(Database)
        }
        every { Toaster.done() } answers { completed.set(true) }
        try {
            composeRule.setContent {
                CompositionLocalProvider(LocalAppearance provides appearance) {
                    dialog = SmartTrash({ collection }, { songs }, { selectionActive })
                    dialog.Render()
                }
            }
            composeRule.runOnIdle {
                dialog.onShortClick()
                collection = BuiltInPlaylist.All
                songs = listOf(first, Song.makePlaceholder("second"))
                selectionActive = false
            }
            composeRule.onNodeWithText(
                context.getString(R.string.library_cleanup_selected_favorites_confirmation, 1),
            ).assertIsDisplayed()
            composeRule.onNodeWithText(context.getString(R.string.common_action_remove)).performClick()
            val mainLooper = shadowOf(Looper.getMainLooper())
            composeRule.waitUntil(5_000) {
                mainLooper.idle()
                removed.get() != null
            }
            assertEquals(listOf(first.id), removed.get())
            assertTrue(!completed.get())
            finishWrite.complete(Unit)
            composeRule.waitUntil(5_000) {
                mainLooper.idle()
                completed.get()
            }
        } finally {
            finishWrite.complete(Unit)
            unmockkObject(Database, Toaster, ProfileWorkOwner)
            unmockkStatic(::appContext)
        }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    @Test fun `download all caller keeps a short heading count question and download action`() {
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
    @Test fun `batch confirms only retryable songs and rechecks the captured targets before starting`() {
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
    @Test fun `download retries retain the opening songs until accepted and discard a changed owner`() {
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
    @Test fun `offline collection confirms without a player or network batch counter`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val songs = listOf(Song.makePlaceholder("cached-first"), Song.makePlaceholder("cached-second"))
        val profile = ProfileStorageIdentity("profile", "generation")
        val owner = ProfileDownloadCommands(profile, profile)
        val admitted = AtomicBoolean(false)
        lateinit var dialog: DownloadAllSongsDialog
        mockkStatic(::appContext, ::runAdmittedDownloadBatch)
        mockkObject(ProfileDownloadCommands.Companion, NetworkQualityHelper, Toaster, MyDownloadHelper)
        try {
            every { appContext() } returns context
            every { ProfileDownloadCommands.capture(context) } returns owner
            every { MyDownloadHelper.downloads } returns kotlinx.coroutines.flow.MutableStateFlow(emptyMap())
            every { NetworkQualityHelper.isNetworkConnected(context) } returns false
            every { Toaster.noInternet() } just Runs
            every { MyDownloadHelper.startBatchDownload(any()) } just Runs
            coEvery { runAdmittedDownloadBatch(context, songs, owner, online = false) } coAnswers {
                admitted.set(true)
            }

            composeRule.setContent {
                CompositionLocalProvider(LocalAppearance provides appearance, LocalPlayerServiceBinder provides null) {
                    dialog = DownloadAllSongsDialog.forCollection { songs }
                    dialog.Render()
                }
            }
            composeRule.runOnIdle { dialog.onShortClick() }
            composeRule.onNodeWithText(context.getString(R.string.downloads_title)).performClick()
            composeRule.waitUntil(5_000) { admitted.get() }
            composeRule.runOnIdle { assertTrue(!dialog.isActive) }
            io.mockk.verify(exactly = 0) { Toaster.noInternet() }
            io.mockk.verify(exactly = 0) { MyDownloadHelper.startBatchDownload(any()) }
            coVerify(exactly = 1) { runAdmittedDownloadBatch(context, songs, owner, online = false) }
        } finally {
            unmockkObject(ProfileDownloadCommands.Companion, NetworkQualityHelper, Toaster, MyDownloadHelper)
            unmockkStatic(::appContext, ::runAdmittedDownloadBatch)
        }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    @Test fun `artist download keeps failed and stopped targets through network loss without clearing cache or format`() {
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
    @Test fun `download removal confirms the captured target after selection clears`() {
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

    @Test fun `import confirmation does not abort its chain through dismissal`() {
        var started = 0
        var aborted = 0
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                ConfirmationDialog(
                    title = "Import backup",
                    text = "This backup belongs to another profile.",
                    confirmText = "Import",
                    cancelText = "Cancel",
                    onConfirm = { started++ },
                    onDismiss = { aborted++ },
                    dismissOnConfirm = false,
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Import").performClick()
        composeRule.runOnIdle {
            assertEquals(1, started)
            assertEquals(0, aborted)
        }
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.runOnIdle {
            assertEquals(1, started)
            assertEquals(1, aborted)
        }
    }

}
