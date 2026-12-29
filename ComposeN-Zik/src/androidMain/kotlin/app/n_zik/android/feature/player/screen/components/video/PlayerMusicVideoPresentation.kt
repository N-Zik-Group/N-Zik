package app.n_zik.android.feature.player.screen.components.video

import kotlin.math.roundToInt

import android.app.Activity
import android.content.pm.ActivityInfo
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged

import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.models.ui.toUiMedia
import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.data.settings.autoHideVideoButtonsKey
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.playerSwapControlsWithTimelineKey
import app.n_zik.android.data.settings.playerTimelineSizeKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.glass.backdrop.backdrops.LayerBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.layerBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.design.glass.material.LocalGlassBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassMaterialSource
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassScope
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.layout.modifiers.conditional
import app.n_zik.android.design.state.persist.findActivityNullable
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.feature.player.components.actions.rememberOverlayButtons
import app.n_zik.android.feature.player.components.timeline.GetSeekBar
import app.n_zik.android.feature.player.options.PlayerTimelineSize
import app.n_zik.android.feature.player.screen.components.clips.ClipSubtitle
import app.n_zik.android.feature.player.screen.controls.GetControls
import app.n_zik.android.feature.player.screen.stats.StatsForNerds
import app.n_zik.android.playback.controls.PlaybackPositionClock
import app.n_zik.android.playback.controls.playbackPositionClock

// UI reference: Metrolist KMP (GPL-3.0), MusicVideoSurface.
@Composable
@OptIn(UnstableApi::class)
private fun VideoTexture(
    session: PlayerMusicVideo,
    modifier: Modifier = Modifier,
    cropToFill: Boolean = false,
    backdrop: LayerBackdrop? = null,
) {
    if (MediaVisibility.hidden) return
    val player = session.player ?: return
    val ratio = session.ratio
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var texture by remember { mutableStateOf<TextureView?>(null) }
    var frame by remember(player, backdrop) { mutableStateOf<ImageBitmap?>(null) }

    // Control visibility must never detach and reattach the decoder surface.
    DisposableEffect(player, texture) {
        val view = texture
        if (view != null) player.setVideoTextureView(view)
        onDispose { if (view != null) player.clearVideoTextureView(view) }
    }
    LaunchedEffect(texture, backdrop, player, viewport, cropToFill, ratio) {
        val view = texture ?: return@LaunchedEffect
        if (backdrop == null) return@LaunchedEffect
        var capturedFrame: Pair<SurfaceTexture, Long>? = null
        while (true) {
            val surface = view.surfaceTexture
            // A paused seek changes the playback position before its frame reaches the surface.
            val renderedFrame = surface?.let { it to it.timestamp }
            if (renderedFrame != null && renderedFrame != capturedFrame && view.width > 0 && view.height > 0) {
                // Only the lens needs a copy of the frame. Keep the primary TextureView live.
                val scale = minOf(1f, 144f / maxOf(view.width, view.height))
                val width = (view.width * scale).roundToInt().coerceAtLeast(1)
                val height = (view.height * scale).roundToInt().coerceAtLeast(1)
                view.getBitmap(width, height)?.let {
                    // Refresh retained optical captures once the new video frame is recorded.
                    backdrop.materialChanged()
                    frame = it.asImageBitmap()
                    capturedFrame = renderedFrame
                }
            }
            delay(150)
        }
    }

    Box(modifier) {
        AndroidView(
            factory = { TextureView(it) },
            modifier = Modifier.matchParentSize().onSizeChanged { viewport = it }.onGloballyPositioned { coordinates ->
                val bounds = coordinates.boundsInWindow()
                session.sourceRect = Rect(
                    bounds.left.roundToInt(), bounds.top.roundToInt(),
                    bounds.right.roundToInt(), bounds.bottom.roundToInt(),
                )
            },
            onReset = null,
            update = { view ->
                texture = view
                if (cropToFill && viewport.width > 0 && viewport.height > 0) {
                    val viewportRatio = viewport.width.toFloat() / viewport.height
                    view.setTransform(Matrix().apply {
                        setScale(
                            maxOf(1f, ratio / viewportRatio),
                            maxOf(1f, viewportRatio / ratio),
                            viewport.width / 2f,
                            viewport.height / 2f,
                        )
                    })
                } else {
                    view.setTransform(null)
                }
            },
        )
        if (backdrop != null) {
            Canvas(Modifier.matchParentSize().layerBackdrop(backdrop, drawOnScreen = false)) {
                frame?.let {
                    drawImage(it, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
                }
            }
        }
    }
}

@Composable
internal fun InlineMusicVideo(
    session: PlayerMusicVideo,
    modifier: Modifier = Modifier,
    artworkPadding: Dp?,
    viewportShape: Shape? = null,
    viewportOverlay: @Composable BoxScope.() -> Unit,
    onOpenNerds: (() -> Unit)? = null,
    artwork: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (!session.ready) artwork()
        if (!session.fullscreen) {
            val viewport = if (artworkPadding == null) {
                Modifier.aspectRatio(session.ratio)
            } else {
                val coverWidth = (minOf(maxWidth, maxHeight) - artworkPadding * 2).coerceAtLeast(1.dp)
                Modifier.fillMaxWidth().height(coverWidth)
            }
            val autoHide by rememberPreference(autoHideVideoButtonsKey, true)
            val buttons = rememberOverlayButtons(autoHide, !session.ready || session.clip?.menu?.isDisplayed == true)
            val captureVideo = session.ready &&
                rememberGlassSettings(GlassScope.PlayerActions).usesGlassMaterial(GlassArea.ActionButtons)
            val videoBackdrop = if (captureVideo) rememberLayerBackdrop() else null
            Box(if (viewportShape == null) viewport.clipToBounds() else viewport.clip(viewportShape)) {
                VideoTexture(
                    session,
                    Modifier.matchParentSize(),
                    cropToFill = artworkPadding != null,
                    backdrop = videoBackdrop,
                )
                if (session.ready) {
                    session.clip?.let { ClipSubtitle(it, Modifier.align(Alignment.BottomCenter).padding(bottom = 56.dp)) }
                    if (!buttons.visible) {
                        Box(Modifier.matchParentSize().combinedClickable(
                            onLongClick = onOpenNerds,
                            onLongClickLabel = stringResource(R.string.player_action_show_stats_for_nerds),
                            indication = null,
                            interactionSource = remember { MutableInteractionSource() },
                            onClick = buttons::reveal,
                        ))
                    } else if (onOpenNerds != null) {
                        val openNerds by rememberUpdatedState(onOpenNerds)
                        Box(Modifier.matchParentSize().videoNerdsLongPress(
                            stringResource(R.string.player_action_show_stats_for_nerds),
                        ) { openNerds() })
                    }
                    CompositionLocalProvider(
                        LocalGlassBackdrop provides (videoBackdrop ?: LocalGlassBackdrop.current),
                        LocalGlassContainerBackdrop provides (videoBackdrop ?: LocalGlassContainerBackdrop.current),
                        LocalGlassMaterialSource provides (videoBackdrop ?: LocalGlassMaterialSource.current),
                    ) {
                        AnimatedVisibility(
                            visible = buttons.visible, modifier = Modifier.align(Alignment.BottomEnd),
                            enter = fadeIn(), exit = fadeOut(),
                        ) { VideoWindowButtons(session, Modifier, onOpenNerds) }
                    }
                }
                viewportOverlay()
            }
        }
    }
}

internal fun Modifier.videoNerdsLongPress(label: String, onOpen: () -> Unit): Modifier =
    semantics {
        onLongClick(label) {
            onOpen()
            true
        }
    }.pointerInput(label) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val held = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            held.consume()
            onOpen()
            waitForUpOrCancellation(PointerEventPass.Initial)?.consume()
        }
    }

@Composable
internal fun FullscreenControlsTimer(autoHide: Boolean, active: Boolean, onHide: () -> Unit) {
    val hide by rememberUpdatedState(onHide)
    LaunchedEffect(autoHide, active) {
        if (autoHide && active) {
            delay(5_000)
            hide()
        }
    }
}

@Composable
@OptIn(UnstableApi::class)
internal fun MusicVideoPresentation(session: PlayerMusicVideo, audio: Player?, inPip: Boolean) {
    if (MediaVisibility.hidden) return
    val context = LocalContext.current
    val activity = context.findActivityNullable()
    var showControls by remember { mutableStateOf(true) }
    val playback = remember(audio) { VideoPlayback(audio) }
    val media = playback.media
    val statsMediaId = if (!inPip && LocalPlayerServiceBinder.current != null) media?.mediaId else null
    var showStats by remember(statsMediaId) { mutableStateOf(false) }
    val openStats: (() -> Unit)? = statsMediaId?.let { { showStats = true } }
    val positionClock = if (inPip) null else audio?.playbackPositionClock()
    var scrubbing by remember(audio) { mutableStateOf(false) }

    BackHandler(enabled = !inPip) {
        if (showStats) showStats = false else session.fullscreen = false
    }

    FullscreenWindow(activity, inPip)
    ObserveVideoAudio(audio, playback, inPip)

    val menuOpen = session.clip?.menu?.isDisplayed == true
    val autoHide by rememberPreference(autoHideVideoButtonsKey, true)
    FullscreenControlsTimer(
        autoHide = autoHide,
        active = playback.controlsCanHide(inPip, showControls, scrubbing, showStats, menuOpen),
    ) { showControls = false }

    val controlsInsets = WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout)
    val videoBackdrop = rememberFullscreenBackdrop(inPip)
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        VideoTexture(session, Modifier.aspectRatio(session.ratio), backdrop = videoBackdrop)
        if (!inPip) CompositionLocalProvider(
            LocalGlassBackdrop provides (videoBackdrop ?: LocalGlassBackdrop.current),
            LocalGlassContainerBackdrop provides (videoBackdrop ?: LocalGlassContainerBackdrop.current),
            LocalGlassMaterialSource provides (videoBackdrop ?: LocalGlassMaterialSource.current),
        ) {
            Box(
                Modifier.fillMaxSize().combinedClickable(
                    onLongClickLabel = stringResource(R.string.player_action_show_stats_for_nerds),
                    onLongClick = openStats,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { showControls = !showControls },
                ),
            )
            session.clip?.let { ClipSubtitle(it, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(controlsInsets).padding(bottom = if (showControls) 116.dp else 16.dp)) }
            AnimatedVisibility(visible = showControls, enter = fadeIn(), exit = fadeOut()) {
                VideoControlsOverlay(session, audio, playback, positionClock, controlsInsets, openStats) { scrubbing = it }
            }
        }
        if (statsMediaId != null) key(statsMediaId) {
            Box(Modifier.matchParentSize().windowInsetsPadding(controlsInsets)) {
                StatsForNerds(
                    mediaId = statsMediaId,
                    isDisplayed = showStats,
                    onDismiss = { showStats = false },
                )
            }
        }
    }
}

@Stable
private class VideoPlayback(audio: Player?) : Player.Listener {
    var playing by mutableStateOf(audio?.isPlaying == true)
    var shouldBePlaying by mutableStateOf(audio?.playWhenReady == true)
    var buffering by mutableStateOf(audio?.playbackState == Player.STATE_BUFFERING)
    var media by mutableStateOf(audio?.currentMediaItem)

    fun controlsCanHide(inPip: Boolean, controls: Boolean, scrubbing: Boolean, stats: Boolean, menu: Boolean) =
        !inPip && controls && playing && !scrubbing && !stats && !menu

    fun syncPlaybackState(player: Player) {
        playing = player.isPlaying
        shouldBePlaying = player.playWhenReady
        buffering = player.playbackState == Player.STATE_BUFFERING
        media = player.currentMediaItem
    }

    override fun onEvents(player: Player, events: Player.Events) {
        syncPlaybackState(player)
    }
}

@Composable
private fun FullscreenWindow(activity: Activity?, inPip: Boolean) {
    DisposableEffect(activity, inPip) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val previousBehavior = controller?.systemBarsBehavior
        val previousOrientation = activity?.requestedOrientation
        if (!inPip) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (!inPip && previousOrientation != null) activity.requestedOrientation = previousOrientation
            if (!inPip && controller != null) {
                if (previousBehavior != null) controller.systemBarsBehavior = previousBehavior
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }
}

@Composable
private fun ObserveVideoAudio(audio: Player?, playback: VideoPlayback, inPip: Boolean) {
    DisposableEffect(audio, inPip) {
        if (inPip || audio == null) return@DisposableEffect onDispose {}
        audio.addListener(playback)
        playback.syncPlaybackState(audio)
        onDispose { audio.removeListener(playback) }
    }
}

@Composable
private fun rememberFullscreenBackdrop(inPip: Boolean): LayerBackdrop? {
    val captureVideo = !inPip && (
        rememberGlassSettings(GlassScope.PlayerActions).usesGlassMaterial(GlassArea.ActionButtons) ||
            rememberGlassSettings(GlassScope.PlayerSeek).usesGlassMaterial(GlassArea.ActionButtons) ||
            rememberGlassSettings(GlassScope.PlayerTransport).usesGlassMaterial(GlassArea.ActionButtons)
        )
    return if (captureVideo) rememberLayerBackdrop() else null
}

@Composable
@OptIn(UnstableApi::class)
private fun VideoControlsOverlay(
    session: PlayerMusicVideo,
    audio: Player?,
    playback: VideoPlayback,
    positionClock: PlaybackPositionClock?,
    controlsInsets: WindowInsets,
    openStats: (() -> Unit)?,
    onScrubbingChanged: (Boolean) -> Unit,
) {
    val media = playback.media
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
        Row(
            Modifier.align(Alignment.TopStart).fillMaxWidth().windowInsetsPadding(controlsInsets).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            VideoFullscreenCloseButton(session)
            val scrollingDisabled by rememberPreference(disableScrollingTextKey, false)
            Text(
                media?.mediaMetadata?.title?.toString().orEmpty(),
                modifier = Modifier.weight(1f).conditional(!scrollingDisabled) {
                    basicMarquee(iterations = Int.MAX_VALUE)
                },
                color = colorPalette().text,
                style = typography().s,
                maxLines = 1,
                overflow = if (scrollingDisabled) TextOverflow.Ellipsis else TextOverflow.Clip,
            )
            VideoWindowButtons(session, Modifier, openStats)
        }
        val currentMedia = media
        if (audio != null && currentMedia != null) {
            FullscreenVideoControls(
                session = session,
                audio = audio,
                media = currentMedia,
                shouldBePlaying = playback.shouldBePlaying,
                isBuffering = playback.buffering,
                position = { positionClock?.sample?.value?.positionMs ?: 0L },
                onScrubbingChanged = onScrubbingChanged,
                modifier = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(controlsInsets).padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
    }
}
@Composable
@OptIn(UnstableApi::class)
private fun FullscreenVideoControls(
    session: PlayerMusicVideo,
    audio: Player,
    media: MediaItem,
    shouldBePlaying: Boolean,
    isBuffering: Boolean,
    position: () -> Long,
    onScrubbingChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val timelineSize by rememberPreference(playerTimelineSizeKey, PlayerTimelineSize.Biggest)
    val swap by rememberPreference(playerSwapControlsWithTimelineKey, false)
    val song by remember(media.mediaId) { Database.songTable.findById(media.mediaId).distinctUntilChanged() }
        .collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)
    val latestScrubbingChanged by rememberUpdatedState(onScrubbingChanged)
    val timeline: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().pointerInput(media.mediaId) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                latestScrubbingChanged(true)
                try {
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                    } while (event.changes.any { it.pressed })
                } finally {
                    latestScrubbingChanged(false)
                }
            }
        }) {
            GetSeekBar(
                position = position,
                duration = { audio.duration },
                mediaId = media.mediaId,
                media = media.toUiMedia(audio.duration),
                shouldBePlaying = shouldBePlaying,
            )
        }
    }
    val transport: @Composable () -> Unit = {
        GetControls(
            timelineHorizontalInset = timelineSize.size.dp,
            binder = LocalPlayerServiceBinder.current,
            player = audio,
            shouldBePlaying = shouldBePlaying,
            isBuffering = isBuffering,
            likedAt = song?.likedAt,
            onBlurScaleChange = {},
            dynamicColorPalette = colorPalette().let { palette ->
                session.controlArtworkAccent?.value?.let { palette.copy(accent = it) } ?: palette
            },
        )
    }
    Column(
        modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = timelineSize.size.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (swap) {
            transport()
            timeline()
        } else {
            timeline()
            transport()
        }
    }
}
