package app.n_zik.android.feature.listentogether.session.playback.sync

import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import io.mockk.every
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import app.n_zik.android.feature.listentogether.session.playback.sync.GuestLocalPauseSyncTestBase.Companion.TRACK_ID
import app.n_zik.android.feature.listentogether.session.ListenTogetherManager
import app.n_zik.android.feature.listentogether.session.playback.ListenTogetherPlayerBridge
import app.n_zik.android.feature.listentogether.session.transport.ListenTogetherEvent
import app.n_zik.android.feature.listentogether.session.transport.PlaybackActionPayload
import app.n_zik.android.feature.listentogether.session.transport.PlaybackActions
import app.n_zik.android.feature.listentogether.session.transport.SyncStatePayload
import app.n_zik.android.feature.listentogether.session.transport.TrackInfo
import app.n_zik.android.feature.listentogether.session.transport.queue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
internal class GuestLocalPauseSyncTest : GuestLocalPauseSyncTestBase() {
    @Test
    fun `guest play intent resyncs to the host position`() {
        every { client.isInRoom } returns true
        every { client.isHost } returns false

        newManager().guestPlayPause(true)

        verify { client.requestSync() }
    }

    @Test
    fun `guest pause intent does not request a sync (stays paused locally)`() {
        every { client.isInRoom } returns true
        every { client.isHost } returns false

        newManager().guestPlayPause(false)

        verify(exactly = 0) { client.requestSync() }
    }

    @Test
    fun `host play intent is ignored (host is the source of truth)`() {
        every { client.isInRoom } returns true
        every { client.isHost } returns true

        newManager().guestPlayPause(true)

        verify(exactly = 0) { client.requestSync() }
    }

    @Test
    fun `out-of-room play intent is ignored`() {
        every { client.isInRoom } returns false
        every { client.isHost } returns false

        newManager().guestPlayPause(true)

        verify(exactly = 0) { client.requestSync() }
    }

    @Test
    fun `host sync state while buffering does not resume a locally-paused guest`() {
        every { client.isInRoom } returns true
        every { client.isHost } returns false

        val manager = newManager()
        manager.guestPlayPause(false) // the guest paused locally

        // The guest is buffering the host's new track (CHANGE_TRACK path).
        setPrivate(guestPlayback(manager), "bufferingTrackId", TRACK_ID)
        invokePrivate(guestPlayback(manager), "handleSyncState", hostPlayingState(), false)

        val pending = readPrivate(guestPlayback(manager), "pendingSyncState")
        assertNotNull("a pending sync state must have been stored", pending)
        assertFalse(
            "the host's isPlaying=true must not replace the pending state of a locally-paused guest",
            (pending as SyncStatePayload).isPlaying,
        )
    }

    @Test
    fun `host sync state while buffering keeps playing a non-paused guest`() {
        every { client.isInRoom } returns true
        every { client.isHost } returns false

        val manager = newManager()

        setPrivate(guestPlayback(manager), "bufferingTrackId", TRACK_ID)
        invokePrivate(guestPlayback(manager), "handleSyncState", hostPlayingState(), false)

        val pending = readPrivate(guestPlayback(manager), "pendingSyncState")
        assertNotNull("a pending sync state must have been stored", pending)
        assertTrue("a non-paused guest must keep the host's playing state", (pending as SyncStatePayload).isPlaying)
    }

    @Test
    fun `buffer completion does not resume a guest who paused during the buffer wait`() {
        every { client.isInRoom } returns true
        every { client.isHost } returns false

        val manager = newManager()

        // The guest is buffering the host's new track (CHANGE_TRACK path); the host is playing,
        // so the pending sync state is captured with isPlaying = true.
        setPrivate(guestPlayback(manager), "bufferingTrackId", TRACK_ID)
        invokePrivate(guestPlayback(manager), "handleSyncState", hostPlayingState(), false)
        val pending = readPrivate(guestPlayback(manager), "pendingSyncState") as SyncStatePayload
        assertTrue("the pending state must capture the host's playing state", pending.isPlaying)

        // The guest pauses AFTER the pending state was captured (the buffer-wait window).
        manager.guestPlayPause(false)

        // The buffer completes -> the pending sync is applied.
        setPrivate(guestPlayback(manager), "bufferCompleteReceivedForTrack", TRACK_ID)
        guestPlayback(manager).applyPendingSyncIfReady()

        verify(exactly = 0) { mockPlayer.play() }
    }

    @Test
    fun `buffer completion resumes a non-paused guest at the host position`() {
        every { client.isInRoom } returns true
        every { client.isHost } returns false

        val manager = newManager()

        setPrivate(guestPlayback(manager), "bufferingTrackId", TRACK_ID)
        invokePrivate(guestPlayback(manager), "handleSyncState", hostPlayingState(), false)

        setPrivate(guestPlayback(manager), "bufferCompleteReceivedForTrack", TRACK_ID)
        guestPlayback(manager).applyPendingSyncIfReady()

        verify(exactly = 1) { mockPlayer.play() }
    }

    //    sync paths (handlePlaybackSync PLAY branch + applyPlaybackState) and the empty
    //    SYNC_QUEUE host-cleanup propagation, previously unverified. ────────────────────────

    @Test
    fun `host PLAY does not resume a locally-paused guest (position synced only)`() {
        every { client.isInRoom } returns true
        every { client.isHost } returns false

        val manager = newManager()
        manager.guestPlayPause(false) // the guest paused locally

        // The guest is on the same track as the host, paused:
        every { mockPlayer.currentMediaItem } returns MediaItem.Builder().setMediaId(TRACK_ID).build()
        every { mockPlayer.playWhenReady } returns false
        every { mockPlayer.currentPosition } returns 0L
        every { client.positionAtServerTime(any(), any(), any()) } returns 100_000L

        guestPlayback(manager).handlePlaybackSync(
            PlaybackActionPayload(action = PlaybackActions.PLAY, trackId = TRACK_ID, position = 5000L, serverTime = 1234L),
        )

        // The host's PLAY (skip / resume / heartbeat) syncs the position but must NOT resume
        // the locally-paused guest - the reported user bug on its most common path:
        verify { mockPlayer.seekTo(100_000L) }
        verify(exactly = 0) { mockPlayer.play() }
    }

    @Test
    fun `full state sync does not resume a locally-paused guest (applyPlaybackState)`() {
        every { client.isInRoom } returns true
        every { client.isHost } returns false

        val manager = newManager()
        manager.guestPlayPause(false) // the guest paused locally

        // Manual sync / reconnect: the host state says "playing", the guest must stay paused:
        guestPlayback(manager).applyPlaybackState(track(), true, 5000L, emptyList(), 0L, false)
        shadowOf(Looper.getMainLooper()).idle()

        verify { mockPlayer.pause() }
        verify(exactly = 0) { mockPlayer.play() }
        val pending = readPrivate(guestPlayback(manager), "pendingSyncState") as SyncStatePayload
        assertFalse(
            "a locally-paused guest must stay paused in the pending sync state",
            pending.isPlaying,
        )
    }

    @Test
    fun `room creation publishes track before play and its listener immediately publishes an empty queue`() {
        every { client.isInRoom } returns true
        every { client.isHost } returns true
        every { mockPlayer.currentMediaItem } returns MediaItem.Builder().setMediaId(TRACK_ID).build()
        every { mockPlayer.playWhenReady } returns true
        every { mockPlayer.duration } returns 10_000L
        every { mockPlayer.currentPosition } returns 100L
        val listener = slot<Player.Listener>()
        every { mockPlayer.addListener(capture(listener)) } returns Unit

        val manager = newManager()
        val handleEvent = ListenTogetherManager::class.java
            .getDeclaredMethod("handleEvent", ListenTogetherEvent::class.java)
            .apply { isAccessible = true }
        try {
            handleEvent.invoke(manager, ListenTogetherEvent.RoomCreated("ROOM", "host"))
            val track = requireNotNull(ListenTogetherPlayerBridge.currentTrackInfo())
            verifyOrder {
                client.sendPlaybackAction(
                    PlaybackActions.CHANGE_TRACK,
                    trackInfo = track,
                    queue = ListenTogetherPlayerBridge.upcomingQueue.value,
                )
                client.sendPlaybackAction(PlaybackActions.PLAY, trackId = TRACK_ID, position = 100L)
            }

            listener.captured.onMediaItemTransition(null, Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)

            verify(exactly = 1) { client.sendPlaybackAction(PlaybackActions.SYNC_QUEUE, queue = emptyList()) }
        } finally {
            invokePrivate(manager, "cleanup")
        }
    }

    @Test
    fun `empty SYNC_QUEUE clears, pauses and resets the sync state machine`() {
        every { client.isInRoom } returns true
        every { client.isHost } returns false

        val manager = newManager()

        // Stale pre-clean sync state (the host was mid-track-change when it cleaned):
        setPrivate(guestPlayback(manager), "pendingSyncState", hostPlayingState())
        setPrivate(guestPlayback(manager), "bufferingTrackId", TRACK_ID)
        setPrivate(guestPlayback(manager), "bufferCompleteReceivedForTrack", TRACK_ID)

        guestPlayback(manager).handlePlaybackSync(
            PlaybackActionPayload(action = PlaybackActions.SYNC_QUEUE, queue = emptyList()),
        )

        // The host's clean is mirrored on the guest's player:
        verify { mockPlayer.clearMediaItems() }
        verify { mockPlayer.pause() }
        // and the sync state machine is reset (a stale pending sync / buffer-complete flag
        // would let applyPendingSyncIfReady fire early on a same-track restart):
        assertNull(readPrivate(guestPlayback(manager), "pendingSyncState"))
        assertNull(readPrivate(guestPlayback(manager), "bufferingTrackId"))
        assertNull(readPrivate(guestPlayback(manager), "bufferCompleteReceivedForTrack"))
    }

    @Test
    fun `legacy queue sync keeps the guest track and its position`() {
        val firstTrack = TrackInfo(id = "track-2", title = "first", artist = "artist", duration = 0L)
        val position = 12_345L
        every { mockPlayer.currentMediaItem } returns MediaItem.Builder().setMediaId(TRACK_ID).build()
        every { mockPlayer.currentPosition } returns position
        every { mockPlayer.isPlaying } returns false

        guestPlayback(newManager()).handlePlaybackSync(
            PlaybackActionPayload(action = PlaybackActions.SYNC_QUEUE, queue = listOf(firstTrack, track()), revision = 0L),
        )

        verify(exactly = 1) {
            mockPlayer.setMediaItems(
                match { items -> items.map { it.mediaId } == listOf(firstTrack.id, TRACK_ID) },
                1,
                position,
            )
        }
        verify(exactly = 0) { mockPlayer.play() }
    }

}
