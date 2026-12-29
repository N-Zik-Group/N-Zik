package app.n_zik.android.app.shell

import kotlin.math.roundToInt
import android.os.Build
import androidx.annotation.OptIn as AndroidOptIn
import androidx.annotation.RequiresApi
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player as Media3Player
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import app.n_zik.android.LocalPendingMiniPlayerAction
import app.n_zik.android.MainActivity
import app.n_zik.android.feature.library.songs.dialog.lyrics.PlayerLyricsDialogHost
import app.n_zik.android.app.navigation.dock.FloatingDockEnvironment
import app.n_zik.android.app.navigation.dock.FloatingDockGeometry
import app.n_zik.android.app.navigation.dock.LocalCompactMiniPlayerProgressProvider
import app.n_zik.android.app.navigation.dock.floatingMiniStandaloneInset
import app.n_zik.android.app.navigation.graph.isMiniplayerHiddenRoute
import app.n_zik.android.feature.player.components.artwork.PaletteFade
import app.n_zik.android.feature.player.components.layout.FullPlayerContent
import app.n_zik.android.feature.player.components.layout.resolvePlayerSheetMediaPresence
import app.n_zik.android.feature.player.components.layout.shouldComposePlayerSheet
import app.n_zik.android.feature.player.components.miniplayer.landscapeMiniPlayerBottomPadding
import app.n_zik.android.feature.player.components.miniplayer.showMiniplayerIfDismissed
import app.n_zik.android.feature.player.components.sheet.CustomBottomSheet
import app.n_zik.android.feature.listentogether.session.guest.ListenTogetherGuestGuardPlayer
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.feature.listentogether.session.guest.shouldDisablePlayerSheetDismiss
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.feature.player.screen.miniplayer.MiniPlayer
import app.n_zik.android.feature.player.screen.scene.Player
import app.n_zik.android.feature.player.components.sheet.PlayerSheetState
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.data.settings.disableClosingPlayerSwipingDownKey
import app.n_zik.android.app.intents.entry.intent
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.toast.trackToastObstruction

@Composable
@NonRestartableComposable
@RequiresApi(Build.VERSION_CODES.O)
@AndroidOptIn(UnstableApi::class)
@OptIn(ExperimentalAnimationApi::class, ExperimentalFoundationApi::class, ExperimentalTextApi::class)
internal fun MainActivity.MainActivityPlayerSheet(
    sheetPlayer: Media3Player?,
    currentMediaId: String?,
    playerSheetState: PlayerSheetState,
    currentRoute: String?,
    playerLayout: MainActivityPlayerLayout,
    floatingDock: FloatingDockEnvironment,
    topDock: Boolean,
    isTopPlayer: Boolean,
    isLandscape: Boolean,
    bottomDp: Dp,
    navBarBottomPad: Dp,
    dockPresence: State<Float>,
    density: Density,
    bottomNavigationImeLift: () -> Int,
    playerTopPadding: (() -> Dp)?,
    playerPlacementKey: Any?,
    bottomBarOffsetState: State<Float>,
    navController: NavController,
    coroutineScope: CoroutineScope,
    onClearQueueOverlay: () -> Unit,
) {
    val floatingDockEnabled = floatingDock.enabled
    val floatingDockProgress = floatingDock.progress
    val disableClosingPlayerSwipingDown by rememberPreference(disableClosingPlayerSwipingDownKey, false)
    // A guest dismissal would discard the host queue and stop playback.
    val ltGuestLocked by listenTogetherGuestLock
    checkIfAppIsRunningInBackground()

    val mediaPresent = rememberSheetMedia(sheetPlayer, currentMediaId, playerSheetState, onClearQueueOverlay)

    // Full-screen routes have their own mini-player transition.
    val isMiniplayerHiddenRoute = isMiniplayerHiddenRoute(currentRoute)
    val miniplayerHideProgress = animateFloatAsState(
        targetValue = if (isMiniplayerHiddenRoute) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "miniplayerHideDismiss"
    )

    // Keep the card mounted through the slide to the dismissed anchor.
    if (shouldComposePlayerSheet(mediaPresent || currentMediaId != null, playerSheetState.isLayoutDismissed)) {
        val artworkInMotion = remember { mutableStateOf(false) }
        Box(
            modifier = Modifier.fillMaxSize()
                .graphicsLayer {
                    translationY = miniplayerHideProgress.value * 160.dp.toPx()
                    alpha = (1f - miniplayerHideProgress.value).coerceIn(0f, 1f)
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
        ) {
            CustomBottomSheet(
                state = playerSheetState,
                modifier = Modifier.fillMaxWidth(),
                onDismiss = {
                    binder?.onExplicitQueueClear()
                    binder?.player?.clearMediaItems()
                    runCatching {
                        stopService(intent<PlayerServiceModern>())
                    }
                },
                bottomPadding = {
                    val dockPadding = if (floatingDockEnabled && !topDock && !isTopPlayer) {
                        val dockOffset = playerLayout.dockGeometry().miniBottomOffset.dp
                        if (isLandscape) {
                            landscapeMiniPlayerBottomPadding(
                                bottomDp,
                                dockBottomPadding = navBarBottomPad + dockOffset,
                                dockPresence = dockPresence.value,
                            )
                        } else {
                            navBarBottomPad + dockOffset * dockPresence.value
                        }
                    } else playerLayout.bottomPadding.value
                    maxOf(dockPadding, playerLayout.settingsFooterClearance) + with(density) {
                        if (isTopPlayer) 0.dp else bottomNavigationImeLift().toDp()
                    }
                },
                topPadding = playerTopPadding,
                placementKey = playerPlacementKey,
                verticalOffset = {
                    with(density) {
                        if (isTopPlayer) 0.dp else bottomBarOffsetState.value.roundToInt().toDp()
                    }
                },
                collapsedStartInset = playerLayout.startInset,
                collapsedEndInset = playerLayout.endInset,
                collapsedContentHeight = Dimensions.collapsedPlayer,
                collapsedHeightProvider = { playerLayout.dockGeometry().miniHeight.dp },
                collapsedStartInsetProvider = {
                    playerLayout.collapsedSideInset(
                        playerLayout.startInset, playerLayout.safeStartInset, floatingDockProgress, isLandscape,
                        floatingDockEnabled, floatingDock, dockPresence,
                    ) { it.miniSideInset }
                },
                collapsedEndInsetProvider = {
                    playerLayout.collapsedSideInset(
                        playerLayout.endInset, playerLayout.safeEndInset, floatingDockProgress, isLandscape,
                        floatingDockEnabled, floatingDock, dockPresence,
                    ) { it.miniEndInset }
                },
                collapsedHorizontalPaddingProvider = { 16.dp * (1f - floatingDockProgress.value) },
                disableDismiss = shouldDisablePlayerSheetDismiss(disableClosingPlayerSwipingDown, ltGuestLocked),
                // Explain the guest lock while keeping the local preference silent.
                onDismissBlocked = {
                    if (ltGuestLocked) ListenTogetherGuestGuardPlayer.reportUiBlockedOp(this@MainActivityPlayerSheet)
                },
                collapsedContent = {
                    val toastObstructionVisible by remember(playerSheetState, isTopPlayer) {
                        derivedStateOf {
                            !isTopPlayer && playerSheetState.isCollapsed && miniplayerHideProgress.value < .99f
                        }
                    }
                    CompositionLocalProvider(
                        LocalCompactMiniPlayerProgressProvider provides { floatingDockProgress.value }
                    ) {
                        Box(Modifier.fillMaxWidth().trackToastObstruction(enabled = toastObstructionVisible)) {
                            MiniPlayer(
                                showPlayer = { playerSheetState.expandSoft() },
                                hidePlayer = { coroutineScope.launch { playerSheetState.hide() } },
                                navController = navController,
                            )
                        }
                    }
                }
            ) {
                FullPlayerContent(
                    settledMediaId = currentMediaId.takeIf { playerSheetState.isCollapsed },
                    aboveMini = playerSheetState.isAboveCollapsed,
                    pendingAction = LocalPendingMiniPlayerAction.current.value != null,
                ) {
                    PaletteFade(
                        durationMillis = 360,
                        artworkInMotion = artworkInMotion,
                        visible = playerSheetState.isAboveCollapsed,
                    ) {
                        PlayerLyricsDialogHost {
                            Player(navController, artworkInMotion = artworkInMotion) {
                                coroutineScope.launch { playerSheetState.hide() }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
@AndroidOptIn(UnstableApi::class)
private fun MainActivity.rememberSheetMedia(
    sheetPlayer: Media3Player?,
    currentMediaId: String?,
    playerSheetState: PlayerSheetState,
    onClearQueueOverlay: () -> Unit,
): Boolean {
    var mediaPresent by remember {
        mutableStateOf(sheetPlayer?.currentMediaItem != null)
    }

    LaunchedEffect(sheetPlayer, currentMediaId, playerSheetState, settingsPlayerRestartInProgress) {
        if (settingsPlayerRestartInProgress) return@LaunchedEffect
        val presence = resolvePlayerSheetMediaPresence {
            binder?.player?.takeIf { it === sheetPlayer }?.let { it.currentMediaItem != null }
        } ?: return@LaunchedEffect
        mediaPresent = presence
        if (presence) {
            playerSheetState.showMiniplayerIfDismissed()
        } else {
            if (!playerSheetState.isDismissed) {
                playerSheetState.dismiss()
            }
            onClearQueueOverlay()
        }
    }
    return mediaPresent
}

private fun MainActivityPlayerLayout.collapsedSideInset(
    inset: Dp,
    safeInset: Dp,
    floatingDockProgress: State<Float>,
    isLandscape: Boolean,
    floatingDockEnabled: Boolean,
    floatingDock: FloatingDockEnvironment,
    dockPresence: State<Float>,
    side: (FloatingDockGeometry) -> Float,
): Dp {
    val base = maxOf(inset, safeInset - 16.dp * (1f - floatingDockProgress.value))
    val standalone = floatingMiniStandaloneInset(dockSafeWidth.value, floatingDockProgress.value, isLandscape).dp
    val dockInset = if (!floatingDockEnabled || !floatingDock.hasAttachedMini) standalone else {
        standalone + (side(dockGeometry()).dp - standalone) * dockPresence.value
    }
    return base + dockInset
}
