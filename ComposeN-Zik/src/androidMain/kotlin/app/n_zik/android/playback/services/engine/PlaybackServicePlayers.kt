package app.n_zik.android.playback.services.engine

import java.util.IdentityHashMap

import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.PlaybackStatsListener
import kotlinx.coroutines.flow.MutableStateFlow

import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.streaming.ActivePlaybackSourceSessions
import app.n_zik.android.playback.services.streaming.PlaybackSourceSession
import app.n_zik.android.playback.services.transport.SeekCoalescingPlayer
import app.n_zik.android.data.settings.isHandleAudioFocusEnabled
import app.n_zik.android.feature.listentogether.session.guest.ListenTogetherGuestGuardPlayer
import app.n_zik.android.feature.listentogether.session.ListenTogetherManager
import app.n_zik.android.playback.services.diagnostics.CrossfadeAudioDiagnosticsRegistry
import app.n_zik.android.playback.services.diagnostics.DiagExoPlayer

@UnstableApi
internal class PlaybackServicePlayers(
    private val service: PlayerServiceModern,
) {
    lateinit var player: ExoPlayer
    val currentPlayer: ExoPlayer?
        get() = if (::player.isInitialized) player else null

    lateinit var guestGuardPlayer: ListenTogetherGuestGuardPlayer
    val hasGuestGuard: Boolean
        get() = ::guestGuardPlayer.isInitialized

    fun initializePlayer() {
        // Metrolist model: each player keeps its own ExoPlayer-allocated audio session;
        // effects follow the active player via explicit session open/close broadcasts.
        val sourceSession = PlaybackSourceSession()
        player = DiagExoPlayer(
            createPlaybackEngineBuilder(
                context = service,
                mediaSourceFactory = service.recovery.createMediaSourceFactory(sourceSession),
                renderersFactory = PlaybackRenderersFactory(service),
                handleAudioFocus = isHandleAudioFocusEnabled(),
            )
                .setAnalyticsCollector(sourceSession)
                .setSeekBackIncrementMs(5000)
                .setSeekForwardIncrementMs(5000)
                .build()
                .apply {
                    addListener(service)
                    addAnalyticsListener(PlaybackStatsListener(false, service))
                },
            onTransportRequested = service.recovery::cancelPendingPlaybackFor,
            onPlaybackInterrupted = service.recovery::cancelDelayedPlaybackRetryFor,
        )
        playbackSourceSessions[player] = sourceSession
        activePlaybackSources.commit(sourceSession)
        crossfadeAudioDiagnostics.attach(player)
        service.audioEffects.bindAudioEffectPlayer(player)
    }

    fun initializeGuard() {
        guestGuardPlayer = createGuestGuardPlayer(player)
    }
    val crossfadeAudioDiagnostics = CrossfadeAudioDiagnosticsRegistry()
    private val playbackSourceSessions = IdentityHashMap<ExoPlayer, PlaybackSourceSession>()
    internal val activePlaybackSources = ActivePlaybackSourceSessions()
    val playerUpdateTrigger = MutableStateFlow(0)

    var guestGuardPlayerTarget: Player? = null

    /**
     * Issue #881 (gh-881), Phase 3 Fix B (review patch): the seek coalescer backing the current
     * [guestGuardPlayer]. Held by the service (not the guard) so it can be detached when the
     * facade is rebuilt on a crossfade swap - without the reference the orphaned wrapper's
     * settle job could fire against the fading player (released later by `cleanupCrossfade()`,
     * which bypasses the wrapper chain entirely).
     */
    var currentSeekCoalescer: SeekCoalescingPlayer? = null

    fun detachPlaybackObservers(target: ExoPlayer) {
        playbackSourceSessions.remove(target)
        crossfadeAudioDiagnostics.detach(target)
    }

    fun createCrossfadeExoPlayer(): ExoPlayer {
        val sourceSession = PlaybackSourceSession()
        // Issue #881 (gh-881): the secondary (crossfade) player is wrapped in the diagnostics
        // facade too - a seek landing on it must be visible in the same SEEK_CALL journal (spec S1).
        return DiagExoPlayer(
            createPlaybackEngineBuilder(
                context = service,
                mediaSourceFactory = service.recovery.createMediaSourceFactory(sourceSession),
                renderersFactory = PlaybackRenderersFactory(service),
                handleAudioFocus = false,
            )
                .setAnalyticsCollector(sourceSession)
                .build(),
            onTransportRequested = service.recovery::cancelPendingPlaybackFor,
            onPlaybackInterrupted = service.recovery::cancelDelayedPlaybackRetryFor,
        ).also {
            playbackSourceSessions[it] = sourceSession
            crossfadeAudioDiagnostics.attach(it)
        }
    }

    /** Builds the guarded delegation facade for [targetPlayer]: the legacy "all commands" forwarding behavior (pre-Android-13 compatibility) plus the Listen Together guest-lock policy (spec-listen-together-guest-lock-hardening, spine AD-1/AD-2/AD-6). */
    fun createGuestGuardPlayer(targetPlayer: Player): ListenTogetherGuestGuardPlayer {
        // Issue #881 (Phase 3, Fix B): coalesce rapid absolute seeks while the player is still
        // recovering from the previous one - one full data-source re-open + buffer refill per
        // seek kept the progress bar frozen in a user↔player feedback loop (field logs
        // 2026-10-03). The guard stays outermost so the guest lock vetoes seeks before they
        // reach the coalescer; the coalescer wraps the diagnostics facade so SEEK_CALL still
        // sees every seek that actually lands on the player.
        // Review patch: keep the coalescer reachable so the crossfade swap can detach the
        // OLD wrapper before this facade is rebuilt over a new player.
        val coalescer = SeekCoalescingPlayer(targetPlayer)
        currentSeekCoalescer = coalescer
        val guard = ListenTogetherGuestGuardPlayer(coalescer, service.applicationContext)
        // Guest play/pause intent (only the guest's own taps reach the guarded facade): play
        // resyncs the guest to the host's position, pause is kept across host skips
        // (spec-listen-together-guest-lock-hardening).
        guard.onGuestPlayPause = { playWhenReady ->
            ListenTogetherManager.getInstance()?.guestPlayPause(playWhenReady)
        }
        guestGuardPlayerTarget = targetPlayer
        return guard
    }

    fun commitHandoff(incoming: ExoPlayer, outgoing: ExoPlayer) {
        player = incoming
        activePlaybackSources.commit(playbackSourceSessions[incoming], playbackSourceSessions[outgoing])
        playerUpdateTrigger.value++
    }
}
