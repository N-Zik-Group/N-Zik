package app.n_zik.android.playback.services.audio

import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager


internal class PlaybackDeviceResume {
    private data class Registration(val manager: AudioManager, val callback: AudioDeviceCallback)

    private var registration: Registration? = null

    fun register(audioManager: () -> AudioManager?, canResume: () -> Boolean, resume: () -> Unit) {
        if (registration != null) return
        val manager = audioManager() ?: return
        val connectedIds = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).mapTo(mutableSetOf()) { it.id }
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<AudioDeviceInfo>) {
                if (registration?.callback !== this) return
                val newlyConnected = addedDevices.filter { connectedIds.add(it.id) }
                if (canResume() && newlyConnected.any(::isMusicOutput)) resume()
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<AudioDeviceInfo>) {
                removedDevices.forEach { connectedIds.remove(it.id) }
            }
        }
        registration = Registration(manager, callback)
        manager.registerAudioDeviceCallback(callback, null)
    }

    fun unregister() {
        val previous = registration ?: return
        registration = null
        previous.manager.unregisterAudioDeviceCallback(previous.callback)
    }

    private fun isMusicOutput(device: AudioDeviceInfo): Boolean =
        device.isSink && when (device.type) {
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_HEADSET -> true
            else -> false
        }
}
