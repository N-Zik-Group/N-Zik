package app.n_zik.android.playback.services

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

import app.n_zik.android.core.database.Database
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.CrossfadeAudioSessionTestFixtures.field
import app.n_zik.android.playback.services.CrossfadeAudioSessionTestFixtures.stubPreparedMarkerReads
import app.n_zik.android.utils.parentalControlEnabledKey
import app.n_zik.android.utils.preferences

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
    every { service["createCrossfadeExoPlayer"]() } returns allowed.player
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
    field("committedPlaybackMarkers").set(service, mapOf(
        outgoing.id to CommittedExplicitMarker.Unmarked,
        allowed.id to CommittedExplicitMarker.Unmarked,
        blocked.id to CommittedExplicitMarker.Explicit,
    ))

    invoke("scheduleCrossfade")
    scheduler.runCurrent()
    assertSame(allowed.player, field("secondaryPlayer").get(service))

    service.preferences.edit().putBoolean(parentalControlEnabledKey, true).commit()
    service.onSharedPreferenceChanged(service.preferences, parentalControlEnabledKey)
    verify(exactly = 1) { outgoing.player.removeMediaItems(2, 3) }
    verify(exactly = 1) { outgoing.player.addMediaItems(2, listOf(items.last())) }
    assertSame(allowed.player, field("secondaryPlayer").get(service))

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
    every { service["createCrossfadeExoPlayer"]() } returns incoming.player
    every { outgoing.player.currentPosition } answers { 95_000L + scheduler.currentTime }
    field("committedPlaybackMarkers").set(service, mapOf(incoming.id to CommittedExplicitMarker.Unmarked))

    invoke("scheduleCrossfade")
    scheduler.runCurrent()
    assertSame(incoming.player, field("secondaryPlayer").get(service))

    service.preferences.edit().putBoolean(parentalControlEnabledKey, true).commit()
    scheduler.advanceTimeBy(2_000L)
    scheduler.runCurrent()

    assertSame(outgoing.player, service.player)
    assertNull(field("secondaryPlayer").get(service))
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
    every { service["createCrossfadeExoPlayer"]() } returns incoming.player
    every { outgoing.player.currentPosition } answers { 95_000L + scheduler.currentTime }
    service.preferences.edit().putBoolean(parentalControlEnabledKey, true).commit()
    field("committedPlaybackMarkers").set(service, mapOf(incoming.id to CommittedExplicitMarker.Unmarked))
    stubPreparedMarkerReads(Song.makePlaceholder(incoming.id).copy(title = "modified:e:New mark"))

    invoke("scheduleCrossfade")
    scheduler.runCurrent()
    assertSame(incoming.player, field("secondaryPlayer").get(service))
    scheduler.advanceTimeBy(2_000L)
    scheduler.runCurrent()

    assertSame(outgoing.player, service.player)
    assertNull(field("secondaryPlayer").get(service))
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
    every { service["createCrossfadeExoPlayer"]() } returnsMany listOf(failed.player, replacement.player)
    var start = scheduler.currentTime
    every { outgoing.player.currentPosition } answers { 95_000L + scheduler.currentTime - start }

    invoke("scheduleCrossfade")
    scheduler.runCurrent()
    scheduler.advanceTimeBy(2_000L)
    scheduler.runCurrent()

    assertSame(outgoing.player, service.player)
    assertNull(field("secondaryPlayer").get(service))
    verify(exactly = 1) { failed.player.release() }
    verify(exactly = 0) { failed.player.play() }

    coEvery { songs.findByIdsDirect(listOf(failed.id)) } returns listOf(Song.makePlaceholder(failed.id).copy(title = "Allowed"))
    start = scheduler.currentTime
    invoke("scheduleCrossfade")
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
    every { service["createCrossfadeExoPlayer"]() } returnsMany listOf(retired.player, replacement.player)
    var start = scheduler.currentTime
    every { outgoing.player.currentPosition } answers { 95_000L + scheduler.currentTime - start }

    invoke("scheduleCrossfade")
    scheduler.runCurrent()
    scheduler.advanceTimeBy(2_000L)
    scheduler.runCurrent()
    assertSame(retired.player, field("secondaryPlayer").get(service))

    start = scheduler.currentTime
    invoke("scheduleCrossfade")
    scheduler.runCurrent()
    markers.completeExceptionally(IllegalStateException("Delayed Room failure"))
    scheduler.runCurrent()

    assertSame(outgoing.player, service.player)
    assertSame(replacement.player, field("secondaryPlayer").get(service))
    verify(exactly = 1) { retired.player.release() }
    verify(exactly = 0) { replacement.player.release() }
    invoke("discardCrossfadePreparation")
}
