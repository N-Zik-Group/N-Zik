package app.n_zik.android.playback.services.automotive.session.queue

import java.util.concurrent.TimeUnit

import android.os.Looper
import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.robolectric.Shadows.shadowOf

import app.n_zik.android.feature.listentogether.session.guest.ListenTogetherGuestGuardPlayer
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.playback.audio.fadeInEffect
import app.n_zik.android.playback.services.transport.pauseWithFade

internal fun AutoRealSessionQueueOwnershipTest.assertLatestTransport(stop: Boolean, explicit: Boolean) {
    gatedId = if (explicit) "explicit" else "saved"
    if (explicit) {
        first.setMediaItems(listOf(capturedExplicit()), 0, 999L)
        pumpUntil { entered.count == 0L }
    }
    second.play()
    pumpUntil { entered.count == 0L && observed.resumptions.isNotEmpty() }
    val resume = observed.resumptions.single()
    if (explicit) assertSame(observed.selection, resume)
    sendNewerTransport(stop)
    gate.complete(Unit)
    resume.get(15, TimeUnit.SECONDS)
    pumpUntil { player.setCalls.size == 1 }
    assertFalse(player.playWhenReady)
    assertFalse("Old completion must not prepare after Pause/Stop", "prepare" in player.trace)
    assertEquals(if (explicit) "explicit" else "saved", player.currentMediaItem?.mediaId)
    assertEquals(if (explicit) 999L else 456L, player.currentPosition)
    // Policy invalidation after the data was chosen cannot revive the old Play fallback.
    callback.invalidatePublication()
    shadowOf(Looper.getMainLooper()).idle()
    assertFalse(player.playWhenReady)
    second.play()
    pumpUntil { player.playWhenReady }
    assertEquals(1, player.setCalls.size)
    assertEquals(if (explicit) "explicit" else "saved", player.currentMediaItem?.mediaId)
    assertEquals(if (explicit) 999L else 456L, player.currentPosition)
}

private fun AutoRealSessionQueueOwnershipTest.sendNewerTransport(stop: Boolean) {
    assertTrue(transport.isCommandAvailable(if (stop) Player.COMMAND_STOP else Player.COMMAND_PLAY_PAUSE))
    // A separate controller delivers the newer transport command while Play awaits data.
    if (stop) transport.stop() else transport.pause()
    pumpUntil { if (stop) "stop" in player.trace else player.trace.any { it.startsWith("play(false)") } }
}

internal fun AutoRealSessionQueueOwnershipTest.reusesPendingExplicitQueue() {
    first.setMediaItems(listOf(capturedExplicit()), 0, 999L)
    pumpUntil { entered.count == 0L }
    second.play()
    pumpUntil { observed.resumptions.size == 1 }
    transport.pause()
    pumpUntil { player.trace.any { it.startsWith("play(false)") } }
    transport.play()
    pumpUntil { observed.resumptions.size == 2 }
    assertSame(observed.selection, observed.resumptions.last())
    gate.complete(Unit)
    pumpUntil { player.playWhenReady && player.setCalls.size == 1 }
    assertEquals("explicit", player.currentMediaItem?.mediaId)
    assertEquals(999L, player.currentPosition)
}

internal fun AutoRealSessionQueueOwnershipTest.assertGracefulPauseDuringResumption(duration: Long) {
    gatedId = "saved"
    second.play()
    pumpUntil { entered.count == 0L && observed.resumptions.isNotEmpty() }
    assertEquals(0, player.mediaItemCount)
    assertEquals(Player.STATE_IDLE, player.playbackState)
    assertFalse(player.isPlaying)
    assertFalse(player.playWhenReady)
    // Same modern adapter as Binder.gracefulPause, including the legacy no-audio branch.
    sharedGuard.pauseWithFade(duration)
    gate.complete(Unit)
    observed.resumptions.single().get(15, TimeUnit.SECONDS)
    pumpUntil { player.setCalls.size == 1 }
    assertEquals(listOf("[saved] index=0 position=456"), player.setCalls)
    assertFalse(player.playWhenReady)
    assertFalse("Late resumption must not prepare", "prepare" in player.trace)
    // Binder.gracefulPlay uses this actual helper; merely setting playWhenReady would
    // leave the queued player IDLE and would not prove a usable later phone Play.
    sharedGuard.fadeInEffect(duration)
    assertTrue(player.playWhenReady)
    assertEquals(Player.STATE_READY, player.playbackState)
    assertEquals(1, player.trace.count { it == "prepare" })
    assertEquals(1, player.setCalls.size)
    assertEquals("saved", player.currentMediaItem?.mediaId)
    assertEquals(456L, player.currentPosition)
    shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
}

internal fun AutoRealSessionQueueOwnershipTest.assertSharedTransport(stop: Boolean, explicit: Boolean, readiness: Boolean = false) {
    gatedId = if (explicit) "explicit" else "saved"
    if (explicit) {
        first.setMediaItems(listOf(capturedExplicit()), 0, 999L)
        pumpUntil { entered.count == 0L }
    }
    second.play()
    pumpUntil { entered.count == 0L && observed.resumptions.isNotEmpty() }
    assertEquals(0, player.mediaItemCount)
    assertFalse(player.playWhenReady)
    // Exactly the guard exposed by Binder.player and used by the noisy-audio receiver.
    // SimpleBasePlayer may no-op an already-paused empty queue; intent must still count.
    if (stop) sharedGuard.stop() else if (readiness) sharedGuard.playWhenReady = false else sharedGuard.pause()
    gate.complete(Unit)
    observed.resumptions.single().get(15, TimeUnit.SECONDS)
    pumpUntil { player.setCalls.size == 1 }
    assertFalse(player.playWhenReady)
    assertFalse("Old completion must not prepare after shared transport", "prepare" in player.trace)
    assertEquals(if (explicit) "explicit" else "saved", player.currentMediaItem?.mediaId)
    assertEquals(if (explicit) 999L else 456L, player.currentPosition)
    sharedGuard.play()
    assertTrue(player.playWhenReady)
    assertEquals(1, player.setCalls.size)
}

internal fun AutoRealSessionQueueOwnershipTest.blocksGuestStopWithoutVeto() {
    gatedId = "saved"
    second.play()
    pumpUntil { entered.count == 0L && observed.resumptions.isNotEmpty() }
    listenTogetherGuestLock.value = true
    sharedGuard.stop()
    assertFalse("stop" in player.trace)
    listenTogetherGuestLock.value = false
    gate.complete(Unit)
    pumpUntil { player.setCalls.size == 1 && player.playWhenReady }
    assertEquals("saved", player.currentMediaItem?.mediaId)
}

internal fun AutoRealSessionQueueOwnershipTest.blocksGuestHelperTail() {
    gatedId = "saved"
    second.play()
    pumpUntil { entered.count == 0L && observed.resumptions.isNotEmpty() }
    val guestIntents = mutableListOf<Boolean>()
    sharedGuard.onGuestPlayPause = { guestIntents += it }
    listenTogetherGuestLock.value = true
    sharedGuard.pause()
    sharedGuard.setMediaItem(item("blocked"))
    sharedGuard.prepare()
    sharedGuard.playWhenReady = true
    sharedGuard.play()
    assertEquals(listOf(false), guestIntents)
    listenTogetherGuestLock.value = false
    gate.complete(Unit)
    pumpUntil { player.setCalls.size == 1 }
    assertFalse(player.playWhenReady)
    assertFalse("prepare" in player.trace)
    assertEquals("saved", player.currentMediaItem?.mediaId)
    listenTogetherGuestLock.value = true
    guardClock += ListenTogetherGuestGuardPlayer.TAIL_WINDOW_MS + 1
    sharedGuard.play()
    assertTrue(player.playWhenReady)
    assertEquals(listOf(false, true), guestIntents)
}
