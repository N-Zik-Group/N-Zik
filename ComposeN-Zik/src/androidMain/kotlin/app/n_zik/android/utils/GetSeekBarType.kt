package app.n_zik.android.utils

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.delay
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.components.glass.material.surfaceGlyphColor
import app.n_zik.android.components.glass.material.surfaceProgressTrackColor
import app.n_zik.android.components.player.information.PlayerDurationBounds
import app.n_zik.android.components.player.information.playerSeekBarBounds
import app.n_zik.android.components.player.timeline.DurationIndicator
import app.n_zik.android.components.player.timeline.PENDING_SEEK_POLL_INTERVAL_MS
import app.n_zik.android.components.player.timeline.PlayerSeekGlass
import app.n_zik.android.components.player.timeline.PlayerTimelineSlot
import app.n_zik.android.components.player.timeline.playerSeekGestureCleanup
import app.n_zik.android.components.player.timeline.rememberCurrentSeekEndCallback
import app.n_zik.android.components.player.timeline.rememberCurrentSeekValueCallback
import app.n_zik.android.components.player.timeline.rememberPlayerSeekIsPlaying
import app.n_zik.android.components.player.timeline.shouldReleasePendingSeekPosition
import app.n_zik.android.components.player.timeline.skipBasePosition
import app.n_zik.android.components.settings.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.components.ui.sliders.SeekBar
import app.n_zik.android.components.ui.sliders.SeekBarColored
import app.n_zik.android.components.ui.sliders.SeekBarCustom
import app.n_zik.android.components.ui.sliders.SeekBarThin
import app.n_zik.android.components.ui.sliders.SeekBarWaved
import app.n_zik.android.core.settings.playerTimelineTypeKey
import app.n_zik.android.core.settings.rememberPreference
import app.n_zik.android.core.settings.transparentbarKey
import app.n_zik.android.enums.player.PlayerTimelineType
import app.n_zik.android.extensions.audiobar.utils.waveformDurationHint
import app.n_zik.android.extensions.audiobar.views.ProgressPercentage
import app.n_zik.android.extensions.audiobar.views.SeekBarStaticAudioWaves
import app.n_zik.android.extensions.audiobar.views.SeekBarVisualizer
import app.n_zik.android.listentogether.ListenTogetherGuestGuardPlayer
import app.n_zik.android.listentogether.rememberListenTogetherGuestLock
import app.n_zik.android.models.ui.UiMedia
import app.n_zik.android.ui.styling.collapsedPlayerProgressBar
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.uiRoundnessShape
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.ui.color

const val DURATION_INDICATOR_HEIGHT = 20

@OptIn(UnstableApi::class)
@Composable
fun GetSeekBar(
    position: () -> Long,
    duration: () -> Long,
    mediaId: String,
    media: UiMedia,
    shouldBePlaying: Boolean,
    isBuffering: Boolean,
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
    var scrubbingPosition by remember(gestureBoundary) {
        mutableStateOf<Long?>(null)
    }
    var pendingSeekTarget by remember(player, mediaId, seekDuration) {
        mutableStateOf<Long?>(null)
    }
    var pendingSeekIssuedAtMs by remember(player, mediaId, seekDuration) {
        mutableLongStateOf(0L)
    }
    fun holdSeekTarget(target: Long) {
        pendingSeekTarget = target
        pendingSeekIssuedAtMs = SystemClock.elapsedRealtime()
    }
    val transparentbar by rememberPreference(transparentbarKey, true)
    val progressTrack = surfaceProgressTrackColor(progressColor, colorPalette().textSecondary)
    val visualizerTrack = surfaceProgressTrackColor(playedAccent, colorPalette().textSecondary)
    val ltGuestLocked = rememberListenTogetherGuestLock()
    val ltContext = LocalContext.current

    LaunchedEffect(player, pendingSeekTarget) {
        val target = pendingSeekTarget ?: return@LaunchedEffect
        val startedAtMs = SystemClock.elapsedRealtime()
        while (pendingSeekTarget == target) {
            if (shouldReleasePendingSeekPosition(
                    target,
                    player.currentPosition,
                    SystemClock.elapsedRealtime() - startedAtMs,
                )
            ) {
                pendingSeekTarget = null
                break
            }
            delay(PENDING_SEEK_POLL_INTERVAL_MS)
        }
    }

    PlayerTimelineSlot(
        type = playerTimelineType,
        modifier = Modifier
            .playerSeekBarBounds()
            .playerSeekGestureCleanup(mediaId) { scrubbingPosition = null }
            .padding(horizontal = 10.dp)
            .fillMaxWidth()
    ) {
        if (seekDuration <= 0L) {
            if (shouldBePlaying && seekDuration == C.TIME_UNSET) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = progressColor,
                    trackColor = if (transparentbar) Color.Transparent else progressTrack,
                )
            } else {
                LinearProgressIndicator(
                    progress = { 0f },
                    modifier = Modifier.fillMaxWidth(),
                    color = progressColor,
                    trackColor = if (transparentbar) Color.Transparent else progressTrack,
                )
            }
        } else {
            key(gestureBoundary) {
                PlayerSeekGlass(
                    type = playerTimelineType,
                    enabled = !ltGuestLocked,
                    fraction = {
                        val range = if (playerTimelineType == PlayerTimelineType.Wavy) media.duration else duration()
                        if (range > 0) (scrubbingPosition ?: pendingSeekTarget ?: position()).toFloat() / range else 0f
                    },
                ) { glassThumb ->
                    val isActuallyPlaying = rememberPlayerSeekIsPlaying(player)
                    if (playerTimelineType != PlayerTimelineType.Default
                        && playerTimelineType != PlayerTimelineType.Wavy
                        && playerTimelineType != PlayerTimelineType.AudioWaves
                        && playerTimelineType != PlayerTimelineType.ThinBar
                        && playerTimelineType != PlayerTimelineType.ColoredBar
                        && playerTimelineType != PlayerTimelineType.VisualizerBar
                    )
                        SeekBarCustom(
                            glassThumb = glassThumb,
                            type = playerTimelineType,
                            value = scrubbingPosition ?: pendingSeekTarget ?: position(),
                            minimumValue = 0,
                            maximumValue = duration(),
                            onDragStart = rememberCurrentSeekValueCallback(isCurrentGesture) {
                                if (ltGuestLocked) {
                                    ListenTogetherGuestGuardPlayer.reportUiBlockedOp(ltContext)
                                } else {
                                    pendingSeekTarget = null
                                    scrubbingPosition = it.coerceIn(0L, seekDuration)
                                }
                            },
                            onDrag = rememberCurrentSeekValueCallback(isCurrentGesture) { delta ->
                                scrubbingPosition = if (duration() != C.TIME_UNSET) {
                                    scrubbingPosition?.plus(delta)?.coerceIn(0, duration())
                                } else {
                                    null
                                }
                            },
                            onDragEnd = rememberCurrentSeekEndCallback(isCurrentGesture) {
                                if (ltGuestLocked) {
                                    ListenTogetherGuestGuardPlayer.reportUiBlockedOp(ltContext)
                                } else {
                                    scrubbingPosition?.let {
                                        val target = it.coerceIn(0L, seekDuration)
                                        holdSeekTarget(target)
                                        player.seekTo(target)
                                    }
                                }
                                scrubbingPosition = null
                            },
                            color = progressColor,
                            backgroundColor = if (transparentbar) Color.Transparent else progressTrack,
                            shape = uiRoundnessShape(),
                        )

                    if (playerTimelineType == PlayerTimelineType.Default)
                        SeekBar(
                            glassThumb = glassThumb,
                            value = scrubbingPosition ?: pendingSeekTarget ?: position(),
                            minimumValue = 0,
                            maximumValue = duration(),
                            onDragStart = rememberCurrentSeekValueCallback(isCurrentGesture) {
                                if (ltGuestLocked) {
                                    ListenTogetherGuestGuardPlayer.reportUiBlockedOp(ltContext)
                                } else {
                                    pendingSeekTarget = null
                                    scrubbingPosition = it.coerceIn(0L, seekDuration)
                                }
                            },
                            onDrag = rememberCurrentSeekValueCallback(isCurrentGesture) { delta ->
                                scrubbingPosition = if (duration() != C.TIME_UNSET) {
                                    scrubbingPosition?.plus(delta)?.coerceIn(0, duration())
                                } else {
                                    null
                                }
                            },
                            onDragEnd = rememberCurrentSeekEndCallback(isCurrentGesture) {
                                if (ltGuestLocked) {
                                    ListenTogetherGuestGuardPlayer.reportUiBlockedOp(ltContext)
                                } else {
                                    scrubbingPosition?.let {
                                        val target = it.coerceIn(0L, seekDuration)
                                        holdSeekTarget(target)
                                        player.seekTo(target)
                                    }
                                }
                                scrubbingPosition = null
                            },
                            color = progressColor,
                            backgroundColor = if (transparentbar) Color.Transparent else progressTrack,
                            shape = uiRoundnessShape(),
                        )

                    if (playerTimelineType == PlayerTimelineType.ThinBar)
                        SeekBarThin(
                            glassThumb = glassThumb,
                            value = scrubbingPosition ?: pendingSeekTarget ?: position(),
                            minimumValue = 0,
                            maximumValue = duration(),
                            onDragStart = rememberCurrentSeekValueCallback(isCurrentGesture) {
                                if (ltGuestLocked) {
                                    ListenTogetherGuestGuardPlayer.reportUiBlockedOp(ltContext)
                                } else {
                                    pendingSeekTarget = null
                                    scrubbingPosition = it.coerceIn(0L, seekDuration)
                                }
                            },
                            onDrag = rememberCurrentSeekValueCallback(isCurrentGesture) { delta ->
                                scrubbingPosition = if (duration() != C.TIME_UNSET) {
                                    scrubbingPosition?.plus(delta)?.coerceIn(0, duration())
                                } else {
                                    null
                                }
                            },
                            onDragEnd = rememberCurrentSeekEndCallback(isCurrentGesture) {
                                if (ltGuestLocked) {
                                    ListenTogetherGuestGuardPlayer.reportUiBlockedOp(ltContext)
                                } else {
                                    scrubbingPosition?.let {
                                        val target = it.coerceIn(0L, seekDuration)
                                        holdSeekTarget(target)
                                        player.seekTo(target)
                                    }
                                }
                                scrubbingPosition = null
                            },
                            color = progressColor,
                            backgroundColor = if (transparentbar) Color.Transparent else progressTrack,
                            shape = uiRoundnessShape(),
                        )

                    if (playerTimelineType == PlayerTimelineType.Wavy) {
                        SeekBarWaved(
                            glassThumb = glassThumb,
                            position = { (scrubbingPosition ?: pendingSeekTarget)?.toFloat() ?: position().toFloat() },
                            range = 0f..media.duration.toFloat(),
                            onSeekStarted = rememberCurrentSeekValueCallback(isCurrentGesture) {
                                if (ltGuestLocked) {
                                    ListenTogetherGuestGuardPlayer.reportUiBlockedOp(ltContext)
                                } else {
                                    pendingSeekTarget = null
                                    scrubbingPosition = it.toLong().coerceIn(0L, seekDuration)
                                }
                            },
                            onSeek = rememberCurrentSeekValueCallback(isCurrentGesture) { delta ->
                                scrubbingPosition = if (duration() != C.TIME_UNSET) {
                                    scrubbingPosition?.plus(delta)?.coerceIn(0F, duration().toFloat())
                                        ?.toLong()
                                } else {
                                    null
                                }
                            },
                            onSeekFinished = rememberCurrentSeekEndCallback(isCurrentGesture) {
                                if (ltGuestLocked) {
                                    ListenTogetherGuestGuardPlayer.reportUiBlockedOp(ltContext)
                                } else {
                                    scrubbingPosition?.let {
                                        val target = it.coerceIn(0L, seekDuration)
                                        holdSeekTarget(target)
                                        player.seekTo(target)
                                    }
                                }
                                scrubbingPosition = null
                            },
                            color = progressColor,
                            isActive = isActuallyPlaying,
                            backgroundColor = if (transparentbar) Color.Transparent else progressTrack,
                            shape = uiRoundnessShape(),
                        )
                    }

                    if (playerTimelineType == PlayerTimelineType.VisualizerBar) {
                        SeekBarVisualizer(
                            glassThumb = glassThumb,
                            audioSessionIdProvider = { try { player.audioSessionId } catch (e: Exception) { null } },
                            isPlaying = isActuallyPlaying,
                            progressPercentage = {
                                val held = pendingSeekTarget ?: position()
                                ProgressPercentage.safeValue((held.toFloat() / duration().toFloat()).coerceIn(0f, 1f))
                            },
                            playedColor = playedAccent,
                            notPlayedColor = if (transparentbar) Color.Transparent else visualizerTrack,
                            waveInteraction = rememberCurrentSeekValueCallback(isCurrentGesture) {
                                if (ltGuestLocked) {
                                    ListenTogetherGuestGuardPlayer.reportUiBlockedOp(ltContext)
                                } else {
                                    val target = (it.value * seekDuration.toFloat()).toLong().coerceIn(0L, seekDuration)
                                    holdSeekTarget(target)
                                    player.seekTo(target)
                                }
                            },
                            modifier = Modifier
                                .height(50.dp)
                        )
                    }

                    if (playerTimelineType == PlayerTimelineType.AudioWaves) {
                        SeekBarStaticAudioWaves(
                            glassThumb = glassThumb,
                            uiMedia = media,
                            position = scrubbingPosition ?: pendingSeekTarget ?: position(),
                            duration = duration(),
                            durationHintMs = player.waveformDurationHint(media.id),
                            isPlaying = isActuallyPlaying,
                            onPositionChange = rememberCurrentSeekValueCallback(isCurrentGesture) {
                                if (ltGuestLocked) {
                                    ListenTogetherGuestGuardPlayer.reportUiBlockedOp(ltContext)
                                } else {
                                    pendingSeekTarget = null
                                    scrubbingPosition = it.coerceIn(0L, seekDuration)
                                }
                            },
                            onPositionChangeFinished = rememberCurrentSeekEndCallback(isCurrentGesture) {
                                if (ltGuestLocked) {
                                    ListenTogetherGuestGuardPlayer.reportUiBlockedOp(ltContext)
                                } else {
                                    scrubbingPosition?.let {
                                        val target = it.coerceIn(0L, seekDuration)
                                        holdSeekTarget(target)
                                        player.seekTo(target)
                                    }
                                }
                                scrubbingPosition = null
                            },
                            audioSessionId = { try { player.audioSessionId } catch (e: Exception) { -1 } },
                            unplayedColor = if (transparentbar) Color.Transparent else colorPalette().textSecondary.copy(alpha = 0.3f),
                            modifier = Modifier.fillMaxWidth().height(40.dp)
                        )
                    }

                    if (playerTimelineType == PlayerTimelineType.ColoredBar)
                        SeekBarColored(
                            glassThumb = glassThumb,
                            value = scrubbingPosition ?: pendingSeekTarget ?: position(),
                            minimumValue = 0,
                            maximumValue = duration(),
                            onDragStart = rememberCurrentSeekValueCallback(isCurrentGesture) {
                                if (ltGuestLocked) {
                                    ListenTogetherGuestGuardPlayer.reportUiBlockedOp(ltContext)
                                } else {
                                    pendingSeekTarget = null
                                    scrubbingPosition = it.coerceIn(0L, seekDuration)
                                }
                            },
                            onDrag = rememberCurrentSeekValueCallback(isCurrentGesture) { delta ->
                                scrubbingPosition = if (duration() != C.TIME_UNSET) {
                                    scrubbingPosition?.plus(delta)?.coerceIn(0, duration())
                                } else {
                                    null
                                }
                            },
                            onDragEnd = rememberCurrentSeekEndCallback(isCurrentGesture) {
                                if (ltGuestLocked) {
                                    ListenTogetherGuestGuardPlayer.reportUiBlockedOp(ltContext)
                                } else {
                                    scrubbingPosition?.let {
                                        val target = it.coerceIn(0L, seekDuration)
                                        holdSeekTarget(target)
                                        player.seekTo(target)
                                    }
                                }
                                scrubbingPosition = null
                            },
                            color = progressColor,
                            backgroundColor = progressTrack,
                            shape = uiRoundnessShape()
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
            scrubbingPosition ?: pendingSeekTarget,
            scrubbingPosition ?: pendingSeekTarget ?: livePosition,
            duration(),
            onSeekIssued = { holdSeekTarget(it) },
            seekBasePosition = {
                skipBasePosition(
                    scrubbingMs = scrubbingPosition,
                    pendingTargetMs = pendingSeekTarget,
                    pendingHeldForMs = SystemClock.elapsedRealtime() - pendingSeekIssuedAtMs,
                    livePlayerPositionMs = player.currentPosition,
                )
            },
        )
    }
}
