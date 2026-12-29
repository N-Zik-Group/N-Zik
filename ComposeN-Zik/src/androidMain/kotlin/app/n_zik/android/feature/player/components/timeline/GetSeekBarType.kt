package app.n_zik.android.feature.player.components.timeline

import android.content.Context
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.delay
import timber.log.Timber

import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.models.ui.UiMedia
import app.n_zik.android.data.settings.playerTimelineTypeKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.transparentbarKey
import app.n_zik.android.design.glass.material.surfaces.surfaceGlyphColor
import app.n_zik.android.design.glass.material.surfaces.surfaceProgressTrackColor
import app.n_zik.android.design.sliders.SeekBar
import app.n_zik.android.design.sliders.SeekBarColored
import app.n_zik.android.design.sliders.SeekBarCustom
import app.n_zik.android.design.sliders.SeekBarThin
import app.n_zik.android.design.sliders.SeekBarWaved
import app.n_zik.android.design.styling.collapsedPlayerProgressBar
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.feature.listentogether.session.guest.ListenTogetherGuestGuardPlayer
import app.n_zik.android.feature.listentogether.session.guest.rememberListenTogetherGuestLock
import app.n_zik.android.feature.player.components.information.PlayerDurationBounds
import app.n_zik.android.feature.player.components.information.playerSeekBarBounds
import app.n_zik.android.feature.player.options.PlayerTimelineType
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.integration.audiobar.views.ProgressPercentage
import app.n_zik.android.integration.audiobar.views.SeekBarStaticAudioWaves
import app.n_zik.android.integration.audiobar.views.SeekBarVisualizer
import app.n_zik.android.integration.audiobar.waveform.waveformDurationHint

const val DURATION_INDICATOR_HEIGHT = 20

@OptIn(UnstableApi::class)
@Composable
fun GetSeekBar(
    position: () -> Long,
    duration: () -> Long,
    mediaId: String,
    media: UiMedia,
    shouldBePlaying: Boolean,
) {
    val player = LocalThemePreview.current?.player ?: run {
        val binder = LocalPlayerServiceBinder.current ?: return
        // Crossfade can replace the player's instance without changing the track.
        val generation by binder.playerUpdateTrigger.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)
        remember(binder, generation) { binder.player }
    }
    val progressColor = surfaceGlyphColor(colorPalette().collapsedPlayerProgressBar)
    val playedAccent = surfaceGlyphColor(colorPalette().accent)
    val playerTimelineType by rememberPreference(playerTimelineTypeKey, PlayerTimelineType.Wavy)
    val seekDuration = duration()
    // Cancelled native handlers must not target a new player or track.
    val gestureBoundary = player to Triple(mediaId, seekDuration, playerTimelineType)
    val currentGestureBoundary by rememberUpdatedState(gestureBoundary)
    val isCurrentGesture = { currentGestureBoundary == gestureBoundary }
    val scrubbing = remember(gestureBoundary) { mutableStateOf<Long?>(null) }
    val pending = remember(player, mediaId, seekDuration) { PendingSeek() }
    val transparentbar by rememberPreference(transparentbarKey, true)
    val progressTrack = surfaceProgressTrackColor(progressColor, colorPalette().textSecondary)
    val visualizerTrack = surfaceProgressTrackColor(playedAccent, colorPalette().textSecondary)
    val ltGuestLocked = rememberListenTogetherGuestLock()
    val ltContext = LocalContext.current
    val interaction = SeekInteraction(
        player, seekDuration, pending, scrubbing, position, duration, isCurrentGesture, ltGuestLocked, ltContext,
    )
    ReleasePendingSeek(player, pending)
    PlayerTimelineSlot(
        type = playerTimelineType,
        modifier = Modifier
            .playerSeekBarBounds()
            .playerSeekGestureCleanup(mediaId) { scrubbing.value = null }
            .padding(horizontal = 10.dp)
            .fillMaxWidth()
    ) {
        if (seekDuration <= 0L) {
            UnavailableTimeline(
                shouldBePlaying && seekDuration == C.TIME_UNSET, progressColor,
                if (transparentbar) Color.Transparent else progressTrack,
            )
        } else {
            key(gestureBoundary) {
                PlayerSeekGlass(
                    type = playerTimelineType,
                    enabled = !ltGuestLocked,
                    fraction = { interaction.fraction(playerTimelineType, media) },
                ) { glassThumb ->
                    interaction.TimelineControls(
                        playerTimelineType, media, glassThumb, progressColor, progressTrack, playedAccent,
                        visualizerTrack, transparentbar,
                    )
                }
            }
        }
    }

    Spacer(modifier = Modifier.height(8.dp))

    PlayerDurationBounds {
        val livePosition = position()
        DurationIndicator(
            player,
            interaction.held,
            interaction.held ?: livePosition,
            duration(),
            onSeekIssued = pending::hold,
            seekBasePosition = {
                skipBasePosition(
                    scrubbingMs = scrubbing.value,
                    pendingTargetMs = pending.target,
                    pendingHeldForMs = SystemClock.elapsedRealtime() - pending.issuedAtMs,
                    livePlayerPositionMs = player.currentPosition,
                )
            },
        )
    }
}

@Stable
private class PendingSeek {
    var target by mutableStateOf<Long?>(null)
    var issuedAtMs by mutableLongStateOf(0L)
        private set

    fun hold(position: Long) {
        target = position
        issuedAtMs = SystemClock.elapsedRealtime()
    }
}

@Composable
private fun ReleasePendingSeek(player: Player, pending: PendingSeek) {
    LaunchedEffect(player, pending.target) {
        val target = pending.target ?: return@LaunchedEffect
        val startedAtMs = SystemClock.elapsedRealtime()
        while (pending.target == target) {
            if (shouldReleasePendingSeekPosition(
                    target,
                    player.currentPosition,
                    SystemClock.elapsedRealtime() - startedAtMs,
                )
            ) {
                pending.target = null
                break
            }
            delay(PENDING_SEEK_POLL_INTERVAL_MS)
        }
    }
}

@Composable
private fun UnavailableTimeline(indeterminate: Boolean, progressColor: Color, track: Color) {
    if (indeterminate) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = progressColor, trackColor = track)
    } else {
        LinearProgressIndicator(
            progress = { 0f }, modifier = Modifier.fillMaxWidth(), color = progressColor, trackColor = track,
        )
    }
}

@Stable
@OptIn(UnstableApi::class)
private class SeekInteraction(
    val player: Player,
    val seekDuration: Long,
    val pending: PendingSeek,
    scrubbing: MutableState<Long?>,
    val position: () -> Long,
    val duration: () -> Long,
    val isCurrentGesture: () -> Boolean,
    val ltGuestLocked: Boolean,
    val ltContext: Context,
) {
    var scrubbingPosition by scrubbing
    val held: Long? get() = scrubbingPosition ?: pending.target
    fun current() = held ?: position()

    fun fraction(playerTimelineType: PlayerTimelineType, media: UiMedia): Float {
        val range = if (playerTimelineType == PlayerTimelineType.Wavy) media.duration else duration()
        return if (range > 0) current().toFloat() / range else 0f
    }

    fun begin(value: Long) {
        if (ltGuestLocked) {
            ListenTogetherGuestGuardPlayer.reportUiBlockedOp(ltContext)
        } else {
            pending.target = null
            scrubbingPosition = value.coerceIn(0L, seekDuration)
        }
    }

    fun drag(delta: Long) {
        scrubbingPosition = if (duration() != C.TIME_UNSET) {
            scrubbingPosition?.plus(delta)?.coerceIn(0, duration())
        } else {
            null
        }
    }

    fun dragWave(delta: Float) {
        scrubbingPosition = if (duration() != C.TIME_UNSET) {
            scrubbingPosition?.plus(delta)?.coerceIn(0F, duration().toFloat())
                ?.toLong()
        } else {
            null
        }
    }

    fun finish() {
        if (ltGuestLocked) {
            ListenTogetherGuestGuardPlayer.reportUiBlockedOp(ltContext)
        } else {
            scrubbingPosition?.let {
                val target = it.coerceIn(0L, seekDuration)
                pending.hold(target)
                player.seekTo(target)
            }
        }
        scrubbingPosition = null
    }

    fun seekWave(it: ProgressPercentage) {
        if (ltGuestLocked) {
            ListenTogetherGuestGuardPlayer.reportUiBlockedOp(ltContext)
        } else {
            val target = (it.value * seekDuration.toFloat()).toLong().coerceIn(0L, seekDuration)
            pending.hold(target)
            player.seekTo(target)
        }
    }

    fun audioSession(): Int? = try {
        player.audioSessionId
    } catch (e: Exception) {
        Timber.tag("GetSeekBar").d(e, "Audio session unavailable")
        null
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun SeekInteraction.TimelineControls(
    playerTimelineType: PlayerTimelineType,
    media: UiMedia,
    glassThumb: PlayerSeekGlassThumb?,
    progressColor: Color,
    progressTrack: Color,
    playedAccent: Color,
    visualizerTrack: Color,
    transparentbar: Boolean,
) {
    val isActuallyPlaying = rememberPlayerSeekIsPlaying(player)
    val onDragStart = rememberCurrentSeekValueCallback<Long>(isCurrentGesture, this::begin)
    val onDrag = rememberCurrentSeekValueCallback<Long>(isCurrentGesture, this::drag)
    val onPressCancel = rememberCurrentSeekEndCallback(isCurrentGesture) { scrubbingPosition = null }
    val onDragEnd = rememberCurrentSeekEndCallback(isCurrentGesture, this::finish)
    val backgroundColor = if (transparentbar) Color.Transparent else progressTrack
    when (playerTimelineType) {
        PlayerTimelineType.Default -> SeekBar(
            glassThumb = glassThumb,
            value = current(),
            minimumValue = 0,
            maximumValue = duration(),
            onDragStart = onDragStart,
            onDrag = onDrag,
            onDragEnd = onDragEnd,
            onPressCancel = onPressCancel,
            color = progressColor,
            backgroundColor = backgroundColor,
            shape = uiRoundnessShape(),
        )
        PlayerTimelineType.ThinBar -> SeekBarThin(
            glassThumb = glassThumb,
            value = current(),
            minimumValue = 0,
            maximumValue = duration(),
            onDragStart = onDragStart,
            onDrag = onDrag,
            onDragEnd = onDragEnd,
            onPressCancel = onPressCancel,
            color = progressColor,
            backgroundColor = backgroundColor,
            shape = uiRoundnessShape(),
        )
        PlayerTimelineType.Wavy -> SeekBarWaved(
            glassThumb = glassThumb,
            position = { current().toFloat() },
            range = 0f..media.duration.toFloat(),
            onSeekStarted = rememberCurrentSeekValueCallback<Float>(isCurrentGesture) { begin(it.toLong()) },
            onSeek = rememberCurrentSeekValueCallback<Float>(isCurrentGesture, this::dragWave),
            onSeekFinished = onDragEnd,
            color = progressColor,
            isActive = isActuallyPlaying,
            backgroundColor = backgroundColor,
            shape = uiRoundnessShape(),
        )
        PlayerTimelineType.VisualizerBar -> SeekBarVisualizer(
            glassThumb = glassThumb,
            audioSessionIdProvider = this::audioSession,
            isPlaying = isActuallyPlaying,
            progressPercentage = {
                val held = pending.target ?: position()
                ProgressPercentage.safeValue((held.toFloat() / duration().toFloat()).coerceIn(0f, 1f))
            },
            playedColor = playedAccent,
            notPlayedColor = if (transparentbar) Color.Transparent else visualizerTrack,
            waveInteraction = rememberCurrentSeekValueCallback(isCurrentGesture, this::seekWave),
            modifier = Modifier
                .height(50.dp)
        )
        PlayerTimelineType.AudioWaves -> SeekBarStaticAudioWaves(
            glassThumb = glassThumb,
            uiMedia = media,
            position = current(),
            duration = duration(),
            durationHintMs = player.waveformDurationHint(media.id),
            isPlaying = isActuallyPlaying,
            onPositionChange = onDragStart,
            onPositionChangeFinished = onDragEnd,
            unplayedColor = if (transparentbar) Color.Transparent else colorPalette().textSecondary.copy(alpha = 0.3f),
            modifier = Modifier.fillMaxWidth().height(40.dp)
        )
        PlayerTimelineType.ColoredBar -> SeekBarColored(
            glassThumb = glassThumb,
            value = current(),
            minimumValue = 0,
            maximumValue = duration(),
            onDragStart = onDragStart,
            onDrag = onDrag,
            onDragEnd = onDragEnd,
            backgroundColor = progressTrack,
            shape = uiRoundnessShape()
        )
        else -> SeekBarCustom(
            glassThumb = glassThumb,
            type = playerTimelineType,
            value = current(),
            minimumValue = 0,
            maximumValue = duration(),
            onDragStart = onDragStart,
            onDrag = onDrag,
            onDragEnd = onDragEnd,
            onPressCancel = onPressCancel,
            color = progressColor,
            backgroundColor = backgroundColor,
            shape = uiRoundnessShape(),
        )
    }
}
