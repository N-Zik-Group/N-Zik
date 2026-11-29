package app.n_zik.android.ui.screens.player

import app.n_zik.android.components.settings.appearance.preview.LocalThemePreview
import androidx.compose.runtime.CompositionLocalProvider
import app.n_zik.android.components.glass.LocalGlassOverlayArtworkBackdrop
import app.n_zik.android.components.glass.GlassScope
import app.n_zik.android.components.glass.OverlayFade
import app.n_zik.android.components.glass.hasOverlayContent
import app.n_zik.android.components.glass.rememberOverlayTransition
import app.n_zik.android.components.player.coverOverlayNeedsArtwork
import app.n_zik.android.components.glass.backdrop.backdrops.layerBackdrop
import app.n_zik.android.components.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.components.glass.rememberGlassRawPressFeedback


import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import app.n_zik.android.components.player.PlayerCoverIdentity
import app.n_zik.android.components.player.rememberPlayerCoverIdentity
import app.n_zik.android.components.player.ReportFirstPresentedPlayerCover
import app.n_zik.android.components.player.ReportPresentedPlayerCover
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.PressGestureScope
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.media3.common.PlaybackParameters
import kotlinx.coroutines.coroutineScope
import app.n_zik.android.core.coil.imageLoadingViewport
import app.n_zik.android.core.coil.rememberImageLoadingViewportPainter
import app.n_zik.android.listentogether.ListenTogetherGuestGuardPlayer
import app.n_zik.android.utils.DEFAULT_HOLD_TO_SPEED_UP_RATE
import app.n_zik.android.utils.HOLD_TO_SPEED_UP_RATE_RANGE
import app.n_zik.android.utils.holdToSpeedUpKey
import app.n_zik.android.utils.holdToSpeedUpRateKey
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.components.glass.glassImageRim
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.database.Database
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.enums.ThumbnailCoverType
import app.n_zik.android.enums.ThumbnailType
import app.n_zik.android.playback.exceptions.LoginRequiredException
import app.n_zik.android.playback.exceptions.NoInternetException
import app.n_zik.android.playback.exceptions.PlayableFormatNonSupported
import app.n_zik.android.playback.exceptions.PlayableFormatNotFoundException
import app.n_zik.android.playback.exceptions.TimeoutException
import app.n_zik.android.playback.exceptions.UnknownException
import app.n_zik.android.playback.exceptions.UnplayableException
import app.n_zik.android.playback.exceptions.VideoIdMismatchException
import app.n_zik.android.playback.services.isDnsFailure
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.isRawConnectionFailure
import app.n_zik.android.playback.services.isStreamResolutionOffline
import app.n_zik.android.thumbnailShape
import app.n_zik.android.typography
import app.n_zik.android.extensions.nextvisualizer.views.NextVisualizer
import app.n_zik.android.ui.components.themed.RotateThumbnailCoverAnimation
import app.n_zik.android.ui.styling.Dimensions
import app.n_zik.android.ui.styling.px
import app.n_zik.android.utils.DisposableListener
import app.n_zik.android.utils.clickOnLyricsTextKey
import app.n_zik.android.utils.coverThumbnailAnimationKey
import app.n_zik.android.utils.currentWindow
import app.n_zik.android.utils.doubleShadowDrop
import app.n_zik.android.utils.isLandscape
import app.n_zik.android.utils.isNetworkConnected
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.showCoverThumbnailAnimationKey
import app.n_zik.android.utils.showlyricsthumbnailKey
import app.n_zik.android.utils.showvisthumbnailKey
import app.n_zik.android.utils.thumbnailTypeKey
import app.n_zik.android.utils.thumbnailpauseKey
import app.n_zik.android.utils.cropVideoThumbnailsKey

import app.n_zik.android.core.utils.Toaster
import timber.log.Timber
import java.net.UnknownHostException
import java.nio.channels.UnresolvedAddressException
import app.n_zik.android.utils.coroutines.NzikDispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import app.n_zik.android.components.player.lyrics.LyricsScreen
import app.n_zik.android.playback.exceptions.ExplicitContentException
import androidx.media3.datasource.HttpDataSource
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal const val THUMBNAIL_TRANSITION_MS = 500
private const val ARTWORK_PREFETCH_SETTLE_TIMEOUT_MS = 1200L

@UnstableApi
internal fun Player.neighboringThumbnailUrls(): List<String> =
    listOf(nextMediaItemIndex, previousMediaItemIndex)
        .filter { it in 0 until mediaItemCount && it != currentMediaItemIndex }
        .mapNotNull { getMediaItemAt(it).mediaMetadata.artworkUri?.toString() }
        .distinct()

@ExperimentalAnimationApi
@UnstableApi
@Composable
internal fun Thumbnail(
    thumbnailTapEnabledKey: Boolean,
    isShowingLyrics: Boolean,
    onShowLyrics: (Boolean) -> Unit,
    isShowingStatsForNerds: Boolean,
    onShowStatsForNerds: (Boolean) -> Unit,
    isShowingVisualizer: Boolean,
    onShowEqualizer: (Boolean) -> Unit,
    onMaximize: () -> Unit,
    onDoubleTap: () -> Unit,
    showthumbnail: Boolean,
    modifier: Modifier = Modifier,
    verticalPadding: Dp = 8.dp,
    currentArtworkUrl: String? = null,
    publishArtworkColors: Boolean = false,
    prefetchAdjacentArtwork: Boolean = false,
    prefetchAfterTransition: Boolean = true,
    onArtworkPresented: ((PlayerCoverIdentity) -> Unit)? = null,
    presentationOccurrence: Long = 0L,
    onArtworkFirstPresented: ((Long, PlayerCoverIdentity) -> Unit)? = null,
    rotationActive: Boolean = true,
    onWindowTransition: ((Transition<Timeline.Window>?) -> Unit)? = null,
) {
    val context = LocalContext.current
    val binder = LocalPlayerServiceBinder.current
    val playerUpdateTrigger by binder?.playerUpdateTrigger?.collectAsStateWithLifecycle(0, context = NzikDispatchers.DATA) ?: remember { mutableStateOf(0) }
    val player = LocalThemePreview.current?.player ?: binder?.player ?: return

    val (thumbnailSizeDp, thumbnailSizePx) = Dimensions.thumbnails.player.song.let {
        it to (it - 64.dp).px
    }

    var showlyricsthumbnail by rememberPreference(showlyricsthumbnailKey, true)
    var nullableWindow by remember(playerUpdateTrigger) {
        mutableStateOf(player.currentWindow)
    }

    var error by remember {
        mutableStateOf<PlaybackException?>(player.playerError)
    }

    val localMusicFileNotFoundError = stringResource(R.string.player_error_local_file_not_found)
    val networkerror = stringResource(R.string.downloads_error_network)
    val notfindplayableaudioformaterror =
        stringResource(R.string.player_error_no_playable_format)
    val originalvideodeletederror =
        stringResource(R.string.player_error_source_deleted)
    val songnotplayabledueserverrestrictionerror =
        stringResource(R.string.downloads_error_server_restriction)
    val videoidmismatcherror =
        stringResource(R.string.player_error_video_id_mismatch)
    val unknownplaybackerror =
        stringResource(R.string.player_error_unknown)

    val unknownerror = stringResource(R.string.common_error_unknown)
    val nointerneterror = stringResource(R.string.common_error_no_internet)
    val timeouterror = stringResource(R.string.common_error_connection_timeout)
    val explicterror = stringResource(R.string.parental_control_is_enabled)
    val formatUnsupported = stringResource(R.string.player_error_unsupported_format)



    val clickLyricsText by rememberPreference(clickOnLyricsTextKey, true)
    var showvisthumbnail by rememberPreference(showvisthumbnailKey, true)
    //var expandedlyrics by rememberPreference(expandedlyricsKey,false)

    var neighboringArtwork by remember(player, prefetchAdjacentArtwork) {
        mutableStateOf(if (prefetchAdjacentArtwork) player.neighboringThumbnailUrls() else emptyList())
    }
    player.DisposableListener(prefetchAdjacentArtwork) {
        object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (prefetchAdjacentArtwork && events.containsAny(
                        Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_TIMELINE_CHANGED,
                        Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED,
                    )
                ) neighboringArtwork = player.neighboringThumbnailUrls()
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                nullableWindow = player.currentWindow
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                error = player.playerError
            }

            override fun onPlayerError(playbackException: PlaybackException) {
                error = playbackException
                binder?.stopRadio()
                //context.stopService(context.intent<PlayerService>())
                //context.stopService(context.intent<MyDownloadService>())
            }
        }
    }

    val window = nullableWindow ?: return

    val viewport = LocalWindowInfo.current.containerSize
    val displayEdge = maxOf(viewport.width, viewport.height).takeIf { it > 0 } ?: 1000
    val artworkToPrefetch = neighboringArtwork
    val canPrefetch by rememberUpdatedState(prefetchAfterTransition)
    LaunchedEffect(window.uid, artworkToPrefetch, displayEdge) {
        if (artworkToPrefetch.isEmpty()) return@LaunchedEffect
        delay(THUMBNAIL_TRANSITION_MS.toLong())
        // A missing cover may never reach the normal palette presentation signal.
        withTimeoutOrNull(ARTWORK_PREFETCH_SETTLE_TIMEOUT_MS) {
            snapshotFlow { canPrefetch }.first { it }
        }
        withContext(NzikDispatchers.DATA) {
            artworkToPrefetch.forEach { ImageCacheFactory.preloadImage(it, displayEdge) }
        }
    }


    val showCoverThumbnailAnimation by rememberPreference(showCoverThumbnailAnimationKey, false)
    var coverThumbnailAnimation by rememberPreference(coverThumbnailAnimationKey, ThumbnailCoverType.Vinyl)
    val captureLyricsArtwork = showlyricsthumbnail && coverOverlayNeedsArtwork(GlassScope.Lyrics)
    val captureVisualizerArtwork = showvisthumbnail && coverOverlayNeedsArtwork(GlassScope.Visualizer)


    val windowTransition = updateTransition(window, label = "coverWindow")
    DisposableEffect(windowTransition, onWindowTransition) {
        onWindowTransition?.invoke(windowTransition)
        onDispose { onWindowTransition?.invoke(null) }
    }
    windowTransition.AnimatedContent(
        contentKey = { it.uid },
        transitionSpec = {
            val duration = THUMBNAIL_TRANSITION_MS
            val slideDirection = if (targetState.firstPeriodIndex > initialState.firstPeriodIndex)
                AnimatedContentTransitionScope.SlideDirection.Left
            else AnimatedContentTransitionScope.SlideDirection.Right

            ContentTransform(
                targetContentEnter = slideIntoContainer(
                    towards = slideDirection,
                    animationSpec = tween(duration)
                ) + fadeIn(
                    animationSpec = tween(duration)
                ) + scaleIn(
                    initialScale = 0.85f,
                    animationSpec = tween(duration)
                ),
                initialContentExit = slideOutOfContainer(
                    towards = slideDirection,
                    animationSpec = tween(duration)
                ) + fadeOut(
                    animationSpec = tween(duration)
                ) + scaleOut(
                    targetScale = 0.85f,
                    animationSpec = tween(duration)
                ),
                // Both covers fill the same viewport. Only their position, scale and alpha animate.
                sizeTransform = null
            )
        },
        contentAlignment = Alignment.Center
    ) { currentWindow ->

        val isCurrentWindow = currentWindow.uid == window.uid
        val metadataArtworkUrl = currentWindow.mediaItem.mediaMetadata.artworkUri?.toString()
        var lastVisibleArtworkUrl by remember(currentWindow.uid) { mutableStateOf(metadataArtworkUrl) }
        val artworkUrl = if (isCurrentWindow) currentArtworkUrl ?: metadataArtworkUrl else lastVisibleArtworkUrl
        if (isCurrentWindow) SideEffect { lastVisibleArtworkUrl = artworkUrl }
        val coverIdentity = rememberPlayerCoverIdentity(currentWindow.mediaItem.mediaId, artworkUrl.orEmpty())
        val artworkDrawn = remember(coverIdentity) { mutableStateOf(false) }
        val coverPainter = ImageCacheFactory.Painter(
            thumbnailUrl = artworkUrl,
            onArtworkDrawn = { artworkDrawn.value = true },
            publishArtworkColors = publishArtworkColors && isCurrentWindow,
            playerArtworkMediaId = currentWindow.mediaItem.mediaId,
        )

        if (onArtworkPresented != null) ReportPresentedPlayerCover(
            identity = coverIdentity,
            ready = artworkDrawn.value,
            active = isCurrentWindow && transition.targetState == EnterExitState.Visible,
            motionSettled = transition.currentState == EnterExitState.Visible && !transition.isRunning,
            occurrence = presentationOccurrence,
            onPresented = { onArtworkPresented(coverIdentity) },
        )
        if (onArtworkFirstPresented != null) ReportFirstPresentedPlayerCover(
            occurrence = presentationOccurrence,
            identity = coverIdentity,
            ready = artworkDrawn.value,
            active = isCurrentWindow && transition.targetState == EnterExitState.Visible,
            onPresented = onArtworkFirstPresented,
        )

        val thumbnailType by rememberPreference(thumbnailTypeKey, ThumbnailType.Modern)
        val cropVideoThumbnails by rememberPreference(cropVideoThumbnailsKey, true)
        val holdToSpeedUp by rememberPreference(holdToSpeedUpKey, false)
        val savedBoostRate by rememberPreference(holdToSpeedUpRateKey, DEFAULT_HOLD_TO_SPEED_UP_RATE)
        val holdToSpeedUpRate = savedBoostRate.takeIf { it in HOLD_TO_SPEED_UP_RATE_RANGE }
            ?: DEFAULT_HOLD_TO_SPEED_UP_RATE
        val listenTogetherGuestLock by app.n_zik.android.listentogether.listenTogetherGuestLock
        val haptic = LocalHapticFeedback.current

        var isHoldingToSpeedUp by remember { mutableStateOf(false) }
        var originalPlaybackSpeed by remember { mutableFloatStateOf(1f) }

        val startSpeedBoost = remember(player, listenTogetherGuestLock, holdToSpeedUpRate, context) {
            boost@{
                if (listenTogetherGuestLock) {
                    ListenTogetherGuestGuardPlayer.reportUiBlockedOp(context)
                } else if (player.isPlaying) {
                    val playbackParameters = player.playbackParameters
                    if (playbackParameters.speed >= holdToSpeedUpRate) return@boost
                    originalPlaybackSpeed = playbackParameters.speed
                    player.playbackParameters = PlaybackParameters(holdToSpeedUpRate, playbackParameters.pitch)
                    isHoldingToSpeedUp = true
                    try {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    } catch (_: Exception) {}
                }
            }
        }

        val stopSpeedBoost = remember(player) {
            {
                if (isHoldingToSpeedUp) {
                    isHoldingToSpeedUp = false
                    player.playbackParameters = PlaybackParameters(originalPlaybackSpeed, player.playbackParameters.pitch)
                }
            }
        }

        DisposableEffect(player) {
            onDispose {
                stopSpeedBoost()
            }
        }

        val coverPressFeedback = rememberGlassRawPressFeedback()

        val handleArtworkPress: suspend PressGestureScope.(Offset) -> Unit = { offset ->
            val pressScope = this
            coroutineScope {
                launch { coverPressFeedback.onPress(pressScope, offset) }
                try {
                    tryAwaitRelease()
                } finally {
                    stopSpeedBoost()
                }
            }
        }

        val handleArtworkLongPress = {
            if (holdToSpeedUp && player.isPlaying && !listenTogetherGuestLock) {
                startSpeedBoost()
            } else if (listenTogetherGuestLock) {
                ListenTogetherGuestGuardPlayer.reportUiBlockedOp(context)
            } else {
                onShowStatsForNerds(true)
            }
        }

        val handleArtworkTap = if (thumbnailTapEnabledKey) {
            {
                if (!isHoldingToSpeedUp) {
                    onShowLyrics(true)
                    onShowEqualizer(false)
                }
            }
        } else null

        val handleArtworkDoubleTap = {
            if (!isHoldingToSpeedUp) {
                onDoubleTap()
            }
        }

        val lyricsVisible = isCurrentWindow && showlyricsthumbnail && isShowingLyrics && error == null
        val visualizerVisible = isCurrentWindow && showvisthumbnail && isShowingVisualizer
        val lyricsFade = rememberOverlayTransition(lyricsVisible)
        val visualizerFade = rememberOverlayTransition(visualizerVisible)
        val overlayArtworkBackdrop = if ((captureLyricsArtwork && lyricsFade.hasOverlayContent) ||
            (captureVisualizerArtwork && visualizerFade.hasOverlayContent))
            rememberLayerBackdrop() else null
        var modifierUiType = modifier

        if (showthumbnail)
            if ((!isShowingLyrics && !isShowingVisualizer) || (isShowingVisualizer && showvisthumbnail) || (isShowingLyrics && showlyricsthumbnail))
                if (thumbnailType == ThumbnailType.Modern)
                    modifierUiType = modifier
                        .padding(vertical = verticalPadding)
                        .aspectRatio(1f)
                        //.size(thumbnailSizeDp)
                        .fillMaxSize()
                        //.dropShadow(thumbnailShape(), colorPalette().overlay.copy(0.1f), 6.dp, 2.dp, 2.dp)
                        //.dropShadow(thumbnailShape(), colorPalette().overlay.copy(0.1f), 6.dp, (-2).dp, (-2).dp)
                        .doubleShadowDrop(if (showCoverThumbnailAnimation) CircleShape else thumbnailShape(), 4.dp, 8.dp)
                        //.clip(thumbnailShape())
                        .clip(if (showCoverThumbnailAnimation) CircleShape else thumbnailShape())
                //.padding(14.dp)
                else modifierUiType = modifier
                    .aspectRatio(1f)
                    //.size(thumbnailSizeDp)
                    //.padding(14.dp)
                    .fillMaxSize()
                    //.clip(thumbnailShape())
                    .clip(if (showCoverThumbnailAnimation) CircleShape else thumbnailShape())



        Box(
            modifier = modifierUiType
        ) {
            if (showthumbnail) {
                // Export the artwork sibling only; lyrics/visualizer utilities never enter this source.
                Box(Modifier.matchParentSize().then(
                    if (overlayArtworkBackdrop != null) Modifier.layerBackdrop(overlayArtworkBackdrop) else Modifier
                )) {
                if ((!isShowingLyrics && !isShowingVisualizer) || (isShowingVisualizer && showvisthumbnail) || (isShowingLyrics && showlyricsthumbnail)) {
                        val viewportPainter = rememberImageLoadingViewportPainter(coverPainter)
                        if (showCoverThumbnailAnimation)
                            RotateThumbnailCoverAnimation(
                                painter = coverPainter,
                                isSongPlaying = player.isPlaying,
                                rotationActive = rotationActive && isCurrentWindow,
                                modifier = Modifier
                                    .glassImageRim(CircleShape)
                                    .then(coverPressFeedback.modifier())
                                    .pointerInput(thumbnailTapEnabledKey, holdToSpeedUp, holdToSpeedUpRate, listenTogetherGuestLock, player.isPlaying) {
                                        detectTapGestures(
                                            onPress = handleArtworkPress,
                                            onLongPress = { handleArtworkLongPress() },
                                            onTap = handleArtworkTap?.let { tap -> { tap() } },
                                            onDoubleTap = { handleArtworkDoubleTap() }
                                        )

                                    },
                                type = coverThumbnailAnimation
                            )
                        else
                            Image (
                                painter = viewportPainter,
                                contentDescription = null,
                                contentScale = if (cropVideoThumbnails) ContentScale.Crop else ContentScale.Fit,
                                modifier = Modifier
                                    .then(coverPressFeedback.modifier())
                                    .pointerInput(thumbnailTapEnabledKey, holdToSpeedUp, holdToSpeedUpRate, listenTogetherGuestLock, player.isPlaying) {
                                        detectTapGestures(
                                            onPress = handleArtworkPress,
                                            onLongPress = { handleArtworkLongPress() },
                                            onTap = handleArtworkTap?.let { tap -> { tap() } },
                                            onDoubleTap = { handleArtworkDoubleTap() }
                                        )

                                    }
                                    .fillMaxSize()
                                    .clip(thumbnailShape())
                                    .glassImageRim(thumbnailShape())
                                    .imageLoadingViewport(viewportPainter)
                            )

                }

                }

                CompositionLocalProvider(LocalGlassOverlayArtworkBackdrop provides overlayArtworkBackdrop) {
                //if (!currentWindow.mediaItem.isLocal)
                OverlayFade(lyricsVisible, state = lyricsFade) {
                    LyricsScreen(
                        mediaId = currentWindow.mediaItem.mediaId,
                        isDisplayed = lyricsVisible,
                        onDismiss = {
                            //if (thumbnailTapEnabledKey)
                            onShowLyrics(false)
                        },
                        ensureSongInserted = { Database.insertIgnore( currentWindow.mediaItem ) },
                        size = thumbnailSizeDp,
                        mediaMetadataProvider = currentWindow.mediaItem::mediaMetadata,
                        durationProvider = player::getDuration,
                        isLandscape = isLandscape,
                        clickLyricsText = clickLyricsText,
                        fadeHosted = true,
                    )
                }

                }

                val showWindowStats = isShowingStatsForNerds && error == null && (
                    coverIdentity.artworkUri.isBlank() || coverIdentity.artworkUri == "null" ||
                        showCoverThumbnailAnimation && coverThumbnailAnimation == ThumbnailCoverType.CD ||
                        artworkDrawn.value
                    )
                StatsForNerds(
                    mediaId = currentWindow.mediaItem.mediaId,
                    isDisplayed = showWindowStats,
                    onDismiss = { onShowStatsForNerds(false) }
                )

                AnimatedVisibility(
                    visible = isHoldingToSpeedUp,
                    enter = fadeIn(animationSpec = tween(150)) + scaleIn(initialScale = 0.85f, animationSpec = tween(150)),
                    exit = fadeOut(animationSpec = tween(150)) + scaleOut(targetScale = 0.85f, animationSpec = tween(150)),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.75f),
                        shadowElevation = 8.dp,
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.play_forward),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            BasicText(
                                text = stringResource(
                                    R.string.player_playback_speed_value,
                                    holdToSpeedUpRate
                                ),
                                style = TextStyle(
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                            )
                        }
                    }
                }
                if (visualizerFade.hasOverlayContent) {
                    CompositionLocalProvider(LocalGlassOverlayArtworkBackdrop provides overlayArtworkBackdrop) {
                        OverlayFade(visualizerVisible, durationMillis = 500, state = visualizerFade) {
                            NextVisualizer(isDisplayed = visualizerVisible, fadeHosted = true)
                        }
                    }
                }

                LaunchedEffect(error) {
                    val currentError = error
                    if (currentError != null) {
                        // S5/A3/F5a (offline gate, 2026-10-22): the service gate toasts the offline marker,
                        // DNS failures (even while the monitor reads "online") and offline raw connection failures — skip the duplicate.
                        if (isStreamResolutionOffline(currentError) ||
                            isDnsFailure(currentError) ||
                            (currentWindow.mediaItem.isLocal == false &&
                                isRawConnectionFailure(currentError) &&
                                !isNetworkConnected(context))
                        ) return@LaunchedEffect
                        Timber.tag("Thumbnail").e("Playback error: ${error?.cause?.cause}")
                        
                        var httpCode: Int? = null
                        var currentCause: Throwable? = error?.cause
                        while (currentCause != null) {
                            if (currentCause is HttpDataSource.InvalidResponseCodeException) {
                                httpCode = currentCause.responseCode
                                break
                            }
                            currentCause = currentCause.cause
                        }

                        val specificErrorString = if (currentWindow.mediaItem.isLocal)
                            localMusicFileNotFoundError
                        else if (httpCode == 403)
                            songnotplayabledueserverrestrictionerror
                        else when (error?.cause?.cause) {
                            is UnresolvedAddressException, is UnknownHostException -> networkerror
                            is PlayableFormatNotFoundException -> notfindplayableaudioformaterror
                            is UnplayableException -> originalvideodeletederror
                            is LoginRequiredException -> songnotplayabledueserverrestrictionerror
                            is VideoIdMismatchException -> videoidmismatcherror
                            is PlayableFormatNonSupported -> formatUnsupported
                            is NoInternetException -> nointerneterror
                            is TimeoutException -> timeouterror
                            is ExplicitContentException -> explicterror
                            is UnknownException -> unknownerror
                            else -> unknownplaybackerror
                        }
                        
                        if (error?.cause?.cause is ExplicitContentException) {
                            Toaster.w(specificErrorString)
                        } else {
                            Toaster.e(specificErrorString)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
fun Modifier.thumbnailpause(
    shouldBePlaying: Boolean
) = composed {
    var thumbnailpause by rememberPreference(thumbnailpauseKey, true)
    val scale by animateFloatAsState(if ((thumbnailpause) && (!shouldBePlaying)) 0.9f else 1f)

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }

}



