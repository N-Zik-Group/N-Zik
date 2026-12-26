package app.n_zik.android.playback.services.audio

import android.app.Application
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class PlaybackDeviceResumeTest {
    @Test
    fun `resume only for new supported output connections while playback can resume`() {
        val existing = device(1, AudioDeviceInfo.TYPE_WIRED_HEADPHONES)
        val speaker = device(2, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
        val input = device(3, AudioDeviceInfo.TYPE_WIRED_HEADSET, sink = false)
        val bluetooth = device(4, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
        val usb = device(5, AudioDeviceInfo.TYPE_USB_HEADSET)
        val wired = device(6, AudioDeviceInfo.TYPE_WIRED_HEADSET)
        val callbackSlot = slot<AudioDeviceCallback>()
        val manager = mockk<AudioManager>(relaxed = true)
        every { manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) } returns arrayOf(existing)
        every { manager.registerAudioDeviceCallback(capture(callbackSlot), null) } returns Unit
        val deviceResume = PlaybackDeviceResume()
        var canResume = true
        var resumes = 0

        deviceResume.register({ manager }, { canResume }) { resumes++ }
        deviceResume.register({ error("Existing registration must skip the manager lookup") }, { true }) {}
        val callback = callbackSlot.captured

        callback.onAudioDevicesAdded(arrayOf(existing, speaker, input))
        assertEquals(0, resumes)
        callback.onAudioDevicesAdded(arrayOf(bluetooth, wired))
        callback.onAudioDevicesAdded(arrayOf(bluetooth, wired))
        assertEquals(1, resumes)

        canResume = false
        callback.onAudioDevicesAdded(arrayOf(usb))
        canResume = true
        callback.onAudioDevicesAdded(arrayOf(usb))
        assertEquals(1, resumes)
        callback.onAudioDevicesRemoved(arrayOf(usb))
        callback.onAudioDevicesAdded(arrayOf(usb))
        assertEquals(2, resumes)
        callback.onAudioDevicesRemoved(arrayOf(existing, wired))
        callback.onAudioDevicesAdded(arrayOf(existing))
        callback.onAudioDevicesAdded(arrayOf(wired))
        assertEquals(4, resumes)

        deviceResume.unregister()
        deviceResume.unregister()
        callback.onAudioDevicesAdded(arrayOf(device(7, AudioDeviceInfo.TYPE_USB_HEADSET)))
        assertEquals(4, resumes)
        verify(exactly = 1) { manager.registerAudioDeviceCallback(any(), null) }
        verify(exactly = 1) { manager.unregisterAudioDeviceCallback(callback) }
    }

    private fun device(deviceId: Int, deviceType: Int, sink: Boolean = true): AudioDeviceInfo = mockk {
        every { id } returns deviceId
        every { type } returns deviceType
        every { isSink } returns sink
    }
}
