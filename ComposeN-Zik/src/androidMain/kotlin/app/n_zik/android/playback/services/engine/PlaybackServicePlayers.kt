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
        service.routes.reconcileOutput(player)
        crossfadeAudioDiagnostics.attach(player)
        service.audioEffects.bindAudioEffectPlayer(player)
    }

    fun initializeGuard() {
        guestGuardPlayer = createGuestGuardPlayer(player)
    }
    val crossfadeAudioDiagnostics = CrossfadeAudioDiagnosticsRegistry { target ->
        service.routes.diagnosticState(target)
    }
    private val playbackSourceSessions = IdentityHashMap<ExoPlayer, PlaybackSourceSession>()
    internal val activePlaybackSources = ActivePlaybackSourceSessions()
    val playerUpdateTrigger = MutableStateFlow(0)

    var guestGuardPlayerTarget: Player? = null

    // Detach pending seeks before the wrapper's target becomes the fading player.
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

    /** Keeps guest checks outside the seek coalescer across player swaps. */
    fun createGuestGuardPlayer(targetPlayer: Player): ListenTogetherGuestGuardPlayer {
        val coalescer = SeekCoalescingPlayer(targetPlayer)
        currentSeekCoalescer = coalescer
        val guard = ListenTogetherGuestGuardPlayer(coalescer, service.applicationContext)
        // A guest pause must survive subsequent host skips.
        guard.onGuestPlayPause = { playWhenReady ->
            ListenTogetherManager.getInstance()?.guestPlayPause(playWhenReady)
        }
        guestGuardPlayerTarget = targetPlayer
        return guard
    }

    fun commitHandoff(incoming: ExoPlayer, outgoing: ExoPlayer) {
        service.routes.reconcileOutput(incoming)
        player = incoming
        activePlaybackSources.commit(playbackSourceSessions[incoming], playbackSourceSessions[outgoing])
        playerUpdateTrigger.value++
    }
}
