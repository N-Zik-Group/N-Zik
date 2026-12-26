package app.n_zik.android.playback.services.lifecycle

import java.util.concurrent.TimeUnit
import android.app.Application
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.os.Looper
import androidx.media3.common.FlagSet
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.Timeline
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.analytics.PlaybackStats
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaController
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.audio.PlaybackAudioEffects
import app.n_zik.android.playback.services.cache.MediaCacheLocation
import app.n_zik.android.playback.services.cache.mediaCacheLocation
import app.n_zik.android.playback.services.diagnostics.CrossfadeAudioDiagnostics
import app.n_zik.android.playback.services.history.recordLocalPlaybackHistory
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.profiles.preferences.profilePreferences
import app.n_zik.android.MainActivity
import app.n_zik.android.MainApplication
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.awaitLibraryReady
import app.n_zik.android.data.sync.isYouTubeSyncEnabled
import app.n_zik.android.data.backup.startup.LibraryStartup
import app.n_zik.android.data.backup.startup.LibraryStartupException
import app.n_zik.android.data.backup.startup.LibraryStartupState
import app.n_zik.android.data.backup.startup.isLibraryReady
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.settings.options.SyncDirection
import app.n_zik.android.playback.services.diagnostics.DiagExoPlayer
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.data.settings.pauseListenHistoryKey
import app.n_zik.android.data.settings.persistentQueueKey
import app.n_zik.android.data.settings.syncDirectionKey
import app.n_zik.android.data.settings.syncPushHistoryKey

/** Executes the production startup prefix through primary creation and EQ-listener installation. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class PlayerServiceModernAudioStartupTest {
    private lateinit var application: Application
    private lateinit var service: PlayerServiceModern
    private val listeners = mutableListOf<Player.Listener>()
    private val analyticsListeners = mutableListOf<AnalyticsListener>()
    private var state = Player.STATE_IDLE
    private var readyToPlay = false
    private val rawPlayer = mockk<ExoPlayer>(relaxed = true)
    private val boundary = StartupAudioBoundary()

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        every { appContext() } returns application
        service = playbackServiceSpy()
        val audioManager = mockk<AudioManager> {
            every { generateAudioSessionId() } returns 41
        }
        every { service.getSystemService(AudioManager::class.java) } returns audioManager
        service.preferences.edit().clear().commit()

        mockkStatic(::mediaCacheLocation)
        every { mediaCacheLocation(any()) } returns MediaCacheLocation(
            application.cacheDir.resolve("audio-startup"), "audio-startup", "audio-startup-index.db",
        )

        mockkObject(MyDownloadHelper)
        every { MyDownloadHelper.getDownloadCache(any()) } returns mockk<Cache>(relaxed = true)
        val recovery = service.recovery
        every { recovery.createMediaSourceFactory(any()) } returns mockk<DefaultMediaSourceFactory>(relaxed = true)
        // Playback is deterministic; onCreate still constructs its real diagnostics facade.
        mockkConstructor(ExoPlayer.Builder::class)
        every { anyConstructed<ExoPlayer.Builder>().build() } returns rawPlayer
        every { rawPlayer.audioSessionId } returns 41
        every { rawPlayer.playbackState } answers { state }
        every { rawPlayer.playWhenReady } answers { readyToPlay }
        every { rawPlayer.currentMediaItem } returns null
        every { rawPlayer.addListener(any()) } answers { listeners += firstArg<Player.Listener>(); Unit }
        every { rawPlayer.addAnalyticsListener(any()) } answers { analyticsListeners += firstArg<AnalyticsListener>(); Unit }
        // The next startup phase builds MediaSession/UI integration. Stop at that explicit
        // boundary; neither onCreate nor bindAudioEffectPlayer is stubbed or invoked reflectively.
        val players = service.players
        every { players.createGuestGuardPlayer(any()) } throws boundary
    }

    @After
    fun tearDown() {
        service.coroutineScope.cancel()
        service.preferences.unregisterOnSharedPreferenceChangeListener(service)
        service.profilePreferences.unregisterOnSharedPreferenceChangeListener(
            PlaybackServicePreferences::class.java.getDeclaredField("sessionProfileListener").apply {
                isAccessible = true
            }.get(service.preferencesOwner) as SharedPreferences.OnSharedPreferenceChangeListener,
        )
        runCatching { service.cache.release() }
        PlayerServiceModern.isRunning = false
        unmockkAll()
    }

    @Test
    fun `import-only sync skips the network path for YouTube playback history`() {
        // Pausing history would also block the network check in both directions.
        mockkStatic(::recordLocalPlaybackHistory)
        every { recordLocalPlaybackHistory(any(), any(), any(), any(), any()) } returns Unit
        mockkStatic(::isYouTubeSyncEnabled)
        every { isYouTubeSyncEnabled() } returns true
        mockkStatic(::isNetworkConnected)
        every { isNetworkConnected(service) } returns false
        service.preferences.edit()
            .putBoolean(pauseListenHistoryKey, false)
            .putBoolean(syncPushHistoryKey, true)
            .putString(syncDirectionKey, SyncDirection.YT_TO_APP.name)
            .commit()

        val window = Timeline.Window().apply { mediaItem = MediaItem.fromUri("https://example.com/track") }
        val timeline = mockk<Timeline> {
            every { getWindow(0, any()) } returns window
        }
        val eventTime = AnalyticsListener.EventTime(0, timeline, 0, null, 0, timeline, 0, null, 0, 0)
        val stats = mockk<PlaybackStats> { every { totalPlayTimeMs } returns 30_000L }

        service.onPlaybackStatsReady(eventTime, stats)
        verify(exactly = 0) { isNetworkConnected(service) }

        service.preferences.edit().putString(syncDirectionKey, SyncDirection.TWO_WAY.name).commit()
        service.onPlaybackStatsReady(eventTime, stats)
        verify(exactly = 1) { isNetworkConnected(service) }
    }

    @Test
    fun `controllers receive a stable idle session while library recovery is pending`() {
        mockkStatic("app.n_zik.android.data.backup.startup.LibraryStartupWorkerGateKt")
        every { any<Context>().isLibraryReady() } returns false
        val controller = mockk<MediaSession.ControllerInfo> {
            every { packageName } returns "test.browser"
        }
        val session = requireNotNull(service.onGetSession(controller))
        val token = session.token
        val remoteFuture = MediaController.Builder(application, token).buildAsync()
        try {
            assertSame(session, service.onGetSession(controller))
            assertEquals(Player.Commands.EMPTY, session.player.availableCommands)
            assertEquals(Player.STATE_IDLE, session.player.playbackState)
            val callback = service.session.mediaLibrarySessionCallback
            val root = callback.onGetLibraryRoot(session, controller, null)
            assertTrue("Legacy connection must receive the root immediately", root.isDone)
            val rootId = requireNotNull(root.get().value).mediaId
            val children = callback.onGetChildren(session, controller, rootId, 0, 20, null)
            assertTrue("Browsing must wait for playback readiness", !children.isDone)
            verify(exactly = 0) { MyDownloadHelper.getDownloadCache(any()) }
            pumpMainUntil { remoteFuture.isDone }
            val remote = remoteFuture.get()
            assertTrue(remote.isConnected)
            assertTrue(!remote.isCommandAvailable(Player.COMMAND_PLAY_PAUSE))

            // Exercise the Media3 handoff with a real connected controller and a memory-only player.
            session.player = object : SimpleBasePlayer(Looper.getMainLooper()) {
                override fun getState(): State = State.Builder()
                    .setAvailableCommands(Player.Commands.Builder().add(Player.COMMAND_PLAY_PAUSE).build())
                    .build()
            }
            pumpMainUntil { remote.isCommandAvailable(Player.COMMAND_PLAY_PAUSE) }
            assertEquals(token, session.token)
            assertTrue(remote.isConnected)
        } finally {
            MediaController.releaseFuture(remoteFuture)
            service.onDestroy()
        }
    }

    @Test
    fun `persistent queue can receive a play request while library recovery is pending`() {
        mockkStatic("app.n_zik.android.data.backup.startup.LibraryStartupWorkerGateKt")
        every { any<Context>().isLibraryReady() } returns false
        assertTrue(service.preferences.edit().putBoolean(persistentQueueKey, true).commit())
        val controller = mockk<MediaSession.ControllerInfo> {
            every { packageName } returns "test.browser"
        }
        val session = requireNotNull(service.onGetSession(controller))
        val remoteFuture = MediaController.Builder(application, session.token).buildAsync()
        try {
            pumpMainUntil { remoteFuture.isDone }
            val remote = remoteFuture.get()
            assertTrue(remote.isCommandAvailable(Player.COMMAND_PLAY_PAUSE))
            assertTrue(remote.isCommandAvailable(Player.COMMAND_SET_MEDIA_ITEM))
            assertEquals(Player.STATE_IDLE, session.player.playbackState)
            assertTrue(!session.player.playWhenReady)

            val callback = service.session.mediaLibrarySessionCallback
            val resumption = callback.onPlaybackResumption(session, controller)
            assertTrue("Resumption must wait for library readiness", !resumption.isDone)
            verify(exactly = 0) { MyDownloadHelper.getDownloadCache(any()) }
        } finally {
            MediaController.releaseFuture(remoteFuture)
            service.onDestroy()
        }
    }

    @Test
    fun `media button received during recovery enters foreground and replays once ready`() {
        mockkStatic("app.n_zik.android.data.backup.startup.LibraryStartupWorkerGateKt")
        mockkStatic("app.n_zik.android.MainApplicationKt")
        val gate = CompletableDeferred<Unit>()
        every { any<Context>().isLibraryReady() } answers { gate.isCompleted }
        coEvery { any<Context>().awaitLibraryReady() } coAnswers { gate.await() }
        val lifecycle = service.playbackLifecycle
        every { lifecycle.initializePlayback() } answers {
            markPlaybackInitialized()
        }
        val play = Intent(Intent.ACTION_MEDIA_BUTTON)
        every { service["dispatchPlaybackStart"](play, 0, 1) } returns Service.START_STICKY

        service.onCreate()
        val mainLooper = shadowOf(Looper.getMainLooper())
        mainLooper.idle()
        assertEquals(Service.START_STICKY, service.onStartCommand(play, 0, 1))
        assertEquals(DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID, shadowOf(service).lastForegroundNotificationId)
        verify(exactly = 0) { lifecycle.initializePlayback() }
        verify(exactly = 0) { service["dispatchPlaybackStart"](play, 0, 1) }

        gate.complete(Unit)
        mainLooper.idle()
        verify(exactly = 1) { lifecycle.initializePlayback() }
        verify(exactly = 1) { service["dispatchPlaybackStart"](play, 0, 1) }

        mainLooper.idleFor(29_999, TimeUnit.MILLISECONDS)
        assertTrue(shadowOf(service).isLastForegroundNotificationAttached)
        mainLooper.idleFor(1, TimeUnit.MILLISECONDS)
        assertTrue(!shadowOf(service).isLastForegroundNotificationAttached)
    }

    @Test
    fun `failed recovery removes foreground and a later media button retries with the same session`() {
        mockkStatic("app.n_zik.android.data.backup.startup.LibraryStartupWorkerGateKt")
        mockkStatic("app.n_zik.android.MainApplicationKt")
        val gate = CompletableDeferred<Unit>()
        val readiness = MutableStateFlow<LibraryStartupState>(LibraryStartupState.Waiting)
        val startup = mockk<LibraryStartup> {
            every { state } returns readiness.asStateFlow()
            every { start() } answers { readiness.value = LibraryStartupState.Waiting }
        }
        every { service.application } returns mockk<MainApplication> {
            every { libraryStartup } returns startup
        }
        every { any<Context>().isLibraryReady() } answers { readiness.value == LibraryStartupState.Ready }
        coEvery { any<Context>().awaitLibraryReady() } coAnswers { gate.await() }
        val lifecycle = service.playbackLifecycle
        every { lifecycle.initializePlayback() } answers {
            markPlaybackInitialized()
        }
        val firstPlay = Intent(Intent.ACTION_MEDIA_BUTTON)
        val secondPlay = Intent(Intent.ACTION_MEDIA_BUTTON)
        every { service["dispatchPlaybackStart"](any<Intent>(), 0, any<Int>()) } returns Service.START_STICKY
        val controller = mockk<MediaSession.ControllerInfo>()
        val mainLooper = shadowOf(Looper.getMainLooper())
        val serviceShadow = shadowOf(service)

        service.onCreate()
        mainLooper.idle()
        val session = requireNotNull(service.onGetSession(controller))
        service.onStartCommand(firstPlay, 0, 1)
        assertTrue(serviceShadow.isLastForegroundNotificationAttached)
        val launch = shadowOf(requireNotNull(serviceShadow.lastForegroundNotification.contentIntent)).savedIntent
        assertEquals(MainActivity::class.java.name, launch.component?.className)

        val error = IllegalStateException("Recovery failed")
        readiness.value = LibraryStartupState.Failed(error)
        gate.completeExceptionally(LibraryStartupException(error))
        mainLooper.idle()
        assertTrue(serviceShadow.isForegroundStopped)
        assertTrue(!serviceShadow.isLastForegroundNotificationAttached)
        assertSame(session, service.onGetSession(controller))
        verify(exactly = 0) { service["dispatchPlaybackStart"](any<Intent>(), 0, any<Int>()) }

        service.onStartCommand(secondPlay, 0, 2)
        assertTrue(serviceShadow.isLastForegroundNotificationAttached)
        verify(exactly = 1) { startup.start() }
        readiness.value = LibraryStartupState.Ready
        mainLooper.idle()
        assertSame(session, service.onGetSession(controller))
        verifyOrder {
            service["dispatchPlaybackStart"](firstPlay, 0, 1)
            service["dispatchPlaybackStart"](secondPlay, 0, 2)
        }
        session.release()
    }

    @Test
    fun `onCreate prefix installs primary listener which publishes real open and close broadcasts`() {
        // Suppress unrelated network/store background work in the real playback initialization.
        service.coroutineScope.cancel()
        try {
            service.onCreate()
            fail("Expected the named boundary after primary audio initialization")
        } catch (actual: StartupAudioBoundary) {
            assertSame(boundary, actual)
        }
        assertTrue(service.player is DiagExoPlayer)
        verify(exactly = 1) { rawPlayer.addListener(service) }
        // Per-player sessions (Metrolist model): startup must not pin an explicit session;
        // the raw player keeps the one ExoPlayer allocated for it.
        verify(exactly = 0) { rawPlayer.setAudioSessionId(any()) }
        assertSame(service.player, effectField("audioEffectPlayer").get(audioEffects))
        assertEquals(1, analyticsListeners.count { it is CrossfadeAudioDiagnostics })
        val listener = effectField("audioEffectListener").get(audioEffects) as Player.Listener
        assertTrue("Startup must attach its EQ listener to the raw primary", listeners.any { it === listener })
        assertSessions()

        state = Player.STATE_READY
        readyToPlay = true
        listener.onEvents(rawPlayer, events(Player.EVENT_PLAYBACK_STATE_CHANGED))
        assertSessions(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION to 41)
        val opened = broadcasts().single()
        assertEquals(service.packageName, opened.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME))
        assertEquals(AudioEffect.CONTENT_TYPE_MUSIC, opened.getIntExtra(AudioEffect.EXTRA_CONTENT_TYPE, -1))

        readyToPlay = false
        listener.onEvents(rawPlayer, events(Player.EVENT_PLAY_WHEN_READY_CHANGED))
        assertSessions(
            AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION to 41,
            AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION to 41,
        )

        readyToPlay = true
        listener.onEvents(rawPlayer, events(Player.EVENT_PLAY_WHEN_READY_CHANGED))
        // The real shutdown helper is valid at this boundary; full onDestroy requires later init.
        audioEffects.closeAudioEffectSession()
        verify(exactly = 1) { rawPlayer.removeListener(listener) }
        listener.onEvents(rawPlayer, events(Player.EVENT_PLAY_WHEN_READY_CHANGED))
        assertSessions(
            AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION to 41,
            AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION to 41,
            AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION to 41,
            AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION to 41,
        )
    }

    private fun events(event: Int) = Player.Events(FlagSet.Builder().add(event).build())

    private fun pumpMainUntil(condition: () -> Boolean) {
        val mainLooper = shadowOf(Looper.getMainLooper())
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!condition() && System.nanoTime() < deadline) {
            mainLooper.idle()
            Thread.sleep(5)
        }
        assertTrue("Media3 did not reach the expected controller state", condition())
    }

    private fun broadcasts(): List<Intent> = shadowOf(application).broadcastIntents.filter {
        it.action == AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION ||
            it.action == AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION
    }

    private fun assertSessions(vararg expected: Pair<String, Int>) {
        assertEquals(expected.toList(), broadcasts().map {
            it.action to it.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, -1)
        })
    }

    private fun markPlaybackInitialized() {
        PlaybackServiceLifecycle::class.java.getDeclaredField("playbackInitializationStarted").apply {
            isAccessible = true
        }.setBoolean(service.playbackLifecycle, true)
    }

    private val audioEffects: PlaybackAudioEffects
        get() = service.audioEffects

    private fun effectField(name: String) = PlaybackAudioEffects::class.java.getDeclaredField(name).apply {
        isAccessible = true
    }

    private class StartupAudioBoundary : RuntimeException()
}
