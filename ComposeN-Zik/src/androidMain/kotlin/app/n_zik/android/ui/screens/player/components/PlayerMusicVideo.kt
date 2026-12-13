package app.n_zik.android.ui.screens.player.components

import kotlin.math.abs

import android.graphics.Rect
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.State
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber

import app.n_zik.android.colorPalette
import app.n_zik.android.components.glass.effectiveSurfaceColor
import app.n_zik.android.components.glass.forArea
import app.n_zik.android.components.glass.GlassActionCellHeight
import app.n_zik.android.components.glass.GlassArea
import app.n_zik.android.components.glass.glassAreaContour
import app.n_zik.android.components.glass.glassFilmColor
import app.n_zik.android.components.glass.glassGroupPressMotion
import app.n_zik.android.components.glass.GlassRippleProvider
import app.n_zik.android.components.glass.GlassScope
import app.n_zik.android.components.glass.GlassSettings
import app.n_zik.android.components.glass.LocalGlassBackdrop
import app.n_zik.android.components.glass.LocalGlassRippleActive
import app.n_zik.android.components.glass.mode
import app.n_zik.android.components.glass.rememberGlassSettings
import app.n_zik.android.components.glass.retainGlassButtonGesture
import app.n_zik.android.components.glass.SurfaceForegroundContent
import app.n_zik.android.components.glass.surfaceGlyphColor
import app.n_zik.android.components.glass.usesGlassMaterial
import app.n_zik.android.components.navigation.nav.GlassNavigationTabs
import app.n_zik.android.components.navigation.nav.LocalGlassTabReplica
import app.n_zik.android.components.navigation.nav.LocalGlassTabScale
import app.n_zik.android.components.player.LocalPlayerActionAvailable
import app.n_zik.android.components.player.LocalPlayerActionToolbarBackdrop
import app.n_zik.android.components.player.LocalPlayerBackdropSampling
import app.n_zik.android.components.player.LocalPlayerToolbarScrolling
import app.n_zik.android.components.ui.InlineCircularLoader
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.enums.PlayerOpeningMode
import app.n_zik.android.playback.services.SabrBootstrapExpiredException
import app.n_zik.android.playback.services.canResolvePlayerVideo
import app.n_zik.android.playback.services.createPlayerVideoMediaSource
import app.n_zik.android.playback.services.resolvePlayerVideo
import app.n_zik.android.playback.services.videoQualityForNetwork
import app.n_zik.android.R
import app.n_zik.android.uiRoundnessShape
import app.n_zik.android.utils.DEFAULT_VIDEO_QUALITY
import app.n_zik.android.utils.playerLastModeWasVideoKey
import app.n_zik.android.utils.playerOpeningModeKey
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.videoQualityKey

internal val LocalPlayerMusicVideo = staticCompositionLocalOf<PlayerMusicVideo?> { null }

internal class PlayerMusicVideo(
    private val onModeChosen: (Boolean) -> Unit = {},
) {
    var selected by mutableStateOf(false)
    var openingSelection by mutableIntStateOf(0)
        private set
    var fullscreen by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var controlArtworkAccent by mutableStateOf<State<Color>?>(null)
    var manualSearchQuery by mutableStateOf<String?>(null)
    var ready by mutableStateOf(false)
    var player by mutableStateOf<ExoPlayer?>(null)
    var videoSize by mutableStateOf(VideoSize.UNKNOWN)
    var clip by mutableStateOf<ClipSession?>(null)
    var sourceRect: Rect? = null
    private var retained: ClipChoices? = null

    private data class ClipChoices(
        val mediaId: String,
        val videoId: String,
        val height: Int?,
        val subtitles: Boolean?,
        val trackId: String?,
        val translation: String?,
    )

    fun suspendClip() {
        val current = clip ?: return
        retained = with(current) {
            ClipChoices(mediaId, stream.videoId, overrideHeight, subtitles, trackId, translation)
        }
        clip = null
    }

    fun initialQualityFor(mediaId: String, defaultQuality: Int): (String) -> Int {
        val choices = retained?.takeIf { it.mediaId == mediaId }
        return { videoId -> choices?.takeIf { it.videoId == videoId }?.height ?: defaultQuality }
    }

    fun resumeClip(current: ClipSession) {
        retained?.takeIf { it.mediaId == current.mediaId && it.videoId == current.stream.videoId }?.let {
            current.subtitles = it.subtitles
            current.trackId = it.trackId
            current.translation = it.translation
            current.overrideHeight = it.height
        }
        retained = null
        clip = current
    }

    fun clearClip() {
        retained = null
        clip = null
    }

    val ratio: Float
        get() = videoSize.run {
            if (width > 0 && height > 0) width.toFloat() * pixelWidthHeightRatio / height else 16f / 9f
        }

    fun selectVideo(value: Boolean) {
        selected = value
        failed = false
        if (!value) {
            fullscreen = false
            clearClip()
        }
    }

    fun applyOpeningMode(video: Boolean) {
        selectVideo(video)
        openingSelection++
    }

    fun chooseMode(video: Boolean) {
        selectVideo(video)
        onModeChosen(video)
    }

    fun unavailable() {
        selectVideo(false)
        failed = true
    }
}

@Composable
@OptIn(UnstableApi::class)
internal fun rememberPlayerMusicVideo(
    audio: Player?,
    collapsed: Boolean,
    inPip: Boolean,
    enabled: Boolean,
): PlayerMusicVideo {
    val context = LocalContext.current
    val quality by rememberPreference(videoQualityKey, DEFAULT_VIDEO_QUALITY)
    val openingMode by rememberPreference(playerOpeningModeKey, PlayerOpeningMode.Audio)
    var lastModeWasVideo by rememberPreference(playerLastModeWasVideoKey, false)
    val onModeChosen by rememberUpdatedState<(Boolean) -> Unit> {
        lastModeWasVideo = it
    }
    val session = remember { PlayerMusicVideo { onModeChosen(it) } }
    var openingModeApplied by remember { mutableStateOf(false) }
    var item by remember(audio) { mutableStateOf(audio?.currentMediaItem) }
    var revision by remember(audio) { mutableIntStateOf(0) }
    var started by remember { mutableStateOf(false) }

    LifecycleStartEffect(Unit) {
        started = true
        onStopOrDispose { started = false }
    }
    DisposableEffect(audio) {
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                    session.failed = false
                    session.clearClip()
                    item = mediaItem
                    revision++
                }
            }
        }
        audio?.addListener(listener)
        onDispose { audio?.removeListener(listener) }
    }

    LaunchedEffect(enabled, audio, revision, collapsed, inPip) {
        if (!enabled || collapsed && !inPip) {
            openingModeApplied = false
            session.selectVideo(false)
            session.manualSearchQuery = null
        } else if (!inPip && !openingModeApplied && item != null) {
            openingModeApplied = true
            session.applyOpeningMode(
                openingMode.opensInVideo(lastModeWasVideo) && item?.let(::canResolvePlayerVideo) == true,
            )
        }
        if (inPip) {
            session.fullscreen = false
            session.clip?.menu?.hide()
        }
    }

    val active = enabled && started && (!collapsed || inPip) && session.selected
    LaunchedEffect(audio, item, revision, active) {
        val current = item ?: return@LaunchedEffect
        if (!active || audio == null) return@LaunchedEffect
        if (!canResolvePlayerVideo(current)) {
            session.unavailable()
            return@LaunchedEffect
        }
        val duration = audio.duration
        val initialQuality = session.initialQualityFor(current.mediaId, quality)
        val metered = context.clipMetered() ?: false
        val stream = resolvePlayerVideo(current, duration) { videoId ->
            videoQualityForNetwork(initialQuality(videoId), metered)
        }
        val owned = stream?.ownsSession() == true
        if (!started || !session.selected || current.mediaId != audio.currentMediaItem?.mediaId) return@LaunchedEffect
        if (stream == null || !owned) {
            session.unavailable()
            return@LaunchedEffect
        }
        val clip = ClipSession(current.mediaId, stream, initialQuality(stream.videoId), metered)
        val video = ExoPlayer.Builder(context.applicationContext).build()
        fun currentClip() = started && session.selected && session.clip === clip &&
            session.player === video && audio.currentMediaItem?.mediaId == clip.mediaId

        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                if (!currentClip() || clip.renewing) return
                val rendered = clip.stream
                launch {
                    val valid = rendered.ownsSession()
                    if (!currentClip() || clip.renewing || clip.stream !== rendered) return@launch
                    if (!valid) {
                        session.unavailable()
                        return@launch
                    }
                    clip.confirmFrame()
                    session.ready = true
                    Timber.tag("PlayerMusicVideo").d("Rendered first frame (%s)", rendered.source.javaClass.simpleName)
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                session.videoSize = videoSize
            }

            override fun onPlayerError(error: PlaybackException) {
                Timber.tag("PlayerMusicVideo").w("Video playback failed (%d)", error.errorCode)
                if (!currentClip() || clip.renewing) return
                val expired = generateSequence<Throwable>(error) { it.cause }.take(16)
                    .filterIsInstance<SabrBootstrapExpiredException>().firstOrNull()
                session.ready = false
                launch(start = CoroutineStart.UNDISPATCHED) {
                    clip.recoverVideo(expired, ::currentClip, session::unavailable) { replacement ->
                        video.prepareClip(createPlayerVideoMediaSource(replacement.source), replacement, audio)
                    }
                }
            }
        }
        var lastVideoSeekMs = 0L
        var autoSeekUsed = false
        var heldPosition: Long? = null
        fun synchronize(forceSeek: Boolean) {
            val audioPosition = audio.currentPosition.coerceAtLeast(0)
            val position = clip.stream.positionForAudio(audioPosition)
            val hold = clip.stream.holdsFrameAt(audioPosition)
            val alignBoundary = if (hold) heldPosition != position else heldPosition != null
            heldPosition = position.takeIf { hold }
            val nowMs = SystemClock.elapsedRealtime()
            val driftMs = position - video.currentPosition
            val audioPlaying = audio.isPlaying && !hold
            val canCatchUp = audioPlaying && video.playbackState == Player.STATE_READY
            val elapsedSinceSeek = nowMs - lastVideoSeekMs
            if (forceSeek || alignBoundary || canCatchUp && abs(driftMs) <= 180L && elapsedSinceSeek >= 3_000L) {
                autoSeekUsed = false
            }
            // A seek flushes the decoder. Allow one per drift episode before relying on rate correction.
            val needsSeek = canCatchUp && !autoSeekUsed && abs(driftMs) > 800L && elapsedSinceSeek >= 2_000L
            val audioParameters = audio.playbackParameters
            if (forceSeek || needsSeek || alignBoundary && driftMs != 0L) {
                video.seekTo(position)
                lastVideoSeekMs = nowMs
                autoSeekUsed = !forceSeek && needsSeek
                video.playbackParameters = audioParameters
            } else {
                val correction = if (canCatchUp && abs(driftMs) > 80L) {
                    (driftMs / 2_500f).coerceIn(-0.15f, 0.15f)
                } else 0f
                video.playbackParameters = audioParameters.withSpeed(audioParameters.speed * (1f + correction))
            }
            video.playWhenReady = audioPlaying
        }
        val audioListener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (player.currentMediaItem?.mediaId != current.mediaId) {
                    video.pause()
                    return
                }
                val paused = events.contains(Player.EVENT_PLAY_WHEN_READY_CHANGED) && !player.playWhenReady
                synchronize(paused || events.contains(Player.EVENT_POSITION_DISCONTINUITY))
            }
        }

        try {
            video.volume = 0f
            video.trackSelectionParameters = video.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                .build()
            video.addListener(listener)
            audio.addListener(audioListener)
            video.playbackParameters = audio.playbackParameters
            session.player = video
            session.resumeClip(clip)
            video.prepareClip(createPlayerVideoMediaSource(stream.source), stream, audio)
            var lastCheck = SystemClock.elapsedRealtime()
            while (true) {
                delay(if (clip.stream.hasMappedSegments && audio.isPlaying) 100L else 750L)
                if (!currentClip()) break
                val now = SystemClock.elapsedRealtime()
                if (now - lastCheck >= 750L) {
                    lastCheck = now
                    val valid = clip.stream.ownsSession()
                    if (!currentClip()) break
                    if (!valid) {
                        session.unavailable()
                        break
                    }
                }
                synchronize(forceSeek = false)
            }
        } finally {
            audio.removeListener(audioListener)
            video.removeListener(listener)
            if (session.player === video) {
                session.ready = false
                session.player = null
                if (session.clip === clip) session.suspendClip()
                session.videoSize = VideoSize.UNKNOWN
                session.sourceRect = null
            }
            video.release()
        }
    }
    session.clip?.let { clip ->
        key(clip) {
            ClipEffects(clip, session, audio, quality)
        }
    }
    return session
}

internal fun GlassSettings.audioVideoTabs(bottomToolbar: Boolean, scrollingToolbar: Boolean): GlassSettings {
    val tabs = copy(
        areaModes = areaModes + (GlassArea.Nav to mode(GlassArea.ActionButtons)),
        jellyEnabled = jellyEnabled && !(bottomToolbar && scrollingToolbar),
    )
    return if (bottomToolbar) tabs else tabs.forArea(GlassArea.Nav)
}

// UI reference: Metrolist KMP (GPL-3.0), classic player mode selector and MusicVideoSurface.
@Composable
internal fun PlayerAudioVideoToggle(
    session: PlayerMusicVideo,
    modifier: Modifier = Modifier,
    onSearchManually: () -> Unit,
    interactive: Boolean = true,
    height: Dp = GlassActionCellHeight,
    bottomToolbar: Boolean = false,
) {
    val inputEnabled = interactive && LocalPlayerActionAvailable.current
    val scrollingToolbar = LocalPlayerToolbarScrolling.current
    val palette = colorPalette()
    val glass = rememberGlassSettings(GlassScope.PlayerActions)
    val navbarGlass = glass.audioVideoTabs(bottomToolbar, scrollingToolbar)
    val useGlass = navbarGlass.usesGlassMaterial(GlassArea.Nav)
    val sampling = LocalPlayerBackdropSampling.current
    var toggleBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    // Sample the header separately to keep the shared title and transport background unchanged.
    val header = toggleBounds?.let { sampling?.colorAt(it) }
    val plate = if (useGlass) glassFilmColor(navbarGlass, role = null, menu = false)
        else if (bottomToolbar) Color.Transparent else palette.background2
    val toggleSurface = header?.let { effectiveSurfaceColor(it, plate) }
        ?: plate.takeIf { it.alpha == 1f }
    val shape = uiRoundnessShape()
    val manualSearchLabel = stringResource(R.string.player_video_search_manually)
    val modeButton: @Composable (Boolean, Modifier) -> Unit = { video, slot ->
        val selected = session.selected == video
        val label = stringResource(if (video) R.string.player_video_mode else R.string.player_audio_mode)
        val replica = LocalGlassTabReplica.current
        val scale = LocalGlassTabScale.current
        val indication = if (!useGlass || LocalGlassRippleActive.current) LocalIndication.current else null
        val interaction = remember { MutableInteractionSource() }
        val keepGlassGesture = bottomToolbar && useGlass && !scrollingToolbar && navbarGlass.jellyEnabled
        val originalTint = when {
            useGlass && (selected || replica) -> palette.text
            useGlass -> palette.textSecondary
            selected -> palette.onAccent
            else -> palette.text
        }
        val glyphPlate = if (!useGlass && selected) palette.accent else toggleSurface ?: plate
        val tint = surfaceGlyphColor(originalTint, glyphPlate)
        val button = slot.then(if (useGlass) {
            Modifier.graphicsLayer { scaleX = scale(); scaleY = scale() }.clip(shape)
        } else {
            Modifier.clip(shape).background(if (selected) palette.accent else Color.Transparent)
        })
        Box(
            button.then(if (replica || !inputEnabled) Modifier else Modifier
                .retainGlassButtonGesture(keepGlassGesture)
                .glassGroupPressMotion(interaction, enabled = keepGlassGesture)
                .combinedClickable(
                    interactionSource = if (bottomToolbar) interaction else null,
                    indication = indication,
                    role = Role.RadioButton,
                    onLongClickLabel = if (video) manualSearchLabel else label,
                    onLongClick = if (video) onSearchManually else ({ Toaster.i(label) }),
                    onClick = { session.chooseMode(video) },
                )
                .semantics {
                    contentDescription = label
                    this.selected = selected
                }),
            contentAlignment = Alignment.Center,
        ) {
            if (video && selected && !session.ready) {
                InlineCircularLoader(Modifier.size(16.dp), color = tint)
            } else {
                Image(
                    painterResource(if (video) R.drawable.video else R.drawable.headphones),
                    null,
                    Modifier.size(20.dp),
                    colorFilter = ColorFilter.tint(tint),
                )
            }
        }
    }
    SurfaceForegroundContent(toggleSurface) {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            val toggleModifier = Modifier.height(height).width(96.dp).selectableGroup()
                .onGloballyPositioned { toggleBounds = it.boundsInWindow() }
            if (useGlass) {
                GlassRippleProvider(navbarGlass) {
                    // Start the indicator at the resolved opening mode. Only in-player changes animate.
                    key(session.openingSelection) {
                        val backdrop = LocalPlayerActionToolbarBackdrop.current ?: LocalGlassBackdrop.current
                        CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
                            GlassNavigationTabs(
                                selectedIndex = if (session.selected) 1 else 0,
                                indices = listOf(0, 1),
                                onTabChanged = { if (inputEnabled) session.chooseMode(it == 1) },
                                settings = navbarGlass,
                                vertical = false,
                                modifier = toggleModifier,
                                drawContainer = !bottomToolbar,
                                externalSurfaceBackdrop = if (bottomToolbar) backdrop else null,
                                containerShape = shape,
                                dragSelectedTab = false,
                                containerFilm = Color.Transparent,
                                contentInset = if (bottomToolbar) 0.dp else 4.dp,
                                allowIndicatorOverflow = bottomToolbar,
                            ) {
                                modeButton(false, Modifier.fillMaxSize())
                                modeButton(true, Modifier.fillMaxSize())
                            }
                        }
                    }
                }
            } else {
                Row(
                    toggleModifier.then(if (bottomToolbar) Modifier
                        else Modifier.glassAreaContour(glass, GlassArea.ActionButtons, shape)
                            .clip(shape).background(palette.background2).padding(2.dp)),
                ) {
                    modeButton(false, Modifier.weight(1f).fillMaxSize())
                    modeButton(true, Modifier.weight(1f).fillMaxSize())
                }
            }
        }
    }
}
