package app.n_zik.android.feature.player.screen.components.clips

import java.net.UnknownHostException
import java.util.Locale

import android.content.Context
import android.net.ConnectivityManager
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.metering.isConnectionMetered
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.videoSubtitleLanguageKey
import app.n_zik.android.data.settings.videoSubtitlesEnabledKey
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.feature.player.screen.components.video.PlayerMusicVideo
import app.n_zik.android.playback.services.sabr.SabrBootstrapExpiredException
import app.n_zik.android.playback.services.video.AutoVideoQuality
import app.n_zik.android.playback.services.video.PlayerVideoSource
import app.n_zik.android.playback.services.video.PlayerVideoStream
import app.n_zik.android.playback.services.video.VideoThroughput
import app.n_zik.android.playback.services.video.createPlayerVideoMediaSource
import app.n_zik.android.playback.services.video.videoHeightLimit
import app.n_zik.android.playback.services.video.videoQualityForNetwork
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.clips.CaptionSelectionUnavailable
import app.n_zik.innertube.requests.clips.ClipCaptions
import app.n_zik.innertube.requests.clips.ClipCue
import app.n_zik.innertube.requests.clips.clipCaptions

internal fun Context.clipMetered(): Boolean? {
    val manager = getSystemService(ConnectivityManager::class.java) ?: return null
    return try {
        if (manager.activeNetwork == null) null else isConnectionMetered()
    } catch (error: SecurityException) {
        Timber.tag("ClipSession").w("Network status unavailable (%s)", error.javaClass.simpleName)
        null
    }
}

@OptIn(UnstableApi::class)
internal fun ExoPlayer.prepareClip(source: MediaSource, stream: PlayerVideoStream, audio: Player) {
    val position = audio.currentPosition
    playWhenReady = audio.isPlaying && !stream.holdsFrameAt(position)
    setMediaSource(source, stream.positionForAudio(position))
    prepare()
}

private const val FIRST_FRAME_TIMEOUT_MS = 12_000L
private const val AUTO_RETRY_DELAY_MS = 12_000L

internal data class ClipQuality(val setting: Int, val limit: Int)

@Stable
internal class ClipSession(
    val mediaId: String,
    initial: PlayerVideoStream,
    initialQuality: Int,
    initialMetered: Boolean = false,
) {
    var stream by mutableStateOf(initial)
    private val adaptation = AutoVideoQuality()
    private var automaticHeight by mutableStateOf<Int?>(null)
    private var meter = VideoThroughput()

    @OptIn(UnstableApi::class)
    fun mediaSource(): MediaSource {
        meter = VideoThroughput()
        val now = SystemClock.elapsedRealtime()
        adaptation.reset(now)
        frameRequestedAt = now
        return createPlayerVideoMediaSource(stream.source, meter)
    }

    private var frameRequestedAt = SystemClock.elapsedRealtime()

    fun firstFrameTimedOut(nowMs: Long, ready: Boolean): Boolean =
        !renewing && (awaitingFrame || !ready) && nowMs - frameRequestedAt >= FIRST_FRAME_TIMEOUT_MS

    fun onSeek(nowMs: Long) {
        adaptation.reset(nowMs, graceMs = 2_000L)
    }

    fun adapt(nowMs: Long, playing: Boolean, buffering: Boolean, restricted: Boolean): Boolean {
        if (metered != restricted) {
            adaptation.reset(nowMs)
            automaticHeight = stream.selectedHeight
            metered = restricted
        }
        if (!playing || renewing || requested != null || changing && !awaitingFrame) {
            adaptation.reset(nowMs)
            return false
        }
        val stalled = adaptation.stalled(nowMs, buffering)
        if (awaitingFrame) return stalled && previous != null
        val current = stream.selectedHeight ?: return false
        val height = adaptation.choose(nowMs, stream.availableHeights, current, restricted, stalled, meter.latestSample())
        if (height == current) return false
        if (failedQuality == ClipQuality(0, height)) {
            if (nowMs < retryAutoAt) return false
            failedQuality = null
            // The target may be unchanged after rollback, so restart the quality effect explicitly.
            autoRetry++
        }
        automaticHeight = height
        return false
    }

    private var previous: PlayerVideoStream? = null
    private var renewalUsed = false
    var renewing by mutableStateOf(false)
        private set
    private var pendingOverride: Int? = null
    var awaitingFrame by mutableStateOf(false)
        private set
    val menu = MenuState()
    var transcriptVisible by mutableStateOf(false)
    var metered by mutableStateOf(initialMetered)
    private var activeQuality by mutableStateOf(
        ClipQuality(initialQuality, videoQualityForNetwork(initialQuality, initialMetered)),
    )
    private var previousQuality = activeQuality
    private var failedQuality by mutableStateOf<ClipQuality?>(null)
    private var retryAutoAt = 0L
    var autoRetry by mutableIntStateOf(0)
        private set

    private fun recordQualityFailure(quality: ClipQuality) {
        failedQuality = quality
        if (quality.setting == 0) retryAutoAt = SystemClock.elapsedRealtime() + AUTO_RETRY_DELAY_MS
    }

    val applied get() = activeQuality.setting
    val qualityError get() = failedQuality != null
    var overrideHeight by mutableStateOf<Int?>(null)
    var requested by mutableStateOf<Int?>(null)
    var changing by mutableStateOf(false)
    var subtitles by mutableStateOf<Boolean?>(null)
    var captions by mutableStateOf<ClipCaptions?>(null)
    var trackId by mutableStateOf<String?>(null)
    var translation by mutableStateOf<String?>(null)
    var cues by mutableStateOf<List<ClipCue>?>(null)
    var cueIndex by mutableIntStateOf(-1)
    var cueError by mutableStateOf<Int?>(null)
    var retry by mutableIntStateOf(0)

    // Only the first load can contain choices restored from a previous clip instance.
    fun fallbackRestoredCaption(error: Exception): Boolean {
        if (error !is CaptionSelectionUnavailable || captions != null) return false
        when {
            translation != null -> translation = null
            trackId != null -> trackId = null
            else -> return false
        }
        return true
    }

    fun requestQuality(height: Int) {
        if (!changing && requested == null) {
            automaticHeight = null
            requested = height
        }
    }

    fun targetQuality(defaultQuality: Int): ClipQuality {
        val setting = requested ?: overrideHeight ?: defaultQuality
        val limit = videoQualityForNetwork(setting, metered)
        if (setting != 0) return ClipQuality(setting, limit)
        val adaptive = automaticHeight ?: return ClipQuality(setting, limit)
        return ClipQuality(setting, minOf(adaptive, videoHeightLimit(limit)))
    }

    fun beginChange(target: ClipQuality): Boolean {
        if (awaitingFrame || renewing) return false
        changing = false
        if (requested == null && target == activeQuality) {
            if (failedQuality?.setting == target.setting) failedQuality = null
            return false
        }
        if (requested == null && target == failedQuality) return false
        failedQuality = null
        changing = true
        return true
    }

    suspend fun changeQuality(
        target: ClipQuality,
        current: () -> Boolean,
        unavailable: () -> Unit,
        prepare: (PlayerVideoStream) -> Unit,
    ) {
        if (!beginChange(target)) return
        val original = stream
        val replacement = original.withQuality(target.limit)
        val allowed = (replacement ?: original).ownsSession()
        if (renewing || stream !== original || !current()) return
        if (!allowed) {
            unavailable()
            return
        }
        finishChange(replacement, target)
        if (replacement != null && awaitingFrame) prepare(replacement)
    }

    fun finishChange(replacement: PlayerVideoStream?, target: ClipQuality) {
        when {
            replacement == null -> {
                recordQualityFailure(target)
                changing = false
            }
            replacement === stream -> {
                activeQuality = target
                requested?.let { overrideHeight = it }
                changing = false
            }
            else -> prepareReplacement(replacement, target, requested ?: overrideHeight)
        }
        requested = null
    }

    private fun prepareReplacement(replacement: PlayerVideoStream, quality: ClipQuality, override: Int?) {
        check(previous == null)
        previousQuality = activeQuality
        previous = stream
        stream = replacement
        pendingOverride = override
        activeQuality = quality
        awaitingFrame = true
    }

    suspend fun recoverVideo(
        failure: SabrBootstrapExpiredException?,
        current: () -> Boolean,
        unavailable: () -> Unit,
        directExpired: Boolean = false,
        prepare: (PlayerVideoStream) -> Unit,
    ) {
        if (renewing || !current()) return
        val failed = stream
        renewing = true
        changing = true
        val renewed = renewExpiredTransport(failed, directExpired, failure)
        if (!current() || stream !== failed) return
        val candidate = renewed ?: previous?.takeIf { awaitingFrame }
        val owned = candidate?.ownsSession() == true
        if (!current() || stream !== failed) return
        renewing = false
        if (!owned) {
            unavailable()
            return
        }
        if (renewed != null) {
            stream = renewed
            awaitingFrame = true
        } else {
            rollback()
        }
        prepare(candidate)
    }

    private suspend fun renewExpiredTransport(
        failed: PlayerVideoStream,
        directExpired: Boolean,
        failure: SabrBootstrapExpiredException?,
    ): PlayerVideoStream? {
        // Only one renewal per clip, including quality changes and their rollback.
        if (renewalUsed) return null
        val direct = directExpired && failed.source is PlayerVideoSource.Direct
        val sabr = failure != null && failed.source is PlayerVideoSource.Sabr
        if (!direct && !sabr) return null
        renewalUsed = true
        Timber.tag("PlayerMusicVideo").d("Renewing clip transport")
        return failed.renew(if (direct) null else failure, activeQuality.limit)
    }
    fun confirmFrame() {
        if (renewing) return
        if (!awaitingFrame) return
        awaitingFrame = false
        if (previous != null) {
            overrideHeight = pendingOverride
            previous = null
            pendingOverride = null
        }
        changing = false
    }

    fun rollback(): PlayerVideoStream? {
        val fallback = previous ?: return null
        previous = null
        pendingOverride = null
        stream = fallback
        recordQualityFailure(activeQuality)
        activeQuality = previousQuality
        return fallback
    }
}

internal fun List<ClipCue>.atPosition(position: Long): Int {
    val index = binarySearchBy(position) { it.startMs }.let { if (it < 0) -it - 2 else it }
    val cue = getOrNull(index) ?: return -1
    val duration = cue.durationMs.takeIf { it > 0 } ?: 4_000L
    return if (position - cue.startMs < duration) index else -1
}

internal fun clipError(error: Exception): Int {
    if (error is CancellationException) throw error
    Timber.tag("ClipSession").w("Video details failed (%s)", error.javaClass.simpleName)
    return if (error is UnknownHostException) R.string.common_load_failed_no_connection else R.string.common_load_failed
}

@Composable
@OptIn(UnstableApi::class)
internal fun ClipEffects(clip: ClipSession, session: PlayerMusicVideo, audio: Player?, defaultQuality: Int) {
    val context = LocalContext.current
    val video = session.player ?: return
    val target = clip.targetQuality(defaultQuality)
    LaunchedEffect(clip, target.setting == 0, audio, video) {
        if (target.setting != 0 || audio == null) return@LaunchedEffect
        adaptVideoQuality(context, session, clip, audio, video)
    }
    LaunchedEffect(clip.requested, target, clip.awaitingFrame, clip.renewing, clip.autoRetry) {
        if (audio == null) return@LaunchedEffect
        clip.changeQuality(
            target,
            current = { session.clip === clip && audio.currentMediaItem?.mediaId == clip.mediaId },
            unavailable = session::unavailable,
        ) { replacement ->
            session.videoSize = VideoSize.UNKNOWN
            video.prepareClip(clip.mediaSource(), replacement, audio)
        }
    }
    ClipCaptionEffects(clip, video)
}

@OptIn(UnstableApi::class)
private suspend fun adaptVideoQuality(
    context: Context,
    session: PlayerMusicVideo,
    clip: ClipSession,
    audio: Player,
    video: ExoPlayer,
) {
    var checkNetworkAt = 0L
    var restricted = clip.metered
    val current = {
        session.clip === clip && session.player === video && audio.currentMediaItem?.mediaId == clip.mediaId
    }
    while (current()) {
        val now = SystemClock.elapsedRealtime()
        if (now >= checkNetworkAt) {
            restricted = context.clipMetered() ?: restricted
            checkNetworkAt = now + 2_000L
        }
        val playing = audio.isPlaying && video.playWhenReady
        if (clip.adapt(now, playing, video.playbackState == Player.STATE_BUFFERING, restricted)) {
            clip.recoverVideo(null, current, session::unavailable) { replacement ->
                session.videoSize = VideoSize.UNKNOWN
                video.prepareClip(clip.mediaSource(), replacement, audio)
            }
        }
        delay(250L)
    }
}

@Composable
@OptIn(UnstableApi::class)
private fun ClipCaptionEffects(clip: ClipSession, video: ExoPlayer) {
    val enabled by rememberPreference(videoSubtitlesEnabledKey, false)
    val preference by rememberPreference(videoSubtitleLanguageKey, "")
    val language = preference.ifBlank { Locale.getDefault().toLanguageTag() }
    val needed = clip.subtitles ?: enabled || clip.menu.isDisplayed && clip.transcriptVisible
    val selection = Triple(language, clip.trackId, clip.translation)
    var loaded by remember(clip) { mutableStateOf<Triple<String, String?, String?>?>(null) }
    LaunchedEffect(clip, needed, selection, clip.retry) {
        if (!needed || loaded == selection && clip.cues != null) return@LaunchedEffect
        clip.loadCaptions(selection) { loaded = selection }
    }
    LaunchedEffect(needed, clip.cues, video) {
        val cues = clip.cues
        if (!needed || cues.isNullOrEmpty()) return@LaunchedEffect
        while (true) {
            clip.cueIndex = cues.atPosition(video.currentPosition)
            delay(100)
        }
    }
}

private suspend fun ClipSession.loadCaptions(
    selection: Triple<String, String?, String?>,
    onLoaded: () -> Unit,
) {
    cues = null
    cueError = null
    cueIndex = -1
    val videoId = stream.videoId
    try {
        val result = withContext(NzikDispatchers.DATA) {
            Innertube.clipCaptions(videoId, selection.first, selection.second, selection.third)
        }
        captions = result
        cues = result.cues
        onLoaded()
    } catch (error: Exception) {
        val message = clipError(error)
        if (!fallbackRestoredCaption(error)) cueError = message
    }
}
