package app.n_zik.android.playback.services.crossfade

import android.app.Application
import android.os.Looper
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.audiofx.AudioEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.settings.crossfadeDurationKey
import app.n_zik.android.data.settings.crossfadeEnabledKey
import app.n_zik.android.data.settings.encryptedPreferences
import app.n_zik.android.data.settings.handleAudioFocusEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.models.Format
import app.n_zik.android.playback.audio.hasActiveVolumeFade
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.audio.PlaybackAudioEffects
import app.n_zik.android.playback.services.crossfade.CrossfadeAudioSessionTestFixtures.close
import app.n_zik.android.playback.services.crossfade.CrossfadeAudioSessionTestFixtures.events
import app.n_zik.android.playback.services.crossfade.CrossfadeAudioSessionTestFixtures.open
import app.n_zik.android.playback.services.diagnostics.CrossfadeAudioDiagnosticsRegistry
import app.n_zik.android.playback.services.engine.PlaybackServicePlayers
import app.n_zik.android.playback.services.lifecycle.playbackServiceSpy
import app.n_zik.android.playback.services.streaming.PlaybackAudioSourceInfo
import app.n_zik.android.playback.services.streaming.PlaybackSourceSession
import app.n_zik.android.playback.services.streaming.PlaybackSourceType
import app.n_zik.android.playback.services.streaming.SourcePeriodFixture
import app.n_zik.android.playback.services.streaming.isCurrentPlaybackCacheKey

/** Exercises audio-session ownership through the real crossfade swap and captured listeners. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlayerServiceModernCrossfadeAudioSessionTest {
    internal val scheduler = TestCoroutineScheduler()
    private val dispatcher = StandardTestDispatcher(scheduler)
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private lateinit var application: Application
    internal lateinit var service: PlayerServiceModern
        private set
    internal lateinit var playbackPlayers: PlaybackServicePlayers
        private set
    private val rawCallbackPlayer = mockk<Player>(relaxed = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        application = ApplicationProvider.getApplicationContext()
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        every { appContext() } returns application
        service = playbackServiceSpy(scope)
        playbackPlayers = service.players
        PlaybackCrossfadeHandoff::class.java.getDeclaredField("crossfadeClockMs").apply {
            isAccessible = true
        }.set(service.crossfade, { scheduler.currentTime })
        service.preferences.edit().clear().putBoolean(crossfadeEnabledKey, true).commit()
        service.session.mediaSession = mockk<MediaLibrarySession>(relaxed = true)
        // Keep the real handoff and identity publication without the unrelated DB/artwork pipeline.
        every { service.onMediaItemTransition(any(), any()) } answers {
            service.events.publishCurrentMediaItem(firstArg<MediaItem?>())
        }
    }

    @After
    fun tearDown() {
        service.activePlaybackSources.clear()
        scope.cancel()
        unmockkAll()
        Dispatchers.resetMain()
    }

    @Test
    fun `same ID crossfade publishes incoming diagnostics only at actual handoff`() {
        val outgoing = Target("same", 41)
        val incoming = Target("same", 42)
        prepareHandoff(outgoing, incoming)
        every { outgoing.player.repeatMode } returns Player.REPEAT_MODE_ONE
        val first = PlaybackSourceSession()
        val second = PlaybackSourceSession()
        @Suppress("UNCHECKED_CAST")
        val sessions = PlaybackServicePlayers::class.java.getDeclaredField("playbackSourceSessions").apply {
            isAccessible = true
        }.get(service.players) as MutableMap<ExoPlayer, PlaybackSourceSession>
        sessions[outgoing.player] = first
        sessions[incoming.player] = second
        val a = PlaybackAudioSourceInfo(
            "same", PlaybackSourceType.Downloaded, Format("same", itag = 251), downloadCacheKey = "attempt-A",
        )
        val b = PlaybackAudioSourceInfo("same", PlaybackSourceType.Stream, Format("same", itag = 140), "ANDROID_VR")
        first.selectPeriod(1)
        second.selectPeriod(1)
        SourcePeriodFixture(first, 1).publish(a)
        service.activePlaybackSources.commit(first)
        SourcePeriodFixture(second, 1).publish(b)

        assertEquals(a, service.activePlaybackSources.session.value?.selected?.value)
        assertTrue(isCurrentPlaybackCacheKey("attempt-A"))
        startPreparedCrossfade()
        assertSame(incoming.player, service.player)
        assertEquals(b, service.activePlaybackSources.session.value?.selected?.value)
        assertTrue(isCurrentPlaybackCacheKey("attempt-A"))
        scheduler.advanceTimeBy(3001)
        scheduler.runCurrent()
        assertFalse(isCurrentPlaybackCacheKey("attempt-A"))
    }

    @Test
    fun `end of song timer arms the player boundary and suppresses crossfade until canceled`() =
        trackEndTimerSuppressesCrossfade(scope)

    @Test
    fun `repeat one resumes from the Media3 boundary after the configured pause`() =
        repeatOneResumesAfterBoundaryPause(scope)

    @Test
    fun `real handoff keeps effect session open and incoming pause resume owns broadcasts`() {
        val outgoing = Target("A", 41)
        val incoming = Target("B", 41)
        prepareHandoff(outgoing, incoming)
        val outgoingAnalytics = outgoing.analyticsListeners.single()
        val incomingAnalytics = incoming.analyticsListeners.single()
        val staleOutgoingListener = outgoing.listeners.single()
        assertSessions(open(41))

        startPreparedCrossfade()
        val preferences = service.preferences
        preferences.edit().putBoolean(crossfadeEnabledKey, false).commit()
        service.onSharedPreferenceChanged(preferences, crossfadeEnabledKey)
        assertSame(incoming.player, service.player)
        assertEquals("B", service.currentMediaItem.value?.mediaId)
        assertTrue(service.crossfade.isCrossfading)
        assertObserved(outgoing, incoming)
        assertEquals(listOf(outgoingAnalytics), outgoing.analyticsListeners)
        assertEquals(listOf(incomingAnalytics), incoming.analyticsListeners)
        verify(exactly = 0) { outgoing.player.removeAnalyticsListener(any()) }
        verify(exactly = 0) { incoming.player.removeAnalyticsListener(any()) }
        assertSessions(open(41))
        verify(exactly = 1) { outgoing.player.removeListener(staleOutgoingListener) }

        // A queued outgoing event must not close the incoming session after the actual swap.
        outgoing.readyToPlay = false
        staleOutgoingListener.onEvents(rawCallbackPlayer, events(Player.EVENT_PLAY_WHEN_READY_CHANGED))
        assertSessions(open(41))
        incoming.readyToPlay = false
        incoming.events(Player.EVENT_PLAY_WHEN_READY_CHANGED)
        assertSessions(open(41), close(41))
        incoming.readyToPlay = true
        incoming.events(Player.EVENT_PLAY_WHEN_READY_CHANGED)
        assertSessions(open(41), close(41), open(41))

        scheduler.advanceTimeBy(3001)
        scheduler.runCurrent()
        verify(exactly = 1) { outgoing.player.stop() }
        verify(exactly = 1) { outgoing.player.release() }
        verify(exactly = 0) { incoming.player.release() }
        assertFalse(service.crossfade.isCrossfading)
        assertObserved(incoming)
        assertTrue(outgoing.analyticsListeners.isEmpty())
        assertEquals(listOf(incomingAnalytics), incoming.analyticsListeners)
        verify(exactly = 1) { outgoing.player.removeAnalyticsListener(outgoingAnalytics) }
        verify(exactly = 0) { incoming.player.removeAnalyticsListener(any()) }
        assertSessions(open(41), close(41), open(41))
        incoming.readyToPlay = false
        incoming.events(Player.EVENT_PLAY_WHEN_READY_CHANGED)
        assertSessions(open(41), close(41), open(41), close(41))
    }

    @Test
    fun `eight second fade includes delayed transition publication and ends at its deadline`() = delayedPublicationDeadline()

    @Test
    fun `gain update overhead does not accumulate into a longer fade`() = gainUpdateOverhead()

    @Test
    fun `pause freezes gains and is excluded from the eight second fade`() = pauseFreezesGains()

    @Test
    fun `pause between service gain updates moves completion by precisely its duration`() = pauseBetweenGainUpdates()

    @Test
    fun `zero duration completes and cleans up on the first update`() = zeroDuration()

    @Test
    fun `negative duration completes and cleans up on the first update`() = negativeDuration()

    @Test
    fun `publication longer than the duration completes without another delay`() = publicationExceedsDuration()


    @Test
    fun `cancelling actual handoff removes outgoing diagnostics and preserves incoming observation`() {
        val outgoing = Target("A", 41)
        val incoming = Target("B", 41)
        prepareHandoff(outgoing, incoming)
        val outgoingAnalytics = outgoing.analyticsListeners.single()
        val incomingAnalytics = incoming.analyticsListeners.single()
        startPreparedCrossfade()
        scheduler.runCurrent()
        assertObserved(outgoing, incoming)

        service.crossfade.cancelCrossfadeAndReset()
        scheduler.runCurrent()

        assertSame(incoming.player, service.player)
        assertFalse(service.crossfade.isCrossfading)
        assertObserved(incoming)
        assertTrue(outgoing.analyticsListeners.isEmpty())
        assertEquals(listOf(incomingAnalytics), incoming.analyticsListeners)
        verify(exactly = 1) { outgoing.player.removeAnalyticsListener(outgoingAnalytics) }
        verify(exactly = 1) { outgoing.player.release() }
        verify(exactly = 0) { incoming.player.removeAnalyticsListener(any()) }
        verify(exactly = 0) { incoming.player.release() }
    }

    @Test
    fun `rescheduling replaces preload and removes only its diagnostics`() {
        val primary = Target("A", 41)
        val preloaded = Target("B", 41)
        prepareHandoff(primary, preloaded)
        val preloadAnalytics = preloaded.analyticsListeners.single()
        val primaryAnalytics = primary.analyticsListeners.single()

        // Scheduling always disposes the previous preload, even when crossfade is disabled.
        service.preparation.scheduleCrossfade()

        assertNull(service.preparation.secondaryPlayer)
        assertSame(primary.player, service.player)
        assertObserved(primary)
        assertTrue(preloaded.analyticsListeners.isEmpty())
        assertEquals(listOf(primaryAnalytics), primary.analyticsListeners)
        verify(exactly = 1) { preloaded.player.removeAnalyticsListener(preloadAnalytics) }
        verify(exactly = 1) { preloaded.player.release() }
        verify(exactly = 0) { preloaded.player.setAudioAttributes(any(), true) }
        verify(exactly = 0) { primary.player.removeAnalyticsListener(any()) }
        verify(exactly = 0) { primary.player.release() }
    }

    @Test
    fun `per player sessions swap without the shared session gate`() = swapsPerPlayerSessions()

    @Test
    fun `completed fade closes the outgoing effect session before stop and release`() = completesWithOutgoingSessionClosed()

    @Test
    fun `cancelled fade closes the outgoing effect session before stop and release`() = cancelsWithOutgoingSessionClosed()

    @Test
    fun `cleanup recovers failed session swaps before stopping or releasing outgoing`() =
        recoversBeforeRelease()

    @Test
    fun `failed cleanup recovers through the production scheduled retry without another fade`() =
        recoversOnScheduledRetry()

    @Test
    fun `recovery attempts are bounded while a permanently rejected session target stays alive`() =
        boundsRecoveryAttempts()

    @Test
    fun `recovery binds the live primary rather than a target superseded during backoff`() =
        rebindsTheLivePrimary()

    @Test
    fun `destruction detaches session cancels recovery and releases both raw players exactly once`() =
        destroysDuringRecovery()

    @Test
    fun `focus rejected at startup disposes the fade without a playing change`() {
        val outgoing = Target("A", 41)
        val incoming = Target("B", 42).apply { readyToPlay = false }
        prepareHandoff(outgoing, incoming)
        every { incoming.player.playWhenReady = true } answers {
            incoming.listeners.toList().filter { it !== service }.forEach {
                it.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS)
            }
        }

        startPreparedCrossfade()
        scheduler.runCurrent()

        assertSame(incoming.player, service.player)
        assertEquals("B", service.currentMediaItem.value?.mediaId)
        verify(exactly = 1) { service.onMediaItemTransition(any(), any()) }
        assertFalse(service.crossfade.isCrossfading)
        assertFalse(service.crossfade.isInternalCrossfadeSeek)
        assertTrue(incoming.currentVolume > 0f)
        verify(exactly = 1) { outgoing.player.release() }
        verify(exactly = 0) { incoming.player.release() }
        verify(exactly = 0) { incoming.player.play() }
    }

    @Test
    fun `terminal incoming end disposes fade without restarting playback`() = assertTerminalCleanup(Player.STATE_ENDED)

    @Test
    fun `explicit incoming stop disposes fade without restarting playback`() = assertTerminalCleanup(Player.STATE_IDLE)

    @Test
    fun `incoming error disposes fade without restarting playback`() = assertTerminalCleanup(Player.STATE_READY, error = true)

    @Test
    fun `two times speed halves the fade deadline and keeps quadratic gains at the wall clock midpoint`() =
        doubleSpeedDeadline()

    @Test
    fun `real preload and handoff preserve the deterministic shuffle permutation for subsequent skips`() = preservesRealPlayerShuffle(application)

    @Test
    fun `buffering incoming track freezes the fade clock`() = bufferingFreezesClock()

    @Test
    fun `crossfade player factory keeps the ExoPlayer allocated session and wires diagnostics and facade`() = wiresRealFactoryPlayerSession(::diagnosticListeners)

    @Test
    fun `service speed callback preserves the prepared player and hands off at the updated threshold`() = retainsPreloadAtUpdatedSpeed()

    @Test
    fun `parental policy recreates a later remote source while the allowed prepared crossfade still hands off`() =
        recreatesForbiddenRemoteSource()

    @Test
    fun `a newly enabled parental policy refuses a prepared source with a provisional explicit marker`() =
        refusesProvisionallyMarkedSource()

    @Test
    fun `a committed marker missing from the observer prevents prepared playback`() =
        refusesMarkerMissingFromObserver()

    @Test
    fun `failed marker validation releases the matching preload and the next fade can complete`() =
        releasesFailedPreload()

    @Test
    fun `a canceled marker read cannot release the replacement preload`() =
        retainsReplacementAfterCancel()

    @Test
    fun `service speed callback releases a preload whose queue target changed`() = releasesPreloadWithChangedQueueTarget()

    @Test
    fun `disabling crossfade releases only the pending player`() = releasesPendingPlayerWhenDisabled()

    @Test
    fun `a new duration moves the pending trigger and retains the preload`() = movesPendingTriggerWhenDurationChanges()

    @Test
    fun `the handoff checks newly enabled gapless even before its preference callback`() = checksGaplessBeforePreferenceCallback()

    @Test
    fun `scheduled handoff leaves the primary playing when the preload is still buffering`() = keepsPrimaryPlayingWhenPreloadBuffers()

    @Test
    fun `successive committed fades transfer focus to each new primary`() {
        val first = Target("one", 1)
        val second = Target("two", 2)
        val third = Target("three", 3)
        prepareHandoff(first, second)
        startPreparedCrossfade()
        service.crossfade.cancelCrossfadeAndReset()
        prepareHandoff(second, third)
        startPreparedCrossfade()
        verifyOrder {
            first.player.setAudioAttributes(any(), false)
            second.player.setAudioAttributes(any(), true)
            second.player.setAudioAttributes(any(), false)
            third.player.setAudioAttributes(any(), true)
        }
        service.crossfade.cancelCrossfadeAndReset()
    }

    @Test
    fun `disabled policy never enables incoming focus`() {
        val incoming = Target("two", 2)
        prepareHandoff(Target("one", 1), incoming)
        application.preferences.edit().putBoolean(handleAudioFocusEnabledKey, false).commit()
        startPreparedCrossfade()
        assertSame(incoming.player, service.player)
        verify(exactly = 0) { incoming.player.setAudioAttributes(any(), true) }
        service.crossfade.cancelCrossfadeAndReset()
    }

    @Test
    fun preparedCrossfadeCannotStealAnInFlightPause() {
        val first = Target("one", 1)
        val second = Target("two", 2)
        prepareHandoff(first, second)
        val guard = playbackPlayers.createGuestGuardPlayer(first.player)
        playbackPlayers.guestGuardPlayer = guard
        service.binder.gracefulPause()
        assertTrue(guard.hasActiveVolumeFade())
        startPreparedCrossfade()
        assertSame(first.player, service.player)
        assertFalse(service.crossfade.isCrossfading)
        verify { second.player.release() }
        verify(exactly = 0) { second.player.playWhenReady = true }
        shadowOf(Looper.getMainLooper()).idleFor(1, java.util.concurrent.TimeUnit.SECONDS)
        verify(exactly = 1) { first.player.pause() }
        assertFalse(guard.hasActiveVolumeFade())
    }

    @Test
    fun `failed focus transfer restores primary and releases preload`() {
        val first = Target("one", 1)
        val second = Target("two", 2)
        prepareHandoff(first, second)
        every { second.player.setAudioAttributes(any(), true) } throws IllegalStateException()
        startPreparedCrossfade()
        assertSame(first.player, service.player)
        verify { first.player.setAudioAttributes(any(), true) }
        verify { second.player.release() }
    }

    internal fun configureScheduledCrossfade(outgoing: Target, vararg upcoming: Target) {
        mockkStatic("app.n_zik.android.data.settings.EncryptedPreferencesKt")
        every { any<Context>().encryptedPreferences } returns mockk<SharedPreferences>(relaxed = true)
        service.player = outgoing.player
        audioEffects.bindAudioEffectPlayer(outgoing.player)
        service.preferences.edit().putBoolean(crossfadeEnabledKey, true).commit()
        val queue = (listOf(outgoing) + upcoming).map { requireNotNull(it.player.currentMediaItem) }
        every { outgoing.player.currentTimeline } returns Timeline.EMPTY
        every { outgoing.player.duration } returns 100_000L
        every { outgoing.player.currentMediaItemIndex } returns 0
        every { outgoing.player.nextMediaItemIndex } returns 1
        every { outgoing.player.mediaItemCount } returns queue.size
        every { outgoing.player.getMediaItemAt(any()) } answers { queue[firstArg()] }
    }

    internal fun prepareHandoff(outgoing: Target, incoming: Target) {
        // Mock players enter through the same registration hook as factory-created players.
        diagnosticRegistry().attach(outgoing.player)
        diagnosticRegistry().attach(incoming.player)
        service.player = outgoing.player
        audioEffects.bindAudioEffectPlayer(outgoing.player)
        PlaybackCrossfadePreparation::class.java.getDeclaredField("secondaryPlayer").apply {
            isAccessible = true
        }.set(service.preparation, incoming.player)
    }

    internal inner class Target(val id: String, var sessionId: Int) {
        var currentVolume = 0.8f
        var readyToPlay = true
        // Audio flow independent of playWhenReady: a buffering track is ready but not playing.
        var playing = true
        var state = Player.STATE_READY
        var speed = PlaybackParameters.DEFAULT
        val listeners = mutableListOf<Player.Listener>()
        val analyticsListeners = mutableListOf<AnalyticsListener>()
        val player = mockk<ExoPlayer>(relaxed = true) {
            every { audioSessionId } answers { sessionId }
            every { currentMediaItem } returns MediaItem.Builder().setMediaId(id).build()
            every { volume } answers { currentVolume }
            every { volume = any() } answers { currentVolume = firstArg(); Unit }
            every { playbackState } answers { state }
            every { playerError } returns null
            every { playWhenReady } answers { readyToPlay }
            every { isPlaying } answers { playing && readyToPlay }
            every { playWhenReady = any() } answers { readyToPlay = firstArg(); Unit }
            every { repeatMode } returns Player.REPEAT_MODE_ALL
            every { playbackParameters } answers { speed }
            every { playbackParameters = any() } answers { speed = firstArg(); Unit }
            every { addAnalyticsListener(any()) } answers { analyticsListeners += firstArg<AnalyticsListener>(); Unit }
            every { removeAnalyticsListener(any()) } answers { analyticsListeners.remove(firstArg<AnalyticsListener>()); Unit }
            every { addListener(any()) } answers { listeners += firstArg<Player.Listener>(); Unit }
            every { removeListener(any()) } answers { listeners.remove(firstArg<Player.Listener>()); Unit }
        }

        fun events(event: Int) {
            listeners.toList().forEach { it.onEvents(rawCallbackPlayer, CrossfadeAudioSessionTestFixtures.events(event)) }
        }
    }

    private fun diagnosticRegistry(): CrossfadeAudioDiagnosticsRegistry =
        service.players.crossfadeAudioDiagnostics

    private fun diagnosticListeners(): Map<*, *> =
        CrossfadeAudioDiagnosticsRegistry::class.java.getDeclaredField("listeners").apply {
            isAccessible = true
        }.get(diagnosticRegistry()) as Map<*, *>

    internal fun assertObserved(vararg targets: Target) {
        val diagnostics = diagnosticListeners()
        assertEquals(targets.size, diagnostics.size)
        targets.forEach { target ->
            assertTrue("${target.id} must remain registered", diagnostics.containsKey(target.player))
            assertSame(diagnostics[target.player], target.analyticsListeners.single())
        }
    }

    private fun broadcasts(): List<Intent> = shadowOf(application).broadcastIntents.filter {
        it.action == AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION ||
            it.action == AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION
    }

    internal fun sessionHistory() = broadcasts().map {
        it.action to it.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, -1)
    }

    internal fun assertSessions(vararg expected: Pair<String, Int>) = assertEquals(expected.toList(), sessionHistory())

    private val audioEffects: PlaybackAudioEffects
        get() = service.audioEffects

    internal fun startPreparedCrossfade() {
        val duration = service.preferences.getInt(crossfadeDurationKey, 3_000)
        service.crossfade.commitPreparedCrossfade(duration)
    }

}
