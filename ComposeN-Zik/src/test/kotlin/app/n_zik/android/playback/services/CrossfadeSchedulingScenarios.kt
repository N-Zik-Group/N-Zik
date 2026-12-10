package app.n_zik.android.playback.services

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

import app.n_zik.android.playback.services.CrossfadeAudioSessionTestFixtures.field
import app.n_zik.android.utils.crossfadeDurationKey
import app.n_zik.android.utils.crossfadeEnabledKey
import app.n_zik.android.utils.crossfadeGaplessKey
import app.n_zik.android.utils.preferences

internal fun PlayerServiceModernCrossfadeAudioSessionTest.retainsPreloadAtUpdatedSpeed() {
    val outgoing = this.Target("A", 41)
    val incoming = this.Target("B", 42)
    val replacement = this.Target("B", 43).apply { state = Player.STATE_BUFFERING }
    configureScheduledCrossfade(outgoing, incoming)
    every { service["createCrossfadeExoPlayer"]() } returnsMany listOf(incoming.player, replacement.player)

    every { outgoing.player.currentPosition } returns 98_000L
    invoke("scheduleCrossfade")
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
    invoke("scheduleCrossfade")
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
    assertSame(incoming.player, field("secondaryPlayer").get(service))
    verify(exactly = 0) { service.onMediaItemTransition(any(), any()) }

    scheduler.advanceTimeBy(1L)
    scheduler.runCurrent()
    assertSame(incoming.player, service.player)
    assertNull(field("secondaryPlayer").get(service))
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
    every { service["createCrossfadeExoPlayer"]() } returnsMany listOf(preloaded.player, replacement.player)
    every { outgoing.player.currentPosition } returns 95_000L

    invoke("scheduleCrossfade")
    scheduler.runCurrent()
    verify(exactly = 1) { preloaded.player.prepare() }

    every { outgoing.player.nextMediaItemIndex } returns 2
    every { outgoing.player.currentPosition } returns 98_000L
    outgoing.speed = PlaybackParameters(2f)
    service.onPlaybackParametersChanged(outgoing.speed)
    scheduler.advanceTimeBy(3_000L)
    scheduler.runCurrent()

    assertSame(outgoing.player, service.player)
    assertNull(field("secondaryPlayer").get(service))
    verify(exactly = 1) { preloaded.player.release() }
    verify(exactly = 0) { replacement.player.prepare() }
}

internal fun PlayerServiceModernCrossfadeAudioSessionTest.releasesPendingPlayerWhenDisabled() {
    val outgoing = this.Target("A", 41)
    val incoming = this.Target("B", 42)
    configureScheduledCrossfade(outgoing, incoming)
    every { service["createCrossfadeExoPlayer"]() } returns incoming.player
    every { outgoing.player.currentPosition } answers { 95_000L + scheduler.currentTime }

    invoke("scheduleCrossfade")
    scheduler.runCurrent()
    assertSame(incoming.player, field("secondaryPlayer").get(service))

    val preferences = service.preferences
    preferences.edit().putBoolean(crossfadeEnabledKey, false).commit()
    service.onSharedPreferenceChanged(preferences, crossfadeEnabledKey)
    assertNull(field("secondaryPlayer").get(service))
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
    every { service["createCrossfadeExoPlayer"]() } returns incoming.player
    every { outgoing.player.currentPosition } answers { 95_000L + scheduler.currentTime }

    invoke("scheduleCrossfade")
    scheduler.runCurrent()
    assertSame(incoming.player, field("secondaryPlayer").get(service))

    val preferences = service.preferences
    preferences.edit().putInt(crossfadeDurationKey, 1_000).commit()
    service.onSharedPreferenceChanged(preferences, crossfadeDurationKey)
    scheduler.runCurrent()
    scheduler.advanceTimeBy(2_000L)
    scheduler.runCurrent()
    assertSame(outgoing.player, service.player)
    assertSame(incoming.player, field("secondaryPlayer").get(service))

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
    every { service["createCrossfadeExoPlayer"]() } returns incoming.player
    every { outgoing.player.currentPosition } answers { 95_000L + scheduler.currentTime }

    invoke("scheduleCrossfade")
    scheduler.runCurrent()
    assertSame(incoming.player, field("secondaryPlayer").get(service))
    // This fixture calls preference callbacks explicitly. Leave the callback pending here.
    service.preferences.edit().putBoolean(crossfadeGaplessKey, true).commit()
    scheduler.advanceTimeBy(2_000L)
    scheduler.runCurrent()

    assertSame(outgoing.player, service.player)
    assertNull(field("secondaryPlayer").get(service))
    verify(exactly = 1) { incoming.player.release() }
    verify(exactly = 0) { service.onMediaItemTransition(any(), any()) }
}

internal fun PlayerServiceModernCrossfadeAudioSessionTest.keepsPrimaryPlayingWhenPreloadBuffers() {
    val outgoing = this.Target("A", 41)
    val incoming = this.Target("B", 42).apply { state = Player.STATE_BUFFERING }
    configureScheduledCrossfade(outgoing, incoming)
    every { service["createCrossfadeExoPlayer"]() } returns incoming.player
    every { outgoing.player.currentPosition } answers { 96_000L + scheduler.currentTime }

    invoke("scheduleCrossfade")
    scheduler.runCurrent()
    verify(exactly = 1) { incoming.player.prepare() }
    scheduler.advanceTimeBy(1_000L)
    scheduler.runCurrent()

    assertSame(outgoing.player, service.player)
    assertNull(field("secondaryPlayer").get(service))
    assertFalse(field("isCrossfading").getBoolean(service))
    assertTrue(outgoing.player.isPlaying)
    verify(exactly = 0) { outgoing.player.pauseAtEndOfMediaItems = true }
    verify(exactly = 1) { incoming.player.release() }
    verify(exactly = 0) { service.onMediaItemTransition(any(), any()) }
}
