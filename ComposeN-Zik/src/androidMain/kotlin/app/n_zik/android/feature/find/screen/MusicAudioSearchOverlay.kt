package app.n_zik.android.feature.find.screen

import kotlin.math.abs

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.core.privacy.JournalPermission
import app.n_zik.android.core.privacy.PermissionEventKind
import app.n_zik.android.core.privacy.PermissionFeature
import app.n_zik.android.core.privacy.PermissionUsageJournal
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.feature.recognition.AudioRecorder
import app.n_zik.android.feature.recognition.RecognizedTrack
import app.n_zik.android.feature.recognition.ShazamRepository
import app.n_zik.android.feature.search.components.overlay.FmWaveformVisualizer
import app.n_zik.android.feature.search.components.overlay.SearchOverlayError
import app.n_zik.android.feature.search.components.overlay.SearchOverlayHint
import app.n_zik.android.feature.search.components.overlay.searchOverlayAction
import app.n_zik.android.feature.search.components.overlay.searchOverlayForegroundColor
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.search.searchPage
import app.n_zik.innertube.utils.from

internal sealed interface FindUiState {
    data object Idle : FindUiState
    data object Listening : FindUiState
    data class Success(val track: RecognizedTrack) : FindUiState
    data class Error(val message: String) : FindUiState
}

/** Records a short clip and offers playback or search for the recognized track. */
@Composable
fun MusicAudioSearchOverlay(
    onDismiss: () -> Unit,
    onOpenSearch: (String) -> Unit
) {
    val context       = LocalContext.current
    val scope         = rememberCoroutineScope()
    val recorder      = remember { AudioRecorder(scope) }
    val repository    = remember { ShazamRepository() }

    val duration       by recorder.duration.collectAsStateWithLifecycle(0)
    val recordedBuffer by recorder.buffer.collectAsStateWithLifecycle(ByteArray(0))
    var state          by remember { mutableStateOf<FindUiState>(FindUiState.Idle) }
    var attempt        by remember { mutableStateOf<RecognitionAttempt?>(null) }
    var isSpeaking           by remember { mutableStateOf(false) }
    var isPlaying            by remember { mutableStateOf(false) }
    val binder               = LocalPlayerServiceBinder.current
    LaunchedEffect(recordedBuffer) {
        isSpeaking = state is FindUiState.Listening && hasSpeechSamples(recordedBuffer)
    }

    fun stopListening(resetToIdle: Boolean = true) {
        attempt?.stop()
        attempt = null
        recorder.stop()
        if (resetToIdle) state = FindUiState.Idle
    }

    fun playRecognizedTrack(track: RecognizedTrack) {
        if (isPlaying) return
        isPlaying = true
        scope.launch {
            val song = searchRecognizedTrack(track.searchQuery())
            if (song != null) {
                Timber.tag("MusicAudioSearchOverlay").d("Playing recognized track")
                binder?.startRadio(song.asMediaItem.fromSurface(PlaybackSurface.Recognition), false, song.info?.endpoint)
                stopListening(resetToIdle = false)
                onDismiss()
            } else {
                Timber.tag("MusicAudioSearchOverlay").w("No match for the recognized track")
                isPlaying = false
                state = FindUiState.Error(context.getString(R.string.recognition_error_no_match))
            }
        }
    }

    fun startListening() {
        if (state is FindUiState.Listening) return
        if (!context.isNetworkConnected) {
            state = FindUiState.Error(context.getString(R.string.common_error_no_internet))
            return
        }

        attempt?.stop()
        state = FindUiState.Listening
        attempt = RecognitionAttempt(
            scope,
            recordedBuffer = recorder.buffer,
            startRecording = recorder::start,
            identify = { seconds, samples ->
                withContext(NzikDispatchers.DATA) { repository.identify(seconds, samples) }
            },
        ) { track ->
            attempt = null
            recorder.stop()
            state = if (track != null) FindUiState.Success(track)
            else FindUiState.Error(context.getString(R.string.recognition_error_no_match))
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        handleRecordingPermission(context, granted, onGranted = { startListening() }, onDenied = { state = it })
    }

    LaunchedEffect(duration, recordedBuffer, state) {
        if (state is FindUiState.Listening) attempt?.analyze(recorder.duration.value)
    }

    val handleDismiss = {
        stopListening(resetToIdle = true)
        onDismiss()
    }

    BackHandler { handleDismiss() }

    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) startListening()
        else {
            PermissionUsageJournal.record(context, PermissionFeature.MUSIC_RECOGNITION, JournalPermission.MICROPHONE, PermissionEventKind.REQUESTED)
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    DisposableEffect(Unit) { onDispose { stopListening(resetToIdle = false) } }

    MusicAudioSearchContent(state, duration, isSpeaking, isPlaying,
        onDismiss = handleDismiss, onRetry = { startListening() },
        onPlay = { playRecognizedTrack(it) }, onSearch = { track ->
            onOpenSearch(track.searchQuery())
        })
}

private fun RecognizedTrack.searchQuery(): String =
    listOf(title, subtitle).filter { it.isNotBlank() }.joinToString(" ")

private fun handleRecordingPermission(
    context: Context,
    granted: Boolean,
    onGranted: () -> Unit,
    onDenied: (FindUiState.Error) -> Unit,
) {
    PermissionUsageJournal.record(
        context, PermissionFeature.MUSIC_RECOGNITION, JournalPermission.MICROPHONE,
        if (granted) PermissionEventKind.GRANTED else PermissionEventKind.DENIED,
    )
    if (granted) onGranted()
    else onDenied(FindUiState.Error(context.getString(R.string.recognition_error_microphone_permission)))
}

private fun hasSpeechSamples(buffer: ByteArray): Boolean {
    for (i in 0 until buffer.lastIndex step 2) {
        val sample = (buffer[i].toInt() and 0xFF) or (buffer[i + 1].toInt() shl 8)
        if (abs(sample.toShort().toInt()) > 1500) return true
    }
    return false
}

/** Owns one listening window and its analyses, including results from non-cancellable calls. */
internal class RecognitionAttempt(
    scope: CoroutineScope,
    private val recordedBuffer: StateFlow<ByteArray>,
    startRecording: () -> Unit,
    private val identify: suspend (Int, ByteArray) -> RecognizedTrack?,
    private val onFinished: (RecognizedTrack?) -> Unit,
) {
    private val work = scope + Job(scope.coroutineContext[Job])
    private var analysis: Job? = null
    private var lastAttemptSecond = 0
    private var ready = false

    init {
        work.launch {
            delay(12_000L)
            finish(null)
        }
        work.launch(start = CoroutineStart.UNDISPATCHED) {
            // A pending stop clears the buffer last, after joining the previous microphone read.
            recordedBuffer.first { it.isEmpty() }
            ensureActive()
            startRecording()
            ready = true
        }
    }

    fun analyze(duration: Int) {
        if (!ready || !work.isActive) return
        val buffer = recordedBuffer.value
        if (!canMatchRecording(duration, buffer, lastAttemptSecond, analysis?.isActive == true)) return
        lastAttemptSecond = duration
        analysis = work.launch {
            Timber.tag("MusicAudioSearchOverlay").d("Starting audio analysis at duration=$duration")
            val track = identify(duration, buffer)
            ensureActive()
            if (track != null) {
                Timber.tag("MusicAudioSearchOverlay").d("Track identified")
                finish(track)
            } else {
                Timber.tag("MusicAudioSearchOverlay").d("No match after %d seconds", duration)
            }
        }
    }

    fun stop() {
        work.cancel()
    }

    private fun finish(track: RecognizedTrack?) {
        stop()
        onFinished(track)
    }
}

internal fun canMatchRecording(duration: Int, buffer: ByteArray, lastAttempt: Int, matching: Boolean): Boolean =
    duration >= 3 && buffer.isNotEmpty() && !matching && duration - lastAttempt >= 2

private suspend fun searchRecognizedTrack(query: String): Innertube.SongItem? = try {
    val searchResult = withContext(NzikDispatchers.DATA) {
        Innertube.searchPage(
            query = query,
            params = Innertube.SearchFilter.Song.value,
            fromMusicShelfRendererContent = Innertube.SongItem.Companion::from
        )?.getOrNull()
    }
    searchResult?.items?.firstOrNull()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Exception) {
    Timber.tag("MusicAudioSearchOverlay").w("Recognition search failed (%s)", error.javaClass.simpleName)
    null
}

/** Presentation only; recording and network effects remain in the owning overlay. */
@Composable
internal fun MusicAudioSearchContent(
    state: FindUiState,
    duration: Int,
    isSpeaking: Boolean,
    isPlaying: Boolean,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onPlay: (RecognizedTrack) -> Unit,
    onSearch: (RecognizedTrack) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 32.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val isListening = state is FindUiState.Listening
        val isError = state is FindUiState.Error
        val isSuccess = state is FindUiState.Success

        FmWaveformVisualizer(
            isSpeaking = isSpeaking,
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
        )

        Spacer(modifier = Modifier.height(40.dp))

        if (isError) {
            SearchOverlayError(state.message, onDismiss, onRetry)
        } else if (!isSuccess) {
            BasicText(
                text = if (isListening) stringResource(R.string.recognition_listening_duration, duration) else stringResource(R.string.recognition_ready_message),
                style = TextStyle(
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    fontSize = 26.sp
                ),
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            if (isListening) {
                Spacer(modifier = Modifier.height(16.dp))
                LinearProgressIndicator(
                    progress = { (duration / 12f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(0.5f),
                    color = colorPalette().accent,
                    trackColor = colorPalette().accent.copy(alpha = 0.2f)
                )
            }

            SearchOverlayHint(stringResource(R.string.recognition_audio_hint), onDismiss)
        }

        AnimatedVisibility(
            visible = isSuccess,
            enter   = fadeIn(tween(300)) + slideInVertically(tween(300)) { it / 3 },
            exit    = fadeOut(tween(200))
        ) {
            val success = state as? FindUiState.Success
            if (success != null) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    RecognizedTrackCard(
                        track    = success.track,
                        isPlaying = isPlaying,
                        onPlay   = { onPlay(success.track) },
                        onSearch = { onSearch(success.track) }
                    )

                    Box(
                        modifier = Modifier
                            .searchOverlayAction(RoundedCornerShape(12.dp), Color.White.copy(alpha = 0.2f), onClick = onDismiss)
                            .padding(horizontal = 32.dp, vertical = 12.dp)
                            .align(Alignment.CenterHorizontally)
                    ) {
                        BasicText(
                            text = stringResource(R.string.common_action_cancel),
                            style = TextStyle(
                                color = searchOverlayForegroundColor(Color.White, Color.White.copy(alpha = .2f)),
                                fontSize = 16.sp
                            )
                        )
                    }
                }
            }
        }
    }
}
