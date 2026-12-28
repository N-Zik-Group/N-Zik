package app.n_zik.android.feature.player.screen.components.video

import kotlin.math.abs

import android.graphics.Rect
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber

import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.data.settings.MediaVisibilitySnapshot
import app.n_zik.android.feature.player.options.PlayerOpeningMode
import app.n_zik.android.playback.services.sabr.SabrBootstrapExpiredException
import app.n_zik.android.playback.services.video.canResolvePlayerVideo
import app.n_zik.android.playback.services.engine.isExpiredUrlError
import app.n_zik.android.playback.services.video.resolvePlayerVideo
import app.n_zik.android.playback.services.video.videoQualityForNetwork
import app.n_zik.android.data.settings.DEFAULT_VIDEO_QUALITY
import app.n_zik.android.core.formatting.durationTextToMillis
import app.n_zik.android.data.settings.playerLastModeWasVideoKey
import app.n_zik.android.data.settings.playerOpeningModeKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.videoQualityKey
import app.n_zik.android.feature.player.screen.components.clips.ClipEffects
import app.n_zik.android.feature.player.screen.components.clips.ClipSession
import app.n_zik.android.feature.player.screen.components.clips.clipMetered
import app.n_zik.android.feature.player.screen.components.clips.prepareClip

internal suspend inline fun awaitVideoAudioDuration(read: () -> Long): Long {
    // At a track transition the player can still be preparing its timeline.
    repeat(10) {
        val duration = read()
        if (duration > 0) return duration
        delay(150)
    }
    return read()
}

internal val LocalPlayerMusicVideo = staticCompositionLocalOf<PlayerMusicVideo?> { null }

internal class PlayerMusicVideo(
    private val onModeChosen: (Boolean) -> Unit = {},
) {
    private var videoRequest by mutableStateOf<MediaVisibilitySnapshot?>(null)
    val selected: Boolean get() = videoRequest?.permitsMedia() == true
    var openingSelection by mutableIntStateOf(0)
        private set
    private var fullscreenRequest by mutableStateOf<MediaVisibilitySnapshot?>(null)
    var fullscreen: Boolean
        get() = fullscreenRequest?.permitsMedia() == true
        set(value) { fullscreenRequest = MediaVisibility.current.takeIf { value && !it.hidden } }
    var failed by mutableStateOf(false)
    var controlArtworkAccent by mutableStateOf<State<Color>?>(null)
    private var searchRequest by mutableStateOf<Pair<MediaVisibilitySnapshot, String>?>(null)
    var manualSearchQuery: String?
        get() = searchRequest?.takeIf { it.first.permitsMedia() }?.second
        set(value) { searchRequest = value?.takeUnless { MediaVisibility.hidden }?.let { MediaVisibility.current to it } }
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
        videoRequest = MediaVisibility.current.takeIf { value && !it.hidden }
        failed = false
        if (!selected) {
            manualSearchQuery = null
            sourceRect = null
            fullscreen = false
            clearClip()
        }
    }

    fun applyOpeningMode(video: Boolean) {
        selectVideo(video)
        openingSelection++
    }

    fun chooseMode(video: Boolean) {
        if (video && MediaVisibility.hidden) return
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
    val visibility = MediaVisibility.current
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

    LaunchedEffect(enabled, audio, revision, collapsed, inPip, visibility) {
        if (visibility.hidden) {
            // Restoring visibility during this playback must not automatically reopen the clip.
            openingModeApplied = !collapsed
            session.selectVideo(false)
        } else if (!enabled || collapsed && !inPip) {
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

    val active = !visibility.hidden && enabled && started && (!collapsed || inPip) && session.selected
    LaunchedEffect(audio, item, revision, active, visibility) {
        val current = item ?: return@LaunchedEffect
        if (!active || audio == null) return@LaunchedEffect
        if (!canResolvePlayerVideo(current)) {
            session.unavailable()
            return@LaunchedEffect
        }
        val duration = awaitVideoAudioDuration {
            if (audio.currentMediaItem?.mediaId != current.mediaId || !session.selected) return@LaunchedEffect
            audio.duration.takeIf { it > 0 } ?: audio.currentMediaItem?.mediaMetadata?.extras
                ?.getString("durationText")?.let(::durationTextToMillis) ?: C.TIME_UNSET
        }
        val resolvedItem = audio.currentMediaItem?.takeIf { it.mediaId == current.mediaId } ?: return@LaunchedEffect
        val initialQuality = session.initialQualityFor(current.mediaId, quality)
        val metered = context.clipMetered() ?: false
        val stream = resolvePlayerVideo(resolvedItem, duration) { videoId ->
            videoQualityForNetwork(initialQuality(videoId), metered)
        }
        val owned = stream?.ownsSession() == true
        if (!visibility.permitsMedia() || !started || !session.selected || current.mediaId != audio.currentMediaItem?.mediaId) return@LaunchedEffect
        if (stream == null || !owned) {
            session.unavailable()
            return@LaunchedEffect
        }
        val clip = ClipSession(current.mediaId, stream, initialQuality(stream.videoId), metered)
        val video = ExoPlayer.Builder(context.applicationContext).build()
        fun currentClip() = visibility.permitsMedia() && started && session.selected && session.clip === clip &&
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
                    clip.recoverVideo(expired, ::currentClip, session::unavailable, directExpired = error.isExpiredUrlError()) { replacement ->
                        session.videoSize = VideoSize.UNKNOWN
                        video.prepareClip(clip.mediaSource(), replacement, audio)
                    }
                }
            }
        }
        val driftPolicy = VideoDriftPolicy()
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
            val seek = driftPolicy.seekFor(nowMs, driftMs, canCatchUp, forceSeek, alignBoundary)
            val audioParameters = audio.playbackParameters
            if (seek != VideoSeek.None) {
                clip.onSeek(nowMs)
                video.seekTo(position)
                driftPolicy.didSeek(nowMs, seek)
                video.playbackParameters = audioParameters
            } else {
                val correction = videoSpeedCorrection(driftMs, canCatchUp)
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
            video.prepareClip(clip.mediaSource(), stream, audio)
            var lastCheck = SystemClock.elapsedRealtime()
            while (true) {
                delay(if (clip.stream.hasMappedSegments && audio.isPlaying) 100L else 750L)
                if (!currentClip()) break
                val now = SystemClock.elapsedRealtime()
                if (clip.firstFrameTimedOut(now, session.ready)) {
                    clip.recoverVideo(null, ::currentClip, session::unavailable) { replacement ->
                        session.videoSize = VideoSize.UNKNOWN
                        video.prepareClip(clip.mediaSource(), replacement, audio)
                    }
                    if (!currentClip()) break
                }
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
    session.clip?.takeIf { active }?.let { clip ->
        key(clip) {
            ClipEffects(clip, session, audio, quality)
        }
    }
    return session
}

internal enum class VideoSeek { None, Align, Automatic }

/** A seek flushes the decoder. Allow one automatic seek per drift episode before using rate correction. */
internal class VideoDriftPolicy {
    private var lastSeekMs = 0L
    private var autoSeekUsed = false

    fun seekFor(nowMs: Long, driftMs: Long, canCatchUp: Boolean, force: Boolean, boundary: Boolean): VideoSeek {
        val elapsedMs = nowMs - lastSeekMs
        val distanceMs = abs(driftMs)
        if (force || boundary || canCatchUp && distanceMs <= 180L && elapsedMs >= 3_000L) autoSeekUsed = false
        return when {
            force -> VideoSeek.Align
            canCatchUp && !autoSeekUsed && distanceMs > 800L && elapsedMs >= 2_000L -> VideoSeek.Automatic
            boundary && driftMs != 0L -> VideoSeek.Align
            else -> VideoSeek.None
        }
    }

    fun didSeek(nowMs: Long, seek: VideoSeek) {
        lastSeekMs = nowMs
        autoSeekUsed = seek == VideoSeek.Automatic
    }
}

internal fun videoSpeedCorrection(driftMs: Long, canCatchUp: Boolean): Float =
    if (canCatchUp && abs(driftMs) > 80L) (driftMs / 2_500f).coerceIn(-0.15f, 0.15f) else 0f
