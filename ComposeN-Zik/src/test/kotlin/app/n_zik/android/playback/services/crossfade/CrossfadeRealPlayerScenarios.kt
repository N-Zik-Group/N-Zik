package app.n_zik.android.playback.services.crossfade

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

import android.app.Application
import android.os.Handler
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.robolectric.Shadows.shadowOf
import timber.log.Timber

import app.n_zik.android.playback.services.lifecycle.invokePlaybackMethod
import app.n_zik.android.playback.services.lifecycle.playbackField


internal fun PlayerServiceModernCrossfadeAudioSessionTest.preservesRealPlayerShuffle(application: Application) {
    val outgoing = ExoPlayer.Builder(application).build()
    val incoming = spyk(ExoPlayer.Builder(application).build())
    // Real queue and shuffle traversal without opening a media source or audio device.
    every { incoming.prepare() } answers { Unit }
    every { incoming.playbackState } returns Player.STATE_READY
    every { incoming.setMediaItems(any<List<MediaItem>>(), any<Int>(), any<Long>()) } answers {
        callOriginal()
        // A known different order makes removing the production copy fail deterministically.
        incoming.shuffleOrder = DefaultShuffleOrder(intArrayOf(0, 1, 2, 3, 4), 9L)
        Unit
    }
    every { playbackPlayers.createCrossfadeExoPlayer() } returns incoming
    val items = (0..4).map { MediaItem.Builder().setMediaId("track-$it").setUri("file:///track-$it.mp3").build() }
    try {
        outgoing.setMediaItems(items, 0, 0L)
        outgoing.shuffleModeEnabled = true
        outgoing.shuffleOrder = DefaultShuffleOrder(intArrayOf(0, 3, 1, 4, 2), 7L)
        outgoing.repeatMode = Player.REPEAT_MODE_OFF
        service.player = outgoing
        invokePlaybackMethod(service.preparation, "preloadCrossfade")
        assertEquals("track-3", incoming.currentMediaItem?.mediaId)
        startPreparedCrossfade()
        assertSame(incoming, service.player)
        // Queue traversal is real; unrelated Discord callbacks require full service startup.
        incoming.removeListener(service)
        val subsequent = mutableListOf<String>()
        while (incoming.hasNextMediaItem()) {
            incoming.seekToNextMediaItem()
            subsequent += incoming.currentMediaItem?.mediaId.orEmpty()
        }
        assertEquals(listOf("track-1", "track-4", "track-2"), subsequent)
    } finally {
        service.crossfade.cancelCrossfadeAndReset()
        incoming.release()
    }
}

internal fun PlayerServiceModernCrossfadeAudioSessionTest.wiresRealFactoryPlayerSession(diagnosticListeners: () -> Map<*, *>) {
    val recovery = service.recovery
    every { recovery.createMediaSourceFactory(any()) } returns mockk<DefaultMediaSourceFactory>(relaxed = true)
    val created = service.players.createCrossfadeExoPlayer()
    val diagnostics = diagnosticListeners()
    val records = mutableListOf<String>()
    val tree = object : Timber.Tree() {
        override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
            if (tag == "CrossfadeAudio") records += message
        }
    }
    Timber.plant(tree)
    try {
        assertTrue(diagnostics.containsKey(created))
        val raw = created.javaClass.getDeclaredField("delegate").apply {
            isAccessible = true
        }.get(created) as ExoPlayer
        // No shared service session: the factory no longer pins an explicit session ID.
        assertEquals(C.AUDIO_SESSION_ID_UNSET, raw.audioSessionId)
        assertEquals(Player.STATE_IDLE, created.playbackState)
        // Empty preparation deterministically reaches ENDED without loading media or AudioTrack.
        created.prepare()
        // Media3 allocates the session on playbackLooper and posts it to applicationLooper.
        // Empty-queue ENDED is synchronous, so draining only the main looper races that work.
        val playbackReady = CountDownLatch(1)
        Handler(raw.playbackLooper).post { playbackReady.countDown() }
        assertTrue("Playback initialization must reach the barrier", playbackReady.await(5, TimeUnit.SECONDS))
        shadowOf(created.applicationLooper).idle()
        assertEquals(Player.STATE_ENDED, created.playbackState)
        // The session ExoPlayer allocated for this player alone must surface through
        // both the diagnostics facade and the guarded UI facade.
        val rawSession = raw.audioSessionId
        assertTrue("Prepared factory player must keep its own allocated session", rawSession > 0)
        assertEquals("Diagnostics facade must delegate the session getter", rawSession, created.audioSessionId)
        val guarded = service.players.createGuestGuardPlayer(created)
        assertEquals("UI facade must preserve the session through seek coalescing", rawSession, guarded.audioSessionId)
        val playbackRecords = records.filter { it.startsWith("event=PLAYBACK_STATE ") }
        assertTrue("The real factory player must deliver analytics through the attached listener", playbackRecords.any {
            it.contains("player=${System.identityHashCode(created)} ") &&
                it.contains("reportedState=${Player.STATE_ENDED}")
        })
        assertTrue("Diagnostic records must stay bounded", records.all { it.length <= 2048 })
        assertSessions()
    } finally {
        service.players.currentSeekCoalescer?.detach()
        playbackField(service.preparation, "secondaryPlayer").set(service.preparation, created)
        try {
            service.crossfade.cancelCrossfadeAndReset()
            assertFalse(diagnostics.containsKey(created))
        } finally {
            Timber.uproot(tree)
        }
    }
}
