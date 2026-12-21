package app.n_zik.android.feature.player.screen.scene

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import app.n_zik.android.design.glass.actions.GlassActionCellHeight
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.feature.player.menu.PlayerMenu
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.feature.player.components.actions.PlayerActionSlot
import app.n_zik.android.feature.player.components.actions.PlayerBottomActionCellHeight
import app.n_zik.android.feature.settings.components.ui.ToolbarAction
import app.n_zik.android.feature.settings.components.ui.visibleActions
import app.n_zik.android.feature.player.options.QueueLoopType
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.feature.player.components.actions.ActionBar
import app.n_zik.android.feature.player.components.actions.playerActionBarActions
import app.n_zik.android.feature.player.screen.artwork.PlayerArtworkTransition
import app.n_zik.android.feature.player.screen.components.video.PlayerAudioVideoToggle
import app.n_zik.android.feature.player.screen.controls.PlayerBottomActionsSurface
import app.n_zik.android.feature.player.screen.controls.PlayerHeaderActions
import app.n_zik.android.feature.player.screen.overlay.PlayerOverlayRendering
import app.n_zik.android.feature.player.screen.overlay.PlayerOverlayState
import app.n_zik.android.data.settings.actionExpandedKey
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.core.configuration.isLandscape
import app.n_zik.android.playback.controls.mediaItems
import app.n_zik.android.data.settings.rememberPreference

internal class PlayerSceneActions(
    val audioVideoAction: PlayerActionSlot?,
    val topActions: @Composable (Boolean) -> Unit,
    val actionsBar: @Composable () -> Unit,
)

@UnstableApi
@OptIn(ExperimentalTextApi::class, ExperimentalFoundationApi::class, ExperimentalAnimationApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun BoxScope.rememberPlayerSceneActions(
    navController: NavController,
    menuState: MenuState,
    binder: PlayerServiceModern.Binder?,
    mediaItem: MediaItem,
    queue: PlayerQueueObservation,
    video: PlayerVideoState,
    header: PlayerHeaderActions,
    overlays: PlayerOverlayState,
    overlayRendering: PlayerOverlayRendering,
    transition: PlayerArtworkTransition,
    glassSettings: GlassSettings,
    rotateState: MutableState<Boolean>,
    rotationAngleState: State<Float>,
    discoverState: MutableState<Boolean>,
    queueLoopState: MutableState<QueueLoopType>,
    expandPlayerState: MutableState<Boolean>,
    isLandscape: Boolean,
    windowInsets: WindowInsets,
    preview: Boolean,
    onDismiss: () -> Unit,
): PlayerSceneActions {
    val rotationAngle by rotationAngleState

    val disableScrollingText by rememberPreference( disableScrollingTextKey, false )

    val showActionsInFullscreenLyrics by rememberPreference(actionExpandedKey, true)

    val topSlots = header.topSlots
    val hasExplicitTopSlots = header.hasExplicitTopSlots
    val showTopActionsBar = header.showTopActionsBar
    val activeTopSlots = header.activeTopSlots
    val movedActionIds = header.movedActionIds
    val showMenuInTopSlots = header.showMenuInTopSlots
    val showBottomAudioVideo = header.showBottomAudioVideo
    val toggleSession = video.toggleSession
    val showVideoMode = video.showVideoMode
    val openManualVideoSearch = video.openManualSearch
    val showQueueState = overlays.showQueue
    val showLyricsState = overlays.showLyrics
    val showVisualizerState = overlays.showVisualizer
    val showSleepTimerState = overlays.showSleepTimer
    var isShowingSleepTimerDialog by overlays.showSleepTimer
    val isShowingStandaloneLyrics = overlayRendering.standaloneLyrics
    val statsMenuControl = overlayRendering.statsMenuControl
    val artworkTransitionRunning = transition.artworkTransitionRunning
    val mediaItems by queue.mediaItemsState

    val audioVideoAction = if (showVideoMode && toggleSession != null) PlayerActionSlot(ToolbarAction.AUDIO_VIDEO.id) {
        PlayerAudioVideoToggle(
            toggleSession, onSearchManually = openManualVideoSearch, interactive = !preview,
            height = if (showBottomAudioVideo) PlayerBottomActionCellHeight else GlassActionCellHeight,
            bottomToolbar = showBottomAudioVideo,
        )
    } else null
    val playerActions = playerActionBarActions(
        navController = navController,
        mediaItem = mediaItem,
        showQueueState = showQueueState,
        rotateState = rotateState,
        showVisualizerState = showVisualizerState,
        showSleepTimerState = showSleepTimerState,
        showLyricsState = showLyricsState,
        discoverState = discoverState,
        queueLoopState = queueLoopState,
        expandPlayerState = expandPlayerState,
        onDismiss = onDismiss,
        statsMenuControl = statsMenuControl,
        topActionIds = movedActionIds,
        showBottomMenu = !showMenuInTopSlots,
        bottomAudioVideo = if (showBottomAudioVideo) audioVideoAction?.content else null,
    )
    val topActionsById = playerActions.associateBy { it.id }

    val topActions: @Composable (Boolean) -> Unit = { useTopPadding ->
        PlayerPortraitHeader(
            showTopActionsBar = activeTopSlots,
            actions = topSlots,
            placedActions = topActionsById,
            fixedSlots = hasExplicitTopSlots,
            topPadding = useTopPadding,
            showMenu = showMenuInTopSlots,
            windowInsets = if (isLandscape) WindowInsets(0, 0, 0, 0) else windowInsets,
            glassSettings = glassSettings,
            rotationAngle = rotationAngle,
            audioVideoAction = audioVideoAction,
            artworkTransitionRunning = artworkTransitionRunning,
            onDismiss = onDismiss,
            onOpenMenu = {
                menuState.display {
                    PlayerMenu(
                        navController = navController,
                        onDismiss = menuState::hide,
                        mediaItem = mediaItem,
                        binder = binder ?: return@display,
                        onClosePlayer = onDismiss,
                        onShowSleepTimer = {
                            isShowingSleepTimerDialog = true
                        },
                        disableScrollingText = disableScrollingText,
                        statsMenuControl = statsMenuControl,
                    )
                }
            },
        )
    }

    val actionsBar: @Composable () -> Unit = {
        val bottomActions = playerActions.filterNot { it.id in movedActionIds }
        val availableActions = if (isShowingStandaloneLyrics && !showActionsInFullscreenLyrics) {
            bottomActions.filter { it.id == ToolbarAction.MENU.id }
        } else bottomActions
        val modifier = if (glassSettings.enabled)
            Modifier.align(if (isLandscape) Alignment.BottomEnd else Alignment.BottomCenter) else Modifier
        PlayerBottomActionsSurface(availableActions, artworkTransitionRunning, modifier) { visibleActions ->
            ActionBar(
                mediaItems = mediaItems,
                showQueueState = showQueueState,
                showLyricsState = showLyricsState,
                playerActions = visibleActions,
            )
        }
    }

    return PlayerSceneActions(audioVideoAction, topActions, actionsBar)
}
