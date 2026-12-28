package app.n_zik.android.feature.player.screen.miniplayer

import android.media.AudioDeviceInfo
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import app.n_zik.android.playback.services.audio.AudioOutputManager.AudioDevice

class MiniPlayerAudioOutputTest {
    private val speaker = AudioDevice(1, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, "Speaker", true)
    private val earpiece = AudioDevice(2, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE, "Phone", true)
    private val headset = AudioDevice(3, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "Headset", true)

    @Test
    fun `a missing or built-in route keeps the default icon`() {
        assertNull(emptyList<AudioDevice>().miniPlayerExternalOutput())
        assertNull(listOf(headset.copy(isCurrentlyActive = false)).miniPlayerExternalOutput())
        assertNull(listOf(speaker).miniPlayerExternalOutput())
        assertNull(listOf(earpiece).miniPlayerExternalOutput())
    }

    @Test
    fun `selection respects active ordering and the car override`() {
        val car = speaker.copy(isCar = true)
        assertSame(car, listOf(car, headset).miniPlayerExternalOutput())
        assertSame(headset, listOf(speaker.copy(isCurrentlyActive = false), headset).miniPlayerExternalOutput())
        assertNull(listOf(speaker, headset).miniPlayerExternalOutput())
    }
}
