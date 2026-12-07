package app.n_zik.android.playback.services

import android.media.audiofx.AudioEffect
import android.os.Parcel
import org.robolectric.Robolectric
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAudioEffect

/** Fails the native constructor once while retaining Robolectric's real effect lifecycle. */
@Implements(AudioEffect::class)
class RetryableAudioEffectShadow : ShadowAudioEffect() {
    // Android 13 added device routing and attribution arguments to the native constructor.
    @Implementation(minSdk = 33, maxSdk = 33)
    @Suppress("UNUSED_PARAMETER")
    protected fun native_setup(
        audioEffectThis: Any?,
        type: String?,
        uuid: String?,
        priority: Int,
        audioSession: Int,
        deviceType: Int,
        deviceAddress: String?,
        id: IntArray?,
        descriptor: Array<Any?>?,
        attributionSource: Parcel?,
        probe: Boolean,
    ): Int {
        if (failNextBassBoostSetup && type == AudioEffect.EFFECT_TYPE_BASS_BOOST.toString()) {
            failNextBassBoostSetup = false
            return AudioEffect.ERROR_NO_INIT
        }
        return super.native_setup(audioEffectThis, type, uuid, priority, audioSession, id,
            descriptor, null)
    }

    companion object {
        var failNextBassBoostSetup = false
    }
}
