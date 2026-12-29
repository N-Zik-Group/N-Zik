@file:JvmName("ThumbnailKt")
@file:JvmMultifileClass

package app.n_zik.android.feature.player.screen.artwork

import android.content.Context
import android.content.res.Resources
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coil.painter.imageLoadingViewport
import app.n_zik.android.core.coil.painter.rememberImageLoadingViewportPainter
import app.n_zik.android.core.configuration.isLandscape
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.settings.clickOnLyricsTextKey
import app.n_zik.android.data.settings.coverThumbnailAnimationKey
import app.n_zik.android.data.settings.cropVideoThumbnailsKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showCoverThumbnailAnimationKey
import app.n_zik.android.data.settings.showlyricsthumbnailKey
import app.n_zik.android.data.settings.showvisthumbnailKey
import app.n_zik.android.data.settings.thumbnailTypeKey
import app.n_zik.android.data.settings.thumbnailpauseKey
import app.n_zik.android.design.glass.backdrop.backdrops.layerBackdrop
import app.n_zik.android.design.glass.material.surfaces.glassImageRim
import app.n_zik.android.design.glass.overlay.LocalGlassOverlayArtworkBackdrop
import app.n_zik.android.design.glass.overlay.OverlayFade
import app.n_zik.android.design.glass.overlay.hasOverlayContent
import app.n_zik.android.design.glass.policy.GlassScope
import app.n_zik.android.design.layout.modifiers.doubleShadowDrop
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.theme.options.ThumbnailCoverType
import app.n_zik.android.design.theme.options.ThumbnailType
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.player.components.artwork.PlayerCoverIdentity
import app.n_zik.android.feature.player.components.artwork.ReportPresentedPlayerCover
import app.n_zik.android.feature.player.components.artwork.RotateThumbnailCoverAnimation
import app.n_zik.android.feature.player.components.artwork.coverOverlayNeedsArtwork
import app.n_zik.android.feature.player.components.artwork.rememberPlayerCoverIdentity
import app.n_zik.android.feature.player.components.lyrics.LyricsScreen
import app.n_zik.android.feature.player.screen.overlay.PlayerSpeedBoostBadge
import app.n_zik.android.feature.player.screen.stats.StatsCoverAvailability
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.integration.nextvisualizer.views.NextVisualizerOverlay
import app.n_zik.android.playback.controls.DisposableListener
import app.n_zik.android.playback.controls.currentWindow
import app.n_zik.android.playback.services.engine.isDnsFailure
import app.n_zik.android.playback.services.engine.isRawConnectionFailure
import app.n_zik.android.playback.services.engine.isStreamResolutionOffline
import app.n_zik.android.playback.services.isLocal

internal const val THUMBNAIL_TRANSITION_MS = 500
private const val ARTWORK_PREFETCH_SETTLE_TIMEOUT_MS = 1200L

@ExperimentalAnimationApi
@UnstableApi
@Composable
internal fun Thumbnail(
    thumbnailTapEnabledKey: Boolean,
    isShowingLyrics: Boolean,
    onShowLyrics: (Boolean) -> Unit,
    isShowingStatsForNerds: () -> Boolean,
    statsCoverAvailability: StatsCoverAvailability?,
    onShowStatsForNerds: (Boolean) -> Unit,
    isShowingVisualizer: Boolean,
    onShowEqualizer: (Boolean) -> Unit,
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
    rotationActive: Boolean = true,
    onWindowTransition: ((Transition<Timeline.Window>?) -> Unit)? = null,
) {
    val context = LocalContext.current
    val binder = LocalPlayerServiceBinder.current
    val playerUpdateTrigger by binder?.playerUpdateTrigger?.collectAsStateWithLifecycle(0, context = NzikDispatchers.DATA) ?: remember { mutableStateOf(0) }
    val player = LocalThemePreview.current?.player ?: binder?.player ?: return

    val showlyricsthumbnail by rememberPreference(showlyricsthumbnailKey, true)
    var nullableWindow by remember(playerUpdateTrigger) {
        mutableStateOf(player.currentWindow)
    }

    var error by remember {
        mutableStateOf<PlaybackException?>(player.playerError)
    }

    val resources = LocalResources.current
    val clickLyricsText by rememberPreference(clickOnLyricsTextKey, true)
    val showvisthumbnail by rememberPreference(showvisthumbnailKey, true)
    val neighboringArtwork = observeThumbnailPlayback(
        player, prefetchAdjacentArtwork,
        onWindow = { nullableWindow = it },
        onError = { error = it },
        stopRadio = { binder?.stopRadio() },
    )
    val window = nullableWindow ?: return
    PrefetchAdjacentArtwork(window, neighboringArtwork, prefetchAfterTransition)
    val showCoverThumbnailAnimation by rememberPreference(showCoverThumbnailAnimationKey, false)
    val coverThumbnailAnimation by rememberPreference(coverThumbnailAnimationKey, ThumbnailCoverType.Vinyl)
    val captureLyricsArtwork = captureOverlayArtwork(showlyricsthumbnail, GlassScope.Lyrics)
    val captureVisualizerArtwork = captureOverlayArtwork(showvisthumbnail, GlassScope.Visualizer)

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
        val artworkUrl = rememberWindowArtwork(currentWindow, isCurrentWindow, currentArtworkUrl)
        val coverIdentity = rememberPlayerCoverIdentity(currentWindow.mediaItem.mediaId, artworkUrl.orEmpty())
        val artworkDrawn = remember(coverIdentity) { mutableStateOf(false) }
        val coverPainter = ImageCacheFactory.Painter(
            thumbnailUrl = artworkUrl,
            onArtworkDrawn = { artworkDrawn.value = true },
            publishArtworkColors = publishArtworkColors && isCurrentWindow,
            playerArtworkMediaId = currentWindow.mediaItem.mediaId,
        )

        ReportThumbnailPresentation(
            coverIdentity, artworkDrawn, transition, isCurrentWindow,
            presentationOccurrence, onArtworkPresented,
        )
        val thumbnailType by rememberPreference(thumbnailTypeKey, ThumbnailType.Modern)
        val cropVideoThumbnails by rememberPreference(cropVideoThumbnailsKey, true)
        val artworkGestures = rememberThumbnailArtworkGestures(
            context = context,
            player = player,
            thumbnailTapEnabled = thumbnailTapEnabledKey,
            onShowLyrics = onShowLyrics,
            onShowEqualizer = onShowEqualizer,
            onShowStatsForNerds = { shown ->
                if (mayShowThumbnailStats(isCurrentWindow, statsCoverAvailability, error)) onShowStatsForNerds(shown)
            },
            onDoubleTap = onDoubleTap,
        )

        val overlays = rememberThumbnailOverlays(
            isCurrentWindow, error, isShowingLyrics, showlyricsthumbnail, isShowingVisualizer, showvisthumbnail,
        )
        val overlayArtworkBackdrop = rememberThumbnailBackdrop(
            overlays, captureLyricsArtwork, captureVisualizerArtwork,
        )
        val displayCover = showthumbnail && showCoverBehindOverlays(
            isShowingLyrics, showlyricsthumbnail, isShowingVisualizer, showvisthumbnail,
        )
        val artworkModifier = modifier.thumbnailFrame(displayCover, showCoverThumbnailAnimation, thumbnailType, verticalPadding)

        Box(modifier = artworkModifier) {
            if (showthumbnail) {
                // Capture only the artwork so overlays cannot sample themselves.
                Box(
                    Modifier.matchParentSize().then(
                        if (overlayArtworkBackdrop != null) Modifier.layerBackdrop(overlayArtworkBackdrop) else Modifier
                    )
                ) {
                    if (displayCover) ThumbnailImage(
                        coverPainter, player, artworkGestures, showCoverThumbnailAnimation,
                        rotationActive && isCurrentWindow, coverThumbnailAnimation, cropVideoThumbnails,
                    )
                }
                CompositionLocalProvider(LocalGlassOverlayArtworkBackdrop provides overlayArtworkBackdrop) {
                    OverlayFade(overlays.lyrics, state = overlays.lyricsFade) {
                        LyricsScreen(
                            mediaId = currentWindow.mediaItem.mediaId,
                            isDisplayed = overlays.lyrics,
                            onDismiss = { onShowLyrics(false) },
                            ensureSongInserted = { Database.insertIgnore( currentWindow.mediaItem ) },
                            mediaMetadataProvider = currentWindow.mediaItem::mediaMetadata,
                            durationProvider = player::getDuration,
                            isLandscape = isLandscape,
                            clickLyricsText = clickLyricsText,
                            fadeHosted = true,
                        )
                    }
                }
                PlayerSpeedBoostBadge(visible = artworkGestures.speedBoostActive.value, rate = artworkGestures.speedBoostRate)
                if (overlays.visualizerFade.hasOverlayContent) {
                    CompositionLocalProvider(LocalGlassOverlayArtworkBackdrop provides overlayArtworkBackdrop) {
                        OverlayFade(overlays.visualizer, durationMillis = 500, state = overlays.visualizerFade) {
                            NextVisualizerOverlay(isDisplayed = overlays.visualizer, fadeHosted = true)
                        }
                    }
                }
                ThumbnailStats(
                    statsCoverAvailability, isCurrentWindow, transition, coverIdentity, artworkDrawn,
                    showCoverThumbnailAnimation, coverThumbnailAnimation, error, currentWindow,
                    isShowingStatsForNerds, onShowStatsForNerds,
                )
                ThumbnailError(error, currentWindow, context, resources)
            }
        }
    }
}

@UnstableApi
@Composable
private fun observeThumbnailPlayback(
    player: Player,
    prefetchAdjacentArtwork: Boolean,
    onWindow: (Timeline.Window?) -> Unit,
    onError: (PlaybackException?) -> Unit,
    stopRadio: () -> Unit,
): List<String> {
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
                onWindow(player.currentWindow)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                onError(player.playerError)
            }

            override fun onPlayerError(playbackException: PlaybackException) {
                onError(playbackException)
                stopRadio()
            }
        }
    }
    return neighboringArtwork
}

@UnstableApi
@Composable
private fun PrefetchAdjacentArtwork(
    window: Timeline.Window,
    artworkToPrefetch: List<String>,
    prefetchAfterTransition: Boolean,
) {
    val viewport = LocalWindowInfo.current.containerSize
    val displayEdge = maxOf(viewport.width, viewport.height).takeIf { it > 0 } ?: 1000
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
}

@UnstableApi
@Composable
private fun rememberWindowArtwork(
    currentWindow: Timeline.Window,
    isCurrentWindow: Boolean,
    currentArtworkUrl: String?,
): String? {
    val metadataArtworkUrl = currentWindow.mediaItem.mediaMetadata.artworkUri?.toString()
    var lastVisibleArtworkUrl by remember(currentWindow.uid) { mutableStateOf(metadataArtworkUrl) }
    val artworkUrl = if (isCurrentWindow) currentArtworkUrl ?: metadataArtworkUrl else lastVisibleArtworkUrl
    if (isCurrentWindow) SideEffect { lastVisibleArtworkUrl = artworkUrl }
    return artworkUrl
}

@Composable
private fun ReportThumbnailPresentation(
    coverIdentity: PlayerCoverIdentity,
    artworkDrawn: State<Boolean>,
    transition: Transition<EnterExitState>,
    isCurrentWindow: Boolean,
    presentationOccurrence: Long,
    onArtworkPresented: ((PlayerCoverIdentity) -> Unit)?,
) {
    if (onArtworkPresented != null) ReportPresentedPlayerCover(
        identity = coverIdentity,
        ready = artworkDrawn.value,
        active = isCurrentWindow && transition.targetState == EnterExitState.Visible,
        motionSettled = transition.currentState == EnterExitState.Visible && !transition.isRunning,
        occurrence = presentationOccurrence,
        onPresented = { onArtworkPresented(coverIdentity) },
    )
}

@Composable
private fun Modifier.thumbnailFrame(
    displayCover: Boolean,
    showCoverThumbnailAnimation: Boolean,
    thumbnailType: ThumbnailType,
    verticalPadding: Dp,
): Modifier {
    if (!displayCover) return this
    val shape = if (showCoverThumbnailAnimation) CircleShape else thumbnailShape()
    return if (thumbnailType == ThumbnailType.Modern) {
        padding(vertical = verticalPadding)
            .aspectRatio(1f)
            .fillMaxSize()
            .doubleShadowDrop(shape, 4.dp, 8.dp)
            .clip(shape)
    } else {
        aspectRatio(1f).fillMaxSize().clip(shape)
    }
}

@UnstableApi
@Composable
private fun ThumbnailImage(
    coverPainter: Painter,
    player: Player,
    artworkGestures: ThumbnailArtworkGestures,
    showCoverThumbnailAnimation: Boolean,
    rotationActive: Boolean,
    coverThumbnailAnimation: ThumbnailCoverType,
    cropVideoThumbnails: Boolean,
) {
    val viewportPainter = rememberImageLoadingViewportPainter(coverPainter)
    if (showCoverThumbnailAnimation) {
        RotateThumbnailCoverAnimation(
            painter = coverPainter,
            isSongPlaying = player.isPlaying,
            rotationActive = rotationActive,
            modifier = Modifier
                .glassImageRim(CircleShape)
                .then(artworkGestures.coverModifier()),
            type = coverThumbnailAnimation
        )
    } else {
        Image(
            painter = viewportPainter,
            contentDescription = null,
            contentScale = if (cropVideoThumbnails) ContentScale.Crop else ContentScale.Fit,
            modifier = Modifier
                .then(artworkGestures.coverModifier())
                .fillMaxSize()
                .clip(thumbnailShape())
                .glassImageRim(thumbnailShape())
                .imageLoadingViewport(viewportPainter)
        )
    }
}

@UnstableApi
@Composable
private fun ThumbnailError(
    error: PlaybackException?,
    currentWindow: Timeline.Window,
    context: Context,
    resources: Resources,
) {
    LaunchedEffect(error) {
        val currentError = error ?: return@LaunchedEffect
        // The service already presents failures that indicate unavailable connectivity.
        if (isStreamResolutionOffline(currentError) ||
            isDnsFailure(currentError) ||
            (!currentWindow.mediaItem.isLocal &&
                isRawConnectionFailure(currentError) &&
                !isNetworkConnected(context))
        ) return@LaunchedEffect

        Timber.tag("Thumbnail").e("Playback failed (%s)", currentError.javaClass.simpleName)
        val notice = thumbnailPlaybackErrorNotice(currentError, currentWindow.mediaItem.isLocal)
        val message = resources.getString(notice.message)
        if (notice.warning) Toaster.w(message) else Toaster.e(message)
    }
}
@OptIn(UnstableApi::class)
fun Modifier.thumbnailpause(
    shouldBePlaying: Boolean
) = composed {
    val thumbnailpause by rememberPreference(thumbnailpauseKey, true)
    val scale by animateFloatAsState(if (thumbnailpause && !shouldBePlaying) 0.9f else 1f)

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }

}

internal fun showCoverBehindOverlays(
    lyricsShowing: Boolean,
    lyricsOnCover: Boolean,
    visualizerShowing: Boolean,
    visualizerOnCover: Boolean,
): Boolean = (!lyricsShowing && !visualizerShowing) ||
    (lyricsShowing && lyricsOnCover) || (visualizerShowing && visualizerOnCover)

@Composable
private fun captureOverlayArtwork(visible: Boolean, scope: GlassScope): Boolean =
    visible && coverOverlayNeedsArtwork(scope)
