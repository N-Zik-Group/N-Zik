package app.n_zik.android.playback.services.audio

import java.time.Duration

import android.app.Application
import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.MediaRoute2Info
import android.media.MediaRouter
import android.media.MediaRouter2
import android.os.Looper
import androidx.car.app.connection.CarConnection
import androidx.lifecycle.MutableLiveData
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class AudioOutputManagerLifecycleTest {
    private var manager: AudioOutputManager? = null

    @After
    fun tearDown() {
        manager?.unregisterDeviceChanges()
        unmockkAll()
    }

    private fun output(id: Int, type: Int): AudioDeviceInfo {
        val device = mockk<AudioDeviceInfo>()
        every { device.id } returns id
        every { device.type } returns type
        return device
    }

    @Test
    @Config(sdk = [26, 27, 28, 29, 30])
    fun `standard Android 8 through 11 use legacy and hardware routes without querying playback configurations`() {
        val audio = mockk<AudioManager>()
        val routes = AudioOutputManager(ApplicationProvider.getApplicationContext(), audio, null)
        val devices = listOf(
            output(1, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER),
            output(2, AudioDeviceInfo.TYPE_USB_DEVICE),
        )

        assertEquals(1, routes.initialRoute(devices, MediaRouter.RouteInfo.DEVICE_TYPE_SPEAKER, false, false).id)
        assertEquals(2, routes.initialRoute(devices, null, false, false).id)
        verify(exactly = 0) { audio.activePlaybackConfigurations }
    }

    @Test
    @Config(sdk = [31])
    fun `a framework exposing the public playback getter is accepted from Android 10`() {
        // Use the Android 12 framework class to represent an earlier vendor framework with the same method.
        assertFalse(AudioOutputManager.supportsPlaybackDevice(28))
        assertTrue(AudioOutputManager.supportsPlaybackDevice(29))
        assertTrue(AudioOutputManager.supportsPlaybackDevice(30))
        assertTrue(AudioOutputManager.supportsPlaybackDevice(31))
    }

    @Test
    @Config(sdk = [31])
    @Suppress("DEPRECATION")
    fun `Android 12 prefers a connected playback device and falls back on missing or broken device info`() {
        val audio = mockk<AudioManager>()
        val routes = AudioOutputManager(ApplicationProvider.getApplicationContext(), audio, null)
        val speaker = output(1, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
        val usb = output(2, AudioDeviceInfo.TYPE_USB_DEVICE)
        val devices = listOf(speaker, usb)
        val config = mockk<AudioPlaybackConfiguration>()
        every { audio.activePlaybackConfigurations } returns listOf(config)
        fun routeId() = routes.initialRoute(devices, MediaRouter.RouteInfo.DEVICE_TYPE_SPEAKER, false, false).id

        every { config.audioDeviceInfo } returns usb
        assertEquals(2, routeId())
        val disconnected = output(3, AudioDeviceInfo.TYPE_USB_DEVICE)
        every { config.audioDeviceInfo } returns disconnected
        assertEquals(1, routeId())
        every { config.audioDeviceInfo } returns null
        assertEquals(1, routeId())
        every { config.audioDeviceInfo } throws IllegalStateException("Vendor routing failure")
        assertEquals(1, routeId())
        every { audio.activePlaybackConfigurations } throws SecurityException("Playback query denied")
        assertEquals(2, routes.initialRoute(devices, null, false, false).id)
    }

    @Test
    @Config(sdk = [31])
    fun `the final output keeps a connected DAC unless the system confirms another device`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val audio = mockk<AudioManager>(relaxed = true)
        val manager = AudioOutputManager(context, audio, null)
        val config = mockk<AudioPlaybackConfiguration>()
        val dac = output(2, AudioDeviceInfo.TYPE_USB_DEVICE)
        val speaker = output(1, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
        val headphones = output(3, AudioDeviceInfo.TYPE_WIRED_HEADPHONES)
        for ((device, name) in listOf(speaker to "Speaker", dac to "DAC", headphones to "Headphones")) {
            every { device.isSink } returns true
            every { device.productName } returns name
        }
        var devices = arrayOf(speaker, dac)
        every { audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS) } answers { devices }
        every { audio.activePlaybackConfigurations } returns listOf(config)
        every { config.audioDeviceInfo } returns dac

        mockkStatic(MediaRouter2::class)
        val router = mockk<MediaRouter2>()
        val controller = mockk<MediaRouter2.RoutingController>()
        val route = mockk<MediaRoute2Info>()
        every { MediaRouter2.getInstance(context) } returns router
        every { router.systemController } returns controller
        every { router.controllers } returns emptyList()
        every { controller.selectedRoutes } returns listOf(route)
        every { route.isSystemRoute } returns true
        every { route.id } returns "DEFAULT_ROUTE"
        every { route.name } returns "Device output"
        fun activeId() = manager.getAvailableDevices().single { it.isCurrentlyActive }.id

        assertEquals(2, activeId())
        devices = arrayOf(dac)
        assertEquals(2, activeId())
        devices = arrayOf(speaker, dac, headphones)
        every { route.name } returns "Speaker group"
        assertEquals(2, activeId())
        every { route.name } returns "Speaker"
        assertEquals(1, activeId())
        every { route.name } returns "Device output"
        every { route.id } returns "WIRED_HEADSET_ROUTE"
        assertEquals(3, activeId())
        devices = arrayOf(speaker, dac)
        assertEquals(2, activeId())
        every { route.id } returns "DEFAULT_ROUTE"
        every { config.audioDeviceInfo } returns null
        assertEquals(1, activeId())
    }

    @Test
    fun fallbackRequiresEnabledTransportAndPreservesHardwareOrder() {
        val speaker = output(1, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
        val bus = output(2, AudioDeviceInfo.TYPE_BUS)
        val usb = output(3, AudioDeviceInfo.TYPE_USB_DEVICE)
        val headset = output(4, AudioDeviceInfo.TYPE_USB_HEADSET)
        val bluetooth = output(5, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
        val outputs = listOf(speaker, bus, usb, headset, bluetooth)
        assertEquals(AudioRouteFallback(5, "Fallback(isA2dpOn)"), selectAudioRouteFallback(outputs, true, true))
        assertEquals(AudioRouteFallback(4, "Fallback(isWiredOn)"), selectAudioRouteFallback(outputs, false, true))
        assertEquals(AudioRouteFallback(2, "Fallback(Bus/USB)"), selectAudioRouteFallback(outputs, false, false))
        assertEquals(AudioRouteFallback(3, "Fallback(Bus/USB)"), selectAudioRouteFallback(listOf(usb, bus), true, true))
        assertEquals(AudioRouteFallback(1, "Fallback(Speaker)"), selectAudioRouteFallback(listOf(speaker), true, true))
        assertEquals(AudioRouteFallback(-1, "none"), selectAudioRouteFallback(listOf(headset, bluetooth), false, false))
        assertEquals(AudioRouteFallback(-1, "none"), selectAudioRouteFallback(emptyList(), true, true))
    }

    @Test
    fun playbackBurstReadsFirstAndLatestDeviceAndDropsQueuedWorkAfterDisposal() {
        val audio = mockk<AudioManager>(relaxed = true)
        val speaker = mockk<AudioDeviceInfo> {
            every { id } returns 1
            every { type } returns AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
            every { isSink } returns true
            every { productName } returns "Speaker"
        }
        var available = arrayOf(speaker)
        var reads = 0
        every { audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS) } answers {
            reads++
            available
        }
        lateinit var configuration: AudioManager.AudioPlaybackCallback
        every { audio.registerAudioPlaybackCallback(any(), any()) } answers {
            configuration = firstArg()
        }
        val output = AudioOutputManager(ApplicationProvider.getApplicationContext(), audio, null)
        manager = output
        val samples = mutableListOf<List<Int>>()
        output.registerDeviceChanges { devices -> samples += devices.map { it.id } }
        configuration.onPlaybackConfigChanged(mutableListOf())
        assertEquals(listOf(listOf(1)), samples)
        repeat(33) { configuration.onPlaybackConfigChanged(mutableListOf()) }
        assertEquals(1, reads)
        available = emptyArray()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(64))
        assertEquals(2, reads)
        assertEquals(listOf(listOf(1), emptyList<Int>()), samples)

        repeat(3) { configuration.onPlaybackConfigChanged(mutableListOf()) }
        assertEquals(3, reads)
        output.unregisterDeviceChanges()
        configuration.onPlaybackConfigChanged(mutableListOf())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(64))
        assertEquals(3, reads)
    }

    @Test
    fun replacementAndRemovalReleaseObserversAndNativeCallbacks() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val audioManager = mockk<AudioManager>(relaxed = true)
        val carType = MutableLiveData(CarConnection.CONNECTION_TYPE_NOT_CONNECTED)
        val deviceCallbacks = mutableListOf<AudioDeviceCallback>()
        val playbackCallbacks = mutableListOf<AudioManager.AudioPlaybackCallback>()
        val activeDevices = mutableSetOf<AudioDeviceCallback>()
        val activePlayback = mutableSetOf<AudioManager.AudioPlaybackCallback>()
        every { audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) } returns emptyArray()
        every { audioManager.registerAudioDeviceCallback(any(), any()) } answers {
            firstArg<AudioDeviceCallback>().let { deviceCallbacks.add(it); activeDevices.add(it) }
        }
        every { audioManager.unregisterAudioDeviceCallback(any()) } answers {
            activeDevices.remove(firstArg<AudioDeviceCallback>())
        }
        every { audioManager.registerAudioPlaybackCallback(any(), any()) } answers {
            firstArg<AudioManager.AudioPlaybackCallback>().let { playbackCallbacks.add(it); activePlayback.add(it) }
        }
        every { audioManager.unregisterAudioPlaybackCallback(any()) } answers {
            activePlayback.remove(firstArg<AudioManager.AudioPlaybackCallback>())
        }
        val output = AudioOutputManager(context, audioManager, carType).also { manager = it }
        var oldCalls = 0
        var newCalls = 0
        output.registerDeviceChanges { oldCalls++ }
        assertTrue(carType.hasActiveObservers())
        output.registerDeviceChanges { newCalls++ }
        assertEquals(1, activeDevices.size)
        assertEquals(1, activePlayback.size)
        verify(exactly = 1) { audioManager.unregisterAudioDeviceCallback(deviceCallbacks.first()) }
        verify(exactly = 1) { audioManager.unregisterAudioPlaybackCallback(playbackCallbacks.first()) }

        val oldBeforeEvent = oldCalls
        val newBeforeEvent = newCalls
        carType.value = CarConnection.CONNECTION_TYPE_PROJECTION
        assertEquals(oldBeforeEvent, oldCalls)
        assertEquals(newBeforeEvent + 1, newCalls)
        // Simulate framework events already queued before unregistering the old listener.
        deviceCallbacks.first().onAudioDevicesAdded(emptyArray())
        playbackCallbacks.first().onPlaybackConfigChanged(mutableListOf())
        assertEquals(oldBeforeEvent, oldCalls)
        deviceCallbacks.last().onAudioDevicesAdded(emptyArray())
        playbackCallbacks.last().onPlaybackConfigChanged(mutableListOf())
        assertEquals(newBeforeEvent + 3, newCalls)

        output.unregisterDeviceChanges()
        output.unregisterDeviceChanges()
        assertFalse(carType.hasObservers())
        assertTrue(activeDevices.isEmpty())
        assertTrue(activePlayback.isEmpty())
        val callsAfterRemoval = newCalls
        carType.value = CarConnection.CONNECTION_TYPE_NOT_CONNECTED
        deviceCallbacks.last().onAudioDevicesRemoved(emptyArray())
        playbackCallbacks.last().onPlaybackConfigChanged(mutableListOf())
        assertEquals(oldBeforeEvent, oldCalls)
        assertEquals(callsAfterRemoval, newCalls)
        verify(exactly = 1) { audioManager.unregisterAudioDeviceCallback(deviceCallbacks.last()) }
        verify(exactly = 1) { audioManager.unregisterAudioPlaybackCallback(playbackCallbacks.last()) }
    }

    @Test
    fun initialReadUsesTheSameCarSourceAsLaterUpdates() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val audioManager = mockk<AudioManager>(relaxed = true)
        val speaker = mockk<AudioDeviceInfo> {
            every { id } returns 1
            every { type } returns AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
            every { isSink } returns true
            every { productName } returns "Speaker"
        }
        every { audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) } returns arrayOf(speaker)
        val carType = MutableLiveData(CarConnection.CONNECTION_TYPE_PROJECTION)
        val output = AudioOutputManager(context, audioManager, carType).also { manager = it }
        assertTrue(output.getAvailableDevices().single().isCar)
        var lastDevices = emptyList<AudioOutputManager.AudioDevice>()
        output.registerDeviceChanges { lastDevices = it }
        carType.value = CarConnection.CONNECTION_TYPE_NOT_CONNECTED
        assertFalse(lastDevices.single().isCar)
    }
}
