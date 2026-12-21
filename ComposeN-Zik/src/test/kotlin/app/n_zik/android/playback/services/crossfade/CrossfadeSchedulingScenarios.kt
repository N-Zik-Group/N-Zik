package app.n_zik.android.playback.services.crossfade

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import io.mockk.every
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue

import app.n_zik.android.core.settings.crossfadeDurationKey
import app.n_zik.android.core.settings.crossfadeEnabledKey
import app.n_zik.android.core.settings.crossfadeGaplessKey
import app.n_zik.android.core.settings.preferences

internal fun PlayerServiceModernCrossfadeAudioSessionTest.retainsPreloadAtUpdatedSpeed() {
    val outgoing = this.Target("A", 41)
    val incoming = this.Target("B", 42)
    val replacement = this.Target("B", 43).apply { state = Player.STATE_BUFFERING }
    configureScheduledCrossfade(outgoing, incoming)
    every { playbackPlayers.createCrossfadeExoPlayer() } returnsMany listOf(incoming.player, replacement.player)

    every { outgoing.player.currentPosition } returns 98_000L
    service.preparation.scheduleCrossfade()
    scheduler.runCurrent()
    outgoing.speed = PlaybackParameters(0.5f)
    service.onPlaybackParametersChanged(outgoing.speed)
    scheduler.runCurrent()
    assertSame(outgoing.player, service.player)
    verify(exactly = 0) { incoming.player.prepare() }

    var positionAtChange = 95_000L
    var speedChangedAt = scheduler.currentTime
    every { outgoing.player.currentPosition } answers {
        positionAtChange + ((scheduler.currentTime - speedChangedAt) * outgoing.speed.speed).toLong()
    }
    service.preparation.scheduleCrossfade()
    scheduler.runCurrent()
    verify(exactly = 1) { incoming.player.prepare() }
    scheduler.advanceTimeBy(1_000)
    positionAtChange = 95_500L
    speedChangedAt = scheduler.currentTime
    outgoing.speed = PlaybackParameters(2f)
    service.onPlaybackParametersChanged(outgoing.speed)
    scheduler.runCurrent()
    scheduler.advanceTimeBy(749L)
    scheduler.runCurrent()
    assertSame(outgoing.player, service.player)
    assertSame(incoming.player, service.preparation.secondaryPlayer)
    verify(exactly = 0) { service.onMediaItemTransition(any(), any()) }

    scheduler.advanceTimeBy(1L)
    scheduler.runCurrent()
    assertSame(incoming.player, service.player)
    assertNull(service.preparation.secondaryPlayer)
    assertEquals(outgoing.speed, incoming.speed)
    scheduler.advanceTimeBy(4_000L)
    scheduler.runCurrent()
    assertSame(incoming.player, service.player)
    verify(exactly = 1) { incoming.player.prepare() }
    verify(exactly = 0) { incoming.player.release() }
    verify(exactly = 0) { replacement.player.prepare() }
    val incomingItem = incoming.player.currentMediaItem
    verify(exactly = 1) { service.onMediaItemTransition(incomingItem, Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) }
}

internal fun PlayerServiceModernCrossfadeAudioSessionTest.releasesPreloadWithChangedQueueTarget() {
    val outgoing = this.Target("A", 41)
    val preloaded = this.Target("B", 42)
    val replacement = this.Target("C", 43)
    configureScheduledCrossfade(outgoing, preloaded, replacement)
    every { playbackPlayers.createCrossfadeExoPlayer() } returnsMany listOf(preloaded.player, replacement.player)
    every { outgoing.player.currentPosition } returns 95_000L

    service.preparation.scheduleCrossfade()
    scheduler.runCurrent()
    verify(exactly = 1) { preloaded.player.prepare() }

    every { outgoing.player.nextMediaItemIndex } returns 2
    every { outgoing.player.currentPosition } returns 98_000L
    outgoing.speed = PlaybackParameters(2f)
    service.onPlaybackParametersChanged(outgoing.speed)
    scheduler.advanceTimeBy(3_000L)
    scheduler.runCurrent()

    assertSame(outgoing.player, service.player)
    assertNull(service.preparation.secondaryPlayer)
    verify(exactly = 1) { preloaded.player.release() }
    verify(exactly = 0) { replacement.player.prepare() }
}

internal fun PlayerServiceModernCrossfadeAudioSessionTest.releasesPendingPlayerWhenDisabled() {
    val outgoing = this.Target("A", 41)
    val incoming = this.Target("B", 42)
    configureScheduledCrossfade(outgoing, incoming)
    every { playbackPlayers.createCrossfadeExoPlayer() } returns incoming.player
    every { outgoing.player.currentPosition } answers { 95_000L + scheduler.currentTime }

    service.preparation.scheduleCrossfade()
    scheduler.runCurrent()
    assertSame(incoming.player, service.preparation.secondaryPlayer)

    val preferences = service.preferences
    preferences.edit().putBoolean(crossfadeEnabledKey, false).commit()
    service.onSharedPreferenceChanged(preferences, crossfadeEnabledKey)
    assertNull(service.preparation.secondaryPlayer)
    scheduler.advanceTimeBy(3_000L)
    scheduler.runCurrent()

    assertSame(outgoing.player, service.player)
    assertTrue(outgoing.player.isPlaying)
    verify(exactly = 1) { incoming.player.release() }
    verify(exactly = 0) { outgoing.player.release() }
    verify(exactly = 0) { service.onMediaItemTransition(any(), any()) }
}

internal fun PlayerServiceModernCrossfadeAudioSessionTest.movesPendingTriggerWhenDurationChanges() {
    val outgoing = this.Target("A", 41)
    val incoming = this.Target("B", 42)
    configureScheduledCrossfade(outgoing, incoming)
    every { playbackPlayers.createCrossfadeExoPlayer() } returns incoming.player
    every { outgoing.player.currentPosition } answers { 95_000L + scheduler.currentTime }

    service.preparation.scheduleCrossfade()
    scheduler.runCurrent()
    assertSame(incoming.player, service.preparation.secondaryPlayer)

    val preferences = service.preferences
    preferences.edit().putInt(crossfadeDurationKey, 1_000).commit()
    service.onSharedPreferenceChanged(preferences, crossfadeDurationKey)
    scheduler.runCurrent()
    scheduler.advanceTimeBy(2_000L)
    scheduler.runCurrent()
    assertSame(outgoing.player, service.player)
    assertSame(incoming.player, service.preparation.secondaryPlayer)

    scheduler.advanceTimeBy(2_000L)
    scheduler.runCurrent()
    assertSame(incoming.player, service.player)
    verify(exactly = 1) { incoming.player.prepare() }
    verify(exactly = 0) { incoming.player.release() }
}

internal fun PlayerServiceModernCrossfadeAudioSessionTest.checksGaplessBeforePreferenceCallback() {
    val outgoing = this.Target("A", 41)
    val incoming = this.Target("B", 42)
    val sameAlbum = MediaMetadata.Builder().setAlbumTitle("Album").build()
    every { outgoing.player.currentMediaItem } returns
        MediaItem.Builder().setMediaId("A").setMediaMetadata(sameAlbum).build()
    every { incoming.player.currentMediaItem } returns
        MediaItem.Builder().setMediaId("B").setMediaMetadata(sameAlbum).build()
    configureScheduledCrossfade(outgoing, incoming)
    every { playbackPlayers.createCrossfadeExoPlayer() } returns incoming.player
    every { outgoing.player.currentPosition } answers { 95_000L + scheduler.currentTime }

    service.preparation.scheduleCrossfade()
    scheduler.runCurrent()
    assertSame(incoming.player, service.preparation.secondaryPlayer)
    // This fixture calls preference callbacks explicitly. Leave the callback pending here.
    service.preferences.edit().putBoolean(crossfadeGaplessKey, true).commit()
    scheduler.advanceTimeBy(2_000L)
    scheduler.runCurrent()

    assertSame(outgoing.player, service.player)
    assertNull(service.preparation.secondaryPlayer)
    verify(exactly = 1) { incoming.player.release() }
    verify(exactly = 0) { service.onMediaItemTransition(any(), any()) }
}

internal fun PlayerServiceModernCrossfadeAudioSessionTest.keepsPrimaryPlayingWhenPreloadBuffers() {
    val outgoing = this.Target("A", 41)
    val incoming = this.Target("B", 42).apply { state = Player.STATE_BUFFERING }
    configureScheduledCrossfade(outgoing, incoming)
    every { playbackPlayers.createCrossfadeExoPlayer() } returns incoming.player
    every { outgoing.player.currentPosition } answers { 96_000L + scheduler.currentTime }

    service.preparation.scheduleCrossfade()
    scheduler.runCurrent()
    verify(exactly = 1) { incoming.player.prepare() }
    scheduler.advanceTimeBy(1_000L)
    scheduler.runCurrent()

    assertSame(outgoing.player, service.player)
    assertNull(service.preparation.secondaryPlayer)
    assertFalse(service.crossfade.isCrossfading)
    assertTrue(outgoing.player.isPlaying)
    verify(exactly = 0) { outgoing.player.pauseAtEndOfMediaItems = true }
    verify(exactly = 1) { incoming.player.release() }
    verify(exactly = 0) { service.onMediaItemTransition(any(), any()) }
}
