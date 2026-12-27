package app.n_zik.android.playback.services.crossfade

import android.os.SystemClock
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import timber.log.Timber

import app.n_zik.android.data.settings.isHandleAudioFocusEnabled
import app.n_zik.android.data.settings.playbackVolumeKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.playback.audio.hasActiveVolumeFade
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.diagnostics.PLAYBACK_DIAG_TAG

@UnstableApi
internal class PlaybackCrossfadeHandoff(
    private val service: PlayerServiceModern,
) {
    var isCrossfading = false
        private set
    private var crossfadeClockMs: () -> Long = SystemClock::elapsedRealtime
    private var crossfadeJob: Job? = null

    var fadingPlayer: ExoPlayer? = null
        private set

    private class CrossfadeHandoff(
        val incoming: ExoPlayer,
        val outgoing: ExoPlayer,
        val startVolume: Float,
    ) {
        var timeline: CrossfadeTimeline? = null
        var outgoingEnded = false
        var focusLostAtStartup = false
        // True once the MediaSession actually wraps the incoming player; false means the
        // session still wraps the outgoing one and cleanup must re-bind it before release.
        var sessionSwapped = false
        lateinit var syncListener: Player.Listener
        lateinit var endListener: Player.Listener
    }
    private var activeCrossfade: CrossfadeHandoff? = null

    var isInternalCrossfadeSeek = false
        private set

    private fun transferAudioFocus(outgoing: ExoPlayer, incoming: ExoPlayer): Boolean {
        if (!isHandleAudioFocusEnabled()) return true
        return try {
            outgoing.setAudioAttributes(outgoing.audioAttributes, false)
            incoming.setAudioAttributes(incoming.audioAttributes, true)
            true
        } catch (failure: RuntimeException) {
            Timber.tag("PlayerServiceModern").w(failure, "Crossfade focus transfer failed")
            runCatching { incoming.setAudioAttributes(incoming.audioAttributes, false) }
                .onFailure { Timber.tag("PlayerServiceModern").w(it, "Could not disable incoming focus") }
            runCatching { outgoing.setAudioAttributes(outgoing.audioAttributes, true) }
                .onFailure { Timber.tag("PlayerServiceModern").e(it, "Could not restore primary focus") }
            false
        }
    }

    fun commitPreparedCrossfade(armedDuration: Int) {
        if (isCrossfading) return
        // A transport fade owns the current facade and volume until its final callback.
        if (service.players.hasGuestGuard && service.players.guestGuardPlayer.hasActiveVolumeFade()) {
            return service.preparation.discardCrossfadePreparation()
        }
        if (service.boundaries.sleepTimer.isArmedForTrackEnd || !service.preparation.crossfadeEnabled || service.preparation.crossfadeDuration != armedDuration || (service.preparation.crossfadeGapless && service.player.isNextItemGapless())) {
            return service.preparation.discardCrossfadePreparation()
        }

        val nextPlayer = service.preparation.secondaryPlayer ?: return
        if (nextPlayer.playbackState != Player.STATE_READY || nextPlayer.playerError != null) {
            return service.preparation.discardCrossfadePreparation()
        }
        service.players.crossfadeAudioDiagnostics.markHandoff("START_ATTEMPT", service.player, nextPlayer)
        isCrossfading = true

        // Guard the entire swap so listener callbacks don't kill the crossfade
        isInternalCrossfadeSeek = true

        val startVolume = service.player.volume

        // Setup the swap
        val currentPlayer = service.player
        val handoff = CrossfadeHandoff(nextPlayer, currentPlayer, startVolume)
        activeCrossfade = handoff
        // Read current settings at handoff: they may have changed after preloading.
        val repeatMode = currentPlayer.repeatMode
        nextPlayer.repeatMode = repeatMode
        nextPlayer.shuffleModeEnabled = currentPlayer.shuffleModeEnabled
        // The preloaded player is paused. Enable focus handling before copying playWhenReady.
        if (!transferAudioFocus(currentPlayer, nextPlayer)) {
            activeCrossfade = null
            isInternalCrossfadeSeek = false
            isCrossfading = false
            return service.preparation.discardCrossfadePreparation()
        }
        currentPlayer.removeListener(service)
        currentPlayer.removeListener(service.recovery.playbackDiagnosticsListener)
        // The outgoing track must never advance into the already-playing incoming track.
        currentPlayer.pauseAtEndOfMediaItems = true
        currentPlayer.repeatMode = Player.REPEAT_MODE_OFF
        nextPlayer.playbackParameters = currentPlayer.playbackParameters
        nextPlayer.skipSilenceEnabled = currentPlayer.skipSilenceEnabled
        fadingPlayer = currentPlayer
        service.players.commitHandoff(nextPlayer, currentPlayer)
        service.preparation.clearCommittedPlayer()

        // Keep listeners tied to this pair; later handoffs must never inherit them.
        handoff.endListener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (activeCrossfade === handoff && events.contains(Player.EVENT_AUDIO_SESSION_ID)) {
                    service.audioEffects.syncAudioEffectSession(nextPlayer, "outgoing-session-event")
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                    handoff.outgoingEnded = true
                }
            }
        }
        currentPlayer.addListener(handoff.endListener)
        handoff.syncListener = object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                // A denied focus request can leave isPlaying false without a change event.
                if (activeCrossfade === handoff && !playWhenReady &&
                    reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS
                ) {
                    // A synchronous refusal must still publish the already committed track.
                    if (isInternalCrossfadeSeek) handoff.focusLostAtStartup = true
                    else cancelCrossfadeAndReset()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (activeCrossfade === handoff) {
                    // The fade clock only elapses while the incoming track actually plays audio;
                    // a buffering or paused incoming track freezes the fade instead of burning it.
                    handoff.timeline?.setPlaying(isPlaying, crossfadeClockMs())
                }
                if (activeCrossfade !== handoff) return
                if (isPlaying && !handoff.outgoingEnded && currentPlayer.playbackState != Player.STATE_ENDED) {
                    currentPlayer.play()
                } else {
                    currentPlayer.pause()
                }
            }
        }
        nextPlayer.addListener(handoff.syncListener)

        // Register listeners to the new primary service.player
        service.preparation.detachPreparationListener(nextPlayer)
        nextPlayer.addListener(service)
        // Issue #881 (gh-881): diagnostics follow the PRIMARY service.player across the swap
        nextPlayer.addListener(service.recovery.playbackDiagnosticsListener)

        // Update MediaSession to show the new song in the UI: the guarded facade is rebuilt and
        // re-attached to the new service.player (AD-5: the guest lock must survive crossfade swaps).
        // A failed swap would leave the session wrapping the outgoing player that
        // cleanupCrossfade() releases, orphaning the notification, so one retry is forced and
        // the outcome is tracked on the handoff for the orphan-proof cleanup.
        if (service.retiredPlayer.rebindMediaSessionPlayer(service.player)) {
            handoff.sessionSwapped = true
        } else {
            Timber.tag("PlayerServiceModern").e("Failed to swap player in MediaSession, retrying")
            handoff.sessionSwapped = service.retiredPlayer.rebindMediaSessionPlayer(service.player)
        }

        // Issue #881 (gh-881): instance identity across the crossfade swap (spec S6) - a mismatch
        // between the facade/UI trigger and the raw service.player would prove the UI kept driving an
        // old instance (the "UI attached to the old player" hypothesis).
        Timber.tag(PLAYBACK_DIAG_TAG).i(
            "CROSSFADE_SWAP oldPlayerIdentity=%s newPlayerIdentity=%s facadeIdentity=%s trigger=%d",
            System.identityHashCode(currentPlayer),
            System.identityHashCode(nextPlayer),
            System.identityHashCode(service.players.guestGuardPlayer),
            service.playerUpdateTrigger.value,
        )

        nextPlayer.volume = 0f
        nextPlayer.playWhenReady = currentPlayer.playWhenReady
        service.audioEffects.bindAudioEffectPlayer(nextPlayer)
        // Include transition publication and dispatcher lateness in the fade's elapsed time.
        // Metrolist model: the fade duration is corrected by the playback speed.
        val fadeSpeed = nextPlayer.playbackParameters.speed.coerceAtLeast(0.1f)
        val durationMs = (armedDuration.toLong() / fadeSpeed).toLong().coerceAtLeast(0L)
        val timeline = CrossfadeTimeline(crossfadeClockMs(), nextPlayer.isPlaying)
        handoff.timeline = timeline
        if (activeCrossfade !== handoff) {
            isInternalCrossfadeSeek = false
            return
        }
        service.players.crossfadeAudioDiagnostics.markHandoff("FADE_BEGIN", currentPlayer, nextPlayer)
        // Preparation happened before the primary listener was attached. Publish the same
        // transition as normal playback, including repeat-one's radio suppression.
        try {
            val reason = if (repeatMode == Player.REPEAT_MODE_ONE) {
                Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
            } else {
                Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
            }
            service.onMediaItemTransition(nextPlayer.currentMediaItem, reason)
        } catch (e: Exception) {
            service.players.crossfadeAudioDiagnostics.markHandoff("TRANSITION_ERROR", currentPlayer, nextPlayer)
            Timber.tag("PlayerServiceModern").e(e, "Failed to publish crossfade transition")
            if (activeCrossfade === handoff) {
                try {
                    if (service.player === nextPlayer) nextPlayer.volume = startVolume
                } finally {
                    cleanupCrossfade()
                }
            }
            return
        } finally {
            isInternalCrossfadeSeek = false
        }

        if (activeCrossfade !== handoff) return
        if (handoff.focusLostAtStartup) return cancelCrossfadeAndReset()

        crossfadeJob = launchCrossfadeGain(
            scope = service.coroutineScope,
            nextPlayer = nextPlayer,
            currentPlayer = currentPlayer,
            startVolume = startVolume,
            durationMs = durationMs,
            timeline = timeline,
            crossfadeClockMs = crossfadeClockMs,
            crossfadeAudioDiagnostics = service.players.crossfadeAudioDiagnostics,
            ownsPair = { activeCrossfade === handoff },
            activePlayer = { service.player },
            cleanup = {
                cleanupCrossfade()
                crossfadeJob = null
            },
            onCompleted = {
                if (!service.playbackLifecycle.isDestroying) service.preparation.scheduleCrossfade()
            },
        )
    }

    fun cancelCrossfadeAndReset() {
        crossfadeJob?.cancel()
        crossfadeJob = null
        service.preparation.cancelSchedule()
        if (isCrossfading) service.player.volume = service.preferences.getFloat(playbackVolumeKey, 1f)
        cleanupCrossfade()
    }

    /** Closes the outgoing player's effect session so external effect apps drop the dead session. */
    private fun closeCrossfadeEffectSession(handoff: CrossfadeHandoff) {
        runCatching {
            val sessionId = handoff.outgoing.audioSessionId
            if (sessionId > 0 && sessionId != handoff.incoming.audioSessionId) {
                service.audioEffects.sendAudioEffectIntent(false, sessionId)
            }
        }.onFailure {
            Timber.tag("AudioEffectSession").w(it, "Failed to close outgoing crossfade effect session")
        }
    }

    private fun cleanupCrossfade() {
        val handoff = activeCrossfade
        activeCrossfade = null
        if (handoff != null) {
            service.players.crossfadeAudioDiagnostics.markHandoff("PAIR_CLEANUP", handoff.outgoing, handoff.incoming)
            handoff.incoming.removeListener(handoff.syncListener)
            handoff.outgoing.removeListener(handoff.endListener)
            if (!handoff.sessionSwapped && !service.retiredPlayer.rebindMediaSessionPlayer(service.player)) {
                // Failed rebinds keep the session on the first retired player. Later outgoing
                // players were never session-bound and do not need another retained slot.
                service.retiredPlayer.retain(handoff.outgoing)
                Timber.tag("PlayerServiceModern").e("Retaining outgoing player after MediaSession rebind failure")
                service.retiredPlayer.scheduleSessionRebindRecovery()
            }
            closeCrossfadeEffectSession(handoff)
            service.players.detachPlaybackObservers(handoff.outgoing)
            if (service.retiredPlayer.pendingSessionPlayerRelease === handoff.outgoing) {
                runCatching {
                    handoff.outgoing.volume = 0f
                    handoff.outgoing.pause()
                }.onFailure {
                    Timber.tag("PlayerServiceModern").e(it, "Failed to silence retired session service.player")
                }
            } else {
                handoff.outgoing.stop()
                handoff.outgoing.release()
            }
        }
        fadingPlayer = null
        service.activePlaybackSources.finishFade()
        service.preparation.releaseUnconsumedPlayer()
        isCrossfading = false
    }
}
