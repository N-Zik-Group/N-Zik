package app.n_zik.android.playback.services.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.annotation.MainThread
import androidx.car.app.connection.CarConnection
import androidx.core.content.ContextCompat
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.integration.audiovolume.AudioVolumeObserver
import app.n_zik.android.data.settings.isPauseOnHeadphoneDisconnectEnabled
import app.n_zik.android.playback.services.diagnostics.PLAYBACK_DIAG_TAG
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.isPauseOnVolumeZeroEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.resumePlaybackWhenDeviceConnectedKey

@UnstableApi
internal class PlaybackServiceRoutes(
    private val service: PlayerServiceModern,
) {
    private lateinit var audioVolumeObserver: AudioVolumeObserver

    var audioManager: AudioManager? = null
        private set
    private val playbackDeviceResume = PlaybackDeviceResume()

    private var carConnection: LiveData<Int>? = null
    private var carConnectionObserver: Observer<Int>? = null
    private var projecting = false
    private var generation = 0L
    private var boundPlayer: ExoPlayer? = null
    private var progressSample: Job? = null
    private var manualOutputSwitch: AudioOutputSwitch? = null
    private var focusLost = false
    private var retryBinding = false

    private fun manager(): AudioManager? =
        audioManager ?: (service.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.also { audioManager = it }

    private inline fun routeRequest(request: () -> Boolean): Boolean = try {
        request()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: RuntimeException) {
        Timber.tag(PLAYBACK_DIAG_TAG).w("Audio route request failed: %s", failure.javaClass.simpleName)
        false
    }

    @MainThread
    fun selectOutput(id: Int?, manualSwitch: AudioOutputSwitch): Boolean {
        if (service.playbackLifecycle.isDestroying) return false
        val player = service.players.currentPlayer ?: return false
        if (service.preferredDeviceId == id) return reconcileOutput(player)
        return routeRequest {
            val device = id?.let { output(it) ?: return@routeRequest false }
            val previousId = service.preferredDeviceId
            manualOutputSwitch = manualSwitch
            manualSwitch.apply {
                player.setPreferredAudioDevice(null)
                forgetOutput()
                if (device == null || bindOutput(player, device)) return@apply true

                // Keep the existing pause deadline only if we recovered its original route.
                val restored = routeRequest {
                    previousId?.let { output(it) }?.let { bindOutput(player, it) } == true
                }
                if (!restored) manualSwitch.cancelPendingResume()
                false
            }
        }
    }

    @MainThread
    fun reconcileOutput(player: ExoPlayer, reconnect: Boolean = false): Boolean {
        val id = service.preferredDeviceId ?: return true
        if (reconnect) retryBinding = true
        return routeRequest {
            val outputs = manager()?.getDevices(AudioManager.GET_DEVICES_OUTPUTS) ?: return@routeRequest false
            val device = outputs.firstOrNull { it.id == id }
            if (device == null) {
                if (boundPlayer === service.players.currentPlayer) boundPlayer?.setPreferredAudioDevice(null)
                cancelPendingResume()
                forgetOutput()
                return@routeRequest false
            }
            if (retryBinding || boundPlayer !== player) {
                return@routeRequest bindOutput(player, device)
            }
            true
        }
    }

    private fun output(id: Int): AudioDeviceInfo? =
        manager()?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.firstOrNull { it.id == id }

    private fun bindOutput(player: ExoPlayer, device: AudioDeviceInfo): Boolean = routeRequest {
        player.setPreferredAudioDevice(device)
        boundPlayer = player
        service.preferredDeviceId = device.id
        retryBinding = false
        true
    }

    private fun forgetOutput() {
        boundPlayer = null
        service.preferredDeviceId = null
        retryBinding = false
    }

    @MainThread
    fun handoffOutput(incoming: ExoPlayer) {
        cancelPendingResume()
        if (reconcileOutput(incoming)) return
        if (service.preferredDeviceId != null && reconcileOutput(incoming)) return

        // The incoming player starts on Android's default route.
        routeRequest {
            incoming.setPreferredAudioDevice(null)
            true
        }
        forgetOutput()
        Toaster.w(R.string.audio_output_device_unavailable)
    }

    fun cancelPendingResume() {
        pausedByZeroVolume = false
        manualOutputSwitch?.cancelPendingResume()
    }

    fun onAudioFocusLost() {
        focusLost = true
        cancelPendingResume()
    }

    private fun onCarConnection(type: Int) {
        val connected = type == CarConnection.CONNECTION_TYPE_PROJECTION
        if (connected == projecting || service.playbackLifecycle.isDestroying) return
        projecting = connected
        generation++
        val player = service.players.currentPlayer ?: return
        reconcileOutput(player, reconnect = connected)
        if (!connected && type == CarConnection.CONNECTION_TYPE_NOT_CONNECTED &&
            isPauseOnHeadphoneDisconnectEnabled()
        ) {
            cancelPendingResume()
            if (service.players.hasGuestGuard && service.players.guestGuardPlayer.playWhenReady) {
                service.players.guestGuardPlayer.pause()
            }
        }
        markRoute(if (connected) "PROJECTION_CONNECTED" else "PROJECTION_DISCONNECTED")
    }

    fun onPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) focusLost = false
        if (!projecting) return
        if (isPlaying) markRoute("PROJECTION_PLAYING") else progressSample?.cancel()
    }

    fun markRoute(event: String) {
        progressSample?.cancel()
        val player = service.players.currentPlayer ?: return
        val diagnostics = service.players.crossfadeAudioDiagnostics
        diagnostics.mark(player, event)
        if (!projecting || service.playbackLifecycle.isDestroying || !player.isPlaying) return
        val expected = generation
        progressSample = service.coroutineScope.launch(NzikDispatchers.UI) {
            delay(5_000)
            if (generation == expected && service.players.currentPlayer === player &&
                !service.playbackLifecycle.isDestroying && player.isPlaying
            ) diagnostics.mark(player, "PROJECTION_PROGRESS")
        }
    }

    fun diagnosticState(target: ExoPlayer): String {
        val active = service.players.currentPlayer
        val observed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && active === target &&
            projecting && target.isPlaying
        ) {
            try {
                // Android exposes system configurations without a public session association.
                manager()?.activePlaybackConfigurations?.singleOrNull()?.audioDeviceInfo?.type
            } catch (failure: RuntimeException) {
                Timber.tag(PLAYBACK_DIAG_TAG).w("Route observation failed: %s", failure.javaClass.simpleName)
                null
            }
        } else null
        return "generation=$generation projecting=$projecting active=${active === target} " +
            "activeSession=${active?.audioSessionId ?: "unknown"} preferred=${service.preferredDeviceId ?: "system"} " +
            "observedSystemType=${observed ?: "unknown"} audible=unknown"
    }

    private val audioBecomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY && isPauseOnHeadphoneDisconnectEnabled()) {
                Timber.tag("PlayerServiceModern").d("Audio becoming noisy: pausing playback per user setting")
                cancelPendingResume()
                // Preserve the guest pause across the host's next heartbeat.
                service.players.guestGuardPlayer.pause()
            }
        }
    }

    // Correlate playback stalls with screen state changes (#881).
    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_ON -> Timber.tag(PLAYBACK_DIAG_TAG).i("SCREEN_ON")
                Intent.ACTION_SCREEN_OFF -> Timber.tag(PLAYBACK_DIAG_TAG).i("SCREEN_OFF")
            }
        }
    }

    private var pausedByZeroVolume = false
    fun onAudioVolumeChanged(currentVolume: Int) {
        if (!service.preferences.getBoolean(isPauseOnVolumeZeroEnabledKey, false)) {
            pausedByZeroVolume = false
            return
        }
        if (currentVolume < 1) {
            if (!pausedByZeroVolume && service.player.isPlaying) {
                service.binder.gracefulPause()
                pausedByZeroVolume = true
            }
        } else if (pausedByZeroVolume) {
            pausedByZeroVolume = false
            if (routeAllowsResume()) service.binder.gracefulPlay()
        }
    }

    private fun routeAllowsResume(): Boolean =
        !focusLost && !service.playbackLifecycle.isDestroying && !listenTogetherGuestLock.value &&
            service.player.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE

    fun maybeResumePlaybackWhenDeviceConnected() {
        if (!service.preferences.getBoolean(resumePlaybackWhenDeviceConnectedKey, false)) {
            playbackDeviceResume.unregister()
            return
        }
        playbackDeviceResume.register(
            audioManager = ::manager,
            canResume = { routeAllowsResume() && !service.player.playWhenReady },
            resume = { service.players.guestGuardPlayer.play() },
        )
    }

    fun registerAudioVolume() {
        audioVolumeObserver = AudioVolumeObserver(service)
        audioVolumeObserver.register(AudioManager.STREAM_MUSIC, service)
    }

    fun registerNoisyReceiver() {
        val noisyFilter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        ContextCompat.registerReceiver(
            service,
            audioBecomingNoisyReceiver,
            noisyFilter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    fun observeCarConnection(source: LiveData<Int>? = null) {
        if (carConnection != null) return
        runCatching {
            val connection = source ?: CarConnection(service.applicationContext).type
            lateinit var observer: Observer<Int>
            observer = Observer<Int> { type ->
                if (carConnectionObserver === observer) onCarConnection(type)
            }
            carConnection = connection
            carConnectionObserver = observer
            connection.observeForever(observer)
        }.onFailure {
            removeCarConnectionObserver()
            Timber.tag("PlayerServiceModern").w(it, "Failed to observe Android Auto connection")
        }
    }

    fun registerScreenStateReceiver() {
        ContextCompat.registerReceiver(
            service,
            screenStateReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    fun removeCarConnectionObserver() {
        carConnectionObserver?.let { carConnection?.removeObserver(it) }
        carConnection = null
        carConnectionObserver = null
        progressSample?.cancel()
        projecting = false
    }

    fun unregisterDeviceResume() = playbackDeviceResume.unregister()

    fun unregisterAudioVolume() = audioVolumeObserver.unregister()

    fun unregisterReceivers() {
        try {
            service.unregisterReceiver(audioBecomingNoisyReceiver)
        } catch (e: Exception) {
            Timber.tag("PlayerServiceModern").e("onDestroy unregisterReceiver audioBecomingNoisyReceiver " + e.stackTraceToString())
        }
        try {
            service.unregisterReceiver(screenStateReceiver)
        } catch (e: Exception) {
            Timber.tag("PlayerServiceModern").e("onDestroy unregisterReceiver screenStateReceiver " + e.stackTraceToString())
        }
    }
}
