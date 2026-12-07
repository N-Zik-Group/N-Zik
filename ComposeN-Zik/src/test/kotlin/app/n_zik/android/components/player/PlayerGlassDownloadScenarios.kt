package app.n_zik.android.components.player

import android.app.Application
import android.net.Uri
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.enums.MiniPlayerButton
import app.n_zik.android.ui.screens.player.MiniPlayerSlotButton
import app.n_zik.android.R
import app.n_zik.android.LocalDownloadHelper
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.utils.DOWNLOAD_STATE_ABSENT
import app.n_zik.android.utils.getDownloadState
import app.n_zik.android.components.glass.GlassSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import androidx.compose.ui.test.junit4.ComposeContentTestRule

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class PlayerGlassDownloadScenarios(
    private val compose: ComposeContentTestRule,
    private val settings: GlassSettings,
) {

    fun `missing download shows Download and a completed record only applies to its own song`() {
        val request = DownloadRequest.Builder("saved", Uri.parse("https://example.com/saved")).build()
        val completed = Download(request, Download.STATE_COMPLETED, 0L, 0L, 0L, Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE)
        val records = MutableStateFlow(mapOf("saved" to completed))
        val helper = mockk<MyDownloadHelper>()
        every { helper.downloads } returns records
        every { helper.getDownload(any()) } answers {
            val id = firstArg<String>()
            records.map { it[id] }
        }
        val track = mutableStateOf("saved")
        var observed = DOWNLOAD_STATE_ABSENT
        compose.setContent {
            CompositionLocalProvider(LocalDownloadHelper provides helper) {
                PlayerGlassActionAppearance.AppearanceProvider {
                    val state = getDownloadState(track.value)
                    SideEffect { observed = state }
                    PlayerDownloadAction({}, {}, R.drawable.download, Color.White, downloadState = state)
                }
            }
        }
        val context = ApplicationProvider.getApplicationContext<Application>()
        compose.onNodeWithContentDescription(context.getString(R.string.downloads_action_remove)).assertExists()
        compose.runOnIdle { track.value = "missing" }
        val label = context.getString(R.string.downloads_title)
        compose.onNodeWithContentDescription(label).assert(SemanticsMatcher("hold describes the download action") {
            it.config.getOrNull(SemanticsActions.OnLongClick)?.label == label
        })
        compose.runOnIdle { assertEquals(DOWNLOAD_STATE_ABSENT, observed) }
    }

    fun `player controls only start resumable downloads and keep local actions available offline`() {
        for (canCancel in listOf(false, true)) for (online in listOf(false, true)) {
            for (state in listOf(DOWNLOAD_STATE_ABSENT, Download.STATE_STOPPED, Download.STATE_FAILED)) {
                assertEquals(online, playerDownloadActionEnabled(state, online, canCancelActive = canCancel))
            }
            assertTrue(playerDownloadActionEnabled(Download.STATE_COMPLETED, online, canCancelActive = canCancel))
            assertFalse(playerDownloadActionEnabled(Download.STATE_REMOVING, online, canCancelActive = canCancel))
            for (state in listOf(Download.STATE_QUEUED, Download.STATE_DOWNLOADING, Download.STATE_RESTARTING)) {
                assertEquals(canCancel, playerDownloadActionEnabled(state, online, canCancelActive = canCancel))
            }
        }
    }

    fun `offline mode exposes manual downloads only for a cached track or a completed copy`() {
        val absent = DOWNLOAD_STATE_ABSENT
        assertTrue(playerDownloadActionVisible(absent, offlineMode = false, cached = false))
        assertFalse(playerDownloadActionVisible(absent, offlineMode = true, cached = false))
        assertTrue(playerDownloadActionVisible(absent, offlineMode = true, cached = true))
        assertTrue(playerDownloadActionEnabled(absent, online = false, canCancelActive = false, cached = true))
        assertTrue(playerDownloadActionVisible(Download.STATE_COMPLETED, offlineMode = true, cached = false))
        assertTrue(playerDownloadActionEnabled(Download.STATE_COMPLETED, online = false, canCancelActive = false))
        for (state in listOf(Download.STATE_FAILED, Download.STATE_STOPPED, Download.STATE_REMOVING)) {
            assertFalse(playerDownloadActionVisible(state, offlineMode = true, cached = true))
            assertFalse(playerDownloadActionEnabled(state, online = false, canCancelActive = true, cached = true))
        }
    }

    fun `mini player describes removal and disables a queued download`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val records = MutableStateFlow(listOf("saved" to Download.STATE_COMPLETED, "queued" to Download.STATE_QUEUED)
            .associate { (id, state) ->
                val request = DownloadRequest.Builder(id, Uri.parse("https://example.com/$id")).build()
                id to Download(request, state, 0L, 0L, 0L, Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE)
            })
        val helper = mockk<MyDownloadHelper>()
        every { helper.downloads } returns records
        every { helper.getDownload(any()) } answers {
            val id = firstArg<String>()
            records.map { it[id] }
        }
        val player = mockk<Player>(relaxed = true)
        val track = mutableStateOf("saved")
        compose.setContent {
            CompositionLocalProvider(LocalDownloadHelper provides helper) {
                PlayerGlassActionAppearance.AppearanceProvider {
                    MiniPlayerSlotButton(
                        button = MiniPlayerButton.Download, likeState = null,
                        controlsColorTextState = rememberUpdatedState(Color.White), rotationAngle = 0f,
                        onLikeClick = {}, onAudioOutputClick = {}, onShowPlayer = {},
                        mediaItem = MediaItem.Builder().setMediaId(track.value).build(),
                        context = context, player = player, binder = null, effectRotationEnabled = false,
                        isRotated = false, onRotatedChange = {}, pendingAction = null, navController = null,
                        onClosePlayer = {},
                    )
                }
            }
        }
        val removeLabel = context.getString(R.string.downloads_action_remove)
        compose.onNodeWithContentDescription(removeLabel).assert(SemanticsMatcher("hold describes removal") {
            it.config.getOrNull(SemanticsActions.OnLongClick)?.label == removeLabel
        })
        compose.runOnIdle { track.value = "queued" }
        compose.onNodeWithContentDescription(context.getString(R.string.downloads_state_queued)).assertIsNotEnabled()
    }

    fun `download and cancel keep their press targets and expose state information in each player layout`() {
        val layout = mutableStateOf(0)
        val state = mutableStateOf(Download.STATE_FAILED)
        var starts = 0
        var cancels = 0
        compose.setContent {
            PlayerGlassActionAppearance.AppearanceProvider(RoundedCornerShape(12.dp)) {
                val action = PlayerActionSlot("download") {
                    PlayerDownloadAction(
                        onClick = { starts++ },
                        onCancelButtonClicked = { cancels++ },
                        icon = R.drawable.download,
                        color = Color.White,
                        modifier = Modifier.size(24.dp),
                        downloadState = state.value,
                    )
                }
                if (layout.value == 0) action.content()
                else PlayerActionToolbar(
                    listOf(action),
                    settings = settings.copy(enabled = layout.value == 2),
                )
            }
        }

        val context = ApplicationProvider.getApplicationContext<Application>()
        for (mode in 0..2) {
            compose.runOnIdle { layout.value = mode; state.value = Download.STATE_FAILED }
            val failed = context.getString(R.string.downloads_failed)
            compose.onNodeWithContentDescription(failed)
                .assert(SemanticsMatcher("download hold shows the failed state") {
                    it.config.getOrNull(SemanticsActions.OnLongClick)?.label == failed
                })
                .performTouchInput { click() }
            compose.runOnIdle { state.value = Download.STATE_QUEUED }
            val queued = context.getString(R.string.downloads_state_queued)
            compose.onNodeWithContentDescription(queued)
                .assert(SemanticsMatcher("download hold shows the queued state") {
                    it.config.getOrNull(SemanticsActions.OnLongClick)?.label == queued
                })
                .performTouchInput { click() }
        }
        assertEquals(3, starts)
        assertEquals(3, cancels)
    }

    fun `download queues and active progress cancel once while completed icon invokes download`() {
        val state = mutableStateOf(Download.STATE_QUEUED)
        val glass = mutableStateOf(true)
        var downloads = 0
        var cancellations = 0
        compose.setContent {
            PlayerGlassActionAppearance.AppearanceProvider {
                PlayerActionToolbar(listOf(PlayerActionSlot("download") {
                    PlayerDownloadAction({ downloads++ }, { cancellations++ }, R.drawable.download,
                        Color.White, Modifier.size(24.dp), downloadState = state.value)
                }), settings = settings.copy(enabled = glass.value))
            }
        }
        for (enabled in listOf(true, false)) {
            compose.runOnIdle { glass.value = enabled }
            for (value in listOf(Download.STATE_QUEUED, Download.STATE_DOWNLOADING, Download.STATE_RESTARTING,
                Download.STATE_COMPLETED)) {
                compose.runOnIdle { state.value = value }
                compose.onAllNodes(hasClickAction()).assertCountEquals(1)
                compose.onAllNodes(hasClickAction())[0].performTouchInput { click() }
            }
        }
        compose.runOnIdle { assertEquals(2, downloads); assertEquals(6, cancellations) }
    }
}
