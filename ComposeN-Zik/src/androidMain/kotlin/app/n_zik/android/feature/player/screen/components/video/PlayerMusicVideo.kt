package app.n_zik.android.feature.player.screen.components.video

import kotlin.math.abs

import android.content.Context
import android.graphics.Rect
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
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay

import app.n_zik.android.core.formatting.durationTextToMillis
import app.n_zik.android.data.settings.DEFAULT_VIDEO_QUALITY
import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.data.settings.MediaVisibilitySnapshot
import app.n_zik.android.data.settings.playerLastModeWasVideoKey
import app.n_zik.android.data.settings.playerOpeningModeKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.videoQualityKey
import app.n_zik.android.feature.player.options.PlayerOpeningMode
import app.n_zik.android.feature.player.screen.components.clips.ClipEffects
import app.n_zik.android.feature.player.screen.components.clips.ClipSession
import app.n_zik.android.feature.player.screen.components.clips.clipMetered
import app.n_zik.android.playback.services.video.canResolvePlayerVideo
import app.n_zik.android.playback.services.video.resolvePlayerVideo
import app.n_zik.android.playback.services.video.videoQualityForNetwork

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

    VideoOpeningEffect(
        session, enabled, audio, revision, collapsed, inPip, visibility,
        hasItem = { item != null },
        shouldOpen = { shouldOpenVideo(openingMode, lastModeWasVideo, item) },
    )
    val active = session.canPlayVideo(visibility, enabled, started, collapsed, inPip)
    LaunchedEffect(audio, item, revision, active, visibility) {
        val current = item ?: return@LaunchedEffect
        if (!active || audio == null) return@LaunchedEffect
        val clip = session.resolveClip(context, current, audio, { quality }) {
            visibility.permitsMedia() && started
        } ?: return@LaunchedEffect
        PlayerClipPlayback(session, audio, clip, this) { visibility.permitsMedia() && started }
            .play(context)
    }
    session.clip?.takeIf { active }?.let { clip ->
        key(clip) {
            ClipEffects(clip, session, audio, quality)
        }
    }
    return session
}

private fun shouldOpenVideo(mode: PlayerOpeningMode, lastVideo: Boolean, item: MediaItem?): Boolean =
    mode.opensInVideo(lastVideo) && item?.let(::canResolvePlayerVideo) == true

private fun PlayerMusicVideo.canPlayVideo(
    visibility: MediaVisibilitySnapshot,
    enabled: Boolean,
    started: Boolean,
    collapsed: Boolean,
    inPip: Boolean,
): Boolean = !visibility.hidden && enabled && started && (!collapsed || inPip) && selected

@OptIn(UnstableApi::class)
private suspend fun PlayerMusicVideo.resolveClip(
    context: Context,
    current: MediaItem,
    audio: Player,
    quality: () -> Int,
    visible: () -> Boolean,
): ClipSession? {
    if (!canResolvePlayerVideo(current)) {
        unavailable()
        return null
    }
    val duration = audio.videoAudioDuration(current.mediaId) { selected } ?: return null
    val resolvedItem = audio.currentMediaItem?.takeIf { it.mediaId == current.mediaId } ?: return null
    val initialQuality = initialQualityFor(current.mediaId, quality())
    val metered = context.clipMetered() ?: false
    val stream = resolvePlayerVideo(resolvedItem, duration) { videoId ->
        videoQualityForNetwork(initialQuality(videoId), metered)
    }
    val owned = stream?.ownsSession() == true
    if (!visible() || !selected || current.mediaId != audio.currentMediaItem?.mediaId) return null
    if (stream == null || !owned) {
        unavailable()
        return null
    }
    return ClipSession(current.mediaId, stream, initialQuality(stream.videoId), metered)
}

@OptIn(UnstableApi::class)
private suspend fun Player.videoAudioDuration(mediaId: String, selected: () -> Boolean): Long? {
    return awaitVideoAudioDuration {
        if (currentMediaItem?.mediaId != mediaId || !selected()) return null
        duration.takeIf { it > 0 } ?: currentMediaItem?.mediaMetadata?.extras
            ?.getString("durationText")?.let(::durationTextToMillis) ?: C.TIME_UNSET
    }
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

@OptIn(UnstableApi::class)
@Composable
private fun VideoOpeningEffect(
    session: PlayerMusicVideo,
    enabled: Boolean,
    audio: Player?,
    revision: Int,
    collapsed: Boolean,
    inPip: Boolean,
    visibility: MediaVisibilitySnapshot,
    hasItem: () -> Boolean,
    shouldOpen: () -> Boolean,
) {
    var openingModeApplied by remember { mutableStateOf(false) }
    LaunchedEffect(enabled, audio, revision, collapsed, inPip, visibility) {
        when {
            visibility.hidden -> {
                // Restoring visibility during this playback must not automatically reopen the clip.
                openingModeApplied = !collapsed
                session.selectVideo(false)
            }
            !enabled || collapsed && !inPip -> {
                openingModeApplied = false
                session.selectVideo(false)
                session.manualSearchQuery = null
            }
            !inPip && !openingModeApplied && hasItem() -> {
                openingModeApplied = true
                session.applyOpeningMode(shouldOpen())
            }
        }
        if (inPip) {
            session.fullscreen = false
            session.clip?.menu?.hide()
        }
    }
}
