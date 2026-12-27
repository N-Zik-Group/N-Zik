package app.n_zik.android.playback.audio

import java.util.IdentityHashMap
import kotlin.math.round
import android.animation.ValueAnimator
import android.content.Context
import android.content.Context.AUDIO_SERVICE
import android.media.AudioManager
import androidx.annotation.MainThread
import androidx.core.animation.doOnEnd
import androidx.core.animation.doOnStart
import androidx.media3.common.Player

var volume = 0f

fun getDeviceVolume(context: Context): Float {
    val audioManager = context.getSystemService(AUDIO_SERVICE) as AudioManager
    val volumeLevel: Int = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
    val maxVolume: Int = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    return volumeLevel.toFloat() / maxVolume
}

fun setDeviceVolume(context: Context, volume: Float) {
    val audioManager = context.getSystemService(AUDIO_SERVICE) as AudioManager
    audioManager.setMusicStreamVolumeLevel(
        volume.coerceIn(0f, 1f) * audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
        AudioManager.FLAG_SHOW_UI,
    )
}

internal fun AudioManager.setMusicStreamVolumeLevel(level: Float, flags: Int) {
    setStreamVolume(AudioManager.STREAM_MUSIC, round(level).toInt(), flags)
}

var GlobalVolume: Float = 0.5f

fun Player.restoreGlobalVolume() {
    volume = GlobalVolume
}

fun Player.setGlobalVolume(v: Float) {
    GlobalVolume = v
}

fun Player.getGlobalVolume(): Float {
    return GlobalVolume
}

private val activeFades = IdentityHashMap<Player, ValueAnimator>()

@MainThread
internal fun Player.hasActiveVolumeFade(): Boolean = activeFades.containsKey(this)

@MainThread
private fun Player.cancelFade(): Boolean {
    val animator = activeFades.remove(this) ?: return false
    // ValueAnimator runs end listeners on cancel too. A superseded pause must never fire.
    animator.removeAllListeners()
    animator.removeAllUpdateListeners()
    animator.cancel()
    return true
}

@MainThread
fun Player.fadeInEffect( duration: Long ) {
    val interrupted = cancelFade()
    if (isPlaying && !interrupted) return
    if( duration == 0L ) {
        if (interrupted) restoreGlobalVolume()
        if( playbackState == Player.STATE_IDLE )
            prepare()
        play()
        return
    }

    val animator = ValueAnimator.ofFloat(if (interrupted) volume else 0f, getGlobalVolume())
    activeFades[this] = animator
    animator.doOnEnd { activeFades.remove(this) }
    animator.duration = duration
    animator.addUpdateListener {
        volume = it.animatedValue as Float
    }
    animator.doOnStart {
        if (playbackState == Player.STATE_IDLE)
            prepare()
        play()
    }
    animator.start()
}

@MainThread
fun Player.fadeOutEffect( duration: Long ) {
    val interrupted = cancelFade()
    if (duration == 0L || !isPlaying) {
        if (interrupted) restoreGlobalVolume()
        if (!isPlaying && !playWhenReady && playbackState != Player.STATE_BUFFERING) return
        pause()
        return
    }

    val animator = ValueAnimator.ofFloat(if (interrupted) volume else getGlobalVolume(), 0f)
    activeFades[this] = animator
    animator.duration = duration
    animator.addUpdateListener {
        volume = it.animatedValue as Float
    }
    animator.doOnEnd {
        activeFades.remove(this)
        pause()
        restoreGlobalVolume()
    }
    animator.start()
}
