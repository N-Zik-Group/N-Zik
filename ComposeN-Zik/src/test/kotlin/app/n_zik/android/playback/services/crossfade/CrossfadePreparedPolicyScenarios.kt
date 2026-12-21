package app.n_zik.android.playback.services.crossfade

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame

import app.n_zik.android.playback.services.streaming.CommittedExplicitMarker
import app.n_zik.android.core.database.Database
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.crossfade.CrossfadeAudioSessionTestFixtures.stubPreparedMarkerReads
import app.n_zik.android.core.settings.parentalControlEnabledKey
import app.n_zik.android.core.settings.preferences

@OptIn(ExperimentalCoroutinesApi::class)
internal fun PlayerServiceModernCrossfadeAudioSessionTest.recreatesForbiddenRemoteSource() {
    val outgoing = this.Target("aaaaaaaaaaa", 41)
    val allowed = this.Target("bbbbbbbbbbb", 42)
    val blocked = this.Target("ccccccccccc", 43)
    stubPreparedMarkerReads(Song.makePlaceholder(allowed.id).copy(title = "Allowed"))
    val items = listOf(outgoing, allowed, blocked).map { target ->
        MediaItem.Builder().setMediaId(target.id).setUri(target.id).setCustomCacheKey(target.id).build().also {
            every { target.player.currentMediaItem } returns it
        }
    }
    configureScheduledCrossfade(outgoing, allowed, blocked)
    every { playbackPlayers.createCrossfadeExoPlayer() } returns allowed.player
    every { allowed.player.currentTimeline } returns Timeline.EMPTY
    every { outgoing.player.currentPosition } answers { 95_000L + scheduler.currentTime }

    fun timeline(blockedWindow: Any): Timeline = mockk {
        val uids = listOf("outgoing-period", "allowed-period", blockedWindow)
        every { windowCount } returns items.size
        every { getNextWindowIndex(any(), any(), any()) } answers { (firstArg<Int>() + 1) % items.size }
        every { getWindow(any(), any()) } answers {
            val index = firstArg<Int>()
            secondArg<Timeline.Window>().apply {
                uid = uids[index]
                mediaItem = items[index]
                isPlaceholder = false
            }
        }
    }

    var currentTimeline = timeline("old-blocked-period")
    every { outgoing.player.currentTimeline } answers { currentTimeline }
    every { outgoing.player.removeMediaItems(2, 3) } answers {
        currentTimeline = timeline("without-blocked-period")
    }
    every { outgoing.player.addMediaItems(2, listOf(items.last())) } answers {
        currentTimeline = timeline("new-blocked-period")
    }
    service.policy.committedPlaybackMarkers = mapOf(
        outgoing.id to CommittedExplicitMarker.Unmarked,
        allowed.id to CommittedExplicitMarker.Unmarked,
        blocked.id to CommittedExplicitMarker.Explicit,
    )

    service.preparation.scheduleCrossfade()
    scheduler.runCurrent()
    assertSame(allowed.player, service.preparation.secondaryPlayer)

    service.preferences.edit().putBoolean(parentalControlEnabledKey, true).commit()
    service.onSharedPreferenceChanged(service.preferences, parentalControlEnabledKey)
    verify(exactly = 1) { outgoing.player.removeMediaItems(2, 3) }
    verify(exactly = 1) { outgoing.player.addMediaItems(2, listOf(items.last())) }
    assertSame(allowed.player, service.preparation.secondaryPlayer)

    currentTimeline = timeline("new-blocked-period")
    service.onTimelineChanged(currentTimeline, Player.TIMELINE_CHANGE_REASON_SOURCE_UPDATE)
    scheduler.advanceTimeBy(2_000L)
    scheduler.runCurrent()

    assertSame(allowed.player, service.player)
    verify(exactly = 1) { allowed.player.prepare() }
    verify(exactly = 0) { allowed.player.release() }
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun PlayerServiceModernCrossfadeAudioSessionTest.refusesProvisionallyMarkedSource() {
    val outgoing = this.Target("aaaaaaaaaaa", 41)
    val incoming = this.Target("bbbbbbbbbbb", 42)
    stubPreparedMarkerReads(Song.makePlaceholder(incoming.id).copy(title = "modified:Legacy rename"))
    val marked = MediaItem.Builder().setMediaId(incoming.id).setUri(incoming.id).setCustomCacheKey(incoming.id)
        .setMediaMetadata(MediaMetadata.Builder().setTitle("e:Explicit radio recommendation").build())
        .build()
    every { incoming.player.currentMediaItem } returns marked
    configureScheduledCrossfade(outgoing, incoming)
    every { playbackPlayers.createCrossfadeExoPlayer() } returns incoming.player
    every { outgoing.player.currentPosition } answers { 95_000L + scheduler.currentTime }
    service.policy.committedPlaybackMarkers = mapOf(incoming.id to CommittedExplicitMarker.Unmarked)

    service.preparation.scheduleCrossfade()
    scheduler.runCurrent()
    assertSame(incoming.player, service.preparation.secondaryPlayer)

    service.preferences.edit().putBoolean(parentalControlEnabledKey, true).commit()
    scheduler.advanceTimeBy(2_000L)
    scheduler.runCurrent()

    assertSame(outgoing.player, service.player)
    assertNull(service.preparation.secondaryPlayer)
    verify(exactly = 1) { incoming.player.release() }
    verify(exactly = 0) { incoming.player.play() }
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun PlayerServiceModernCrossfadeAudioSessionTest.refusesMarkerMissingFromObserver() {
    val outgoing = this.Target("aaaaaaaaaaa", 41)
    val incoming = this.Target("bbbbbbbbbbb", 42)
    val item = MediaItem.Builder().setMediaId(incoming.id).setUri(incoming.id).setCustomCacheKey(incoming.id)
        .setMediaMetadata(MediaMetadata.Builder().setTitle("Ordinary title").build())
        .build()
    every { incoming.player.currentMediaItem } returns item
    configureScheduledCrossfade(outgoing, incoming)
    every { playbackPlayers.createCrossfadeExoPlayer() } returns incoming.player
    every { outgoing.player.currentPosition } answers { 95_000L + scheduler.currentTime }
    service.preferences.edit().putBoolean(parentalControlEnabledKey, true).commit()
    service.policy.committedPlaybackMarkers = mapOf(incoming.id to CommittedExplicitMarker.Unmarked)
    stubPreparedMarkerReads(Song.makePlaceholder(incoming.id).copy(title = "modified:e:New mark"))

    service.preparation.scheduleCrossfade()
    scheduler.runCurrent()
    assertSame(incoming.player, service.preparation.secondaryPlayer)
    scheduler.advanceTimeBy(2_000L)
    scheduler.runCurrent()

    assertSame(outgoing.player, service.player)
    assertNull(service.preparation.secondaryPlayer)
    verify(exactly = 0) { incoming.player.play() }
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun PlayerServiceModernCrossfadeAudioSessionTest.releasesFailedPreload() {
    val outgoing = this.Target("aaaaaaaaaaa", 41)
    val failed = this.Target("bbbbbbbbbbb", 42)
    val replacement = this.Target(failed.id, 43)
    val item = MediaItem.Builder().setMediaId(failed.id).setUri(failed.id).setCustomCacheKey(failed.id)
        .setMediaMetadata(MediaMetadata.Builder().setTitle("Ordinary title").build()).build()
    every { failed.player.currentMediaItem } returns item
    every { replacement.player.currentMediaItem } returns item
    configureScheduledCrossfade(outgoing, failed)
    service.preferences.edit().putBoolean(parentalControlEnabledKey, true).commit()
    stubPreparedMarkerReads()
    val songs = Database.songTable
    coEvery { songs.findByIdsDirect(listOf(failed.id)) } throws IllegalStateException("Room unavailable")
    every { playbackPlayers.createCrossfadeExoPlayer() } returnsMany listOf(failed.player, replacement.player)
    var start = scheduler.currentTime
    every { outgoing.player.currentPosition } answers { 95_000L + scheduler.currentTime - start }

    service.preparation.scheduleCrossfade()
    scheduler.runCurrent()
    scheduler.advanceTimeBy(2_000L)
    scheduler.runCurrent()

    assertSame(outgoing.player, service.player)
    assertNull(service.preparation.secondaryPlayer)
    verify(exactly = 1) { failed.player.release() }
    verify(exactly = 0) { failed.player.play() }

    coEvery { songs.findByIdsDirect(listOf(failed.id)) } returns listOf(Song.makePlaceholder(failed.id).copy(title = "Allowed"))
    start = scheduler.currentTime
    service.preparation.scheduleCrossfade()
    scheduler.runCurrent()
    scheduler.advanceTimeBy(2_000L)
    scheduler.runCurrent()

    assertSame(replacement.player, service.player)
    verify(exactly = 0) { replacement.player.release() }
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun PlayerServiceModernCrossfadeAudioSessionTest.retainsReplacementAfterCancel() {
    val outgoing = this.Target("aaaaaaaaaaa", 41)
    val retired = this.Target("bbbbbbbbbbb", 42)
    val replacement = this.Target(retired.id, 43)
    val item = MediaItem.Builder().setMediaId(retired.id).setUri(retired.id).setCustomCacheKey(retired.id).build()
    every { retired.player.currentMediaItem } returns item
    every { replacement.player.currentMediaItem } returns item
    configureScheduledCrossfade(outgoing, retired)
    service.preferences.edit().putBoolean(parentalControlEnabledKey, true).commit()
    stubPreparedMarkerReads()
    val markers = CompletableDeferred<List<Song>>()
    val songs = Database.songTable
    coEvery { songs.findByIdsDirect(listOf(retired.id)) } coAnswers {
        withContext(NonCancellable) { markers.await() }
    }
    every { playbackPlayers.createCrossfadeExoPlayer() } returnsMany listOf(retired.player, replacement.player)
    var start = scheduler.currentTime
    every { outgoing.player.currentPosition } answers { 95_000L + scheduler.currentTime - start }

    service.preparation.scheduleCrossfade()
    scheduler.runCurrent()
    scheduler.advanceTimeBy(2_000L)
    scheduler.runCurrent()
    assertSame(retired.player, service.preparation.secondaryPlayer)

    start = scheduler.currentTime
    service.preparation.scheduleCrossfade()
    scheduler.runCurrent()
    markers.completeExceptionally(IllegalStateException("Delayed Room failure"))
    scheduler.runCurrent()

    assertSame(outgoing.player, service.player)
    assertSame(replacement.player, service.preparation.secondaryPlayer)
    verify(exactly = 1) { retired.player.release() }
    verify(exactly = 0) { replacement.player.release() }
    service.preparation.discardCrossfadePreparation()
}
