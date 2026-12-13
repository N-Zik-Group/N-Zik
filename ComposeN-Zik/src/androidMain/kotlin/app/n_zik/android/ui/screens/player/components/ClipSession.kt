package app.n_zik.android.ui.screens.player.components

import java.net.UnknownHostException
import java.util.Locale

import android.content.Context
import android.net.ConnectivityManager
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Stable
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.playback.services.createPlayerVideoMediaSource
import app.n_zik.android.playback.services.PlayerVideoSource
import app.n_zik.android.playback.services.PlayerVideoStream
import app.n_zik.android.playback.services.SabrBootstrapExpiredException
import app.n_zik.android.playback.services.videoQualityForNetwork
import app.n_zik.android.R
import app.n_zik.android.ui.components.MenuState
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.isConnectionMetered
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.videoSubtitleLanguageKey
import app.n_zik.android.utils.videoSubtitlesEnabledKey
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.clipCaptions
import app.n_zik.innertube.requests.CaptionSelectionUnavailable
import app.n_zik.innertube.requests.ClipCaptions
import app.n_zik.innertube.requests.ClipCue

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

internal data class ClipQuality(val setting: Int, val limit: Int)

@Stable
internal class ClipSession(
    val mediaId: String,
    initial: PlayerVideoStream,
    initialQuality: Int,
    initialMetered: Boolean = false,
) {
    var stream by mutableStateOf(initial)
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
        if (!changing && requested == null) requested = height
    }

    fun targetQuality(defaultQuality: Int): ClipQuality {
        val setting = requested ?: overrideHeight ?: defaultQuality
        return ClipQuality(setting, videoQualityForNetwork(setting, metered))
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
                failedQuality = target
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
        directForbidden: Boolean = false,
        prepare: (PlayerVideoStream) -> Unit,
    ) {
        if (renewing || !current()) return
        val failed = stream
        renewing = true
        changing = true
        // One renewal per clip, including quality changes and their rollback.
        val direct = !renewalUsed && directForbidden && failed.source is PlayerVideoSource.Direct
        val sabr = !renewalUsed && failure != null && failed.source is PlayerVideoSource.Sabr
        val renewed = if (direct || sabr) {
            renewalUsed = true
            Timber.tag("PlayerMusicVideo").d("Renewing clip transport")
            failed.renew(if (direct) null else failure, activeQuality.limit)
        } else null
        if (!current() || stream !== failed) return
        val candidate = renewed ?: previous?.takeIf { awaitingFrame }
        val owned = candidate?.ownsSession() == true
        if (!current() || stream !== failed) return
        renewing = false
        if (!owned || candidate == null) {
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
        failedQuality = activeQuality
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
    LaunchedEffect(clip, target.setting == 0) {
        if (target.setting != 0) return@LaunchedEffect
        while (true) {
            context.clipMetered()?.let { clip.metered = it }
            delay(3_000)
        }
    }
    LaunchedEffect(clip.requested, target, clip.awaitingFrame, clip.renewing) {
        if (audio == null) return@LaunchedEffect
        clip.changeQuality(
            target,
            current = { session.clip === clip && audio.currentMediaItem?.mediaId == clip.mediaId },
            unavailable = session::unavailable,
        ) { replacement ->
            session.videoSize = VideoSize.UNKNOWN
            video.prepareClip(createPlayerVideoMediaSource(replacement.source), replacement, audio)
        }
    }

    val enabled by rememberPreference(videoSubtitlesEnabledKey, false)
    val preference by rememberPreference(videoSubtitleLanguageKey, "")
    val language = preference.ifBlank { Locale.getDefault().toLanguageTag() }
    val needed = (clip.subtitles ?: enabled) || clip.menu.isDisplayed && clip.transcriptVisible
    val selection = Triple(language, clip.trackId, clip.translation)
    var loaded by remember(clip) { mutableStateOf<Triple<String, String?, String?>?>(null) }
    LaunchedEffect(clip, needed, selection, clip.retry) {
        if (!needed || loaded == selection && clip.cues != null) return@LaunchedEffect
        clip.cues = null
        clip.cueError = null
        clip.cueIndex = -1
        val videoId = clip.stream.videoId
        try {
            val result = withContext(NzikDispatchers.DATA) {
                Innertube.clipCaptions(videoId, language, selection.second, selection.third)
            }
            clip.captions = result
            clip.cues = result.cues
            loaded = selection
        } catch (error: Exception) {
            val message = clipError(error)
            if (!clip.fallbackRestoredCaption(error)) clip.cueError = message
        }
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
