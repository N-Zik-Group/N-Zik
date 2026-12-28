package app.n_zik.android.feature.player.menu

import android.content.Context
import android.content.ContextWrapper
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.playback.audio.isBluetoothAudioType

/**
 * Issue #606 M8 — `AudioDeviceMenu.kt`'s `refreshDevices()` and the `bluetoothLauncher` callback
 * used to call the synchronous, non-suspend [loadDevices] (device enumeration + Bluetooth battery
 * reflection) directly from Main -- reached from a `LaunchedEffect`, three `BroadcastReceiver`s,
 * an `AudioDeviceCallback`, and a 30s `Handler(Looper.getMainLooper())` poll. Both call sites now
 * wrap the call in `coroutineScope.launch(NzikDispatchers.DATA) { loadDevices(...) }`. These tests cover
 * offloading, device identity, presentation order and active route selection.
 *
 * Robolectric is required (not a plain JVM unit test) because [loadDevices] calls into
 * `Context.getSystemService(Context.AUDIO_SERVICE)`/`AudioManager`, which need a real Android
 * environment to shadow.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AudioDeviceMenuLoadOffMainTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `active automotive bus is listed with its selectable hardware ID`() {
        val device = mockk<AudioDeviceInfo>()
        every { device.type } returns AudioDeviceInfo.TYPE_BUS
        every { device.id } returns 17
        every { device.productName } returns "Car speakers"
        val audioManager = mockk<AudioManager>()
        every { audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) } returns arrayOf(device)
        val playback = mockk<android.media.AudioPlaybackConfiguration>()
        every { playback.audioDeviceInfo } returns device
        every { audioManager.activePlaybackConfigurations } returns listOf(playback)
        val audioContext = object : ContextWrapper(context) {
            override fun getSystemService(name: String): Any? =
                if (name == Context.AUDIO_SERVICE) audioManager else super.getSystemService(name)
        }
        var listed = emptyList<AudioDevice>()
        loadDevices(audioContext, null, true, { listed = it }, { error(it) })
        val bus = listed.single()
        assertEquals(17, bus.deviceId)
        assertEquals(AudioDeviceInfo.TYPE_BUS, bus.hardwareType)
        assertTrue(bus.isActive && bus.isCar)
        every { audioManager.activePlaybackConfigurations } returns emptyList()
        loadDevices(audioContext, null, false, { listed = it }, { error(it) })
        assertFalse(listed.single().isActive)
    }

    @Test
    fun `menu preserves output order and honors the preferred device before automatic choices`() {
        fun device(id: Int, type: Int, name: String = ""): AudioDeviceInfo {
            val result = mockk<AudioDeviceInfo>()
            every { result.id } returns id
            every { result.type } returns type
            every { result.productName } returns name
            return result
        }
        val phone = device(1, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
        val usb = device(2, AudioDeviceInfo.TYPE_USB_DEVICE, "DAC")
        val wired = device(3, AudioDeviceInfo.TYPE_WIRED_HEADSET)
        val hdmi = device(4, AudioDeviceInfo.TYPE_HDMI)
        val unsupported = device(5, AudioDeviceInfo.TYPE_TELEPHONY)
        val bluetooth = device(6, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "Headset")
        var outputs = arrayOf(usb, unsupported, phone, hdmi, wired, bluetooth, usb)
        val audio = mockk<AudioManager>()
        every { audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS) } answers { outputs }
        every { audio.activePlaybackConfigurations } returns emptyList()
        val provider = object : ContextWrapper(context) {
            override fun getSystemService(name: String): Any? =
                if (name == Context.AUDIO_SERVICE) audio else super.getSystemService(name)
        }
        fun scan(preferred: Int? = null): List<AudioDevice> {
            var listed = emptyList<AudioDevice>()
            loadDevices(provider, preferred, false, { listed = it }, { error(it) })
            return listed
        }

        val menu = scan()
        assertEquals(listOf(1, 3, 2, 6, 4), menu.map { it.deviceId })
        assertEquals(6, menu.single { it.isActive }.deviceId)
        assertEquals("DAC", menu.single { it.deviceId == 2 }.name)
        assertEquals(AudioDeviceInfo.TYPE_HDMI, menu.last().hardwareType)
        assertEquals(2, scan(preferred = 2).single { it.isActive }.deviceId)
        outputs = arrayOf(phone, wired)
        assertEquals(3, scan(preferred = 2).single { it.isActive }.deviceId)
        outputs = arrayOf(phone)
        assertEquals(1, scan().single { it.isActive }.deviceId)
    }

    @Test
    fun `BLE and classic Bluetooth output types share the same classification`() {
        for (type in listOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_BLE_BROADCAST,
        )) {
            assertTrue(isBluetoothAudioType(type))
        }
        assertFalse(isBluetoothAudioType(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER))
    }

    // Wait for the real DATA dispatcher to return through the callback.
    @Test
    fun `loadDevices dispatched to DATA still reaches onSuccess with a result`() = runBlocking {
        val result = CompletableDeferred<List<AudioDevice>>()

        withContext(NzikDispatchers.DATA) {
            loadDevices(
                context = context,
                preferredDeviceId = null,
                isCarProjectionActive = false,
                onSuccess = { devices -> result.complete(devices) },
                onError = { error -> result.completeExceptionally(AssertionError(error)) }
            )
        }

        assertTrue("expected loadDevices to resolve", result.isCompleted)
    }

    // Keep the calling thread fixed to compare it with the DATA thread.
    @Test
    fun `loadDevices runs off the caller's thread when dispatched to DATA`() = runBlocking {
        val callerThreadName = Thread.currentThread().name
        val executionThreadName = CompletableDeferred<String>()

        withContext(NzikDispatchers.DATA) {
            loadDevices(
                context = context,
                preferredDeviceId = null,
                isCarProjectionActive = false,
                onSuccess = { executionThreadName.complete(Thread.currentThread().name) },
                onError = { executionThreadName.complete(Thread.currentThread().name) }
            )
        }

        assertNotEquals(
            "loadDevices must not run on the caller's (UI-simulating) thread once dispatched to DATA",
            callerThreadName,
            executionThreadName.await()
        )
    }
}
