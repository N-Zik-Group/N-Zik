package app.n_zik.android.listentogether

import android.app.Application
import android.content.Context

import androidx.media3.common.MediaItem

import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player

import androidx.media3.common.util.UnstableApi
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.After
import org.junit.jupiter.api.Assertions.assertEquals


import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Policy matrix for [ListenTogetherGuestGuardPlayer]
 * (spec-listen-together-guest-lock-hardening, spine AD-2/AD-3/AD-6):
 * locked/unlocked x operation, fail-closed default, and the throttled blocked-toast.
 * The upstream is a fake [Player] (mockk) — the guard itself holds no lock state, so the
 * tests flip [listenTogetherGuestLock] directly on the same guard instance.
 */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class ListenTogetherGuestGuardPlayerTest {

    private val upstream = mockk<Player>(relaxed = true)
    private val context = mockk<Context>(relaxed = true)
    private val toasts = mutableListOf<String>()
    private var now = 0L
    private lateinit var guard: ListenTogetherGuestGuardPlayer

    @Before
    fun setup() {
        toasts.clear()
        now = 0L
        every { context.getString(any()) } returns "The host controls playback"
        guard = ListenTogetherGuestGuardPlayer(
            upstream = upstream,
            appContext = context,
            clock = { now },
            toastSink = { message -> toasts.add(message) },
        )
        listenTogetherGuestLock.value = false
    }

    @After
    fun teardown() {
        listenTogetherGuestLock.value = false
    }

    private fun item() = item("video1")

    private fun item(id: String) = MediaItem.Builder().setMediaId(id).build()

    // ── Locked: AD-2 matrix ops are no-ops ─────────────────────────────────────────────

    @Test
    fun `locked queue ops are no-ops`() = GuestGuardLockedMutationCases.`locked queue ops are no-ops`(upstream, guard, toasts)

    @Test
    fun `locked seek and track ops are no-ops`() = GuestGuardLockedMutationCases.`locked seek and track ops are no-ops`(upstream, guard, toasts)

    @Test
    fun `locked mode speed and stop ops are no-ops`() = GuestGuardLockedMutationCases.`locked mode speed and stop ops are no-ops`(upstream, guard, toasts)

    @Test
    fun `locked unlisted mutation ops are fail-closed no-ops`() = GuestGuardLockedMutationCases.`locked unlisted mutation ops are fail-closed no-ops`(upstream, guard, toasts)

    // ── Locked: play/pause/volume/queries still pass through ──────────────────────────

    @Test
    fun `locked play pause prepare and volume still delegate`() {
        listenTogetherGuestLock.value = true
        guard.play()
        guard.pause()
        guard.prepare()
        guard.setPlayWhenReady(false)
        guard.setVolume(0.5f)
        guard.mute()
        guard.unmute()

        verify {
            upstream.play()
            upstream.pause()
            upstream.prepare()
            upstream.setPlayWhenReady(false)
            upstream.setVolume(0.5f)
            upstream.mute()
            upstream.unmute()
        }
        assertTrue(toasts.isEmpty())
    }

    @Suppress("DEPRECATION")
    @Test
    fun `locked device volume still delegates (a guest's own output stays theirs)`() {
        // Review finding: the device-volume MediaSession commands were hidden + blocked,
        // exceeding the spec's "volume stays available" scope — device volume is pass-through

        // like setVolume and never desynchronizes the room.
        listenTogetherGuestLock.value = true
        guard.setDeviceVolume(42)
        guard.setDeviceVolume(42, 0)
        guard.increaseDeviceVolume()
        guard.increaseDeviceVolume(0)
        guard.decreaseDeviceVolume()
        guard.decreaseDeviceVolume(0)
        guard.setDeviceMuted(true)
        guard.setDeviceMuted(true, 0)

        verify {
            upstream.setDeviceVolume(42)
            upstream.setDeviceVolume(42, 0)
            upstream.increaseDeviceVolume()
            upstream.increaseDeviceVolume(0)
            upstream.decreaseDeviceVolume()
            upstream.decreaseDeviceVolume(0)
            upstream.setDeviceMuted(true)
            upstream.setDeviceMuted(true, 0)
        }
        assertTrue(toasts.isEmpty(), "device volume is a pass-through op — no blocked toast")
    }

    @Test
    fun `locked readers still delegate`() {
        every { upstream.currentPosition } returns 42L
        every { upstream.duration } returns 100L
        every { upstream.isPlaying } returns true
        every { upstream.currentMediaItem } returns item()

        listenTogetherGuestLock.value = true

        assertEquals(42L, guard.currentPosition)
        assertEquals(100L, guard.duration)
        assertTrue(guard.isPlaying)
        assertEquals("video1", guard.currentMediaItem?.mediaId)
        assertTrue(toasts.isEmpty())
    }

    // ── Unlocked: full delegation, no toast ────────────────────────────────────────────

    @Test
    fun `unlocked ops delegate to the upstream player`() {
        listenTogetherGuestLock.value = false
        guard.seekTo(1234L)
        guard.seekToNextMediaItem()
        guard.setRepeatMode(Player.REPEAT_MODE_ONE)
        guard.setShuffleModeEnabled(true)
        guard.setPlaybackParameters(PlaybackParameters(1.5f, 1f))
        guard.addMediaItems(listOf(item()))
        guard.stop()

        verify {
            upstream.seekTo(1234L)
            upstream.seekToNextMediaItem()
            upstream.setRepeatMode(Player.REPEAT_MODE_ONE)
            upstream.setShuffleModeEnabled(true)
            upstream.setPlaybackParameters(PlaybackParameters(1.5f, 1f))
            upstream.addMediaItems(listOf(item()))
            upstream.stop()
        }
        assertTrue(toasts.isEmpty())
    }

    // ── AD-3: lock re-read on every call, no cache, no re-creation ─────────────────────

    @Test
    fun `lock state is re-read on every call on the same guard instance`() {
        listenTogetherGuestLock.value = true
        guard.seekTo(100L)
        verify(exactly = 0) { upstream.seekTo(any()) }

        // Same guard instance, no re-creation — only the shared State changed.
        listenTogetherGuestLock.value = false
        guard.seekTo(200L)
        verify(exactly = 1) { upstream.seekTo(200L) }

        listenTogetherGuestLock.value = true
        guard.seekTo(300L)
        verify(exactly = 0) { upstream.seekTo(300L) }
    }

    // ── Throttled toast ─────────────────────────────────────────────────────────────────

    @Test
    fun `blocked ops toast at most once per throttle window`() {
        listenTogetherGuestLock.value = true
        guard.seekTo(0L)
        guard.seekTo(0L)
        guard.seekToNext()
        guard.stop()
        assertEquals(1, toasts.size, "first blocked op toasts, the rest within the window are throttled")
        assertEquals("The host controls playback", toasts.first())

        now = ListenTogetherGuestGuardPlayer.TOAST_THROTTLE_MS // 2s later
        guard.seekTo(0L)
        assertEquals(2, toasts.size, "toast is allowed again after the throttle window")
    }

    // ── AD-6: available commands hide next/prev/shuffle/stop for guests ────────────────

    @Test
    fun `locked available commands strip the guest-blocked commands from the builder`() = GuestGuardCommandCases.`locked available commands strip the guest-blocked commands from the builder`(upstream, guard)

    @Test
    fun `unlocked available commands keep every transport command`() = GuestGuardCommandCases.`unlocked available commands keep every transport command`(upstream, guard)

    @Test
    fun `locked isCommandAvailable denies blocked commands only`() = GuestGuardCommandCases.`locked isCommandAvailable denies blocked commands only`(upstream, guard)

    @Test
    fun `announceAvailableCommandsChanged notifies registered listeners with the guarded commands`() = GuestGuardCommandCases.`announceAvailableCommandsChanged notifies registered listeners with the guarded commands`(upstream, guard)

    // ── Explicit user requirements (2026-09-29) ────────────────────────────────────────────

    @Test
    fun `play another track is blocked for a guest (PLAY_ANOTHER_GUEST)`() {
        // A guest tapping any track (library, search, playlists, queue item, "play from
        // anywhere") must not start it: the current track stays, nothing is loaded, and the

        // attempt is explained by the throttled toast.
        every { upstream.currentMediaItem } returns item()
        listenTogetherGuestLock.value = true

        guard.setMediaItem(item("another"))
        guard.setMediaItem(item("another"), true)
        guard.setMediaItems(listOf(item("a"), item("b")))
        guard.addMediaItem(0, item("c"))
        guard.addMediaItems(listOf(item("d")))

        verify(exactly = 0) {
            upstream.setMediaItem(any())
            upstream.setMediaItem(any<MediaItem>(), any<Boolean>())
            upstream.setMediaItems(any())
            upstream.addMediaItem(any(), any())
            upstream.addMediaItems(any())
        }
        assertEquals("video1", guard.currentMediaItem?.mediaId, "the current track must not change")
        assertEquals(1, toasts.size, "the blocked attempt is explained by a toast")
    }

    @Test
    fun `queue stays read-only for a guest (QUEUE_READONLY_GUEST)`() {
        // Every queue mutation is a no-op for a locked guest, while the queue content stays
        // fully readable (queries pass through).
        every { upstream.mediaItemCount } returns 2
        every { upstream.getMediaItemAt(0) } returns item()
        every { upstream.getMediaItemAt(1) } returns item("second")
        listenTogetherGuestLock.value = true

        guard.moveMediaItem(0, 1)
        guard.moveMediaItems(0, 1, 2)
        guard.removeMediaItem(1)
        guard.removeMediaItems(0, 1)
        guard.replaceMediaItem(0, item("replacement"))
        guard.clearMediaItems()
        guard.setShuffleModeEnabled(true)

        verify(exactly = 0) {
            upstream.moveMediaItem(any(), any())
            upstream.moveMediaItems(any(), any(), any())
            upstream.removeMediaItem(any())
            upstream.removeMediaItems(any(), any())
            upstream.replaceMediaItem(any(), any())
            upstream.clearMediaItems()
            upstream.setShuffleModeEnabled(any())
        }
        // Read-only: the queue is still fully readable while locked
        assertEquals(2, guard.mediaItemCount)
        assertEquals("video1", guard.getMediaItemAt(0).mediaId)
        assertEquals("second", guard.getMediaItemAt(1).mediaId)
        assertEquals(1, toasts.size, "the blocked mutation is explained by a toast")
    }

    // ── Blocked-op tail suppression (resume-leak fix, user report 2026-09-29) ─────────────

    @Test
    fun `a blocked play-another chain cannot resume the paused track`() {
        // User report: clicking a song (blocked) resumed the paused track because the
        // forcePlay chain keeps running its pass-through tail: prepare + volume + playWhenReady.
        every { upstream.currentMediaItem } returns item()
        listenTogetherGuestLock.value = true

        guard.setMediaItem(item("another"), true) // blocked head (forcePlay)
        guard.prepare()
        guard.setVolume(0.5f)
        guard.setPlayWhenReady(true)

        verify(exactly = 0) {
            upstream.setMediaItem(any<MediaItem>(), any<Boolean>())
            upstream.prepare()
            upstream.setVolume(any())
            upstream.setPlayWhenReady(any())
        }
        assertEquals(1, toasts.size, "one toast explains the whole blocked chain")
        assertEquals("video1", guard.currentMediaItem?.mediaId, "the paused track must stay")
    }

    @Test
    fun `a real guest play tap after a blocked chain still works`() {
        listenTogetherGuestLock.value = true
        val intents = mutableListOf<Boolean>()
        guard.onGuestPlayPause = { intents.add(it) }

        // Blocked click-song chain at t=0.
        guard.setMediaItem(item("another"), true)
        guard.prepare()
        guard.setVolume(0.5f)
        guard.setPlayWhenReady(true)

        // The guest's own play tap, well beyond the 50 ms tail window.
        now = ListenTogetherGuestGuardPlayer.TAIL_WINDOW_MS + 1L
        guard.play()

        verify(exactly = 1) { upstream.play() }
        assertEquals(listOf(true), intents, "the real play tap registers the guest intent")
    }

    @Test
    fun `consecutive blocked chains stay inert`() {
        // Two click-song attempts inside the tail window: the window re-arms on each blocked
        // head, so the second chain's tail is suppressed too.
        listenTogetherGuestLock.value = true

        guard.setMediaItem(item("a"), true)
        guard.prepare()
        guard.setVolume(0.5f)
        guard.setPlayWhenReady(true)
        guard.setMediaItem(item("b"), true)
        guard.prepare()
        guard.setVolume(0.5f)
        guard.setPlayWhenReady(true)

        verify(exactly = 0) {
            upstream.setMediaItem(any<MediaItem>(), any<Boolean>())
            upstream.prepare()
            upstream.setVolume(any())
            upstream.setPlayWhenReady(any())
        }
    }

    @Test
    fun `a blocked skip chain (playNext) cannot resume the paused track`() {
        // playNext = seekToNextMediaItem (blocked head) + prepare + volume + playWhenReady —
        // the swipe/skip entry points leak the same way as click-song.
        listenTogetherGuestLock.value = true

        guard.seekToNextMediaItem()
        guard.prepare()
        guard.setVolume(0.5f)
        guard.setPlayWhenReady(true)

        verify(exactly = 0) {
            upstream.seekToNextMediaItem()
            upstream.prepare()
            upstream.setVolume(any())
            upstream.setPlayWhenReady(any())
        }
    }

    @Test
    fun `guest play pause intent fires only for real taps while locked`() {
        val intents = mutableListOf<Boolean>()
        guard.onGuestPlayPause = { intents.add(it) }
        listenTogetherGuestLock.value = true

        guard.play()
        guard.pause()
        guard.setPlayWhenReady(true)
        assertEquals(listOf(true, false, true), intents, "each real play/pause tap registers its intent")

        // Unlocked: intents stop firing (host / no-room behavior).
        listenTogetherGuestLock.value = false
        guard.play()
        guard.pause()
        assertEquals(listOf(true, false, true), intents, "no intent while unlocked")

        // A suppressed tail setPlayWhenReady is not an intent.
        listenTogetherGuestLock.value = true
        guard.setMediaItem(item("another"), true)
        guard.setPlayWhenReady(true)
        assertEquals(listOf(true, false, true), intents, "the suppressed tail is not an intent")
    }

    @Test
    fun `a freshly created facade (crossfade swap) inherits the active lock`() {
        // CROSSFADE_SWAP: the service re-creates the facade on every playerUpdateTrigger.
        // The lock is a shared State, never an instance field — the fresh facade must block

        // from its very first call, with its own toast throttle.
        listenTogetherGuestLock.value = true
        val swappedUpstream = mockk<Player>(relaxed = true)
        val freshFacade = ListenTogetherGuestGuardPlayer(
            upstream = swappedUpstream,
            appContext = context,
            clock = { now },
            toastSink = { message -> toasts.add(message) },
        )

        freshFacade.seekTo(100L)

        verify(exactly = 0) { swappedUpstream.seekTo(any()) }
        assertEquals(1, toasts.size, "the fresh facade blocks and toasts from its first call")
    }
}
