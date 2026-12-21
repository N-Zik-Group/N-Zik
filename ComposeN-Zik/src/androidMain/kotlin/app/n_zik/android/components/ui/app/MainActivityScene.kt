package app.n_zik.android.components.ui.app

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import app.n_zik.android.LocalBottomBarOffset
import app.n_zik.android.LocalDownloadHelper
import app.n_zik.android.LocalIsShowingLyrics
import app.n_zik.android.LocalIsShowingVisualizer
import app.n_zik.android.LocalPendingMiniPlayerAction
import app.n_zik.android.LocalPlayerAwareWindowInsets
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.LocalPlayerSheetState
import app.n_zik.android.LocalTopBarOffset
import app.n_zik.android.MainActivity
import app.n_zik.android.components.glass.artwork.LocalPlayerArtworkObservation
import app.n_zik.android.components.glass.artwork.PlayerArtworkObservation
import app.n_zik.android.components.glass.dialog.GlassModalContent
import app.n_zik.android.components.glass.feedback.GlassRippleProvider
import app.n_zik.android.components.glass.material.GlassSystemBars
import app.n_zik.android.components.glass.material.visibleGlassSystemBars
import app.n_zik.android.components.glass.overlay.GlassMenuHostState
import app.n_zik.android.components.glass.overlay.GlassSceneContent
import app.n_zik.android.components.glass.overlay.LocalGlassMenuHost
import app.n_zik.android.components.glass.overlay.LocalGlassPlayerOverlayActive
import app.n_zik.android.components.glass.policy.GLASS_OPTICS_FADE_MILLIS
import app.n_zik.android.components.glass.policy.GlassRenderer
import app.n_zik.android.components.glass.policy.glassRenderer
import app.n_zik.android.components.glass.policy.rememberGlassSettings
import app.n_zik.android.components.menu.playlist.LocalLibraryPlaylistImport
import app.n_zik.android.components.menu.playlist.LocalPlaylistAddChoice
import app.n_zik.android.components.menu.playlist.PlaylistActionsRequest
import app.n_zik.android.components.menu.playlist.rememberLibraryPlaylistImportMenu
import app.n_zik.android.components.menu.state.LocalMenuState
import app.n_zik.android.components.menu.state.MenuState
import app.n_zik.android.components.menu.video.VideoItemMenu
import app.n_zik.android.components.navigation.rail.LocalSideRailScrollOrigin
import app.n_zik.android.components.navigation.dock.FloatingDockEnvironment
import app.n_zik.android.components.navigation.dock.LocalFloatingDock
import app.n_zik.android.components.settings.common.controls.LocalSettingsFooterHeight
import app.n_zik.android.components.settings.common.reset.LocalSettingsPlayerRestart
import app.n_zik.android.components.settings.common.reset.LocalSettingsPlayerRestartState
import app.n_zik.android.components.settings.common.reset.SettingsPlayerRestart
import app.n_zik.android.components.settings.common.reset.SettingsPlayerRestartState
import app.n_zik.android.components.theme.appearanceBackground
import app.n_zik.android.components.ui.loading.LocalShimmerClock
import app.n_zik.android.components.ui.loading.LocalShimmerPalette
import app.n_zik.android.components.ui.loading.ShimmerClock
import app.n_zik.android.components.ui.screens.home.header.LocalHomeHeaderMotionRegistry
import app.n_zik.android.components.ui.screens.home.header.LocalHomeTopMiniPlayerAnchor
import app.n_zik.android.compose.persist.LocalPersistMap
import app.n_zik.android.core.navigation.LocalMiniPlayerQueueRequest
import app.n_zik.android.core.navigation.LocalPlaylistPickerNavigation
import app.n_zik.android.core.navigation.LocalRevealScaffold
import app.n_zik.android.core.navigation.ScaffoldScrollState
import app.n_zik.android.core.navigation.navigateToPickedPlaylist
import app.n_zik.android.enums.player.PendingMiniPlayerAction
import app.n_zik.android.ui.screens.player.components.ClipPanelHost
import app.n_zik.android.ui.screens.player.components.LocalPlayerMusicVideo
import app.n_zik.android.ui.screens.player.components.ManualVideoSearchSheet
import app.n_zik.android.ui.screens.player.components.MusicVideoPresentation
import app.n_zik.android.components.player.queue.LocalQueueSmartShuffle
import app.n_zik.android.components.player.queue.rememberQueueSmartShuffle
import app.n_zik.android.components.player.sheet.PlayerSheetState
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.utils.LocalMonetCompat
import app.n_zik.android.utils.player.LocalPlaybackPositionClock
import app.n_zik.android.utils.player.currentMediaItemIdAsState

@Composable
@RequiresApi(Build.VERSION_CODES.O)
@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
internal fun MainActivity.MainActivityScene(
    offlineMode: Boolean,
    menuState: MenuState,
    glassMenuHost: GlassMenuHostState,
    navController: NavHostController,
    playerSheetState: PlayerSheetState,
    playerAwareWindowInsets: WindowInsets,
    windowsInsets: WindowInsets,
    appearance: Appearance,
    playerArtwork: PlayerArtworkObservation,
    shimmerClock: ShimmerClock,
    scaffoldScroll: ScaffoldScrollState,
    topMiniPlayer: MainActivityTopMiniPlayer,
    pageDock: FloatingDockEnvironment,
    restartSettingsPlayer: SettingsPlayerRestart,
    settingsPlayerRestartState: SettingsPlayerRestartState,
    reportSettingsFooterHeight: (String, Int) -> Unit,
    pendingMiniPlayerAction: MutableState<PendingMiniPlayerAction?>,
    isShowingLyrics: MutableState<Boolean>,
    isShowingVisualizer: MutableState<Boolean>,
    topBarOffsetState: MutableState<Float>,
    bottomBarOffsetState: MutableState<Float>,
    showQueueOverlay: () -> Boolean,
    openQueueOverlay: () -> Unit,
    playerQueue: @Composable (Boolean, (Boolean) -> Unit, Player?, String?) -> Unit,
) {
    val binder = binder
    MainActivityVideoScene(binder, pipState, playerSheetState, offlineMode) { videoSession, positionClock ->
        val playlistActions = remember { mutableStateOf<PlaylistActionsRequest?>(null) }
        CompositionLocalProvider(LocalGlassMenuHost provides glassMenuHost) {
            val queueSmartShuffle = rememberQueueSmartShuffle(binder)
            val importMenu = rememberLibraryPlaylistImportMenu(offlineMode)
            CompositionLocalProvider(
                LocalMenuState provides menuState,
                LocalLibraryPlaylistImport provides importMenu,
                LocalQueueSmartShuffle provides queueSmartShuffle,
                LocalPlaylistAddChoice provides { playlistActions.value = it },
                LocalIndication provides ripple(bounded = true),
                LocalGlassPlayerOverlayActive provides
                    (!playerSheetState.isDismissed && !playerSheetState.isCollapsed),
                LocalRippleConfiguration provides LocalAppearance.current.colorPalette.text.let { color ->
                    remember(color) { RippleConfiguration(color = color) }
                },
                LocalShimmerClock provides shimmerClock,
                LocalShimmerPalette provides LocalAppearance.current.colorPalette,
                LocalPlayerServiceBinder provides binder,
                LocalSettingsPlayerRestart provides restartSettingsPlayer,
                LocalSettingsPlayerRestartState provides settingsPlayerRestartState,
                LocalPlaybackPositionClock provides positionClock,
                LocalPlayerArtworkObservation provides playerArtwork,
                LocalPlayerMusicVideo provides videoSession.takeUnless { pipState.value },
                LocalFloatingDock provides pageDock,
                LocalSideRailScrollOrigin provides scaffoldScroll.sideRailScrollOrigin,
                LocalHomeTopMiniPlayerAnchor provides topMiniPlayer.homeAnchor,
                LocalHomeHeaderMotionRegistry provides scaffoldScroll.homeHeaderMotionRegistry,
                LocalPlayerAwareWindowInsets provides playerAwareWindowInsets,
                LocalSettingsFooterHeight provides reportSettingsFooterHeight,
                LocalDownloadHelper provides downloadHelper,
                LocalPlayerSheetState provides playerSheetState,
                LocalMonetCompat provides monet,
                LocalPersistMap provides persistMap,
                LocalPendingMiniPlayerAction provides pendingMiniPlayerAction,
                LocalMiniPlayerQueueRequest provides
                    openQueueOverlay,
                LocalPlaylistPickerNavigation provides { id, onDevice ->
                    navigateToPickedPlaylist(navController, id, onDevice)
                },
                LocalIsShowingLyrics provides isShowingLyrics,
                LocalIsShowingVisualizer provides isShowingVisualizer,
                LocalTopBarOffset provides topBarOffsetState,
                LocalBottomBarOffset provides bottomBarOffsetState,
                LocalRevealScaffold provides scaffoldScroll.revealOnNavigation,
            ) {
                GlassRippleProvider {
                    val sceneGlassSettings = rememberGlassSettings()
                    var toastNeedsLiveBackdrop by remember { mutableStateOf(false) }
                    var miniQueueMounted by remember { mutableStateOf(false) }
                    val miniQueueVisible = showQueueOverlay() || miniQueueMounted
                    val sheetPlayer = binder?.player
                    val currentMediaId = sheetPlayer?.currentMediaItemIdAsState(key1 = sheetPlayer)?.value
                    val systemBarAlpha = animateFloatAsState(
                        targetValue = if (playerSheetState.isAboveCollapsed || miniQueueVisible) 0f else 1f,
                        animationSpec = tween(GLASS_OPTICS_FADE_MILLIS),
                        label = "systemBarGlass",
                    )
                    // Keep the backdrop alive through the last frame without recomposing the scene on every tick.
                    val systemBarsHidden by remember(systemBarAlpha) { derivedStateOf { systemBarAlpha.value <= 0f } }
                    val systemBars = visibleGlassSystemBars(
                        sceneGlassSettings,
                        overlayActive = systemBarsHidden,
                        fullscreen = pipState.value || (!offlineMode && videoSession.selected && videoSession.fullscreen),
                    )
                    val captureScene = sceneGlassSettings.enabled && glassRenderer(sceneGlassSettings) != GlassRenderer.Tint
                    GlassSceneContent(
                        glassMenuHost,
                        enabled = captureScene,
                        needsLiveBackdrop = toastNeedsLiveBackdrop || miniQueueVisible ||
                            (captureScene && systemBars.any { it.mode.hasMaterial }),
                        refreshKey = listOf(
                            currentMediaId, appearance.colorPalette,
                            navController.currentBackStackEntryAsState().value?.id,
                            playerSheetState.isDismissed, playerSheetState.isCollapsed,
                            playerSheetState.isExpanded,
                            isShowingLyrics.value, isShowingVisualizer.value,
                        ),
                        modifier = Modifier.appearanceBackground(),
                    ) {
                        GlassModalContent(
                            glassMenuHost,
                            focusSessionKey = navController.currentBackStackEntryAsState().value?.id,
                        ) {
                            playerQueue(miniQueueVisible, { miniQueueMounted = it }, sheetPlayer, currentMediaId)

                            // Keep the fullscreen clip below the shared menu and dialog overlays.
                            if (!pipState.value && !offlineMode) {
                                if (videoSession.selected && videoSession.fullscreen) {
                                    MusicVideoPresentation(videoSession, binder?.player, inPip = false)
                                }
                                videoSession.clip?.let { ClipPanelHost(it, binder) }
                            }

                            ManualVideoSearchSheet(
                                query = videoSession.manualSearchQuery.takeUnless { pipState.value },
                                onDismiss = { videoSession.manualSearchQuery = null },
                                onVideoMenu = { video ->
                                    menuState.display {
                                        VideoItemMenu(navController = navController, mediaItem = video).MenuComponent()
                                    }
                                },
                            )

                            val menuSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
                            AppAppearanceMenu(menuState, menuSheetState)
                            AppPlaylistActionsHost(menuState, playlistActions, importMenu)
                        }
                    }
                    if (systemBars.isNotEmpty()) {
                        GlassSystemBars(systemBars, sceneGlassSettings, glassMenuHost) { systemBarAlpha.value }
                    }
                    AppGlassOverlayScene(
                        host = glassMenuHost,
                        toastNeedsLiveBackdrop = toastNeedsLiveBackdrop,
                        onToastPresenceChanged = { toastNeedsLiveBackdrop = it },
                        windowsInsets = windowsInsets,
                    )
                }
            }
        }
    }
}
