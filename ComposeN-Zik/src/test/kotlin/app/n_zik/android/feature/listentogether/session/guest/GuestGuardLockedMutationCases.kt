package app.n_zik.android.feature.listentogether.session.guest

import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals

import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock

@UnstableApi
internal object GuestGuardLockedMutationCases {
    private fun item() = item("video1")

    private fun item(id: String) = MediaItem.Builder().setMediaId(id).build()

    fun `locked queue ops are no-ops`(upstream: Player, guard: ListenTogetherGuestGuardPlayer, toasts: List<String>) {
        listenTogetherGuestLock.value = true
        guard.setMediaItems(listOf(item()))
        guard.setMediaItems(listOf(item()), true)
        guard.setMediaItems(listOf(item()), 0, 0L)
        guard.setMediaItem(item())
        guard.setMediaItem(item(), 0L)
        guard.setMediaItem(item(), true)
        guard.addMediaItem(item())
        guard.addMediaItem(0, item())
        guard.addMediaItems(listOf(item()))
        guard.addMediaItems(0, listOf(item()))
        guard.moveMediaItem(0, 1)
        guard.moveMediaItems(0, 1, 2)
        guard.replaceMediaItem(0, item())
        guard.replaceMediaItems(0, 1, listOf(item()))
        guard.removeMediaItem(0)
        guard.removeMediaItems(0, 1)
        guard.clearMediaItems()

        verify(exactly = 0) {
            upstream.setMediaItems(any())
            upstream.setMediaItems(any(), any())
            upstream.setMediaItems(any(), any(), any())
            upstream.setMediaItem(any())
            upstream.setMediaItem(any<MediaItem>(), any<Long>())
            upstream.setMediaItem(any<MediaItem>(), any<Boolean>())
            upstream.addMediaItem(any())
            upstream.addMediaItem(any(), any())
            upstream.addMediaItems(any())
            upstream.addMediaItems(any(), any())
            upstream.moveMediaItem(any(), any())
            upstream.moveMediaItems(any(), any(), any())
            upstream.replaceMediaItem(any(), any())
            upstream.replaceMediaItems(any(), any(), any())
            upstream.removeMediaItem(any())
            upstream.removeMediaItems(any(), any())
            upstream.clearMediaItems()
        }
        assertEquals(1, toasts.size)
    }

    fun `locked seek and track ops are no-ops`(upstream: Player, guard: ListenTogetherGuestGuardPlayer, toasts: List<String>) {
        listenTogetherGuestLock.value = true
        guard.seekTo(1234L)
        guard.seekTo(0, 1234L)
        guard.seekBack()
        guard.seekForward()
        guard.seekToDefaultPosition()
        guard.seekToDefaultPosition(0)
        guard.seekToNext()
        guard.seekToNextMediaItem()
        guard.seekToPrevious()
        guard.seekToPreviousMediaItem()

        verify(exactly = 0) {
            upstream.seekTo(any())
            upstream.seekTo(any(), any())
            upstream.seekBack()
            upstream.seekForward()
            upstream.seekToDefaultPosition()
            upstream.seekToDefaultPosition(any())
            upstream.seekToNext()
            upstream.seekToNextMediaItem()
            upstream.seekToPrevious()
            upstream.seekToPreviousMediaItem()
        }
        assertEquals(1, toasts.size)
    }

    fun `locked mode speed and stop ops are no-ops`(upstream: Player, guard: ListenTogetherGuestGuardPlayer, toasts: List<String>) {
        listenTogetherGuestLock.value = true
        guard.setRepeatMode(Player.REPEAT_MODE_ONE)
        guard.setShuffleModeEnabled(true)
        guard.setPlaybackParameters(PlaybackParameters(1.5f, 1f))
        guard.setPlaybackSpeed(1.5f)
        guard.stop()

        verify(exactly = 0) {
            upstream.setRepeatMode(any())
            upstream.setShuffleModeEnabled(any())
            upstream.setPlaybackParameters(any())
            upstream.setPlaybackSpeed(any())
            upstream.stop()
        }
        assertEquals(1, toasts.size)
    }

    fun `locked unlisted mutation ops are fail-closed no-ops`(upstream: Player, guard: ListenTogetherGuestGuardPlayer, toasts: List<String>) {
        // AD-2 fail-closed: every operation not explicitly listed as "passing" is blocked.
        // (Device volume is deliberately NOT on this list - it is a pass-through like

        // setVolume: a guest's own output volume is theirs, "volume stays available".)
        listenTogetherGuestLock.value = true
        guard.setTrackSelectionParameters(TrackSelectionParameters.DEFAULT)
        guard.setPlaylistMetadata(MediaMetadata.EMPTY)
        guard.setAudioAttributes(AudioAttributes.DEFAULT, false)

        verify(exactly = 0) {
            upstream.setTrackSelectionParameters(any())
            upstream.setPlaylistMetadata(any())
            upstream.setAudioAttributes(any(), any())
        }
        assertEquals(1, toasts.size)
    }
}
