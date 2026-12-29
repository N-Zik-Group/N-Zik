@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
package app.n_zik.android.feature.player.screen.miniplayer

import android.content.Context
import androidx.annotation.OptIn as AndroidOptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import timber.log.Timber

import app.n_zik.android.LocalPendingMiniPlayerAction
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.LocalPlayerSheetState
import app.n_zik.android.R
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.app.navigation.options.NavigationBarPosition
import app.n_zik.android.app.navigation.policy.LocalMiniPlayerQueueRequest
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.media.displayTrackTitle
import app.n_zik.android.core.media.localTrackTag
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.settings.backgroundProgressKey
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.data.settings.colorPaletteNameKey
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.effectRotationKey
import app.n_zik.android.data.settings.miniPlayerTypeKey
import app.n_zik.android.data.settings.playerControlsColorsKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.sync.YouTubeSync
import app.n_zik.android.design.glass.artwork.rememberGlassArtwork
import app.n_zik.android.design.glass.material.surfaces.miniPlayerSwipeBackgroundColor
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.items.rememberSongRowArtistCredits
import app.n_zik.android.design.items.rememberSongRowMetadata
import app.n_zik.android.design.layout.modifiers.conditional
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.state.saveable.TolerantBoolStateSaver
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.surfaceColor
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.swipe.NzikSwipeActionBox
import app.n_zik.android.design.theme.LocalAmbientArtworkPaint
import app.n_zik.android.design.theme.LocalPaletteFadeTarget
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.feature.library.songs.components.songArtistDisplayLabel
import app.n_zik.android.feature.player.components.artwork.monochromeControlsColor
import app.n_zik.android.feature.player.components.artwork.rememberArtworkDisplayColors
import app.n_zik.android.feature.player.components.background.rememberPlayerColorFade
import app.n_zik.android.feature.player.components.miniplayer.rememberMiniPlayerProgress
import app.n_zik.android.feature.player.components.miniplayer.rememberMiniPlayerSheetGestureState
import app.n_zik.android.feature.player.components.queue.LocalQueueSmartShuffle
import app.n_zik.android.feature.player.components.queue.showPlayerSmartShuffle
import app.n_zik.android.feature.player.options.BackgroundProgress
import app.n_zik.android.feature.player.options.MiniPlayerButton
import app.n_zik.android.feature.player.options.MiniPlayerType
import app.n_zik.android.feature.player.options.PlayerControlsColors
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.playback.services.isLocal

@AndroidOptIn(UnstableApi::class)
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun MiniPlayer(
    showPlayer: () -> Unit,
    hidePlayer: () -> Unit,
    navController: NavController? = null,
) {
    val fold = rememberMiniFold()
    val preview = LocalThemePreview.current
    val binder = LocalPlayerServiceBinder.current
    val player = preview?.player ?: binder?.player ?: return

    val context = LocalContext.current
    val menuState = LocalMenuState.current

    val pendingMiniPlayerAction = LocalPendingMiniPlayerAction.current
    val requestQueue = LocalMiniPlayerQueueRequest.current

    val playerUpdateTrigger by binder?.playerUpdateTrigger?.collectAsStateWithLifecycle(0, context = NzikDispatchers.DATA) ?: remember { mutableStateOf(0) }

    val playback = rememberMiniPlayerPlayback(player, playerUpdateTrigger)
    val hapticFeedback = LocalHapticFeedback.current
    val nullableMediaItem by playback.mediaItem
    val shouldBePlaying by playback.shouldBePlaying
    val isBuffering by playback.isBuffering

    val mediaItem = nullableMediaItem ?: return
    val (displayTitle, displayArtist, artworkUrl) = miniPlayerMetadata(mediaItem, player)
    var artworkDrawn by remember(artworkUrl) { mutableStateOf(artworkUrl.isNullOrBlank()) }

    val likeState by remember( mediaItem.mediaId, preview ) {
        if (preview != null) flowOf(null) else Database.songTable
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

    val colorPaletteName by rememberPreference(colorPaletteNameKey, ColorPaletteName.Dynamic)
    val colorPaletteMode by rememberPreference(colorPaletteModeKey, ColorPaletteMode.Dark)
    val controlsColorTextState = rememberMiniControlsColor(artworkUrl, colorPaletteName, colorPaletteMode)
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
    val progressFraction = rememberMiniProgress(backgroundProgress, player, playerUpdateTrigger)
    val showLine = backgroundProgress == BackgroundProgress.MiniPlayerLine
    val effectRotationEnabled by rememberPreference(effectRotationKey, false)
    var isRotated by rememberSaveable(saver = TolerantBoolStateSaver("miniPlayer.isRotated")) { mutableStateOf(false) }

    val sheetGestureState by rememberMiniPlayerSheetGestureState { playerSheetState.progress }
    val opening = sheetGestureState.isOpening
    LaunchedEffect(opening, dismissState) {
        if (opening) dismissState.settleForPlayerOpening()
    }

    val rotationAngle by animateFloatAsState(
        targetValue = if (isRotated) 360F else 0f,
        animationSpec = tween(durationMillis = 200), label = ""
    )

    val disableScrollingText by rememberPreference(disableScrollingTextKey, false)

    val isFloating = NavigationBarPosition.BottomFloating.isCurrent()
    val glass = rememberGlassSettings()
    val useGlass = glass.usesGlassMaterial(GlassArea.MiniPlayer)
    val layers = rememberMiniLayers(useGlass, playerSheetState)
    val shape = uiRoundnessShape()
    val swipeColor = surfaceColor(colorPalette().background1)
    NzikSwipeActionBox(
        shape = shape,
        color = swipeColor,
        restingColor = miniPlayerSwipeBackgroundColor(glass, false, swipeColor),
        settings = glass,
        area = GlassArea.MiniPlayer,
        backdrop = layers.glassBackdrop,
        modifier = Modifier.miniSwipeMargin(fold.progress, isFloating && !useGlass, shape),
        enableDismissFromStartToEnd = sheetGestureState.isAtRest,
        enableDismissFromEndToStart = sheetGestureState.isAtRest,
        // Release the drag immediately when the action fires or the sheet opens.
        gesturesEnabled = !swipeState.latch.isFired && sheetGestureState.isAtRest,
        state = dismissState,
        icon = { direction -> MiniPlayerSwipeIcon(direction, miniPlayerType, likeState) },
    ) {
        MiniBody(
            fold, layers, shape, glass, colorPaletteName, isFloating, showLine, progressFraction, controlsColorTextState,
            onLongClick = {
                requestQueue?.invoke() ?: navController?.navigate(NavRoutes.queue.name)
                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
            },
            showPlayer = showPlayer,
        ) { showArtwork, showSongInfo ->
            val foldProgress = fold.progress
            val contentHeight = fold.contentHeight
            Spacer(
                modifier = Modifier.miniFoldSize(width = { 2.dp * (1f - foldProgress()) })
            )

            MiniPlayerTrackContent(
                mediaItem = mediaItem,
                player = player,
                artworkUrl = artworkUrl,
                displayTitle = displayTitle,
                displayArtist = displayArtist,
                showArtwork = showArtwork,
                showSongInfo = showSongInfo,
                artworkDrawn = { artworkDrawn },
                onArtworkDrawn = { artworkDrawn = true },
                likeState = { likeState },
                disableScrollingText = { disableScrollingText },
                foldProgress = foldProgress,
                contentHeight = contentHeight,
                artworkPadding = fold.artworkPadding,
            )

            Spacer(
                modifier = Modifier.miniFoldSize(width = { 2.dp * (1f - foldProgress()) })
            )

            MiniPlayerActionRail(
                activeButtons = activeButtons,
                controlsSpacing = fold.controlsSpacing,
                modifier = Modifier
                    .miniFoldSize(height = contentHeight)
                    .conditional(showSongInfo()) { reserveMiniPlayerSongInfo() },
                shouldBePlaying = shouldBePlaying,
                isBuffering = isBuffering,
                colorPaletteName = colorPaletteName,
                colorPaletteMode = colorPaletteMode,
                glass = glass,
                rotationAngle = rotationAngle,
                likeState = likeState,
                controlsColorTextState = controlsColorTextState,
                onTogglePlayback = {
                    if (shouldBePlaying) binder?.gracefulPause() else binder?.gracefulPlay()
                    if (effectRotationEnabled) isRotated = !isRotated
                },
                onLikeClick = { toggleMiniLike(context, mediaItem) },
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
}

private fun toggleMiniLike(context: Context, mediaItem: MediaItem) {
    NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
        YouTubeSync.rotateSongLikeState(context, mediaItem)
    }
}

@Immutable
private data class MiniMetadata(val title: String, val artist: String, val artworkUrl: String?)

private fun String?.miniTitle(local: Boolean) = displayTrackTitle(this)?.takeIf { !local || localTrackTag(it) != null }

@AndroidOptIn(UnstableApi::class)
@Composable
private fun miniPlayerMetadata(mediaItem: MediaItem, player: Player): MiniMetadata {
    val songId = mediaItem.mediaId.substringAfterLast('/')
    val songIds = remember(songId) { listOf(songId) }
    val storedSong = rememberSongRowMetadata(songIds).value[songId]
    val storedCredits = rememberSongRowArtistCredits(songIds).value[songId].orEmpty()
    val song = storedSong ?: remember(mediaItem, songId) { mediaItem.asSong.copy(id = songId) }
    val displayTitle = song.title.miniTitle(song.isLocal) ?: mediaItem.mediaMetadata.title?.toString().miniTitle(song.isLocal)
        ?: stringResource(R.string.metadata_unknown_title)
    val displayArtist = songArtistDisplayLabel(song, storedCredits, mediaItem)
    val artworkUrl = rememberGlassArtwork(player)?.takeIf { it.mediaId == mediaItem.mediaId }?.uri
        ?: mediaItem.mediaMetadata.artworkUri?.toString()
    return MiniMetadata(displayTitle, displayArtist, artworkUrl)
}

@Composable
private fun rememberMiniControlsColor(
    artworkUrl: String?,
    colorPaletteName: ColorPaletteName,
    colorPaletteMode: ColorPaletteMode,
): State<Color> {
    val color = colorPalette()
    val lightTheme = colorPaletteMode == ColorPaletteMode.Light || (colorPaletteMode == ColorPaletteMode.System && !isSystemInDarkTheme())

    val playerControlsColors by rememberPreference(playerControlsColorsKey, PlayerControlsColors.Monochrome)
    return when (playerControlsColors) {
        PlayerControlsColors.Cover -> rememberCoverControlColor(artworkUrl, colorPaletteName, color, lightTheme)
        PlayerControlsColors.Monochrome -> rememberUpdatedState(monochromeControlsColor(color))
        else -> rememberUpdatedState(color.accent)
    }
}

@Composable
private fun rememberCoverControlColor(
    artworkUrl: String?,
    colorPaletteName: ColorPaletteName,
    color: ColorPalette,
    lightTheme: Boolean,
): State<Color> {
    val appArtwork = LocalAmbientArtworkPaint.current?.value
    return if (appArtwork != null) {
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

internal fun noMiniProgress() = 0f

@Composable
private fun rememberMiniProgress(
    backgroundProgress: BackgroundProgress,
    player: Player,
    playerUpdateTrigger: Int,
): () -> Float = when (backgroundProgress) {
    BackgroundProgress.Both, BackgroundProgress.MiniPlayer, BackgroundProgress.MiniPlayerLine ->
        rememberMiniPlayerProgress(player, playerUpdateTrigger)
    BackgroundProgress.Player, BackgroundProgress.Disabled -> ::noMiniProgress
}

@OptIn(ExperimentalMaterial3Api::class)
internal suspend fun SwipeToDismissBoxState.settleForPlayerOpening() {
    if (targetValue == SwipeToDismissBoxValue.Settled) return
    try {
        snapTo(SwipeToDismissBoxValue.Settled)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (e: Exception) {
        Timber.tag("MiniPlayer").d(e, "Could not settle the swipe")
    }
}

internal fun Modifier.miniPlayerProgressLine(progress: () -> Float, color: () -> Color): Modifier = drawBehind {
    val fraction = progress().coerceIn(0f, 1f)
    if (fraction > 0f) {
        val thickness = 2.dp.toPx()
        drawRect(color(), Offset(0f, size.height - thickness), Size(size.width * fraction, thickness))
    }
}
