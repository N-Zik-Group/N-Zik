package app.n_zik.android.feature.player.screen.scene

import android.annotation.SuppressLint
import android.util.LruCache
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.flow.flowOf

import app.n_zik.android.LocalIsShowingLyrics
import app.n_zik.android.LocalIsShowingVisualizer
import app.n_zik.android.LocalPendingMiniPlayerAction
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.LocalPlayerSheetState
import app.n_zik.android.core.configuration.isLandscape
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.PlayerTrackLinks
import app.n_zik.android.core.media.playerTrackLinks
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.disablePlayerHorizontalSwipeKey
import app.n_zik.android.data.settings.discoverKey
import app.n_zik.android.data.settings.expandedplayerKey
import app.n_zik.android.data.settings.queueLoopTypeKey
import app.n_zik.android.data.settings.queueTypeKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.glass.backdrop.backdrops.layerBackdrop
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.state.saveable.TolerantBoolStateSaver
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.feature.player.components.artwork.PlayerArtworkPageKeys
import app.n_zik.android.feature.player.components.artwork.rememberPlayerArtworkPagerState
import app.n_zik.android.feature.player.components.miniplayer.isPlayerHorizontalSwipeEnabled
import app.n_zik.android.feature.player.components.queue.rememberPlayerQueueDuration
import app.n_zik.android.feature.player.dialog.ThumbnailLayoutControls
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.feature.player.options.QueueLoopType
import app.n_zik.android.feature.player.options.QueueType
import app.n_zik.android.feature.player.screen.artwork.AnimatedPlayerBackgroundLayer
import app.n_zik.android.feature.player.screen.artwork.PlayerArtworkGestures
import app.n_zik.android.feature.player.screen.artwork.PlayerArtworkRouting
import app.n_zik.android.feature.player.screen.artwork.PlayerCarouselArtworkState
import app.n_zik.android.feature.player.screen.artwork.rememberPlayerArtworkBackground
import app.n_zik.android.feature.player.screen.artwork.rememberPlayerArtworkLayers
import app.n_zik.android.feature.player.screen.artwork.rememberPlayerArtworkPaint
import app.n_zik.android.feature.player.screen.artwork.rememberPlayerArtworkRouting
import app.n_zik.android.feature.player.screen.artwork.rememberPlayerArtworkTransition
import app.n_zik.android.feature.player.screen.artwork.rememberPlayerExpansionState
import app.n_zik.android.feature.player.screen.controls.rememberPlayerHeaderActions
import app.n_zik.android.feature.player.screen.fullscreen.PlayerFullscreenPreviewControls
import app.n_zik.android.feature.player.screen.fullscreen.PlayerLandscapeFullscreenArtwork
import app.n_zik.android.feature.player.screen.fullscreen.PlayerPortraitFullscreenArtwork
import app.n_zik.android.feature.player.screen.overlay.PlayerOverlayRendering
import app.n_zik.android.feature.player.screen.overlay.PlayerOverlayState
import app.n_zik.android.feature.player.screen.overlay.PlayerSleepTimerDialog
import app.n_zik.android.feature.player.screen.overlay.PlayerThumbnailOffsetDialog
import app.n_zik.android.feature.player.screen.overlay.rememberPlayerContentVisibility
import app.n_zik.android.feature.player.screen.overlay.rememberPlayerOverlayRendering
import app.n_zik.android.feature.player.screen.queue.PlayerQueuePanel
import app.n_zik.android.feature.player.screen.stats.StatsForNerds
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview

@OptIn(ExperimentalMaterial3Api::class)
@ExperimentalTextApi
@SuppressLint("SuspiciousIndentation", "RememberReturnType", "NewApi")
@ExperimentalFoundationApi
@ExperimentalAnimationApi
@UnstableApi
@Composable
fun Player(
    navController: NavController,
    artworkInMotion: MutableState<Boolean>? = null,
    onDismiss: () -> Unit,
) {

    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val menuState = LocalMenuState.current
    val pendingAction = LocalPendingMiniPlayerAction.current
    val preview = LocalThemePreview.current
    val binder = LocalPlayerServiceBinder.current
    val player = preview?.player ?: binder?.player ?: return
    val playerSheetState = LocalPlayerSheetState.current
    val disablePlayerHorizontalSwipePref by rememberPreference(disablePlayerHorizontalSwipeKey, false)
    // Pointer handlers must read the sheet position at drag time, including interrupted openings.
    val currentPlayerSheetState by rememberUpdatedState(playerSheetState)
    val disablePlayerHorizontalSwipe = remember {
        derivedStateOf {
            !isPlayerHorizontalSwipeEnabled(
                disabledByUser = disablePlayerHorizontalSwipePref,
                sheetExpanded = currentPlayerSheetState.isExpanded,
            )
        }
    }

    val artworkPreferences = rememberPlayerArtworkPreferences()
    val informationPreferences = rememberPlayerInformationPreferences()
    val header = rememberPlayerHeaderActions(isLandscape)

    val queueLoopState = rememberPreference( queueLoopTypeKey, defaultValue = QueueLoopType.Default )

    val queueType by rememberPreference( queueTypeKey, QueueType.Modern )

    val discoverState = rememberPreference( discoverKey, false )

    val playerInLandscape = isLandscape
    val portraitExpansionPreference = rememberPreference(expandedplayerKey, false)
    val expandPlayerState = rememberPlayerExpansionState(playerInLandscape, portraitExpansionPreference)
    val expandedplayer by expandPlayerState
    // Animate the bottom gradient start so it does not flash on expand/back.
    val playerGradientStartYState = animateFloatAsState(
        targetValue = playerGradientStart(playerInLandscape, expandedplayer),
        label = "playerGradientStartY",
    )

    val playerUpdateTrigger by binder?.playerUpdateTrigger?.collectAsStateWithLifecycle(0, context = NzikDispatchers.DATA) ?: remember { mutableStateOf(0) }

    val track = rememberPlayerTrackState(player, playerUpdateTrigger)

    // Issue #881 (gh-881), spec M5: restore foreign saved values to the default to avoid a cast crash.
    val rotateState = rememberSaveable(saver = TolerantBoolStateSaver("player.rotateState")) { mutableStateOf( false ) }
    val rotationAngleState = animateFloatAsState(
        targetValue = if (rotateState.value) 360F else 0f,
        animationSpec = tween(durationMillis = 200), label = ""
    )

    // Issue #881 (gh-881): tolerant savers (spec M5).
    val showQueueState = rememberSaveable(saver = TolerantBoolStateSaver("player.showQueue")) { mutableStateOf( false ) }

    val showVisualizerState = LocalIsShowingVisualizer.current

    val showLyricsState = LocalIsShowingLyrics.current

    val showSleepTimerState = rememberSaveable(saver = TolerantBoolStateSaver("player.showSleepTimer")) { mutableStateOf( false ) }
    var isShowingSleepTimerDialog by showSleepTimerState

    val overlays = PlayerOverlayState(showLyricsState, showVisualizerState, showQueueState, showSleepTimerState)
    val playerContentVisible by rememberPlayerContentVisibility(playerSheetState, pendingAction, overlays)

    // Issue #881 (gh-881): tolerant saver (spec M5).
    val showThumbnailOffsetDialogState = rememberSaveable(saver = TolerantBoolStateSaver("player.showThumbnailOffsetDialog")) {
        mutableStateOf(false)
    }
    var showThumbnailOffsetDialog by showThumbnailOffsetDialogState

    val thumbnailControls = rememberThumbnailControls(
        artworkPreferences, expandedplayer, playerInLandscape, showThumbnailOffsetDialog,
        onDismiss = { showThumbnailOffsetDialog = false },
    )

    val queue = observePlayerQueue(player, playerUpdateTrigger, track)
    val mediaItem = track.mediaItemState.value ?: return
    val mediaItems by queue.mediaItemsState
    if (player.currentTimeline.windowCount == 0 || mediaItems.isEmpty()) return

    val pagerState = rememberPlayerArtworkPagerState(
        landscape = isLandscape,
        playingIndex = player.currentMediaItemIndex,
        pageCount = { mediaItems.size },
    )
    val pagerStateFS = rememberPagerState(pageCount = { mediaItems.size })
    val carouselPageKeys = remember(player) { PlayerArtworkPageKeys() }
    val isDraggedState = pagerState.interactionSource.collectIsDraggedAsState()
    val isDraggedFSState = pagerStateFS.interactionSource.collectIsDraggedAsState()

    val sleepTimerMillisLeft by (binder?.sleepTimerMillisLeft
        ?: flowOf(null))
        .collectAsStateWithLifecycle(initialValue = null, context = NzikDispatchers.DATA)

    val transport = rememberPlayerTransportState(player, playerUpdateTrigger)
    val positionAndDurationState = transport.positionAndDuration

    val windowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)

    val linkCache = remember(getActiveProfile(context)) { LruCache<String, PlayerTrackLinks>(48) }
    val currentLinks = mediaItem.playerTrackLinks(linkCache)

    val screenWidth = configuration.screenWidthDp.dp
    val screenHeight = configuration.screenHeightDp.dp

    PlayerSleepTimerDialog(
        menuState = menuState,
        visible = isShowingSleepTimerDialog,
        player = player,
        playerUpdateTrigger = playerUpdateTrigger,
        sleepTimerMillisLeft = { sleepTimerMillisLeft },
        position = { positionAndDurationState.value.first },
        binder = binder,
        onDismiss = { isShowingSleepTimerDialog = false },
    )

    val colorPaletteMode by artworkPreferences.colorPaletteModeState
    val playerBackgroundColors by artworkPreferences.playerBackgroundColorsState
    val color = colorPalette()
    val lightTheme = isLightPlayerTheme(colorPaletteMode)

    val video = rememberPlayerVideoState(preview != null, mediaItem, overlays)
    val routing = rememberPlayerArtworkRouting(
        player, mediaItem, mediaItems, pagerState, pagerStateFS, artworkPreferences, overlays,
        isLandscape, expandedplayer, playerContentVisible, video.showInlineVideo,
    )

    val preparedArtwork = rememberPlayerArtworkBackground(
        player = player,
        playerUpdateTrigger = playerUpdateTrigger,
        isLandscape = isLandscape,
        mediaId = mediaItem.mediaId,
        mediaCoverUrl = routing.coverUrl(mediaItem).orEmpty(),
        colorArtworkId = routing.colorArtworkItem.mediaId,
        colorArtworkUrl = routing.coverUrl(routing.colorArtworkItem),
        fullscreenPagerOwnsArtwork = routing.fullscreenPagerOwnsArtwork,
        visiblePlayerArtwork = routing.visiblePlayerArtwork,
        expectsForegroundCover = routing.expectsForegroundCover,
        lightTheme = lightTheme,
        color = color,
        colorPaletteMode = colorPaletteMode,
        m3eOccurrences = queue.m3eOccurrences,
    )

    val totalPlayTimes = rememberPlayerQueueDuration(queue.timelineState.value, mediaItems, informationPreferences.showTotalTimeQueueState.value, getActiveProfile(context))

    // Issue #881 (gh-881): tolerant saver (spec M5).
    val showStats = rememberSaveable(saver = TolerantBoolStateSaver("player.isShowingStatsForNerds")) {
        mutableStateOf(false)
    }

    val scene = rememberPlayerSceneEnvironment(playerSheetState, playerContentVisible, playerBackgroundColors, isLandscape)
    val transition = rememberPlayerArtworkTransition(
        player, mediaItem, pagerState, pagerStateFS, routing, preparedArtwork, scene, artworkInMotion,
    )
    val paint = rememberPlayerArtworkPaint(
        mediaItem, color, artworkPreferences, routing, preparedArtwork, scene, queue.m3eOccurrences, video.session,
    )
    val backdropViewport = remember(isLandscape) { mutableStateOf(IntSize.Zero) }
    val backdropFill = remember(isLandscape) { mutableStateOf(IntSize.Zero) }
    val backdrop = rememberPlayerSceneBackdrop(
        playerSheetState, playerContentVisible, showQueueState.value, isLandscape, color, artworkPreferences,
        routing, preparedArtwork, scene, transition, paint, pagerState,
    )
    val gestures = PlayerArtworkGestures(remember { mutableStateOf(0f) }, disablePlayerHorizontalSwipe)
    val circleOffsetYState = remember { mutableStateOf(0f) }
    val layers = rememberPlayerArtworkLayers(
        player, artworkPreferences, overlays, scene, backdrop, preparedArtwork, paint, routing, gestures,
        playerGradientStartYState, color, backdropViewport, backdropFill,
    )
    val controllerPreviewPage = controllerPreview(artworkPreferences, routing, pagerState)
    val overlayRendering = rememberPlayerOverlayRendering(
        binder, isLandscape, routing, artworkPreferences, overlays, video, queue.errorState.value, showStats,
    )
    val slots = PlayerSceneSlots(
        thumbnail = {
            PlayerThumbnailSlot(
                context, player, mediaItem, preview != null, isLandscape, track, rotateState, gestures, backdrop,
                transition, artworkPreferences, overlays, overlayRendering, scene, routing, preparedArtwork,
            )
        },
        onOpenInlineVideoNerds = inlineStatsAction(overlayRendering, showStats),
        inlineVideoOverlay = {
            if (overlayRendering.hasInlineVideoStatsSlot) {
                SceneStats(mediaItem.mediaId, overlayRendering, showStats)
            }
        },
        controller = { displayItem, modifier, isBuffering, position, duration ->
            PlayerTrackInformationSlot(
                displayItem, modifier, isBuffering, position, duration, mediaItem, currentLinks, linkCache,
                navController, onDismiss, expandedplayer, informationPreferences, track, overlayRendering,
                scene, preparedArtwork, paint,
            )
        },
        carouselPage = { pageIndex, geometry, dragIndicator ->
            PlayerCarouselArtworkSlot(
                player, mediaItem, pageIndex, pagerState, geometry, dragIndicator, queue, isLandscape,
                thumbnailControls, showThumbnailOffsetDialogState, backdrop, artworkPreferences, overlays,
                overlayRendering, scene, routing, preparedArtwork,
            )
        },
    )
    val carouselArtwork = PlayerCarouselArtworkState(
        pagerState, player, playerUpdateTrigger, playerContentVisible, isDraggedState,
        carouselPageKeys, queue.timelineState, slots.carouselPage,
    )
    val animatedBackground: @Composable BoxScope.() -> Unit = {
        AnimatedPlayerBackgroundLayer(
            backdrop, paint, artworkPreferences, scene, color, preparedArtwork, track, transport, queue.m3eOccurrences,
        )
    }
    val surfaceModifier: @Composable (Boolean) -> Modifier = { portrait ->
        playerSceneSurfaceModifier(portrait, artworkPreferences, backdrop, transport, layers, backdropFill, color)
    }

    scene.blurAdjuster.Render()
    PlayerSceneBackdrop(playerSheetState, color, routing, scene, transition, paint, backdrop) {
        val actions = rememberPlayerSceneActions(
            navController, menuState, binder, mediaItem, queue, video, header, overlays, overlayRendering,
            transition, scene.glassSettings, rotateState, rotationAngleState, discoverState, queueLoopState,
            expandPlayerState, isLandscape, windowInsets, preview != null, onDismiss,
        )

        Box(
            Modifier.fillMaxSize()
                .onSizeChanged { backdropViewport.value = it }
                .then(if (backdrop.captureQueueUnderlay) Modifier.layerBackdrop(backdrop.queuePlayerBackdrop) else Modifier),
        ) {
            val content = PlayerSceneContent(
                player, mediaItem, queue, transport, artworkPreferences, informationPreferences, overlays,
                overlayRendering, routing, transition, scene, video, gestures, backdrop, header, actions,
                slots, carouselArtwork, controllerPreviewPage, expandedplayer, isLandscape,
            )
            if (isLandscape) {
                content.PlayerLandscapeScene(
                    fullScreenArtwork = {
                        PlayerLandscapeFullscreenArtwork(
                            player, playerUpdateTrigger, playerContentVisible, pagerStateFS, routing, scene,
                            backdrop, artworkPreferences, overlays, track, queue, layers, screenWidth,
                            screenHeight, playerGradientStartYState,
                        )
                    },
                    standaloneCover = layers.standaloneCover,
                    animatedBackground = animatedBackground,
                    surfaceModifier = surfaceModifier,
                )
            } else {
                content.PlayerPortraitScene(
                    fullScreenArtwork = {
                        PlayerPortraitFullscreenArtwork(
                            player, playerUpdateTrigger, playerContentVisible, pagerStateFS, routing, scene,
                            backdrop, artworkPreferences, overlays, track, queue, layers, screenWidth,
                            screenHeight, playerGradientStartYState, isDraggedFSState, circleOffsetYState,
                            expandedplayer, overlayRendering.standaloneLyrics,
                            previewControls = { page ->
                                PlayerFullscreenPreviewControls(
                                    page, queue, mediaItem, currentLinks, linkCache, navController, onDismiss,
                                    expandedplayer, informationPreferences, overlays, track, transport, scene,
                                    preparedArtwork, paint,
                                )
                            },
                        )
                    },
                    standaloneCover = layers.standaloneCover,
                    animatedBackground = animatedBackground,
                    surfaceModifier = surfaceModifier,
                    screenWidth = screenWidth,
                    screenHeight = screenHeight,
                    isDraggedFSState = isDraggedFSState,
                    windowInsets = windowInsets,
                    totalPlayTimes = totalPlayTimes,
                )
            }
            if (overlayRendering.hasCenteredStatsSlot) {
                SceneStats(mediaItem.mediaId, overlayRendering, showStats)
            }
        }

        PlayerQueuePanel(
            navController = navController,
            showQueueState = showQueueState,
            visibleState = scene.queuePanelVisibleState,
            fullyCoveringState = scene.queueFullyCoveringState,
            queueLoopState = queueLoopState,
            queueType = queueType,
            backdrop = if (backdrop.captureQueueUnderlay) backdrop.queuePlayerBackdrop else backdrop.artworkControlsSource,
            inheritedOpticsEnabled = scene.inheritedOpticsEnabled,
            inheritedUnderlayCovered = scene.inheritedUnderlayCovered,
            preview = preview != null,
            onDiscoverClick = { binder?.service?.toggleDiscover() },
            onClosePlayer = onDismiss,
        )
    }

}

@Composable
private fun rememberThumbnailControls(
    artworkPreferences: PlayerArtworkPreferences,
    expandedplayer: Boolean,
    playerInLandscape: Boolean,
    showThumbnailOffsetDialog: Boolean,
    onDismiss: () -> Unit,
): ThumbnailLayoutControls {
    var thumbnailSpacing by artworkPreferences.thumbnailSpacingState
    var thumbnailSpacingL by artworkPreferences.thumbnailSpacingLState
    var thumbnailFade by artworkPreferences.thumbnailFadeState
    var thumbnailFadeEx by artworkPreferences.thumbnailFadeExState
    var imageCoverSize by artworkPreferences.imageCoverSizeState
    val fadingedge by artworkPreferences.fadingedgeState
    val showCoverThumbnailAnimation by artworkPreferences.showCoverThumbnailAnimationState
    val coverThumbnailAnimation by artworkPreferences.coverThumbnailAnimationState

    val thumbnailControls = ThumbnailLayoutControls(
        expanded = expandedplayer,
        fadingEdge = fadingedge,
        landscape = playerInLandscape,
        animatedCover = showCoverThumbnailAnimation,
        coverType = coverThumbnailAnimation,
    )
    LaunchedEffect(thumbnailControls.available) {
        if (!thumbnailControls.available) onDismiss()
    }
    PlayerThumbnailOffsetDialog(
        visible = showThumbnailOffsetDialog && thumbnailControls.available,
        controls = thumbnailControls,
        onDismiss = onDismiss,
        spacingValue = { thumbnailSpacing = it },
        spacingValueL = { thumbnailSpacingL = it },
        fadeValue = { thumbnailFade = it },
        fadeValueEx = { thumbnailFadeEx = it },
        imageCoverSizeValue = { imageCoverSize = it },
    )
    return thumbnailControls
}

@Composable
private fun isLightPlayerTheme(mode: ColorPaletteMode): Boolean =
    mode == ColorPaletteMode.Light || mode == ColorPaletteMode.System && !isSystemInDarkTheme()

private fun controllerPreview(
    artworkPreferences: PlayerArtworkPreferences,
    routing: PlayerArtworkRouting,
    pagerState: PagerState,
): Int? = if (artworkPreferences.showthumbnailState.value &&
    artworkPreferences.playerTypeState.value == PlayerType.Modern && routing.coverArtworkVisible
) pagerState.currentPage else routing.artworkPreviewPage

private fun inlineStatsAction(overlay: PlayerOverlayRendering, showStats: MutableState<Boolean>): (() -> Unit)? {
    if (!overlay.hasInlineVideoStatsSlot || !overlay.statsAllowed) return null
    return { showStats.value = true }
}

@UnstableApi
@Composable
private fun BoxScope.SceneStats(
    mediaId: String,
    overlayRendering: PlayerOverlayRendering,
    showStats: MutableState<Boolean>,
) {
    Box(Modifier.matchParentSize()) {
        StatsForNerds(
            mediaId = mediaId,
            isDisplayed = overlayRendering.statsAllowed && showStats.value,
            onDismiss = { showStats.value = false },
        )
    }
}

private fun playerGradientStart(landscape: Boolean, expanded: Boolean): Float = when {
    landscape -> 600f
    expanded -> 1300f
    else -> 950f
}
