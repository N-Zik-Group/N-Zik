package app.n_zik.android.playback.services

import android.content.Context
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.media.audiofx.BassBoost
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import androidx.media3.common.AuxEffectInfo
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.cancellable
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.enums.PresetsReverb
import app.n_zik.android.utils.DEFAULT_LOUDNESS_BASE_GAIN
import app.n_zik.android.utils.audioReverbPresetKey
import app.n_zik.android.utils.bassBoostStrengthUnits
import app.n_zik.android.utils.bassboostEnabledKey
import app.n_zik.android.utils.bassboostLevelKey
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.getEnum
import app.n_zik.android.utils.loudnessBaseGainKey
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.volumeBoostLevelKey
import app.n_zik.android.utils.volumeNormalizationKey

@UnstableApi
internal class PlaybackAudioEffects(
    private val context: Context,
    private val coroutineScope: CoroutineScope,
    private val currentPlayer: () -> ExoPlayer?,
) {
    private val player: ExoPlayer
        get() = currentPlayer() ?: throw UninitializedPropertyAccessException("lateinit property player has not been initialized")
    private val preferences get() = context.preferences

    private var internalEffectsSessionId = C.AUDIO_SESSION_ID_UNSET
    private var bassBoostReady = false
    private var reverbReady = false
    private var normalizationReady = false
    private var audioEffectPlayer: ExoPlayer? = null
    private var audioEffectListener: Player.Listener? = null
    private val audioEffectSession = AudioEffectSessionController(::sendAudioEffectIntent)

    private var volumeNormalizationJob: Job? = null
    private var bassBoost: BassBoost? = null
    private var reverbPreset: PresetReverb? = null
    var loudnessEnhancer: LoudnessEnhancer? = null

    fun maybeBassBoost() {
        bassBoostReady = false
        if (player.audioSessionId <= 0) return
        if (!preferences.getBoolean(bassboostEnabledKey, false)) {
            runCatching {
                bassBoost?.enabled = false
                bassBoost?.release()
            }
            bassBoost = null
            bassBoostReady = true
            maybeNormalizeVolume()
            return
        }

        runCatching {
            if (bassBoost == null) bassBoost = BassBoost(0, player.audioSessionId)
            val bassboostLevel =
                bassBoostStrengthUnits(preferences.getFloat(bassboostLevelKey, 0f))
            Timber.tag("PlayerServiceModern").d("maybeBassBoost bassboostLevel $bassboostLevel")
            bassBoost?.enabled = false
            bassBoost?.setStrength(bassboostLevel)
            bassBoost?.enabled = true
            bassBoostReady = true
        }.onFailure {
            Toaster.e(R.string.audio_bass_boost_unavailable_message)
        }
    }

    fun maybeReverb() {
        reverbReady = false
        if (player.audioSessionId <= 0) return
        val presetType = preferences.getEnum(audioReverbPresetKey, PresetsReverb.NONE)

        if (presetType == PresetsReverb.NONE) {
            runCatching {
                reverbPreset?.enabled = false
                player.clearAuxEffectInfo()
                reverbPreset?.release()
            }
            reverbPreset = null
            reverbReady = true
            return
        }

        runCatching {
            if (reverbPreset == null) reverbPreset = PresetReverb(1, player.audioSessionId)

            reverbPreset?.enabled = false
            reverbPreset?.preset = presetType.preset
            reverbPreset?.enabled = true
            reverbPreset?.id?.let { player.setAuxEffectInfo(AuxEffectInfo(it, 1f)) }
            reverbReady = true
        }.onFailure {
            Timber.tag("AudioEffectSession").w(it, "Failed to initialize reverb")
        }
    }

    fun maybeNormalizeVolume() {
        normalizationReady = false
        if (player.audioSessionId <= 0) return
        if (!preferences.getBoolean(volumeNormalizationKey, false)) {
            loudnessEnhancer?.enabled = false
            loudnessEnhancer?.release()
            loudnessEnhancer = null
            volumeNormalizationJob?.cancel()
            normalizationReady = true
            return
        }

        runCatching {
            if (loudnessEnhancer == null) {
                loudnessEnhancer = LoudnessEnhancer(player.audioSessionId)
            }
        }.onFailure {
            Timber.tag("PlayerServiceModern").e("maybeNormalizeVolume load loudnessEnhancer ${it.stackTraceToString()}")
            return
        }

        normalizationReady = true
        val baseGain = preferences.getFloat(loudnessBaseGainKey, DEFAULT_LOUDNESS_BASE_GAIN)
        val volumeBoostLevel = preferences.getFloat(volumeBoostLevelKey, 0f)
        player.currentMediaItem?.mediaId?.let { songId ->
            volumeNormalizationJob?.cancel()
            volumeNormalizationJob = coroutineScope.launch(NzikDispatchers.UI) {
                fun Float?.toMb() = ((this ?: 0f) * 100).toInt()

                Database.formatTable
                    .findBySongId(songId)
                    .cancellable()
                    .collectLatest { format ->
                        val loudnessMb = format?.loudnessDb.toMb().let {
                            if (it !in -2000..2000) {
                                Toaster.w(R.string.audio_extreme_loudness_warning)

                                0
                            } else
                                it
                        }

                        try {
                            loudnessEnhancer?.setTargetGain(baseGain.toMb() + volumeBoostLevel.toMb() - loudnessMb)
                            loudnessEnhancer?.enabled = true
                            normalizationReady = true
                        } catch (e: Exception) {
                            normalizationReady = false
                            Timber.tag("PlayerServiceModern").e("maybeNormalizeVolume apply targetGain ${e.stackTraceToString()}")
                        }
                    }
            }
        }
    }

    fun bindAudioEffectPlayer(target: ExoPlayer) {
        audioEffectListener?.let { listener -> audioEffectPlayer?.removeListener(listener) }
        audioEffectPlayer = target
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (events.containsAny(
                        Player.EVENT_AUDIO_SESSION_ID,
                        Player.EVENT_PLAYBACK_STATE_CHANGED,
                        Player.EVENT_PLAY_WHEN_READY_CHANGED,
                    )
                ) {
                    syncAudioEffectSession(target, "player-event")
                }
            }
        }
        audioEffectListener = listener
        target.addListener(listener)
        syncAudioEffectSession(target, "bind")
        // Auxiliary reverb attachment belongs to the bound player's own AudioTrack.
        runCatching {
            reverbPreset?.id?.let { target.setAuxEffectInfo(AuxEffectInfo(it, 1f)) }
        }.onFailure {
            reverbReady = false
            Timber.tag("AudioEffectSession").w(it, "Failed to attach reverb to the bound player")
        }
    }

    fun syncAudioEffectSession(target: ExoPlayer, reason: String) {
        // Media3 reports its raw player, so ownership must use the captured diagnostic wrapper.
        if (audioEffectPlayer !== target || currentPlayer() !== target) return
        val sessionId = target.audioSessionId
        val shouldOpen = target.playWhenReady &&
            (target.playbackState == Player.STATE_BUFFERING || target.playbackState == Player.STATE_READY)
        Timber.tag("AudioEffectSession").i(
            "SYNC player=%d session=%d playing=%s reason=%s",
            System.identityHashCode(target), sessionId, shouldOpen, reason,
        )
        runCatching { audioEffectSession.sync(sessionId, shouldOpen) }.onFailure {
            Timber.tag("AudioEffectSession").w(it, "Failed to reconcile audio effects session")
        }
        runCatching { refreshInternalAudioEffects(sessionId) }.onFailure {
            Timber.tag("AudioEffectSession").w(it, "Failed to rebind internal audio effects")
        }
    }

    fun closeAudioEffectSession() {
        val target = audioEffectPlayer
        val listener = audioEffectListener
        audioEffectPlayer = null
        audioEffectListener = null
        if (listener != null) target?.removeListener(listener)
        runCatching { audioEffectSession.close() }.onFailure {
            Timber.tag("AudioEffectSession").w(it, "Failed to close audio effects session")
        }
        releaseInternalAudioEffects()
    }

    private fun refreshInternalAudioEffects(sessionId: Int) {
        if (internalEffectsSessionId != sessionId) {
            releaseInternalAudioEffects()
            internalEffectsSessionId = sessionId
        }
        if (sessionId <= 0) return
        // Successful effects stay bound; failed initialization remains eligible on later events.
        if (!bassBoostReady) maybeBassBoost()
        if (!reverbReady) maybeReverb()
        if (!normalizationReady) maybeNormalizeVolume()
    }

    private fun releaseInternalAudioEffects() {
        volumeNormalizationJob?.cancel()
        volumeNormalizationJob = null
        if (reverbPreset != null) {
            runCatching { currentPlayer()?.clearAuxEffectInfo() }.onFailure {
                Timber.tag("AudioEffectSession").w(it, "Failed to detach released reverb")
            }
        }
        listOf(bassBoost, reverbPreset, loudnessEnhancer).forEach { effect ->
            runCatching { effect?.release() }.onFailure {
                Timber.tag("AudioEffectSession").w(it, "Failed to release internal audio effect")
            }
        }
        bassBoost = null
        reverbPreset = null
        loudnessEnhancer = null
        internalEffectsSessionId = C.AUDIO_SESSION_ID_UNSET
        bassBoostReady = false
        reverbReady = false
        normalizationReady = false
    }

    fun sendAudioEffectIntent(opened: Boolean, sessionId: Int) {
        val action = if (opened) {
            AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION
        } else {
            AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION
        }
        context.sendBroadcast(
            Intent(action).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
                if (opened) putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
            }
        )
        Timber.tag("AudioEffectSession").i("%s session=%d", if (opened) "OPEN" else "CLOSE", sessionId)
    }
}
