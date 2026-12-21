package app.n_zik.android.playback.services.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import androidx.car.app.connection.CarConnection
import androidx.core.content.ContextCompat
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import androidx.media3.common.util.UnstableApi
import timber.log.Timber

import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.integration.audiovolume.AudioVolumeObserver
import app.n_zik.android.data.settings.isPauseOnHeadphoneDisconnectEnabled
import app.n_zik.android.playback.services.diagnostics.PLAYBACK_DIAG_TAG
import app.n_zik.android.app.intents.entry.intent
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
    private var wasProjectingToCar = false
    private val carConnectionObserver = Observer<Int> { type ->
        val disconnected = wasProjectingToCar && type == CarConnection.CONNECTION_TYPE_NOT_CONNECTED
        wasProjectingToCar = type == CarConnection.CONNECTION_TYPE_PROJECTION
        if (disconnected && service.players.guestGuardPlayer.playWhenReady && isPauseOnHeadphoneDisconnectEnabled()) {
            Timber.tag("PlayerServiceModern").d("Android Auto disconnected: pausing playback per user setting")
            service.players.guestGuardPlayer.pause()
        }
    }

    private val audioBecomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY && isPauseOnHeadphoneDisconnectEnabled()) {
                Timber.tag("PlayerServiceModern").d("Audio becoming noisy: pausing playback per user setting")
                // Guarded facade: for a locked Listen Together guest the pause intent is
                // registered, so the local pause survives the host's next PLAY heartbeat
                // (spec-listen-together-guest-lock-hardening). Hosts / out-of-room: passthrough.
                service.players.guestGuardPlayer.pause()
            }
        }
    }

    /** Issue #881 (gh-881): screen on/off markers - correlate the stall with the off→on cycle reported by the reporter (spec S5). */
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
        if (service.preferences.getBoolean(isPauseOnVolumeZeroEnabledKey, false)) {
            if (service.player.isPlaying && currentVolume < 1) {
                service.binder.gracefulPause()
                pausedByZeroVolume = true
            } else if (pausedByZeroVolume && currentVolume >= 1) {
                service.binder.gracefulPlay()
                pausedByZeroVolume = false
            }
        }
    }

    fun maybeResumePlaybackWhenDeviceConnected() {
        if (!service.preferences.getBoolean(resumePlaybackWhenDeviceConnectedKey, false)) {
            playbackDeviceResume.unregister()
            return
        }
        playbackDeviceResume.register(
            audioManager = {
                audioManager ?: (service.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.also { audioManager = it }
            },
            canResume = { !service.playbackLifecycle.isDestroying && !service.player.isPlaying },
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

    fun observeCarConnection() {
        runCatching {
            carConnection = CarConnection(service.applicationContext).type
            carConnection?.observeForever(carConnectionObserver)
        }.onFailure {
            Timber.tag("PlayerServiceModern").w(it, "Failed to observe Android Auto connection")
        }
    }

    fun registerScreenStateReceiver() {
        // Issue #881 (gh-881): screen on/off markers for stall correlation (spec S5)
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
        carConnection?.removeObserver(carConnectionObserver)
        carConnection = null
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
