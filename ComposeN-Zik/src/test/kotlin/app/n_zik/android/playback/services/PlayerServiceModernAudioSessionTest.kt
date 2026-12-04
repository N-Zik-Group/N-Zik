package app.n_zik.android.playback.services

import android.app.Application
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.media.audiofx.BassBoost
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.os.Parcel
import androidx.media3.common.AuxEffectInfo
import androidx.media3.common.C
import androidx.media3.common.FlagSet
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.enums.PresetsReverb
import app.n_zik.android.models.Format
import app.n_zik.android.R
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.utils.audioReverbPresetKey
import app.n_zik.android.utils.bassboostEnabledKey
import app.n_zik.android.utils.bassboostLevelKey
import app.n_zik.android.utils.loudnessBaseGainKey
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.volumeBoostLevelKey
import app.n_zik.android.utils.volumeNormalizationKey
import app.n_zik.android.appContext
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.just
import io.mockk.Runs
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowAudioEffect

/** Exercises service listener binding, internal effects and external equalizer broadcasts. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], shadows = [RetryableAudioEffectShadow::class])
class PlayerServiceModernAudioSessionTest {
    private lateinit var application: Application
    private lateinit var service: PlayerServiceModern
    private val rawCallbackPlayer = mockk<Player>(relaxed = true)

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        mockkStatic("app.n_zik.android.GlobalVarsKt")
        every { appContext() } returns application
        service = Robolectric.buildService(PlayerServiceModern::class.java).get()
        // Exercise the session integration without starting network, audio or production jobs.
        (field("coroutineScope").get(service) as CoroutineScope).cancel()
        service.preferences.edit().clear().commit()
        RetryableAudioEffectShadow.failNextBassBoostSetup = false
        every { rawCallbackPlayer.playbackState } returns Player.STATE_IDLE
        every { rawCallbackPlayer.playWhenReady } returns false
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun `bind immediately opens the already playing target and session-only callback migrates it`() {
        val target = Target(sessionId = 41)
        bind(target)
        assertSessions(open(41))

        target.sessionId = 42
        target.events(Player.EVENT_AUDIO_SESSION_ID)
        assertSessions(open(41), close(41), open(42))
        val opened = broadcasts().last()
        assertEquals(service.packageName, opened.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME))
        assertEquals(AudioEffect.CONTENT_TYPE_MUSIC,
            opened.getIntExtra(AudioEffect.EXTRA_CONTENT_TYPE, -1))
    }

    @Test
    fun `state and playWhenReady callbacks use bound target despite a different raw callback player`() {
        val target = Target(sessionId = 41, state = Player.STATE_IDLE, readyToPlay = false)
        bind(target)
        assertSessions()

        target.state = Player.STATE_BUFFERING
        target.readyToPlay = true
        target.events(Player.EVENT_PLAYBACK_STATE_CHANGED)
        assertSessions(open(41))
        target.state = Player.STATE_READY
        target.events(Player.EVENT_PLAYBACK_STATE_CHANGED)
        target.events(Player.EVENT_AUDIO_SESSION_ID)
        assertSessions(open(41))

        target.readyToPlay = false
        target.events(Player.EVENT_PLAY_WHEN_READY_CHANGED)
        target.events(Player.EVENT_PLAY_WHEN_READY_CHANGED)
        assertSessions(open(41), close(41))
    }

    @Test
    fun `old player callbacks cannot close active session after ownership changes`() {
        val outgoing = Target(sessionId = 41)
        bind(outgoing)
        val staleListener = outgoing.listeners.single()
        val incoming = Target(sessionId = 41)
        service.player = incoming.player
        // A callback already queued before the handoff must also be ignored before rebind.
        outgoing.readyToPlay = false
        staleListener.onEvents(rawCallbackPlayer, events(Player.EVENT_PLAY_WHEN_READY_CHANGED))
        assertSessions(open(41))

        audioEffects.bindAudioEffectPlayer(incoming.player)
        staleListener.onEvents(rawCallbackPlayer, events(Player.EVENT_AUDIO_SESSION_ID))
        assertSessions(open(41))
        verify(exactly = 1) { outgoing.player.removeListener(staleListener) }
        incoming.readyToPlay = false
        incoming.events(Player.EVENT_PLAY_WHEN_READY_CHANGED)
        assertSessions(open(41), close(41))
    }

    @Test
    fun `rebinding the same active player does not repeat open`() {
        val target = Target(sessionId = 41)
        bind(target)
        audioEffects.bindAudioEffectPlayer(target.player)
        assertSessions(open(41))
        assertTrue(target.listeners.isNotEmpty())
    }

    @Test
    fun `close sends remembered open ID even if the current player ID changed without callback`() {
        val target = Target(sessionId = 41)
        bind(target)
        target.sessionId = 99
        audioEffects.closeAudioEffectSession()
        audioEffects.closeAudioEffectSession()
        assertSessions(open(41), close(41))
        assertEquals(service.packageName,
            broadcasts().last().getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME))
    }

    @Test
    fun `service destruction closes the announced session and detaches its listener`() {
        enableInternalEffects()
        val target = Target(sessionId = 41)
        bind(target)
        val listener = target.listeners.single()
        assertEffectsOnSession(internalEffects(), 41)
        val normalizationJob = Job()
        effectField("volumeNormalizationJob").set(audioEffects, normalizationJob)
        assertSessions(open(41))

        // Production binds effects only after playback initialization has started.
        field("playbackInitializationStarted").setBoolean(service, true)
        service.onDestroy()

        assertSessions(open(41), close(41))
        assertTrue(normalizationJob.isCancelled)
        assertTrue(ShadowAudioEffect.getAudioEffects().isEmpty())
        assertNull(effectField("bassBoost").get(audioEffects))
        assertNull(effectField("reverbPreset").get(audioEffects))
        assertNull(service.loudnessEnhancer)
        verify(exactly = 1) { target.player.removeListener(listener) }
        // A queued renderer callback cannot reopen the service's session after shutdown.
        listener.onEvents(rawCallbackPlayer, events(Player.EVENT_AUDIO_SESSION_ID))
        assertSessions(open(41), close(41))
    }

    @Test
    fun `unset session is never broadcast and becomes valid on its session callback`() {
        val target = Target(sessionId = C.AUDIO_SESSION_ID_UNSET)
        bind(target)
        assertSessions()
        target.sessionId = 41
        target.events(Player.EVENT_AUDIO_SESSION_ID)
        assertSessions(open(41))
        target.sessionId = C.AUDIO_SESSION_ID_UNSET
        target.events(Player.EVENT_AUDIO_SESSION_ID)
        assertSessions(open(41), close(41))
    }

    @Test
    fun `enabled effects release old instances and bind replacements to changed session`() {
        enableInternalEffects()
        val target = Target(sessionId = 41)
        bind(target)
        val original = internalEffects()
        assertEffectsOnSession(original, 41)

        target.sessionId = 42
        target.events(Player.EVENT_AUDIO_SESSION_ID)

        val replacement = internalEffects()
        assertEffectsOnSession(replacement, 42)
        original.zip(replacement).forEach { (old, new) ->
            assertNotSame(old, new)
            assertFalse(ShadowAudioEffect.getAudioEffects().contains(old))
        }
        assertEquals(replacement.toSet(), ShadowAudioEffect.getAudioEffects().toSet())
        assertSessions(open(41), close(41), open(42))
    }

    @Test
    fun `per player handoff migrates enabled effects to the incoming session and attaches reverb`() {
        enableInternalEffects()
        val outgoing = Target(sessionId = 41)
        bind(outgoing)
        val original = internalEffects()
        assertEffectsOnSession(original, 41)
        val incoming = Target(sessionId = 42)

        bind(incoming)

        // Effects move with the player: the outgoing session instances are released and
        // rebuilt on the incoming player's own session, announced close-then-open.
        val replacement = internalEffects()
        original.zip(replacement).forEach { (old, new) -> assertNotSame(old, new) }
        assertEffectsOnSession(replacement, 42)
        val newReverb = replacement.filterIsInstance<PresetReverb>().single()
        verify(atLeast = 1) { incoming.player.setAuxEffectInfo(AuxEffectInfo(newReverb.id, 1f)) }
        assertSessions(open(41), close(41), open(42))
    }

    @Test
    fun `closing releases enabled effects and cancels pending normalization work`() {
        enableInternalEffects()
        val target = Target(sessionId = 41)
        bind(target)
        assertEffectsOnSession(internalEffects(), 41)
        val normalizationJob = Job()
        effectField("volumeNormalizationJob").set(audioEffects, normalizationJob)

        audioEffects.closeAudioEffectSession()
        audioEffects.closeAudioEffectSession()

        assertTrue(normalizationJob.isCancelled)
        assertNull(effectField("volumeNormalizationJob").get(audioEffects))
        assertNull(effectField("bassBoost").get(audioEffects))
        assertNull(effectField("reverbPreset").get(audioEffects))
        assertNull(service.loudnessEnhancer)
        verify(exactly = 1) { target.player.clearAuxEffectInfo() }
        assertTrue(ShadowAudioEffect.getAudioEffects().isEmpty())
        assertSessions(open(41), close(41))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `normalization follows a same ID source handoff and resets to neutral when loudness is missing`() {
        val dispatcher = StandardTestDispatcher()
        val normalizationScope = CoroutineScope(dispatcher)
        field("coroutineScope").set(service, normalizationScope)
        Dispatchers.setMain(dispatcher)
        try {
            val first = PlaybackSourceSession()
            val second = PlaybackSourceSession()
            val firstPeriod = SourcePeriodFixture(first, 1)
            val secondPeriod = SourcePeriodFixture(second, 2)
            val incoming = PlaybackAudioSourceInfo("same", PlaybackSourceType.Downloaded, Format("same", loudnessDb = 20.25f))
            firstPeriod.publish(PlaybackAudioSourceInfo("same", PlaybackSourceType.Stream, Format("same", loudnessDb = -5.25f)))
            secondPeriod.publish(incoming)
            first.selectPeriod(1)
            second.selectPeriod(2)
            service.activePlaybackSources.commit(first)
            mockkObject(Toaster)
            every { Toaster.w(R.string.audio_extreme_loudness_warning) } just Runs
            val target = Target(sessionId = 41)
            bind(target)
            val enhancer = mockk<LoudnessEnhancer>(relaxed = true)
            service.loudnessEnhancer = enhancer
            val preferences = service.preferences
            preferences.edit().putBoolean(volumeNormalizationKey, true).commit()
            service.onSharedPreferenceChanged(preferences, volumeNormalizationKey)
            dispatcher.scheduler.runCurrent()
            verify(exactly = 1) { enhancer.setTargetGain(525) }

            preferences.edit().putFloat(loudnessBaseGainKey, -8f).putFloat(volumeBoostLevelKey, 1.25f).commit()
            service.onSharedPreferenceChanged(preferences, volumeBoostLevelKey)
            dispatcher.scheduler.runCurrent()
            verify(exactly = 1) { enhancer.setTargetGain(-150) }
            verify(exactly = 0) { Toaster.w(R.string.audio_extreme_loudness_warning) }

            service.activePlaybackSources.commit(second, first)
            val incomingPlayer = Target(sessionId = 42)
            bind(incomingPlayer)
            val nativeIncomingEnhancer = requireNotNull(service.loudnessEnhancer)
            assertEquals(42, Shadow.extract<ShadowAudioEffect>(nativeIncomingEnhancer).audioSession)
            nativeIncomingEnhancer.release()
            val incomingEnhancer = mockk<LoudnessEnhancer>(relaxed = true)
            service.loudnessEnhancer = incomingEnhancer
            dispatcher.scheduler.runCurrent()
            verifyOrder {
                enhancer.release()
                Toaster.w(R.string.audio_extreme_loudness_warning)
                incomingEnhancer.setTargetGain(-675)
                incomingEnhancer.enabled = true
            }
            firstPeriod.publish(incoming.copy(type = PlaybackSourceType.Cached, format = Format("same", loudnessDb = -2f)))
            dispatcher.scheduler.runCurrent()
            verify(exactly = 2) { enhancer.setTargetGain(any()) }
            verify(exactly = 1) { incomingEnhancer.setTargetGain(any()) }

            every { incomingEnhancer.setTargetGain(-575) } throws IllegalStateException("Effect write failed") andThen Unit
            secondPeriod.publish(incoming.copy(format = Format("same", loudnessDb = -1f)))
            dispatcher.scheduler.runCurrent()
            verify(exactly = 1) { incomingEnhancer.setTargetGain(-575) }

            // Ready-to-ready media transitions can keep the Android session and loudness.
            incomingPlayer.events(Player.EVENT_MEDIA_ITEM_TRANSITION)
            dispatcher.scheduler.runCurrent()
            verify(exactly = 2) { incomingEnhancer.setTargetGain(-575) }

            secondPeriod.publish(incoming.copy(format = null))
            dispatcher.scheduler.runCurrent()
            verify(exactly = 2) { incomingEnhancer.setTargetGain(-675) }
            assertSessions(open(41), close(41), open(42))
        } finally {
            normalizationScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `ready callback retries failed effect construction on unchanged session`() {
        assertFailedConstructionRetries(Player.EVENT_PLAYBACK_STATE_CHANGED)
    }

    @Test
    fun `failed reverb detach still releases effects and cancels normalization`() {
        enableInternalEffects()
        val target = Target(sessionId = 41)
        bind(target)
        val reverb = effectField("reverbPreset").get(audioEffects) as PresetReverb
        val normalizationJob = Job()
        effectField("volumeNormalizationJob").set(audioEffects, normalizationJob)
        var reverbWasLiveAtDetach = false
        every { target.player.clearAuxEffectInfo() } answers {
            reverbWasLiveAtDetach = ShadowAudioEffect.getAudioEffects().contains(reverb)
            throw IllegalStateException("detach failed")
        }

        audioEffects.closeAudioEffectSession()

        assertTrue(reverbWasLiveAtDetach)
        assertTrue(normalizationJob.isCancelled)
        assertNull(effectField("volumeNormalizationJob").get(audioEffects))
        assertNull(effectField("bassBoost").get(audioEffects))
        assertNull(effectField("reverbPreset").get(audioEffects))
        assertNull(service.loudnessEnhancer)
        assertTrue(ShadowAudioEffect.getAudioEffects().isEmpty())
        assertSessions(open(41), close(41))
    }

    @Test
    fun `session callback retries failed effect construction on unchanged session`() {
        assertFailedConstructionRetries(Player.EVENT_AUDIO_SESSION_ID)
    }

    private fun assertFailedConstructionRetries(event: Int) {
        enableInternalEffects()
        RetryableAudioEffectShadow.failNextBassBoostSetup = true
        val target = Target(sessionId = 41, state = Player.STATE_BUFFERING)
        bind(target)
        assertNull(effectField("bassBoost").get(audioEffects))
        val reverb = effectField("reverbPreset").get(audioEffects) as PresetReverb
        val loudness = requireNotNull(service.loudnessEnhancer)
        assertEquals(setOf(reverb, loudness), ShadowAudioEffect.getAudioEffects().toSet())

        target.state = Player.STATE_READY
        target.events(event)

        assertEffectsOnSession(internalEffects(), 41)
        assertSame(reverb, effectField("reverbPreset").get(audioEffects))
        assertSame(loudness, service.loudnessEnhancer)
        assertEquals(internalEffects().toSet(), ShadowAudioEffect.getAudioEffects().toSet())
        assertSessions(open(41))
    }

    private fun enableInternalEffects() {
        service.preferences.edit()
            .putBoolean(bassboostEnabledKey, true)
            .putFloat(bassboostLevelKey, 0.5f)
            .putString(audioReverbPresetKey, PresetsReverb.SMALLROOM.name)
            .putBoolean(volumeNormalizationKey, true)
            .commit()
    }

    private fun internalEffects(): List<AudioEffect> = listOf(
        effectField("bassBoost").get(audioEffects) as BassBoost,
        effectField("reverbPreset").get(audioEffects) as PresetReverb,
        requireNotNull(service.loudnessEnhancer),
    )

    private fun assertEffectsOnSession(effects: List<AudioEffect>, sessionId: Int) {
        assertEquals(setOf(BassBoost::class.java, PresetReverb::class.java, LoudnessEnhancer::class.java),
            effects.map { it.javaClass }.toSet())
        effects.forEach {
            assertEquals(sessionId, Shadow.extract<ShadowAudioEffect>(it).audioSession)
            assertTrue(ShadowAudioEffect.getAudioEffects().contains(it))
        }
        assertTrue(effects.filterIsInstance<BassBoost>().single().enabled)
        assertTrue(effects.filterIsInstance<PresetReverb>().single().enabled)
    }

    private inner class Target(
        var sessionId: Int,
        var state: Int = Player.STATE_READY,
        var readyToPlay: Boolean = true,
    ) {
        val listeners = mutableListOf<Player.Listener>()
        val player = mockk<ExoPlayer>(relaxed = true) {
            every { audioSessionId } answers { sessionId }
            every { playbackState } answers { state }
            every { playWhenReady } answers { readyToPlay }
            every { currentMediaItem } returns null
            every { addListener(any()) } answers { listeners += firstArg<Player.Listener>(); Unit }
        }

        fun events(event: Int) {
            listeners.single().onEvents(rawCallbackPlayer, this@PlayerServiceModernAudioSessionTest.events(event))
        }
    }

    private fun bind(target: Target) {
        service.player = target.player
        audioEffects.bindAudioEffectPlayer(target.player)
    }

    private fun events(event: Int) = Player.Events(FlagSet.Builder().add(event).build())

    private fun broadcasts(): List<Intent> = shadowOf(application).broadcastIntents.filter {
        it.action == AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION ||
            it.action == AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION
    }

    private fun assertSessions(vararg expected: Pair<String, Int>) {
        assertEquals(expected.toList(), broadcasts().map {
            it.action to it.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, -1)
        })
    }

    private fun open(id: Int) = AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION to id

    private fun close(id: Int) = AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION to id

    private fun field(name: String) = PlayerServiceModern::class.java.getDeclaredField(name).apply {
        isAccessible = true
    }

    private val audioEffects: PlaybackAudioEffects
        get() = PlayerServiceModern::class.java.getDeclaredMethod("getAudioEffects").apply {
            isAccessible = true
        }.invoke(service) as PlaybackAudioEffects

    private fun effectField(name: String) = PlaybackAudioEffects::class.java.getDeclaredField(name).apply {
        isAccessible = true
    }
}

/** Fails the native constructor once while retaining Robolectric's real effect lifecycle. */
@Implements(AudioEffect::class)
class RetryableAudioEffectShadow : ShadowAudioEffect() {
    // Android 13 added device routing and attribution arguments to the native constructor.
    @Implementation(minSdk = 33, maxSdk = 33)
    @Suppress("UNUSED_PARAMETER")
    protected fun native_setup(
        audioEffectThis: Any?,
        type: String?,
        uuid: String?,
        priority: Int,
        audioSession: Int,
        deviceType: Int,
        deviceAddress: String?,
        id: IntArray?,
        descriptor: Array<Any?>?,
        attributionSource: Parcel?,
        probe: Boolean,
    ): Int {
        if (failNextBassBoostSetup && type == AudioEffect.EFFECT_TYPE_BASS_BOOST.toString()) {
            failNextBassBoostSetup = false
            return AudioEffect.ERROR_NO_INIT
        }
        return super.native_setup(audioEffectThis, type, uuid, priority, audioSession, id,
            descriptor, null)
    }

    companion object {
        var failNextBassBoostSetup = false
    }
}
