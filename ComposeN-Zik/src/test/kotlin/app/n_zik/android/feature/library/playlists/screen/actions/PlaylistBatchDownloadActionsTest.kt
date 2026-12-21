package app.n_zik.android.feature.library.playlists.screen.actions

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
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
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.presence.DialogPresenceAnimationScenarios
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class PlaylistBatchDownloadActionsTest {
    @get:Rule val compose = createComposeRule()

    private val initialTransfers = MyDownloadHelper.downloads.value

    @After
    fun restoreTransfers() {
        MyDownloadHelper.downloads.value = initialTransfers
    }

    @Test
    fun `only the exact recovering attempt enables the toolbar and survives selection`() {
        val track = song("recovering")
        val healthy = song("healthy")
        val transfers = listOf(track, healthy).associate { it.key to completedTransfer(it.key) }
        MyDownloadHelper.downloads.value = transfers
        val displayed = mutableStateOf(transfers)
        val recovery = MyDownloadHelper.recoveringDownloads
        val initial = recovery.value
        val pending = mutableStateOf<List<Innertube.SongItem>?>(null)
        val actions = PlaylistBatchDownloads(pending, mutableStateOf(null))
        val tracks = listOf(track, healthy)
        lateinit var download: MenuIcon
        try {
            val active = mapOf(track.key to transfers.getValue(track.key))
            recovery.value = active
            compose.setContent {
                val action = actions.downloadAction(false, tracks, emptyList(), displayed.value, { tracks }, { true })
                SideEffect { download = action }
            }
            compose.runOnIdle {
                assertTrue(download.isEnabled)
                download.onShortClick()
                assertEquals(listOf(track), pending.value)
            }
            fun awaitEnabled(enabled: Boolean) {
                compose.waitUntil(5_000) {
                    // The recovery flow updates Compose state from the data dispatcher.
                    compose.runOnUiThread { Snapshot.sendApplyNotifications() }
                    compose.mainClock.advanceTimeByFrame()
                    compose.waitForIdle()
                    recovery.subscriptionCount.value > 0 && download.isEnabled == enabled
                }
            }
            awaitEnabled(true)
            recovery.value = emptyMap()
            awaitEnabled(false)
            recovery.value = active
            awaitEnabled(true)
            compose.runOnIdle {
                val replacement = transfers + (track.key to completedTransfer(track.key))
                MyDownloadHelper.downloads.value = replacement
                displayed.value = replacement
            }
            compose.runOnIdle { assertFalse(download.isEnabled) }
        } finally {
            recovery.value = initial
        }
    }

    @Test
    fun `batch commands follow the loaded tracks and a subsequent selection`() {
        val firstDownload = song("first-download")
        val firstDelete = song("first-delete")
        val secondDownload = song("second-download")
        val secondDelete = song("second-delete")
        val targetTracks = mutableStateOf(emptyList<Innertube.SongItem>())
        val currentRoute = mutableStateOf(true)
        val pendingDownload = mutableStateOf<List<Innertube.SongItem>?>(null)
        val pendingDelete = mutableStateOf<PlaylistDownloadRemoval?>(null)
        val actions = PlaylistBatchDownloads(pendingDownload, pendingDelete)
        val transfers = listOf(firstDelete, secondDelete).associate { it.key to completedTransfer(it.key) }
        MyDownloadHelper.downloads.value = transfers
        lateinit var download: MenuIcon
        lateinit var delete: MenuIcon

        compose.setContent {
            val currentTracks = targetTracks.value
            val downloadAction = actions.downloadAction(
                toolbarLoading = currentTracks.isEmpty(),
                actionSongs = currentTracks,
                dislikedSongs = emptyList(),
                downloadsMapState = transfers,
                playableSelection = { currentTracks },
                ownsBrowse = { currentRoute.value },
            )
            val deleteAction = actions.deleteAction(
                toolbarLoading = currentTracks.isEmpty(),
                actionSongs = currentTracks,
                downloadsMapState = transfers,
                selectedSongs = { currentTracks },
                ownsBrowse = { currentRoute.value },
            )
            SideEffect {
                download = downloadAction
                delete = deleteAction
            }
        }

        compose.runOnIdle {
            assertFalse(download.isEnabled)
            assertFalse(delete.isEnabled)
            targetTracks.value = listOf(firstDownload, firstDelete, secondDownload, secondDelete)
        }

        lateinit var retainedDownload: MenuIcon
        lateinit var retainedDelete: MenuIcon
        compose.runOnIdle {
            retainedDownload = download
            retainedDelete = delete
            retainedDownload.onShortClick()
            retainedDelete.onShortClick()
            assertEquals(listOf(firstDownload, secondDownload), pendingDownload.value)
            assertEquals(listOf(firstDelete, secondDelete), pendingDelete.value?.songs)
            targetTracks.value = listOf(secondDownload, secondDelete)
        }

        compose.runOnIdle {
            retainedDownload.onShortClick()
            retainedDelete.onShortClick()
            assertEquals(listOf(secondDownload), pendingDownload.value)
            assertEquals(listOf(secondDelete), pendingDelete.value?.songs)
            currentRoute.value = false
            pendingDownload.value = null
            pendingDelete.value = null
            retainedDownload.onShortClick()
            retainedDelete.onShortClick()
            assertNull(pendingDownload.value)
            assertNull(pendingDelete.value)
        }
    }

    @Test
    fun `a reopened delete confirmation ignores the previous click and consumes its own request`() {
        val track = song("delete")
        val missingTrack = song("removed-elsewhere")
        val selection = listOf(track, missingTrack)
        val pendingDownload = mutableStateOf<List<Innertube.SongItem>?>(null)
        val pendingDelete = mutableStateOf<PlaylistDownloadRemoval?>(null)
        val actions = PlaylistBatchDownloads(pendingDownload, pendingDelete)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val menu = MenuState()
        val animation = DialogPresenceAnimationScenarios(compose)
        val profile = ProfileStorageIdentity("profile", "generation")
        val owner = ProfileDownloadCommands(profile, profile)
        val transfers = MutableStateFlow(selection.associate { it.key to completedTransfer(it.key) })
        mockkObject(MyDownloadHelper, ProfileDownloadCommands.Companion, Toaster)
        try {
            every { MyDownloadHelper.downloads } returns transfers
            every { ProfileDownloadCommands.capture(context) } returns owner
            coEvery { MyDownloadHelper.requestDownloadRemoval(context, any(), owner) } returns Unit
            every { Toaster.s(R.string.library_cleanup_download_removal_requested) } just Runs
            compose.mainClock.autoAdvance = false
            lateinit var deleteAction: MenuIcon
            animation.content {
                val action = actions.deleteAction(
                    toolbarLoading = false,
                    actionSongs = selection,
                    downloadsMapState = transfers.value,
                    selectedSongs = { selection },
                    ownsBrowse = { true },
                )
                SideEffect { deleteAction = action }
                actions.Confirmations(menu, context, ownsBrowse = { true })
            }
            val firstRequest = compose.runOnIdle {
                deleteAction.onShortClick()
                requireNotNull(pendingDelete.value)
            }
            animation.advance()

            val confirm = compose.onNodeWithText(context.getString(R.string.common_action_delete))
            val previousClick = requireNotNull(confirm.fetchSemanticsNode().config[SemanticsActions.OnClick].action)
            val cancel = compose.onNodeWithText(context.getString(R.string.common_action_cancel))
            val previousCancel = requireNotNull(cancel.fetchSemanticsNode().config[SemanticsActions.OnClick].action)
            compose.runOnIdle {
                // Keep the first presentation interactive until both retained callbacks have run.
                previousCancel()
                assertNull(pendingDelete.value)
                deleteAction.onShortClick()
                val nextRequest = requireNotNull(pendingDelete.value)
                assertEquals(firstRequest.songs, nextRequest.songs)
                assertNotSame(firstRequest, nextRequest)
                previousClick()
                assertSame(nextRequest, pendingDelete.value)
                previousCancel()
                assertSame(nextRequest, pendingDelete.value)
                transfers.value = mapOf(track.key to completedTransfer(track.key))
            }
            animation.advance()
            confirm.performClick()
            compose.runOnIdle { assertNull(pendingDelete.value) }
            coVerify(timeout = 5_000, exactly = 1) {
                MyDownloadHelper.requestDownloadRemoval(context, match { it.mediaId == track.key }, owner)
            }
            coVerify(exactly = 0) {
                MyDownloadHelper.requestDownloadRemoval(context, match { it.mediaId == missingTrack.key }, owner)
            }
            verify(timeout = 5_000, exactly = 1) { Toaster.s(R.string.library_cleanup_download_removal_requested) }
        } finally {
            unmockkObject(MyDownloadHelper, ProfileDownloadCommands.Companion, Toaster)
        }
    }

    private fun song(id: String) = Innertube.SongItem(
        info = Innertube.Info(name = id, endpoint = NavigationEndpoint.Endpoint.Watch(videoId = id)),
        authors = null,
        album = null,
        durationText = "3:00",
        thumbnail = null,
        explicit = false,
    )

    private fun completedTransfer(id: String): Download {
        val request = DownloadRequest.Builder(id, Uri.parse("https://example.com/$id")).build()
        return Download(request, Download.STATE_COMPLETED, 0L, 0L, 0L, Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE)
    }
}
