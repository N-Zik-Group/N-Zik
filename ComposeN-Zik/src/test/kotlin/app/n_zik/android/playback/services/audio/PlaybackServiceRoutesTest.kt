package app.n_zik.android.playback.services.audio

import java.util.concurrent.TimeUnit

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Looper
import androidx.car.app.connection.CarConnection
import androidx.lifecycle.MutableLiveData
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

import app.n_zik.android.R
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.settings.isPauseOnVolumeZeroEnabledKey
import app.n_zik.android.data.settings.pauseOnHeadphoneDisconnectKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.resumePlaybackWhenDeviceConnectedKey
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.diagnostics.CrossfadeAudioDiagnosticsRegistry
import app.n_zik.android.playback.services.lifecycle.playbackServiceSpy

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlaybackServiceRoutesTest {
    private lateinit var service: PlayerServiceModern
    private val first = mockk<ExoPlayer>(relaxed = true)
    private val second = mockk<ExoPlayer>(relaxed = true)
    private val manager = mockk<AudioManager>()
    private val output = mockk<AudioDeviceInfo> { every { id } returns 17 }

    @Before
    fun setUp() {
        service = playbackServiceSpy()
        val context = service.applicationContext
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        every { appContext() } returns context
        service.player = first
        service.players.guestGuardPlayer = mockk(relaxed = true)
        every { service.getSystemService(Context.AUDIO_SERVICE) } returns manager
        every { manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) } returns arrayOf(output)
    }

    @After
    fun tearDown() {
        service.routes.removeCarConnectionObserver()
        service.coroutineScope.cancel()
        unmockkAll()
    }

    private val alternative = mockk<AudioDeviceInfo> { every { id } returns 18 }

    private fun beginManualSwitch() {
        val guard = service.players.guestGuardPlayer
        val item = MediaItem.Builder().setMediaId("route-switch").build()
        var playing = true
        every { guard.currentMediaItem } returns item
        every { guard.playWhenReady } answers { playing }
        every { guard.pause() } answers { playing = false }
        assertTrue(service.binder.setPreferredAudioDevice(17))
        assertFalse(playing)
    }

    @Test
    fun `disconnect during temporary pause cancels both resume and pending track`() {
        val connection = MutableLiveData<Int>()
        service.routes.observeCarConnection(connection)
        connection.value = CarConnection.CONNECTION_TYPE_PROJECTION
        beginManualSwitch()
        connection.value = CarConnection.CONNECTION_TYPE_NOT_CONNECTED
        assertTrue(service.binder.setPreferredAudioDevice(null))
        shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS)

        val guard = service.players.guestGuardPlayer
        verify(exactly = 1) { guard.pause() }
        verify(exactly = 0) { guard.play() }
    }

    @Test
    fun `disconnect with pause disabled still allows temporary switch to resume`() {
        val connection = MutableLiveData<Int>()
        service.preferences.edit().putBoolean(pauseOnHeadphoneDisconnectKey, false).apply()
        try {
            service.routes.observeCarConnection(connection)
            connection.value = CarConnection.CONNECTION_TYPE_PROJECTION
            beginManualSwitch()
            connection.value = CarConnection.CONNECTION_TYPE_NOT_CONNECTED
            shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS)
            val guard = service.players.guestGuardPlayer
            verify(exactly = 1) { guard.play() }
        } finally {
            service.preferences.edit().remove(pauseOnHeadphoneDisconnectKey).apply()
        }
    }

    @Test
    fun `enumeration failure keeps explicit preference and retries reconnect`() {
        assertTrue(service.binder.setPreferredAudioDevice(17))
        every { manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) } throws SecurityException()
        assertFalse(service.routes.reconcileOutput(first, reconnect = true))
        assertFalse(service.binder.setPreferredAudioDevice(17))
        assertEquals(17, service.preferredDeviceId)
        every { manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) } returns arrayOf(output)
        assertTrue(service.binder.setPreferredAudioDevice(17))
        verify(exactly = 2) { first.setPreferredAudioDevice(output) }
    }

    @Test
    fun `failed manual and automatic clears keep the old binding until a successful clear`() {
        assertTrue(service.binder.setPreferredAudioDevice(17))
        every { first.setPreferredAudioDevice(null) } throws IllegalStateException()
        assertFalse(service.binder.setPreferredAudioDevice(null))
        every { manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) } returns emptyArray()
        assertFalse(service.routes.reconcileOutput(first))
        assertTrue("preferred=17" in service.routes.diagnosticState(first))
        every { first.setPreferredAudioDevice(null) } returns Unit
        assertFalse(service.routes.reconcileOutput(first))
        assertNull(service.preferredDeviceId)
    }

    @Test
    fun `failed manual bind reports false and failed reconnect retries on the same player`() {
        every { first.setPreferredAudioDevice(output) } throws IllegalArgumentException()
        assertFalse(service.binder.setPreferredAudioDevice(17))
        assertNull(service.preferredDeviceId)
        every { first.setPreferredAudioDevice(output) } returns Unit
        assertTrue(service.binder.setPreferredAudioDevice(17))
        every { first.setPreferredAudioDevice(output) } throws IllegalStateException()
        assertFalse(service.routes.reconcileOutput(first, reconnect = true))
        assertEquals(17, service.preferredDeviceId)
        every { first.setPreferredAudioDevice(output) } returns Unit
        assertTrue(service.binder.setPreferredAudioDevice(17))
        verify(exactly = 4) { first.setPreferredAudioDevice(output) }
    }

    @Test
    fun `failed manual switch restores the previous output once and reports failure`() {
        beginManualSwitch()
        every { manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) } returns arrayOf(output, alternative)
        every { first.setPreferredAudioDevice(alternative) } throws IllegalStateException()

        assertFalse(service.binder.setPreferredAudioDevice(18))
        assertEquals(17, service.preferredDeviceId)
        verify(exactly = 2) { first.setPreferredAudioDevice(output) }
        val guard = service.players.guestGuardPlayer
        verify(exactly = 0) { guard.play() }
        shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS)
        verify(exactly = 1) { guard.play() }
    }

    @Test
    fun `failed replacement without an available previous device never resumes on the system route`() {
        beginManualSwitch()
        every { manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) } returns arrayOf(alternative)
        every { first.setPreferredAudioDevice(alternative) } throws IllegalArgumentException()

        assertFalse(service.binder.setPreferredAudioDevice(18))
        assertNull(service.preferredDeviceId)
        shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS)
        val guard = service.players.guestGuardPlayer
        verify(exactly = 0) { guard.play() }
        verify(exactly = 1) { first.setPreferredAudioDevice(output) }
    }

    @Test
    fun `reselecting a vanished output cancels a temporary resume`() {
        beginManualSwitch()
        every { manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) } returns emptyArray()
        assertFalse(service.binder.setPreferredAudioDevice(17))
        assertNull(service.preferredDeviceId)
        shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS)
        val guard = service.players.guestGuardPlayer
        verify(exactly = 0) { guard.play() }
    }

    private fun sessionPlayer(): Player {
        val guard = service.players.guestGuardPlayer
        every { guard.applicationLooper } returns Looper.getMainLooper()
        val callback = service.session.mediaLibrarySessionCallback
        callback.binder = service.binder
        return callback.wrapPlayer(guard)
    }

    private fun cancelFromController(command: (Player) -> Unit) {
        val player = sessionPlayer()
        beginManualSwitch()
        command(player)
        shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS)
        val guard = service.players.guestGuardPlayer
        verify(exactly = 0) { guard.play() }
    }

    @Test fun sessionPauseCancelsAnAlreadyPausedSwitch() = cancelFromController { it.pause() }
    @Test fun sessionStopCancelsAnAlreadyPausedSwitch() = cancelFromController { it.stop() }
    @Test fun sessionReadinessCancelsAnAlreadyPausedSwitch() = cancelFromController { it.playWhenReady = false }

    private fun withMutedPlayer(action: () -> Unit) {
        val prefs = service.preferences
        val previous = prefs.getBoolean(isPauseOnVolumeZeroEnabledKey, false)
        val existed = prefs.contains(isPauseOnVolumeZeroEnabledKey)
        val guard = service.players.guestGuardPlayer
        every { first.isPlaying } returns true
        every { first.playbackSuppressionReason } returns Player.PLAYBACK_SUPPRESSION_REASON_NONE
        prefs.edit().putBoolean(isPauseOnVolumeZeroEnabledKey, true).commit()
        try {
            service.routes.onAudioVolumeChanged(0)
            verify(exactly = 1) { guard.pause() }
            every { first.isPlaying } returns false
            action()
            service.routes.onAudioVolumeChanged(1)
            service.routes.onAudioVolumeChanged(2)
            shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
        } finally {
            if (existed) prefs.edit().putBoolean(isPauseOnVolumeZeroEnabledKey, previous).commit()
            else prefs.edit().remove(isPauseOnVolumeZeroEnabledKey).commit()
        }
    }

    @Test fun focusLossRevokesVolumeResumeEvenAfterRecovery() {
        withMutedPlayer {
            service.routes.onAudioFocusLost()
            service.routes.onPlayingChanged(true)
        }
        val guard = service.players.guestGuardPlayer
        verify(exactly = 0) { guard.play() }
    }

    @Test fun sessionPauseRevokesVolumeResume() {
        val player = sessionPlayer()
        withMutedPlayer { player.pause() }
        val guard = service.players.guestGuardPlayer
        verify(exactly = 0) { guard.play() }
    }

    @Test fun aNormalVolumeIncreaseStillResumesOnce() {
        withMutedPlayer {}
        val guard = service.players.guestGuardPlayer
        verify(exactly = 1) { guard.play() }
    }

    @Test
    fun `manual pause cancels a temporary output resume`() {
        beginManualSwitch()
        service.binder.gracefulPause()
        shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS)
        val guard = service.players.guestGuardPlayer
        verify(exactly = 0) { guard.play() }
    }

    @Test
    fun `guest lock acquired during a temporary pause prevents resume`() {
        beginManualSwitch()
        val previous = listenTogetherGuestLock.value
        try {
            listenTogetherGuestLock.value = true
            shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS)
            val guard = service.players.guestGuardPlayer
            verify(exactly = 0) { guard.play() }
        } finally {
            listenTogetherGuestLock.value = previous
        }
    }

    private fun withDeviceResume(test: (connect: (Int) -> Unit) -> Unit) {
        val callback = slot<AudioDeviceCallback>()
        every { manager.registerAudioDeviceCallback(capture(callback), null) } returns Unit
        every { manager.unregisterAudioDeviceCallback(any()) } returns Unit
        every { first.playbackState } returns Player.STATE_READY
        every { first.playWhenReady } returns false
        every { first.playbackSuppressionReason } returns Player.PLAYBACK_SUPPRESSION_REASON_NONE
        fun connect(deviceId: Int) {
            val device = mockk<AudioDeviceInfo> {
                every { id } returns deviceId
                every { isSink } returns true
                every { type } returns AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
            }
            callback.captured.onAudioDevicesAdded(arrayOf(device))
        }

        service.preferences.edit().putBoolean(resumePlaybackWhenDeviceConnectedKey, true).apply()
        try {
            service.routes.maybeResumePlaybackWhenDeviceConnected()
            test(::connect)
        } finally {
            service.routes.unregisterDeviceResume()
            service.preferences.edit().remove(resumePlaybackWhenDeviceConnectedKey).apply()
        }
    }

    @Test
    fun `guest lock blocks reconnect until a new connection after unlock`() = withDeviceResume { connect ->
        val guard = service.players.guestGuardPlayer
        val previous = listenTogetherGuestLock.value
        try {
            listenTogetherGuestLock.value = true
            connect(19)
            verify(exactly = 0) { guard.play() }
            listenTogetherGuestLock.value = false
            connect(20)
            verify(exactly = 1) { guard.play() }
        } finally {
            listenTogetherGuestLock.value = previous
        }
    }

    @Test
    fun `focus loss without suppression blocks pending and fresh device resume until playback restarts`() =
        withDeviceResume { connect ->
            beginManualSwitch()
            service.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS)
            connect(19)
            shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS)
            val guard = service.players.guestGuardPlayer
            verify(exactly = 0) { guard.play() }
            service.routes.onPlayingChanged(true)
            service.routes.onPlayingChanged(false)
            connect(20)
            verify(exactly = 1) { guard.play() }
        }

    @Test
    fun `handoff retries a refused output once before keeping the preference`() {
        assertTrue(service.binder.setPreferredAudioDevice(17))
        every { second.setPreferredAudioDevice(output) } throws IllegalStateException() andThen Unit

        service.players.commitHandoff(second, first)
        verify(exactly = 2) { second.setPreferredAudioDevice(output) }
        verify(exactly = 0) { second.setPreferredAudioDevice(null) }
        assertEquals(17, service.preferredDeviceId)
    }

    @Test
    fun `handoff falls back to Android and warns once after two refusals`() {
        mockkObject(Toaster)
        every { Toaster.w(R.string.audio_output_device_unavailable) } returns Unit
        assertTrue(service.binder.setPreferredAudioDevice(17))
        every { second.setPreferredAudioDevice(output) } throws IllegalStateException()

        service.players.commitHandoff(second, first)
        verify(exactly = 2) { second.setPreferredAudioDevice(output) }
        verify(exactly = 1) { second.setPreferredAudioDevice(null) }
        verify(exactly = 1) { Toaster.w(R.string.audio_output_device_unavailable) }
        assertNull(service.preferredDeviceId)
    }

    @Test
    fun `same preferred output follows a replacement player exactly once`() {
        assertTrue(service.binder.setPreferredAudioDevice(17))
        service.players.commitHandoff(second, first)
        verify(exactly = 1) { second.setPreferredAudioDevice(output) }
        assertTrue(service.binder.setPreferredAudioDevice(17))

        verify(exactly = 1) { second.setPreferredAudioDevice(output) }
        verify(exactly = 0) { second.pause() }
        verify(exactly = 0) { second.play() }
    }

    @Test
    fun `automatic projection reconnect with a prepared player never pins or starts playback`() {
        val connection = MutableLiveData<Int>()
        service.routes.observeCarConnection(connection)
        connection.value = CarConnection.CONNECTION_TYPE_PROJECTION
        connection.value = CarConnection.CONNECTION_TYPE_PROJECTION
        connection.value = CarConnection.CONNECTION_TYPE_NOT_CONNECTED
        service.preparation.javaClass.getDeclaredField("secondaryPlayer").apply {
            isAccessible = true
            set(service.preparation, second)
        }
        connection.value = CarConnection.CONNECTION_TYPE_PROJECTION
        service.players.commitHandoff(second, first)
        assertTrue("generation=3 projecting=true active=true" in service.routes.diagnosticState(second))
        verify(exactly = 0) { first.setPreferredAudioDevice(matchNullable { true }) }
        verify(exactly = 0) { second.setPreferredAudioDevice(matchNullable { true }) }
        val guard = service.players.guestGuardPlayer
        verify(exactly = 0) { guard.play() }
        verify(exactly = 0) { guard.pause() }
    }

    @Test
    fun `valid preference is reapplied once per real projection connection`() {
        val connection = MutableLiveData<Int>()
        assertTrue(service.binder.setPreferredAudioDevice(17))
        service.routes.observeCarConnection(connection)
        connection.value = CarConnection.CONNECTION_TYPE_PROJECTION
        connection.value = CarConnection.CONNECTION_TYPE_NOT_CONNECTED
        connection.value = CarConnection.CONNECTION_TYPE_PROJECTION
        connection.value = CarConnection.CONNECTION_TYPE_PROJECTION
        service.routes.removeCarConnectionObserver()
        connection.value = CarConnection.CONNECTION_TYPE_NOT_CONNECTED

        verify(exactly = 3) { first.setPreferredAudioDevice(output) }
        verify(exactly = 0) { first.play() }
        verify(exactly = 0) { first.pause() }
    }

    @Test
    fun `missing preference returns to system once on reconnect`() {
        val connection = MutableLiveData<Int>()
        assertTrue(service.binder.setPreferredAudioDevice(17))
        service.routes.observeCarConnection(connection)
        connection.value = CarConnection.CONNECTION_TYPE_PROJECTION
        connection.value = CarConnection.CONNECTION_TYPE_NOT_CONNECTED
        every { manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) } returns emptyArray()
        connection.value = CarConnection.CONNECTION_TYPE_PROJECTION
        connection.value = CarConnection.CONNECTION_TYPE_PROJECTION

        assertNull(service.preferredDeviceId)
        verify(exactly = 2) { first.setPreferredAudioDevice(null) }
        verify(exactly = 0) { first.play() }
        verify(exactly = 0) { first.pause() }
    }

    @Test
    fun `ambiguous system configurations do not prove a route or audibility`() {
        val connection = MutableLiveData<Int>()
        service.routes.observeCarConnection(connection)
        connection.value = CarConnection.CONNECTION_TYPE_PROJECTION
        val config = mockk<AudioPlaybackConfiguration> { every { audioDeviceInfo } returns output }
        every { first.isPlaying } returns true
        every { first.audioSessionId } returns 42
        every { output.type } returns AudioDeviceInfo.TYPE_USB_HEADSET
        every { manager.activePlaybackConfigurations } returns listOf(config, config)
        assertTrue("activeSession=42 preferred=system observedSystemType=unknown audible=unknown" in
            service.routes.diagnosticState(first))
        every { manager.activePlaybackConfigurations } returns listOf(config)
        assertTrue("observedSystemType=${output.type} audible=unknown" in service.routes.diagnosticState(first))
        verify(exactly = 0) { output.productName }
    }

    @Test
    fun `late play samples position after five seconds and pause cancels the next sample`() {
        val registry = mockk<CrossfadeAudioDiagnosticsRegistry>(relaxed = true)
        val players = service.players
        every { players.crossfadeAudioDiagnostics } returns registry
        val connection = MutableLiveData<Int>()
        service.routes.observeCarConnection(connection)
        connection.value = CarConnection.CONNECTION_TYPE_PROJECTION
        val main = shadowOf(Looper.getMainLooper())
        main.idleFor(7, TimeUnit.SECONDS)
        verify(exactly = 0) { registry.mark(first, "PROJECTION_PROGRESS") }

        every { first.isPlaying } returns true
        service.routes.onPlayingChanged(true)
        main.idleFor(5, TimeUnit.SECONDS)
        verify(exactly = 1) { registry.mark(first, "PROJECTION_PROGRESS") }

        service.routes.markRoute("MEDIA_TRANSITION_1")
        service.routes.onPlayingChanged(false)
        main.idleFor(6, TimeUnit.SECONDS)
        verify(exactly = 1) { registry.mark(first, "PROJECTION_PROGRESS") }
    }
}
