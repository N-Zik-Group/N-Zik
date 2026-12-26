package app.n_zik.android.app.shell

import app.n_zik.android.feature.player.screen.queue.rememberQueueHeight
import app.n_zik.android.feature.player.screen.queue.QueueSurface
import android.annotation.SuppressLint
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController

import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.design.glass.queue.LocalQueuePlayerBackdrop
import app.n_zik.android.design.menu.sheet.MenuDragHandleBar
import app.n_zik.android.feature.player.components.miniplayer.LocalMiniQueueCoverage
import app.n_zik.android.feature.player.components.queue.playerQueueUnderlayCovered
import app.n_zik.android.feature.player.components.queue.rememberPlayerQueueBackdrop
import app.n_zik.android.data.settings.queueLoopTypeKey
import app.n_zik.android.data.settings.queueTypeKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.feature.player.options.QueueLoopType
import app.n_zik.android.feature.player.options.QueueType

/** Shows the resizable queue above the page with its scrim and toolbar. */
@SuppressLint("SuspiciousIndentation")
@OptIn(ExperimentalTextApi::class, ExperimentalFoundationApi::class, ExperimentalAnimationApi::class)
@UnstableApi
@Composable
fun MiniPlayerQueueOverlay(
    showSheet: Boolean,
    navController: NavController,
    onDismiss: () -> Unit,
    onShowPlayer: () -> Unit,
    onVisibilityChange: (Boolean) -> Unit = {},
) {
    val reportCoverage = LocalMiniQueueCoverage.current
    val latestCoverage by rememberUpdatedState(reportCoverage)
    DisposableEffect(Unit) { onDispose { latestCoverage(false) } }
    val binder = LocalPlayerServiceBinder.current
    val queueType by rememberPreference(queueTypeKey, QueueType.Modern)
    val queueLoopState = rememberPreference(queueLoopTypeKey, QueueLoopType.Default)

    val visible = remember { mutableStateOf(false) }
    val isQueuePanelVisible by visible
    val queuePanelHeightFraction = rememberQueueHeight(showSheet, visible)
    val visibilityChanged by rememberUpdatedState(onVisibilityChange)
    SideEffect {
        visibilityChanged(isQueuePanelVisible)
        if (!isQueuePanelVisible) reportCoverage(false)
    }
    DisposableEffect(Unit) { onDispose { visibilityChanged(false) } }

    if (isQueuePanelVisible) {
        val scene = LocalQueuePlayerBackdrop.current
        val underlay = scene?.let { rememberPlayerQueueBackdrop(it) { queuePanelHeightFraction.value } }
        CompositionLocalProvider(LocalQueuePlayerBackdrop provides underlay) {
            Box(modifier = Modifier.fillMaxSize()) {
                QueueSurface(
                    navController, queueLoopState, queueType, queuePanelHeightFraction,
                    onDismiss = onDismiss,
                    onCoverageChange = { reportCoverage(playerQueueUnderlayCovered(false, true, queueType, it)) },
                    onDiscoverClick = { binder?.service?.toggleDiscover() },
                    onDestinationOpened = {},
                    onShowPlayer = {
                        onDismiss()
                        onShowPlayer()
                    },
                ) {
                    MenuDragHandleBar()
                }
            }
        } // Queue underlay
    }
}
