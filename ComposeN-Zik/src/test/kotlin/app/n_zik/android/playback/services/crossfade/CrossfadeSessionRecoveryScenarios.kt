package app.n_zik.android.playback.services.crossfade

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job

import androidx.media3.common.C
import androidx.media3.common.Player
import io.mockk.every
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue

import app.n_zik.android.playback.services.artwork.SessionArtworkPlayer
import app.n_zik.android.playback.services.lifecycle.invokePlaybackMethod
import app.n_zik.android.playback.services.lifecycle.playbackField
import app.n_zik.android.playback.services.crossfade.CrossfadeAudioSessionTestFixtures.close
import app.n_zik.android.playback.services.crossfade.CrossfadeAudioSessionTestFixtures.open
import app.n_zik.android.playback.services.crossfade.CrossfadeAudioSessionTestFixtures.underlyingPlayer

@OptIn(ExperimentalCoroutinesApi::class)
internal fun PlayerServiceModernCrossfadeAudioSessionTest.recoversBeforeRelease() {
    val outgoing = this.Target("A", 41)
    val incoming = this.Target("B", 42)
    prepareHandoff(outgoing, incoming)
    val session = service.session.mediaSession
    var sessionPlayer: Player = SessionArtworkPlayer(outgoing.player)
    var attempts = 0
    every { session.player } answers { sessionPlayer }
    every { session.player = any() } answers {
        attempts++
        if (attempts <= 2) throw IllegalStateException("Session swap rejected")
        sessionPlayer = firstArg()
        Unit
    }
    every { outgoing.player.stop() } answers {
        assertSame(incoming.player, underlyingPlayer(session.player))
        Unit
    }
    every { outgoing.player.release() } answers {
        assertSame(incoming.player, underlyingPlayer(session.player))
        Unit
    }

    startPreparedCrossfade()
    scheduler.runCurrent()
    assertEquals(2, attempts)
    assertSame(outgoing.player, underlyingPlayer(session.player))
    verify(exactly = 0) { outgoing.player.stop() }
    verify(exactly = 0) { outgoing.player.release() }

    invokePlaybackMethod(service.crossfade, "cleanupCrossfade")
    scheduler.runCurrent()

    assertEquals(3, attempts)
    assertSame(incoming.player, underlyingPlayer(session.player))
    verify(exactly = 1) { outgoing.player.stop() }
    verify(exactly = 1) { outgoing.player.release() }
    verify(exactly = 0) { incoming.player.release() }
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun PlayerServiceModernCrossfadeAudioSessionTest.recoversOnScheduledRetry() {
    val outgoing = this.Target("A", 41)
    val incoming = this.Target("B", 42)
    prepareHandoff(outgoing, incoming)
    val session = service.session.mediaSession
    var sessionPlayer: Player = SessionArtworkPlayer(outgoing.player)
    var rejectSwap = true
    var attempts = 0
    every { session.player } answers { sessionPlayer }
    every { session.player = any() } answers {
        attempts++
        if (rejectSwap) throw IllegalStateException("Session swap rejected")
        sessionPlayer = firstArg()
        Unit
    }

    startPreparedCrossfade()
    scheduler.runCurrent()
    invokePlaybackMethod(service.crossfade, "cleanupCrossfade")
    scheduler.runCurrent()

    assertEquals(3, attempts)
    assertSame(outgoing.player, underlyingPlayer(session.player))
    verify(exactly = 0) { outgoing.player.stop() }
    verify(exactly = 0) { outgoing.player.release() }

    every { outgoing.player.stop() } answers {
        assertSame(incoming.player, underlyingPlayer(session.player))
        Unit
    }
    every { outgoing.player.release() } answers {
        assertSame(incoming.player, underlyingPlayer(session.player))
        Unit
    }
    rejectSwap = false
    scheduler.advanceTimeBy(249L)
    scheduler.runCurrent()
    assertEquals(3, attempts)
    scheduler.advanceTimeBy(1L)
    scheduler.runCurrent()

    assertEquals(4, attempts)
    assertNull(service.retiredPlayer.pendingSessionPlayerRelease)
    assertNull(playbackField(service.retiredPlayer, "sessionRebindRecoveryJob").get(service.retiredPlayer))

    assertSame(incoming.player, underlyingPlayer(session.player))
    verify(exactly = 1) { outgoing.player.stop() }
    verify(exactly = 1) { outgoing.player.release() }
    verify(exactly = 0) { incoming.player.release() }
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun PlayerServiceModernCrossfadeAudioSessionTest.boundsRecoveryAttempts() {
    val outgoing = this.Target("A", 41)
    val incoming = this.Target("B", 42)
    prepareHandoff(outgoing, incoming)
    val session = service.session.mediaSession
    every { session.player = any() } throws IllegalStateException("Session unavailable")
    startPreparedCrossfade()
    scheduler.advanceTimeBy(20_000L)
    scheduler.runCurrent()
    verify(exactly = 8) { session.player = any() } // Two initial, one cleanup, five delayed.
    verify(exactly = 0) { outgoing.player.stop() }
    verify(exactly = 0) { outgoing.player.release() }
    assertSame(outgoing.player, service.retiredPlayer.pendingSessionPlayerRelease)
    assertNull(playbackField(service.retiredPlayer, "sessionRebindRecoveryJob").get(service.retiredPlayer))
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun PlayerServiceModernCrossfadeAudioSessionTest.rebindsTheLivePrimary() {
    val outgoing = this.Target("A", 41)
    val incoming = this.Target("B", 42)
    val replacement = this.Target("C", 43)
    prepareHandoff(outgoing, incoming)
    val session = service.session.mediaSession
    var attempts = 0
    var sessionPlayer: Player = SessionArtworkPlayer(outgoing.player)
    every { session.player } answers { sessionPlayer }
    every { session.player = any() } answers {
        if (++attempts <= 3) throw IllegalStateException("Temporary failure")
        sessionPlayer = firstArg()
        Unit
    }
    startPreparedCrossfade()
    service.crossfade.cancelCrossfadeAndReset()
    scheduler.runCurrent()
    service.player = replacement.player
    scheduler.advanceTimeBy(250L)
    scheduler.runCurrent()
    assertSame(replacement.player, underlyingPlayer(session.player))
    verify(exactly = 1) { outgoing.player.release() }
    verify(exactly = 0) { incoming.player.release() }
    verify(exactly = 0) { replacement.player.release() }
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun PlayerServiceModernCrossfadeAudioSessionTest.destroysDuringRecovery() {
    val outgoing = this.Target("A", 41)
    val incoming = this.Target("B", 42)
    prepareHandoff(outgoing, incoming)
    val session = service.session.mediaSession
    every { session.player = any() } throws IllegalStateException("Session unavailable")
    var detached = false
    every { session.release() } answers { detached = true; Unit }
    listOf(outgoing, incoming).forEach { target ->
        every { target.player.stop() } answers { assertTrue(detached); Unit }
        every { target.player.release() } answers { assertTrue(detached); Unit }
    }
    startPreparedCrossfade()
    scheduler.advanceTimeBy(3000L)
    scheduler.runCurrent()
    val recovery = playbackField(service.retiredPlayer, "sessionRebindRecoveryJob").get(service.retiredPlayer) as Job
    assertTrue(recovery.isActive)
    assertSame(outgoing.player, service.retiredPlayer.pendingSessionPlayerRelease)

    // Production can reach crossfade recovery only after playback initialization starts.
    playbackField(service.playbackLifecycle, "playbackInitializationStarted").setBoolean(service.playbackLifecycle, true)
    service.onDestroy()
    scheduler.advanceTimeBy(20_000L)
    scheduler.runCurrent()
    service.onDestroy() // Repeated lifecycle delivery must not release a raw player twice.

    assertTrue(recovery.isCancelled)
    assertNull(playbackField(service.retiredPlayer, "sessionRebindRecoveryJob").get(service.retiredPlayer))
    assertNull(service.retiredPlayer.pendingSessionPlayerRelease)
    assertNull(playbackField(service.crossfade, "crossfadeJob").get(service.crossfade))
    verify(exactly = 3) { session.player = any() }
    verify(exactly = 1) { session.release() }
    verify(exactly = 1) { outgoing.player.release() }
    verify(exactly = 1) { incoming.player.release() }
}

internal fun PlayerServiceModernCrossfadeAudioSessionTest.swapsPerPlayerSessions() {
    val primary = this.Target("A", 41)
    val preloaded = this.Target("B", 42)
    prepareHandoff(primary, preloaded)

    startPreparedCrossfade()

    assertSame(preloaded.player, service.player)
    assertTrue(service.crossfade.isCrossfading)
    verify(exactly = 0) { primary.player.stop() }
    verify(exactly = 0) { primary.player.release() }
    assertSessions(open(41), close(41), open(42))
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun PlayerServiceModernCrossfadeAudioSessionTest.completesWithOutgoingSessionClosed() =
    assertOutgoingSessionClosedBeforeRelease {
        scheduler.advanceTimeBy(3001L)
        scheduler.runCurrent()
    }

internal fun PlayerServiceModernCrossfadeAudioSessionTest.cancelsWithOutgoingSessionClosed() =
    assertOutgoingSessionClosedBeforeRelease { service.crossfade.cancelCrossfadeAndReset() }

private fun PlayerServiceModernCrossfadeAudioSessionTest.assertOutgoingSessionClosedBeforeRelease(finishCrossfade: () -> Unit) {
    val outgoing = this.Target("A", 41)
    val incoming = this.Target("B", 42)
    prepareHandoff(outgoing, incoming)
    startPreparedCrossfade()
    val handoffSessions = listOf(open(41), close(41), open(42))
    assertEquals(handoffSessions, sessionHistory())

    val sessionsAtDisposal = mutableListOf<List<Pair<String?, Int>>>()
    every { outgoing.player.stop() } answers {
        sessionsAtDisposal.add(sessionHistory())
        Unit
    }
    every { outgoing.player.release() } answers {
        sessionsAtDisposal.add(sessionHistory())
        Unit
    }

    finishCrossfade()

    val cleanupSessions = handoffSessions + close(41)
    assertEquals(listOf(cleanupSessions, cleanupSessions), sessionsAtDisposal)
    assertEquals(cleanupSessions, sessionHistory())
    verify(exactly = 1) { outgoing.player.stop() }
    verify(exactly = 1) { outgoing.player.release() }
    verify(exactly = 0) { incoming.player.release() }
}
