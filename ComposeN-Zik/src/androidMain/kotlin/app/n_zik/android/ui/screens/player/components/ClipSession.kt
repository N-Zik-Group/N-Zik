package app.n_zik.android.ui.screens.player.components

import java.net.UnknownHostException
import java.util.Locale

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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.playback.services.PlayerVideoStream
import app.n_zik.android.playback.services.createPlayerVideoMediaSource
import app.n_zik.android.playback.services.videoQualityForNetwork
import app.n_zik.android.ui.components.MenuState
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.isConnectionMetered
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.videoSubtitleLanguageKey
import app.n_zik.android.utils.videoSubtitlesEnabledKey
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.ClipCue
import app.n_zik.innertube.requests.ClipCaptions
import app.n_zik.innertube.requests.clipCaptions

@Stable
internal class ClipSession(val mediaId: String, initial: PlayerVideoStream, initialQuality: Int) {
    var stream by mutableStateOf(initial)
    private var previous: PlayerVideoStream? = null
    private var pendingOverride: Int? = null
    val awaitingFrame get() = previous != null || changing && qualityError
    val menu = MenuState()
    var transcriptVisible by mutableStateOf(false)
    var applied by mutableIntStateOf(initialQuality)
    var overrideHeight by mutableStateOf<Int?>(null)
    var requested by mutableStateOf<Int?>(null)
    private var previousQuality: Int = initialQuality
    var qualityError by mutableStateOf(false)
    var changing by mutableStateOf(false)
    var subtitles by mutableStateOf<Boolean?>(null)
    var captions by mutableStateOf<ClipCaptions?>(null)
    var trackId by mutableStateOf<String?>(null)
    var translation by mutableStateOf<String?>(null)
    var cues by mutableStateOf<List<ClipCue>?>(null)
    var cueIndex by mutableIntStateOf(-1)
    var cueError by mutableStateOf<Int?>(null)
    var retry by mutableIntStateOf(0)

    fun requestQuality(height: Int) {
        if (!changing && requested == null) requested = height
    }

    fun prepareReplacement(replacement: PlayerVideoStream, quality: Int, override: Int?) {
        check(previous == null)
        previousQuality = applied
        previous = stream
        stream = replacement
        pendingOverride = override
        applied = quality
        changing = true
    }

    fun confirmFrame() {
        if (previous != null) {
            overrideHeight = pendingOverride
            previous = null
            pendingOverride = null
            changing = false
        } else if (qualityError) changing = false
    }

    fun rollback(): PlayerVideoStream? {
        val fallback = previous ?: return null
        previous = null
        pendingOverride = null
        stream = fallback
        applied = previousQuality
        qualityError = true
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
    LaunchedEffect(clip.requested, defaultQuality) {
        if (clip.awaitingFrame) return@LaunchedEffect
        clip.changing = false
        val requested = clip.requested
        val request = requested ?: clip.overrideHeight ?: defaultQuality
        if (audio == null || requested == null && (request == clip.applied || clip.qualityError)) return@LaunchedEffect
        clip.qualityError = false
        clip.changing = true
        val replacement = clip.stream.withQuality(videoQualityForNetwork(request, context.isConnectionMetered()))
        if (session.clip !== clip || audio.currentMediaItem?.mediaId != clip.mediaId) return@LaunchedEffect
        if (replacement == null) {
            clip.changing = false
            clip.qualityError = true
            clip.requested = null
            return@LaunchedEffect
        }
        if (replacement !== clip.stream) {
            clip.prepareReplacement(replacement, request, requested)
            session.videoSize = VideoSize.UNKNOWN
            video.setMediaSource(
                createPlayerVideoMediaSource(replacement.source),
                replacement.positionForAudio(audio.currentPosition),
            )
            video.playWhenReady = audio.isPlaying
            video.prepare()
        } else {
            clip.changing = false
            clip.applied = request
            if (requested != null) clip.overrideHeight = request
        }
        clip.requested = null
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
            clip.cueError = clipError(error)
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
