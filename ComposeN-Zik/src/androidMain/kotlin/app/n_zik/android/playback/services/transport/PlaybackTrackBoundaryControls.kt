package app.n_zik.android.playback.services.transport

import kotlin.math.roundToInt
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.pauseBetweenSongsKey
import app.n_zik.android.data.settings.playbackDurationKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.feature.player.options.PauseBetweenSongs
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.utils.playNextIfAvailable
import app.n_zik.android.core.coroutines.NzikDispatchers

@UnstableApi
internal class PlaybackTrackBoundaryControls(
    private val service: PlayerServiceModern,
) {
    private var medleyJob: Job? = null
    val trackBoundaryPause = TrackBoundaryPause(CoroutineScope(service.coroutineScope.coroutineContext + NzikDispatchers.UI))

    val sleepTimer = PlaybackSleepTimer(service.coroutineScope)
    val sleepTimerControls = PlaybackSleepTimerControls(
        context = service,
        timer = sleepTimer,
        currentPlayer = { service.player },
        currentNotificationManager = { service.notifications.manager },
        cancelBoundaryPause = { trackBoundaryPause.cancel() },
        refreshBoundary = ::refreshSleepTimerBoundary,
        stopPlaybackService = { service.stopSelf() },
    )

    private fun configuredTrackPauseMs(): Long = trackBoundaryPauseMs(
        configuredMs = service.preferences.getEnum(pauseBetweenSongsKey, PauseBetweenSongs.`0`).asMillis,
        crossfadeEnabled = service.preparation.crossfadeEnabled,
        guestLocked = listenTogetherGuestLock.value,
    )

    fun refreshMedley() {
        medleyJob?.cancel()
        if (service.playbackLifecycle.isDestroying || service.players.currentPlayer == null || listenTogetherGuestLock.value || sleepTimer.isArmedForTrackEnd) return
        val duration = service.preferences.getFloat(playbackDurationKey, 0f)
        if (!duration.isFinite() || duration < 1f) return
        val owner = service.player
        if (!owner.isPlaying || !owner.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)) return
        val limitMs = duration.roundToInt().toLong() * 1_000
        medleyJob = service.coroutineScope.launch(NzikDispatchers.UI) {
            while (owner === service.player && owner.isPlaying && !listenTogetherGuestLock.value) {
                val remaining = limitMs - owner.currentPosition
                if (remaining <= 0) {
                    owner.playNextIfAvailable()
                    break
                }
                delay((remaining / owner.playbackParameters.speed).toLong().coerceAtLeast(50))
            }
        }
    }

    fun currentSleepTimerWindow(): Any? = service.player.currentSleepTimerWindow()

    private fun refreshSleepTimerBoundary() {
        refreshTrackBoundaryPause()
        service.preparation.scheduleCrossfade()
        refreshMedley()
    }

    fun refreshTrackBoundaryPause() {
        if (service.playbackLifecycle.isDestroying || service.players.currentPlayer == null) return
        trackBoundaryPause.refresh(service.player, { sleepTimer.isArmedForTrackEnd }, ::configuredTrackPauseMs)
    }

    fun scheduleTrackBoundaryResume() {
        if (service.playbackLifecycle.isDestroying || listenTogetherGuestLock.value) return
        val owner = service.player
        trackBoundaryPause.scheduleResume(owner, ::configuredTrackPauseMs) {
            service.player === owner && !service.playbackLifecycle.isDestroying && !listenTogetherGuestLock.value
        }
    }

    fun cancelMedley() {
        medleyJob?.cancel()
    }
}
