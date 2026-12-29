package app.n_zik.android.app.shell

import android.os.Build
import androidx.annotation.OptIn as AndroidOptIn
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
import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.feature.player.screen.stats.LocalQualitySession
import app.n_zik.android.LocalPlayerSheetState
import app.n_zik.android.LocalTopBarOffset
import app.n_zik.android.MainActivity
import app.n_zik.android.design.glass.artwork.LocalPlayerArtworkObservation
import app.n_zik.android.design.glass.artwork.PlayerArtworkObservation
import app.n_zik.android.design.glass.dialog.GlassModalContent
import app.n_zik.android.design.glass.feedback.GlassRippleProvider
import app.n_zik.android.design.glass.material.systembars.GlassSystemBars
import app.n_zik.android.design.glass.material.systembars.visibleGlassSystemBars
import app.n_zik.android.design.glass.overlay.GlassMenuHostState
import app.n_zik.android.design.glass.overlay.GlassSceneContent
import app.n_zik.android.design.glass.overlay.LocalGlassMenuHost
import app.n_zik.android.design.glass.overlay.LocalGlassPlayerOverlayActive
import app.n_zik.android.design.glass.policy.GLASS_OPTICS_FADE_MILLIS
import app.n_zik.android.design.glass.policy.GlassRenderer
import app.n_zik.android.design.glass.policy.glassRenderer
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.feature.library.playlists.menu.import.LocalLibraryPlaylistImport
import app.n_zik.android.feature.library.playlists.menu.actions.LocalPlaylistAddChoice
import app.n_zik.android.feature.library.playlists.menu.actions.PlaylistActionsRequest
import app.n_zik.android.feature.library.playlists.menu.import.rememberLibraryPlaylistImportMenu
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.feature.player.video.menu.VideoItemMenu
import app.n_zik.android.app.navigation.rail.LocalSideRailScrollOrigin
import app.n_zik.android.app.navigation.dock.FloatingDockEnvironment
import app.n_zik.android.app.navigation.dock.LocalFloatingDock
import app.n_zik.android.feature.settings.components.common.controls.LocalSettingsFooterHeight
import app.n_zik.android.feature.settings.components.common.reset.LocalSettingsPlayerRestart
import app.n_zik.android.feature.settings.components.common.reset.LocalSettingsPlayerRestartState
import app.n_zik.android.feature.settings.components.common.reset.SettingsPlayerRestart
import app.n_zik.android.feature.settings.components.common.reset.SettingsPlayerRestartState
import app.n_zik.android.design.theme.appearanceBackground
import app.n_zik.android.design.loading.LocalShimmerClock
import app.n_zik.android.design.loading.LocalShimmerPalette
import app.n_zik.android.design.loading.ShimmerClock
import app.n_zik.android.feature.home.screen.header.LocalHomeHeaderMotionRegistry
import app.n_zik.android.feature.home.screen.header.LocalHomeTopMiniPlayerAnchor
import app.n_zik.android.design.state.persist.LocalPersistMap
import app.n_zik.android.app.navigation.policy.LocalMiniPlayerQueueRequest
import app.n_zik.android.app.navigation.policy.LocalPlaylistPickerNavigation
import app.n_zik.android.app.navigation.policy.LocalRevealScaffold
import app.n_zik.android.app.navigation.policy.ScaffoldScrollState
import app.n_zik.android.app.navigation.policy.navigateToPickedPlaylist
import app.n_zik.android.feature.player.options.PendingMiniPlayerAction
import app.n_zik.android.feature.player.screen.components.clips.ClipPanelHost
import app.n_zik.android.feature.player.screen.components.video.LocalPlayerMusicVideo
import app.n_zik.android.feature.player.screen.components.video.PlayerMusicVideo
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.feature.player.screen.components.video.ManualVideoSearchSheet
import app.n_zik.android.feature.player.screen.components.video.MusicVideoPresentation
import app.n_zik.android.feature.player.components.queue.LocalQueueSmartShuffle
import app.n_zik.android.feature.player.components.queue.rememberQueueSmartShuffle
import app.n_zik.android.feature.player.components.sheet.PlayerSheetState
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.LocalMonetCompat
import app.n_zik.android.playback.controls.LocalPlaybackPositionClock
import app.n_zik.android.playback.controls.currentMediaItemIdAsState

@Composable
@RequiresApi(Build.VERSION_CODES.O)
@AndroidOptIn(UnstableApi::class)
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
                    playerSheetState.isAboveCollapsed,
                LocalShimmerClock provides shimmerClock,
                LocalPlayerServiceBinder provides binder,
                LocalQualitySession provides binder?.service?.activePlaybackSources?.session,
                LocalSettingsPlayerRestart provides restartSettingsPlayer,
                LocalSettingsPlayerRestartState provides settingsPlayerRestartState,
                LocalPlaybackPositionClock provides positionClock,
                LocalPlayerArtworkObservation provides playerArtwork,
                LocalPlayerMusicVideo provides videoSession.takeUnless { pipState.value || MediaVisibility.hidden },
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
                SceneFeedback {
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
                            playerSheetState.isLayoutDismissed, playerSheetState.isAboveCollapsed,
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

                            VideoOverlays(videoSession, binder, offlineMode, menuState, navController)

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

@Composable
@RequiresApi(Build.VERSION_CODES.O)
@AndroidOptIn(UnstableApi::class)
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
private fun MainActivity.VideoOverlays(
    videoSession: PlayerMusicVideo,
    binder: PlayerServiceModern.Binder?,
    offlineMode: Boolean,
    menuState: MenuState,
    navController: NavHostController,
) {
    // Keep the fullscreen clip below the shared menu and dialog overlays.
    if (!pipState.value && !offlineMode && !MediaVisibility.hidden) {
        if (videoSession.selected && videoSession.fullscreen) {
            MusicVideoPresentation(videoSession, binder?.player, inPip = false)
        }
        videoSession.clip?.let { ClipPanelHost(it, binder) }
    }

    ManualVideoSearchSheet(
        query = videoSession.manualSearchQuery.takeUnless { pipState.value || MediaVisibility.hidden },
        onDismiss = { videoSession.manualSearchQuery = null },
        onVideoMenu = { video ->
            menuState.display {
                VideoItemMenu(navController = navController, mediaItem = video).MenuComponent()
            }
        },
    )
}

/** Read animated colors below the stable navigation, service and playback providers. */
@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun SceneFeedback(content: @Composable () -> Unit) {
    val palette = LocalAppearance.current.colorPalette
    val ink = palette.text
    CompositionLocalProvider(
        LocalRippleConfiguration provides remember(ink) { RippleConfiguration(color = ink) },
        LocalShimmerPalette provides palette,
    ) {
        GlassRippleProvider(content = content)
    }
}
