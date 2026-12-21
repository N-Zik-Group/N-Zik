@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
package app.n_zik.android.feature.player.screen.miniplayer

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import app.n_zik.android.LocalPendingMiniPlayerAction
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.LocalPlayerSheetState
import app.n_zik.android.R
import app.n_zik.android.design.glass.artwork.rememberGlassArtwork
import app.n_zik.android.design.glass.backdrop.backdrops.layerBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.design.glass.material.LocalGlassBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassMaterialSource
import app.n_zik.android.design.glass.material.surfaces.glassMiniPlayerBackground
import app.n_zik.android.design.glass.material.surfaces.glassMiniPlayerBodyVisibility
import app.n_zik.android.design.glass.material.surfaces.miniPlayerSwipeBackgroundColor
import app.n_zik.android.design.glass.material.surfaces.rememberMiniPlayerControlBackdrop
import app.n_zik.android.design.glass.overlay.LocalGlassMenuHost
import app.n_zik.android.design.glass.overlay.LocalGlassOverlayBackdrop
import app.n_zik.android.design.glass.overlay.glassSceneOverlayBackdrop
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.glass.queue.LocalEmbeddedQueueMini
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.app.navigation.dock.LocalCompactMiniPlayerProgress
import app.n_zik.android.feature.player.components.artwork.monochromeControlsColor
import app.n_zik.android.feature.player.components.artwork.rememberArtworkDisplayColors
import app.n_zik.android.feature.player.components.background.rememberPlayerColorFade
import app.n_zik.android.feature.player.components.miniplayer.MiniPlayerRestingButtonSpacing
import app.n_zik.android.feature.player.components.miniplayer.rememberMiniPlayerProgress
import app.n_zik.android.feature.player.components.miniplayer.rememberMiniPlayerSheetGestureState
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.feature.library.songs.components.songArtistDisplayLabel
import app.n_zik.android.design.theme.LocalAmbientArtworkPaint
import app.n_zik.android.design.theme.LocalNativeSurfaceMix
import app.n_zik.android.design.theme.LocalPaletteFadeTarget
import app.n_zik.android.design.feedback.shapedPressIndication
import app.n_zik.android.design.swipe.NzikSwipeActionBox
import app.n_zik.android.data.database.Database
import app.n_zik.android.app.navigation.policy.LocalMiniPlayerQueueRequest
import app.n_zik.android.data.sync.YouTubeSync
import app.n_zik.android.feature.player.options.BackgroundProgress
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.feature.player.options.MiniPlayerButton
import app.n_zik.android.feature.player.options.MiniPlayerType
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.app.navigation.options.NavigationBarPosition
import app.n_zik.android.feature.player.options.PlayerControlsColors
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.design.items.rememberSongRowArtistCredits
import app.n_zik.android.design.items.rememberSongRowMetadata
import app.n_zik.android.design.state.saveable.TolerantBoolStateSaver
import app.n_zik.android.feature.player.components.queue.LocalQueueSmartShuffle
import app.n_zik.android.feature.player.components.queue.showPlayerSmartShuffle
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.favoritesOverlay
import app.n_zik.android.design.styling.surfaceColor
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.core.media.asSong
import app.n_zik.android.data.settings.backgroundProgressKey
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.data.settings.colorPaletteNameKey
import app.n_zik.android.design.helpers.ui.conditional
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.disableClosingPlayerSwipingDownKey
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.core.media.displayTrackTitle
import app.n_zik.android.data.settings.effectRotationKey
import app.n_zik.android.core.media.localTrackTag
import app.n_zik.android.data.settings.miniPlayerTypeKey
import app.n_zik.android.data.settings.playerControlsColorsKey
import app.n_zik.android.data.settings.rememberPreference

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun MiniPlayer(
    showPlayer: () -> Unit,
    hidePlayer: () -> Unit,
    navController: NavController? = null,
) {
    val progressProvider = app.n_zik.android.app.navigation.dock.LocalCompactMiniPlayerProgressProvider.current
    val dockPresentation = progressProvider != null
    val defaultProgress = LocalCompactMiniPlayerProgress.current
    val foldProgress = remember(progressProvider, defaultProgress) {
        { (progressProvider?.invoke() ?: defaultProgress).coerceIn(0f, 1f) }
    }
    val folding = remember(foldProgress) { { foldProgress().let { it > 0f && it < 1f } } }
    val expandedMiniHeight = if (dockPresentation) app.n_zik.android.app.navigation.dock.FloatingDockDimensions.expandedMiniHeight.dp else Dimensions.miniPlayerHeight
    val preview = LocalThemePreview.current
    val binder = LocalPlayerServiceBinder.current
    val player = preview?.player ?: binder?.player ?: return

    val context = LocalContext.current
    val menuState = LocalMenuState.current

    val pendingMiniPlayerAction = LocalPendingMiniPlayerAction.current
    val requestQueue = LocalMiniPlayerQueueRequest.current

    val playerUpdateTrigger by (binder?.playerUpdateTrigger?.collectAsStateWithLifecycle(0, context = NzikDispatchers.DATA) ?: remember { mutableStateOf(0) })

    val playback = rememberMiniPlayerPlayback(player, playerUpdateTrigger)
    val hapticFeedback = LocalHapticFeedback.current
    val nullableMediaItem by playback.mediaItem
    val shouldBePlaying by playback.shouldBePlaying
    val isBuffering by playback.isBuffering

    val mediaItem = nullableMediaItem ?: return
    val songId = mediaItem.mediaId.substringAfterLast('/')
    val songIds = remember(songId) { listOf(songId) }
    val storedSong = rememberSongRowMetadata(songIds).value[songId]
    val storedCredits = rememberSongRowArtistCredits(songIds).value[songId].orEmpty()
    val song = storedSong ?: remember(mediaItem, songId) { mediaItem.asSong.copy(id = songId) }
    fun String?.titleTag() = displayTrackTitle(this)?.takeIf { !song.isLocal || localTrackTag(it) != null }
    val displayTitle = song.title.titleTag() ?: mediaItem.mediaMetadata.title?.toString().titleTag()
        ?: stringResource(R.string.metadata_unknown_title)
    val displayArtist = songArtistDisplayLabel(song, storedCredits, mediaItem)
    val artworkUrl = rememberGlassArtwork(player)?.takeIf { it.mediaId == mediaItem.mediaId }?.uri
        ?: mediaItem.mediaMetadata.artworkUri?.toString()
    var artworkDrawn by remember(artworkUrl) { mutableStateOf(artworkUrl.isNullOrBlank()) }

    val likeState by remember( mediaItem.mediaId, preview ) {
        if (preview != null) kotlinx.coroutines.flow.flowOf(null) else Database.songTable
                .likeState( mediaItem.mediaId )
                .distinctUntilChanged()
    }.collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)

    val miniPlayerType by rememberPreference(
        miniPlayerTypeKey,
        MiniPlayerType.Essential
    )

    // Folding changes presentation only; every configured action keeps its node and handler.
    val buttons = rememberMiniPlayerButtons()
    val showSmartShuffle = preview != null || mediaItem.showPlayerSmartShuffle(LocalQueueSmartShuffle.current != null)
    val activeButtons = if (showSmartShuffle) buttons else buttons - MiniPlayerButton.SmartShuffle

    val color = colorPalette()
    val colorPaletteName by rememberPreference(colorPaletteNameKey, ColorPaletteName.Dynamic)
    val colorPaletteMode by rememberPreference(colorPaletteModeKey, ColorPaletteMode.Dark)
    val lightTheme = colorPaletteMode == ColorPaletteMode.Light || (colorPaletteMode == ColorPaletteMode.System && (!isSystemInDarkTheme()))

    val playerControlsColors by rememberPreference(playerControlsColorsKey, PlayerControlsColors.Monochrome)
    val controlsColorTextState = when (playerControlsColors) {
        PlayerControlsColors.Cover -> {
            val appArtwork = LocalAmbientArtworkPaint.current?.value
            if (appArtwork != null) {
                rememberUpdatedState(if (colorPaletteName == ColorPaletteName.Dynamic)
                    lerp(color.accent, color.text, appArtwork.glass.darkness) else appArtwork.coverControl)
            } else {
                val coverDisplay = rememberArtworkDisplayColors(
                    artworkUrl, !lightTheme, awaitArtworkMetadata = true,
                )
                val coverAccent = if (coverDisplay?.forceDark == true) coverDisplay.foreground else coverDisplay?.palette?.accent
                val themeAccent = LocalPaletteFadeTarget.current?.colorPalette?.accent ?: color.accent
                rememberPlayerColorFade(coverAccent ?: themeAccent, active = true, interpolate = ::lerp)
            }
        }
        // Monochrome follows the effective palette tone, not a hardcoded white
        // (spec-achromatic-ramp-luminance-cap)
        PlayerControlsColors.Monochrome -> rememberUpdatedState(monochromeControlsColor(color))
        else -> rememberUpdatedState(color.accent)
    }

    fun toggleLike() {
        NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
            mediaItem?.let {
                YouTubeSync.rotateSongLikeState( context, it )
            }
        }
    }

    val playerSheetState = LocalPlayerSheetState.current

    val swipeState = rememberMiniPlayerSwipeState(
        sheetProgress = { playerSheetState.progress },
        miniPlayerType = miniPlayerType,
        player = player,
        context = context,
        hapticFeedback = hapticFeedback,
    )
    val dismissState = swipeState.dismissState
    val backgroundProgress by rememberPreference(backgroundProgressKey, BackgroundProgress.MiniPlayer)
    val progressFraction: () -> Float = when (backgroundProgress) {
        BackgroundProgress.Both, BackgroundProgress.MiniPlayer, BackgroundProgress.MiniPlayerLine ->
            rememberMiniPlayerProgress(player, playerUpdateTrigger)
        BackgroundProgress.Player, BackgroundProgress.Disabled -> ({ 0f })
    }
    val showLine = backgroundProgress == BackgroundProgress.MiniPlayerLine
    val effectRotationEnabled by rememberPreference(effectRotationKey, false)
    // Issue #881 (gh-881): tolerant saver (spec M5).
    var isRotated by rememberSaveable(saver = TolerantBoolStateSaver("miniPlayer.isRotated")) { mutableStateOf(false) }

    val sheetGestureState by rememberMiniPlayerSheetGestureState { playerSheetState.progress }
    LaunchedEffect(sheetGestureState.isOpening) {
        if (sheetGestureState.isOpening && dismissState.targetValue != SwipeToDismissBoxValue.Settled) {
            try {
                dismissState.snapTo(SwipeToDismissBoxValue.Settled)
            } catch (e: Exception) {
                // Ignore
            }
        }
    }

    val rotationAngle by animateFloatAsState(
        targetValue = if (isRotated) 360F else 0f,
        animationSpec = tween(durationMillis = 200), label = ""
    )
    val disableClosingPlayerSwipingDown by rememberPreference(disableClosingPlayerSwipingDownKey, false)

    val disableScrollingText by rememberPreference(disableScrollingTextKey, false)

    val isFloating = NavigationBarPosition.BottomFloating.isCurrent()
    val glass = rememberGlassSettings()
    val useGlass = glass.usesGlassMaterial(GlassArea.MiniPlayer)
    val inQueue = LocalEmbeddedQueueMini.current
    val parentMaterial = LocalGlassContainerBackdrop.current
    val glassBackdrop = if (inQueue) parentMaterial else LocalGlassMenuHost.current?.let {
        it.miniPlayerBackdrop ?: it.backdrop
    }
    val controlsBackdrop = rememberLayerBackdrop()
    val miniBodyProgress = remember(inQueue, playerSheetState) {
        { if (inQueue) 0f else playerSheetState.progress }
    }
    val controlMaterial = rememberMiniPlayerControlBackdrop(
        if (useGlass) parentMaterial else null, controlsBackdrop, miniBodyProgress,
    )
    // Keep the raw scene available to other descendants, while controls sample the
    // material-only export so the moving progress remains visible through their seats.
    val controlSource = if (!useGlass) controlMaterial
        else if (glassBackdrop === parentMaterial) LocalGlassMaterialSource.current ?: glassBackdrop
        else glassBackdrop
    val visibleMiniPlayerBackdrop = rememberLayerBackdrop()
    val miniOverlayBackdrop = glassSceneOverlayBackdrop(visibleMiniPlayerBackdrop)
    val shape = uiRoundnessShape()
    val density = LocalDensity.current
    var measuredWidth by remember { mutableIntStateOf(Int.MAX_VALUE) }
    val showArtwork by remember(foldProgress, density) {
        derivedStateOf { foldProgress() <= .01f || with(density) { measuredWidth >= 156.dp.roundToPx() } }
    }
    val showSongInfo by remember(foldProgress, density) {
        derivedStateOf { foldProgress() <= .01f || with(density) { measuredWidth > 96.dp.roundToPx() } }
    }
    // Keep the composition stable while the dock remeasures the miniplayer each frame.
    val contentHeight = remember(foldProgress, expandedMiniHeight) {
        {
            val progress = foldProgress()
            expandedMiniHeight * (1f - progress) +
                app.n_zik.android.app.navigation.dock.FloatingDockDimensions.compactHeight.dp * progress
        }
    }
    val bodySpacing = remember(foldProgress) { miniFoldSpacing(12.dp, foldProgress) }
    val controlsSpacing = remember(foldProgress) {
        miniFoldSpacing(MiniPlayerRestingButtonSpacing, foldProgress)
    }
    val bodyPadding = remember(dockPresentation, foldProgress) {
        if (!dockPresentation) PaddingValues(0.dp) else miniFoldPadding { PaddingValues(horizontal = 10.dp * foldProgress()) }
    }
    val artworkPadding = remember(dockPresentation, foldProgress) {
        if (!dockPresentation) PaddingValues(0.dp) else miniFoldPadding { PaddingValues(end = 8.dp * foldProgress()) }
    }

    val swipeColor = surfaceColor(colorPalette().background1)
    NzikSwipeActionBox(
        shape = shape,
        color = swipeColor,
        restingColor = miniPlayerSwipeBackgroundColor(glass, false, swipeColor),
        settings = glass,
        area = GlassArea.MiniPlayer,
        backdrop = glassBackdrop,
        modifier = Modifier
            .layout { measurable, constraints ->
                val margin = (16.dp * (1f - foldProgress())).roundToPx()
                val child = measurable.measure(constraints.offset(horizontal = -2 * margin))
                layout(constraints.constrainWidth(child.width + 2 * margin), child.height) {
                    child.placeRelative(margin, 0)
                }
            }
            .shadow(elevation = if (isFloating && !useGlass) 8.dp else 0.dp, shape = shape),
        enableDismissFromStartToEnd = sheetGestureState.isAtRest,
        enableDismissFromEndToStart = sheetGestureState.isAtRest,
        // Release the drag immediately when the action fires or the sheet opens.
        gesturesEnabled = !swipeState.latch.isFired && sheetGestureState.isAtRest,
        state = dismissState,
        icon = { direction -> MiniPlayerSwipeIcon(direction, miniPlayerType, likeState) },
    ) {
        val colorPalette = colorPalette()
        val nativeBackground = surfaceColor(colorPalette.background2)
        val miniPlayerBlack = LocalNativeSurfaceMix.current?.miniPlayerBlack
            ?: if (colorPaletteName == ColorPaletteName.PureBlack || colorPaletteName == ColorPaletteName.ModernBlack) 1f else 0f
        Box(
            modifier = Modifier
                .then(
                    if (miniOverlayBackdrop === visibleMiniPlayerBackdrop) Modifier.layerBackdrop(visibleMiniPlayerBackdrop)
                    else Modifier,
                )
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = shapedPressIndication(shape),
                    onLongClick = {
                        requestQueue?.invoke() ?: navController?.navigate(NavRoutes.queue.name)
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                    },
                    onClick = showPlayer
                )
                .fillMaxWidth()
                .onSizeChanged { measuredWidth = it.width }
                .testTag("mini.player.body")
        ) {
            Box(Modifier.matchParentSize()
                .clip(shape)
                .glassMiniPlayerBodyVisibility(glass, miniBodyProgress)
                .glassMiniPlayerBackground(
                    glass, shape, glassBackdrop,
                    lerp(nativeBackground, Color.Black, miniPlayerBlack),
                    exportedBackdrop = controlsBackdrop,
                    foldInProgress = folding.takeIf { isFloating || NavigationBarPosition.Bottom.isCurrent() },
                    progressColor = colorPalette.favoritesOverlay,
                    progressFraction = if (showLine) ({ 0f }) else progressFraction,
                )
            )
            Row(
                horizontalArrangement = bodySpacing,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
                    .padding(bodyPadding),
            ) {
            // Export only the rendered body, never the cover or these controls themselves.
            CompositionLocalProvider(
                LocalGlassBackdrop provides controlMaterial,
                LocalGlassContainerBackdrop provides controlMaterial,
                LocalGlassMaterialSource provides controlSource,
                LocalGlassOverlayBackdrop provides miniOverlayBackdrop,
            ) {
            Spacer(
                modifier = Modifier.miniFoldSize(width = { 2.dp * (1f - foldProgress()) })
            )

            MiniPlayerTrackContent(
                mediaItem = mediaItem,
                player = player,
                artworkUrl = artworkUrl,
                displayTitle = displayTitle,
                displayArtist = displayArtist,
                showArtwork = { showArtwork },
                showSongInfo = { showSongInfo },
                artworkDrawn = { artworkDrawn },
                onArtworkDrawn = { artworkDrawn = true },
                likeState = { likeState },
                disableScrollingText = { disableScrollingText },
                foldProgress = foldProgress,
                contentHeight = contentHeight,
                artworkPadding = artworkPadding,
            )

            Spacer(
                modifier = Modifier.miniFoldSize(width = { 2.dp * (1f - foldProgress()) })
            )

            MiniPlayerActionRail(
                activeButtons = activeButtons,
                controlsSpacing = controlsSpacing,
                modifier = Modifier
                    .miniFoldSize(height = contentHeight)
                    .conditional(showSongInfo) { reserveMiniPlayerSongInfo() },
                shouldBePlaying = shouldBePlaying,
                isBuffering = isBuffering,
                colorPaletteName = colorPaletteName,
                colorPaletteMode = colorPaletteMode,
                glass = glass,
                rotationAngle = rotationAngle,
                likeState = likeState,
                controlsColorTextState = controlsColorTextState,
                onTogglePlayback = {
                    if (shouldBePlaying) {
                        binder?.gracefulPause()
                    } else {
                        binder?.gracefulPlay()
                    }
                    if (effectRotationEnabled) isRotated = !isRotated
                },
                onLikeClick = ::toggleLike,
                onAudioOutputClick = { openMiniPlayerAudioOutput(context, menuState) },
                showPlayer = showPlayer,
                mediaItem = mediaItem,
                context = context,
                player = player,
                binder = binder,
                effectRotationEnabled = effectRotationEnabled,
                isRotated = isRotated,
                onRotatedChange = { isRotated = it },
                pendingAction = pendingMiniPlayerAction,
                navController = navController,
                hidePlayer = hidePlayer,
            )

            Spacer(
                modifier = Modifier.miniFoldSize(width = { 2.dp * (1f - foldProgress()) })
            )
            }
            }
            if (showLine) {
                Spacer(
                    Modifier.matchParentSize()
                        .clip(shape)
                        .glassMiniPlayerBodyVisibility(glass, miniBodyProgress)
                        .miniPlayerProgressLine(progressFraction) { controlsColorTextState.value }
                )
            }
        }
    }
}

internal fun Modifier.miniPlayerProgressLine(progress: () -> Float, color: () -> Color): Modifier = drawBehind {
    val fraction = progress().coerceIn(0f, 1f)
    if (fraction > 0f) {
        val thickness = 2.dp.toPx()
        drawRect(color(), Offset(0f, size.height - thickness), Size(size.width * fraction, thickness))
    }
}
