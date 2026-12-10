@file:OptIn(ExperimentalCoroutinesApi::class)

package app.n_zik.android.playback.services

import androidx.media3.common.PlaybackParameters
import io.mockk.every
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

import app.n_zik.android.playback.services.CrossfadeAudioSessionTestFixtures.field
import app.n_zik.android.utils.crossfadeDurationKey
import app.n_zik.android.utils.preferences

internal fun PlayerServiceModernCrossfadeAudioSessionTest.delayedPublicationDeadline() {
    val outgoing = this.Target("A", 41)
    val incoming = this.Target("B", 41)
    prepareHandoff(outgoing, incoming)
    service.preferences.edit().putInt(crossfadeDurationKey, 8000).commit()
    var publicationDelayMs = 0L
    field("crossfadeClockMs").set(service, { scheduler.currentTime + publicationDelayMs })
    every { service.onMediaItemTransition(any(), any()) } answers {
        publicationDelayMs += 1000L
        Unit
    }

    startPreparedCrossfade()
    scheduler.runCurrent()
    // Metrolist quadratic ramp: at progress 0.125, fadeIn = 1 - 0.875^2.
    val fadeInAtOneEighth = 1f - 0.875f * 0.875f
    assertEquals(0.8f * fadeInAtOneEighth, incoming.currentVolume, 0.0001f)
    assertEquals(0.8f * (1f - fadeInAtOneEighth), outgoing.currentVolume, 0.0001f)
    scheduler.advanceTimeBy(6999L)
    scheduler.runCurrent()
    assertTrue(field("isCrossfading").getBoolean(service))
    scheduler.advanceTimeBy(1L)
    scheduler.runCurrent()

    assertFalse(field("isCrossfading").getBoolean(service))
    assertEquals(0.8f, incoming.currentVolume, 0f)
    assertEquals(0f, outgoing.currentVolume, 0f)
    verify(exactly = 1) { outgoing.player.release() }
}

internal fun PlayerServiceModernCrossfadeAudioSessionTest.gainUpdateOverhead() {
    val outgoing = this.Target("A", 41)
    val incoming = this.Target("B", 41)
    prepareHandoff(outgoing, incoming)
    service.preferences.edit().putInt(crossfadeDurationKey, 8000).commit()
    var overheadMs = 0L
    var releasedAtMs = -1L
    field("crossfadeClockMs").set(service, { scheduler.currentTime + overheadMs })
    for (target in listOf(outgoing, incoming)) {
        every { target.player.volume = any() } answers {
            target.currentVolume = firstArg()
            overheadMs += 20L
            Unit
        }
    }
    every { outgoing.player.release() } answers {
        releasedAtMs = scheduler.currentTime + overheadMs
        Unit
    }

    startPreparedCrossfade()
    val startedAtMs = overheadMs
    scheduler.advanceTimeBy(8001L)
    scheduler.runCurrent()

    assertFalse(field("isCrossfading").getBoolean(service))
    // Completion is measured on the inflated clock the fade itself sees: with 20 fixed
    // steps the deadline can be crossed by at most one 400 ms step plus update overhead.
    assertTrue("Repeated update work must not extend an eight-second fade by seconds",
        releasedAtMs - startedAtMs in 8000L..8600L)
    assertEquals(0.8f, incoming.currentVolume, 0f)
    assertEquals(0f, outgoing.currentVolume, 0f)
}

internal fun PlayerServiceModernCrossfadeAudioSessionTest.pauseFreezesGains() {
    val outgoing = this.Target("A", 41)
    val incoming = this.Target("B", 41)
    prepareHandoff(outgoing, incoming)
    service.preferences.edit().putInt(crossfadeDurationKey, 8000).commit()
    startPreparedCrossfade()
    scheduler.advanceTimeBy(1000L)
    scheduler.runCurrent()
    incoming.readyToPlay = false
    // The service's own listener needs the encrypted prefs the test sandbox lacks;
    // the fade clock only needs the handoff's sync listener.
    incoming.listeners.toList().filter { it !== service }.forEach {
        it.onIsPlayingChanged(false)
    }
    val pausedVolume = incoming.currentVolume
    scheduler.advanceTimeBy(4000L)
    scheduler.runCurrent()
    assertEquals(pausedVolume, incoming.currentVolume, 0f)
    incoming.readyToPlay = true
    incoming.listeners.toList().filter { it !== service }.forEach {
        it.onIsPlayingChanged(true)
    }
    scheduler.advanceTimeBy(6999L)
    scheduler.runCurrent()
    assertTrue(field("isCrossfading").getBoolean(service))
    scheduler.advanceTimeBy(101L)
    scheduler.runCurrent()

    assertFalse(field("isCrossfading").getBoolean(service))
    assertEquals(0.8f, incoming.currentVolume, 0f)
    verify(exactly = 1) { outgoing.player.release() }
}

internal fun PlayerServiceModernCrossfadeAudioSessionTest.pauseBetweenGainUpdates() {
    val outgoing = this.Target("A", 41)
    val incoming = this.Target("B", 41)
    prepareHandoff(outgoing, incoming)
    service.preferences.edit().putInt(crossfadeDurationKey, 8000).commit()
    startPreparedCrossfade()
    scheduler.advanceTimeBy(1000L)
    scheduler.runCurrent()
    incoming.readyToPlay = false
    incoming.listeners.toList().filter { it !== service }.forEach {
        it.onIsPlayingChanged(false)
    }
    // Both callbacks occur before the next 400ms gain-update tick at 1200ms.
    scheduler.advanceTimeBy(40L)
    scheduler.runCurrent()
    incoming.readyToPlay = true
    incoming.listeners.toList().filter { it !== service }.forEach {
        it.onIsPlayingChanged(true)
    }
    scheduler.advanceTimeBy(6999L)
    scheduler.runCurrent()
    assertTrue(field("isCrossfading").getBoolean(service))
    verify(exactly = 0) { outgoing.player.release() }
    scheduler.advanceTimeBy(1L)
    scheduler.runCurrent()

    assertFalse(field("isCrossfading").getBoolean(service))
    assertEquals(0.8f, incoming.currentVolume, 0f)
    assertEquals(0f, outgoing.currentVolume, 0f)
    verify(exactly = 1) { outgoing.player.release() }
}

internal fun PlayerServiceModernCrossfadeAudioSessionTest.zeroDuration() {
    assertImmediateFadeCompletes(durationMs = 0)
}

internal fun PlayerServiceModernCrossfadeAudioSessionTest.negativeDuration() {
    assertImmediateFadeCompletes(durationMs = -1000)
}

internal fun PlayerServiceModernCrossfadeAudioSessionTest.publicationExceedsDuration() {
    assertImmediateFadeCompletes(durationMs = 8000, publicationDelayMs = 9000L)
}

private fun PlayerServiceModernCrossfadeAudioSessionTest.assertImmediateFadeCompletes(durationMs: Int, publicationDelayMs: Long = 0L) {
    val outgoing = this.Target("A", 41)
    val incoming = this.Target("B", 41)
    prepareHandoff(outgoing, incoming)
    service.preferences.edit().putInt(crossfadeDurationKey, durationMs).commit()
    var publicationElapsedMs = 0L
    field("crossfadeClockMs").set(service, { scheduler.currentTime + publicationElapsedMs })
    every { service.onMediaItemTransition(any(), any()) } answers {
        publicationElapsedMs += publicationDelayMs
        Unit
    }
    startPreparedCrossfade()
    val syncListener = incoming.listeners.first()
    scheduler.runCurrent()

    assertEquals(0L, scheduler.currentTime)
    assertFalse(field("isCrossfading").getBoolean(service))
    assertNull(field("activeCrossfade").get(service))
    assertNull(field("crossfadeJob").get(service))
    assertNull(field("fadingPlayer").get(service))
    assertEquals(0.8f, incoming.currentVolume, 0f)
    assertEquals(0f, outgoing.currentVolume, 0f)
    assertTrue(outgoing.listeners.isEmpty())
    assertFalse(incoming.listeners.contains(syncListener))
    assertObserved(incoming)
    verify(exactly = 1) { outgoing.player.release() }
    verify(exactly = 0) { incoming.player.release() }
}

internal fun PlayerServiceModernCrossfadeAudioSessionTest.doubleSpeedDeadline() {
    val outgoing = this.Target("A", 41)
    val incoming = this.Target("B", 42)
    outgoing.speed = PlaybackParameters(2f)
    prepareHandoff(outgoing, incoming)
    service.preferences.edit().putInt(crossfadeDurationKey, 8000).commit()
    startPreparedCrossfade()
    scheduler.advanceTimeBy(2000L)
    scheduler.runCurrent()
    assertEquals(0.6f, incoming.currentVolume, 0.0001f)
    assertEquals(0.2f, outgoing.currentVolume, 0.0001f)
    scheduler.advanceTimeBy(1999L)
    scheduler.runCurrent()
    assertTrue(field("isCrossfading").getBoolean(service))
    verify(exactly = 0) { outgoing.player.release() }
    scheduler.advanceTimeBy(1L)
    scheduler.runCurrent()
    assertFalse(field("isCrossfading").getBoolean(service))
    assertEquals(0.8f, incoming.currentVolume, 0f)
    verify(exactly = 1) { outgoing.player.release() }
}

internal fun PlayerServiceModernCrossfadeAudioSessionTest.bufferingFreezesClock() {
    val outgoing = this.Target("A", 41)
    val incoming = this.Target("B", 41)
    prepareHandoff(outgoing, incoming)
    service.preferences.edit().putInt(crossfadeDurationKey, 8000).commit()
    startPreparedCrossfade()
    scheduler.advanceTimeBy(1000L)
    scheduler.runCurrent()
    val volumeBeforeBuffering = incoming.currentVolume
    assertTrue(volumeBeforeBuffering > 0f)
    // Incoming buffers: playWhenReady stays true but isPlaying is false, so the fade
    // must hold instead of burning its time (Metrolist gates the fade on isPlaying).
    incoming.playing = false
    incoming.listeners.toList().filter { it !== service }.forEach { it.onIsPlayingChanged(false) }
    scheduler.advanceTimeBy(4000L)
    scheduler.runCurrent()
    assertEquals(volumeBeforeBuffering, incoming.currentVolume, 0f)
    incoming.playing = true
    incoming.listeners.toList().filter { it !== service }.forEach { it.onIsPlayingChanged(true) }
    scheduler.advanceTimeBy(9000L)
    scheduler.runCurrent()

    assertFalse(field("isCrossfading").getBoolean(service))
    assertEquals(0.8f, incoming.currentVolume, 0f)
    verify(exactly = 1) { outgoing.player.release() }
}
