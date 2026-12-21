package app.n_zik.android.playback.services.crossfade

import androidx.media3.common.MediaItem
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

import app.n_zik.android.playback.services.lifecycle.playbackField
import app.n_zik.android.data.settings.crossfadeEnabledKey
import app.n_zik.android.data.settings.preferences

@OptIn(ExperimentalCoroutinesApi::class)
internal fun PlayerServiceModernCrossfadeAudioSessionTest.assertTerminalCleanup(state: Int, error: Boolean = false) {
    val outgoing = this.Target("A", 41)
    val incoming = this.Target("B", 42)
    prepareHandoff(outgoing, incoming)
    service.preferences.edit().putBoolean(crossfadeEnabledKey, true).commit()
    every { incoming.player.duration } returns 180_000L
    every { incoming.player.currentPosition } returns 1_000L
    every { incoming.player.hasNextMediaItem() } returns true
    every { incoming.player.nextMediaItemIndex } returns 1
    every { incoming.player.getMediaItemAt(1) } returns MediaItem.Builder().setMediaId("C").build()
    startPreparedCrossfade()
    scheduler.advanceTimeBy(600L)
    scheduler.runCurrent()
    assertTrue(service.crossfade.isCrossfading)
    incoming.playing = false
    incoming.state = state
    if (error) every { incoming.player.playerError } returns mockk(relaxed = true)
    incoming.listeners.toList().filter { it !== service }.forEach { it.onIsPlayingChanged(false) }
    scheduler.advanceTimeBy(150L)
    scheduler.runCurrent()
    assertFalse(service.crossfade.isCrossfading)
    assertNull(playbackField(service.crossfade, "activeCrossfade").get(service.crossfade))
    assertFalse("Terminal cleanup must not arm another fade",
        (playbackField(service.preparation, "crossfadePositionScheduler").get(service.preparation) as CrossfadePositionScheduler).isArmed)
    assertEquals(0.8f, incoming.currentVolume, 0f)
    verify(exactly = 1) { outgoing.player.release() }
    verify(exactly = 0) { incoming.player.release() }
    verify(exactly = 0) { incoming.player.play() }
    verify(exactly = 0) { outgoing.player.play() }
}
