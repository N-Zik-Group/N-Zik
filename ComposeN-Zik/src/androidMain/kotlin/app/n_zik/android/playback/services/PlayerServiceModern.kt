package app.n_zik.android.playback.services

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Bitmap
import android.media.audiofx.LoudnessEnhancer
import android.os.Binder as AndroidBinder
import android.os.IBinder
import androidx.annotation.MainThread
import androidx.compose.runtime.Stable
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.analytics.PlaybackStats
import androidx.media3.exoplayer.analytics.PlaybackStatsListener
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import app.n_zik.android.playback.services.audio.AudioOutputSwitch
import app.n_zik.android.playback.services.audio.PlaybackAudioEffects
import app.n_zik.android.playback.services.audio.PlaybackServiceRoutes
import app.n_zik.android.playback.services.cache.ActiveStreamingCleanup
import app.n_zik.android.playback.services.cache.PlaybackServiceCache
import app.n_zik.android.playback.services.cache.StreamingCacheChanges
import app.n_zik.android.playback.services.crossfade.PlaybackCrossfadeHandoff
import app.n_zik.android.playback.services.crossfade.PlaybackCrossfadePreparation
import app.n_zik.android.playback.services.engine.PlaybackServiceEvents
import app.n_zik.android.playback.services.engine.PlaybackServicePlayers
import app.n_zik.android.playback.services.engine.PlaybackServiceRecovery
import app.n_zik.android.playback.services.integrations.PlaybackServiceWidgets
import app.n_zik.android.playback.services.lifecycle.PlaybackServiceLifecycle
import app.n_zik.android.playback.services.lifecycle.PlaybackServicePolicy
import app.n_zik.android.playback.services.lifecycle.PlaybackServicePreferences
import app.n_zik.android.playback.services.lifecycle.PlaybackServiceSettingsRestart
import app.n_zik.android.playback.services.lifecycle.SettingsRestartPlayback
import app.n_zik.android.playback.services.metadata.StoredPlaybackMetadata
import app.n_zik.android.playback.services.notifications.PlaybackServiceNotifications
import app.n_zik.android.playback.services.notifications.dismissPlaybackNotification
import app.n_zik.android.playback.services.notifications.handleNotificationAction
import app.n_zik.android.playback.services.session.PlaybackRetiredSessionPlayer
import app.n_zik.android.playback.services.session.PlaybackServiceSession
import app.n_zik.android.playback.services.streaming.ActivePlaybackSourceSessions
import app.n_zik.android.playback.services.transport.PlaybackServiceCommands
import app.n_zik.android.playback.services.transport.PlaybackTrackBoundaryControls
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.profiles.storage.ProfileDataDirNames
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.core.media.options.AudioQualityFormat
import app.n_zik.android.core.media.options.ImageQualityFormat
import app.n_zik.android.integration.audiovolume.OnAudioVolumeChangedListener
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.models.Song
import app.n_zik.android.playback.radio.NZikRadio
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.app.intents.entry.intent
import app.n_zik.android.core.media.isExplicit
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.playback.controls.MenuQueueEdits
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.android.playback.services.session.binder

const val LOCAL_KEY_PREFIX = app.n_zik.android.data.metadata.LOCAL_KEY_PREFIX

val MediaItem.isLocal get() = mediaId.contains(LOCAL_KEY_PREFIX)
val Song.isLocal get() = id.contains(LOCAL_KEY_PREFIX)

internal val Song.isUnmatchedImport: Boolean
    get() = totalPlayTimeMs == 1L && isUnmatched

val Song.isUnmatched: Boolean
    get() = (id.length != 11 || (durationText == "00:00" && totalPlayTimeMs == 1L))
            && !id.startsWith(LOCAL_KEY_PREFIX)

@UnstableApi
class PlayerServiceModern : MediaLibraryService(),
    Player.Listener,
    PlaybackStatsListener.Callback,
    SharedPreferences.OnSharedPreferenceChangeListener,
    OnAudioVolumeChangedListener {

    internal val coroutineScope = NzikDispatchers.fireAndForget(NzikDispatchers.DATA)

    internal val playbackLifecycle = PlaybackServiceLifecycle(this, ::installNotificationProvider)
    internal val storage = PlaybackServiceCache(this)
    internal val players = PlaybackServicePlayers(this)
    internal val session = PlaybackServiceSession(this, playbackLifecycle.playbackReady)
    internal val boundaries = PlaybackTrackBoundaryControls(this)
    internal val recovery = PlaybackServiceRecovery(this)
    internal val policy = PlaybackServicePolicy(this)
    internal val preferencesOwner = PlaybackServicePreferences(this)
    internal val routes = PlaybackServiceRoutes(this)
    internal val events = PlaybackServiceEvents(this)
    internal val widgets = PlaybackServiceWidgets(this)
    internal val commands = PlaybackServiceCommands(this)
    internal val restart = PlaybackServiceSettingsRestart(this)
    internal val retiredPlayer = PlaybackRetiredSessionPlayer(this)
    internal val crossfade = PlaybackCrossfadeHandoff(this)
    internal val preparation = PlaybackCrossfadePreparation(
        this,
        isCrossfading = { crossfade.isCrossfading },
        hasRetiredPlayer = { retiredPlayer.pendingSessionPlayerRelease != null },
        commit = crossfade::commitPreparedCrossfade,
    )

    var player: ExoPlayer
        get() = players.player
        set(value) { players.player = value }

    var cache: Cache
        get() = storage.cache
        set(value) { storage.cache = value }

    var downloadCache: Cache
        get() = storage.downloadCache
        set(value) { storage.downloadCache = value }

    val playerUpdateTrigger: MutableStateFlow<Int>
        get() = players.playerUpdateTrigger

    internal val activePlaybackSources: ActivePlaybackSourceSessions
        get() = players.activePlaybackSources

    internal val maxPlaybackCaptureBytes: Long
        get() = storage.maxPlaybackCaptureBytes

    internal val storedPlaybackMetadata: StoredPlaybackMetadata?
        get() = storage.storedPlaybackMetadata

    internal var binder = Binder()
    lateinit var audioQualityFormat: AudioQualityFormat
    lateinit var imageQualityFormat: ImageQualityFormat
    lateinit var nzikRadio: NZikRadio
    internal val radioOrNull: NZikRadio?
        get() = if (::nzikRadio.isInitialized) nzikRadio else null
    var preferredDeviceId: Int? = null

    private var playbackAudioEffects: PlaybackAudioEffects? = null
    internal val audioEffects: PlaybackAudioEffects
        @Synchronized get() = playbackAudioEffects ?: PlaybackAudioEffects(this, coroutineScope, activePlaybackSources) {
            players.currentPlayer
        }.also { playbackAudioEffects = it }

    /** Exposes the current playback loudness effect. */
    var loudnessEnhancer: LoudnessEnhancer?
        get() = audioEffects.loudnessEnhancer
        set(value) {
            audioEffects.loudnessEnhancer = value
        }

    internal class CurrentMediaItem {
        // Media3 equality excludes Bundle contents. Publish link-only changes too.
        private class Snapshot(val item: MediaItem?)
        private val state = MutableStateFlow(Snapshot(null))
        val changes = state.map { it.item }
        var value: MediaItem?
            get() = state.value.item
            set(item) {
                if (item !== value) state.value = Snapshot(item)
            }
    }

    internal val currentMediaItem = CurrentMediaItem()

    internal val notifications = PlaybackServiceNotifications(this)

    var currentSongStateDownload = MutableStateFlow(Download.STATE_STOPPED)

    private fun installNotificationProvider() = setMediaNotificationProvider(notifications.createProvider())

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        preferencesOwner.refreshAutoCardArtwork()
    }

    override fun onCreate() {
        super.onCreate()
        playbackLifecycle.create(::dispatchPlaybackStart)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int =
        playbackLifecycle.start(intent, flags, startId, ::dispatchPlaybackStart)

    private fun dispatchPlaybackStart(intent: Intent?, flags: Int, startId: Int): Int =
        playbackLifecycle.dispatchPlaybackStart(intent) { super.onStartCommand(intent, flags, startId) }

    override fun onBind(intent: Intent?): IBinder? {
        playbackLifecycle.initializeIfReady(::dispatchPlaybackStart)
        return super.onBind(intent) ?: binder.takeIf { playbackLifecycle.playbackInitializationStarted }
    }

    override fun onUpdateNotificationAsync(
        session: MediaSession,
        startInForegroundRequired: Boolean,
    ): ListenableFuture<Void?> {
        if (!playbackLifecycle.playbackInitializationStarted || restart.stoppingForSettingsRestart) {
            return Futures.immediateVoidFuture()
        }
        playbackLifecycle.startupNotification.relinquish()
        return super.onUpdateNotificationAsync(session, startInForegroundRequired)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        if (playbackLifecycle.isDestroying || playbackLifecycle.playbackReady.isCancelled) return null
        playbackLifecycle.initializeIfReady(::dispatchPlaybackStart)
        session.initializeWaitingSession()
        return session.mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        playbackLifecycle.taskRemoved()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() = playbackLifecycle.destroy { super.onDestroy() }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) =
        events.onPlayWhenReadyChanged(playWhenReady, reason)

    override fun onRepeatModeChanged(repeatMode: Int) = events.onRepeatModeChanged(repeatMode)

    override fun onPlaybackStatsReady(eventTime: AnalyticsListener.EventTime, playbackStats: PlaybackStats) =
        events.onPlaybackStatsReady(eventTime, playbackStats)

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) =
        preferencesOwner.onSharedPreferenceChanged(sharedPreferences, key)

    override fun onAudioVolumeChanged(currentVolume: Int, maxVolume: Int) =
        routes.onAudioVolumeChanged(currentVolume)

    override fun onAudioVolumeDirectionChanged(direction: Int) = Unit

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) =
        events.onMediaItemTransition(mediaItem, reason)

    override fun onTimelineChanged(timeline: Timeline, reason: Int) = events.onTimelineChanged(reason)

    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) =
        events.onShuffleModeEnabledChanged(shuffleModeEnabled)

    override fun onIsPlayingChanged(isPlaying: Boolean) = events.onIsPlayingChanged(isPlaying)

    override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
        super.onPlaybackParametersChanged(playbackParameters)
        events.onPlaybackParametersChanged(playbackParameters)
    }

    override fun onPlayerError(error: PlaybackException) =
        recovery.onPlayerError(error) { super.onPlayerError(error) }

    override fun onEvents(player: Player, events: Player.Events) = this.events.onEvents(player, events)

    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
    ) {
        events.onPositionDiscontinuity(oldPosition, newPosition, reason)
        super.onPositionDiscontinuity(oldPosition, newPosition, reason)
    }

    internal fun observeSessionArtwork() = session.observeSessionArtwork()

    fun toggleLike() = binder.toggleLike()

    fun toggleDownload() {
        if (!NetworkQualityHelper.isNetworkConnected(this)) return
        binder.toggleDownload()
    }

    fun toggleRepeat() = binder.toggleRepeat()

    fun toggleShuffle() = binder.toggleShuffle()

    fun startRadio() = commands.toggleRadio()

    fun toggleDiscover() = commands.toggleDiscover()

    @MainThread
    fun updateWidgets() = widgets.updateWidgets()

    /** Refreshes the download presentation even when the current track has no Room row. */
    fun updateDownloadedState() = notifications.updateDownloadedState()

    /** Call only while the app's activity is in the foreground. */
    fun restartForegroundOrStop() = binder.restartForegroundOrStop()

    class NotificationDismissReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = dismissPlaybackNotification(context)
    }

    inner class NotificationActionReceiver : BroadcastReceiver() {
        @ExperimentalCoroutinesApi
        @FlowPreview
        override fun onReceive(context: Context, intent: Intent) {
            handleNotificationAction(intent.action, binder, { players.guestGuardPlayer }, ::startRadio, ::toggleDiscover)
        }
    }

    @Stable
    open inner class Binder : AndroidBinder() {
        fun refreshArtworkWidgets(mediaId: String? = null) = widgets.refreshArtworkWidgets(mediaId)

        val service: PlayerServiceModern
            get() = this@PlayerServiceModern

        val bitmap: Bitmap
            get() = widgets.bitmapProvider.bitmap

        /**
         * The guarded facade exposes only the transport commands allowed to a Listen Together guest.
         * The service uses the raw ExoPlayer internally.
         */
        val player: Player
            get() = players.guestGuardPlayer

        internal fun setQueueSmartShuffleOrder(expectedPlayer: Player, order: IntArray) {
            if (player === expectedPlayer && !listenTogetherGuestLock.value) {
                this@PlayerServiceModern.player.setShuffleOrder(DefaultShuffleOrder(order, System.currentTimeMillis()))
            }
        }

        val playerUpdateTrigger: StateFlow<Int>
            get() = this@PlayerServiceModern.playerUpdateTrigger

        /** Token used to reject notification taps from a previous service instance. */
        val openPlayerToken: Long
            get() = session.openPlayerToken

        val cache: Cache
            get() = this@PlayerServiceModern.cache

        internal val streamingCacheTotals: StateFlow<StreamingCacheChanges.Snapshot?>
            get() = storage.streamingCacheChanges.state

        internal val streamingCleanupCache: ActiveStreamingCleanup.BoundCache?
            get() = storage.boundStreamingCache

        val downloadCache: Cache
            get() = this@PlayerServiceModern.downloadCache

        internal val downloadCacheBytes
            get() = MyDownloadHelper.downloadCacheBytes

        val sleepTimerMillisLeft: StateFlow<Long?>
            get() = boundaries.sleepTimerControls.millisLeft

        fun startSleepTimer(delayMillis: Long) = boundaries.sleepTimerControls.start(delayMillis)

        fun startSleepTimerAtTrackEnd() = boundaries.sleepTimerControls.startAtTrackEnd()

        fun cancelSleepTimer() = boundaries.sleepTimerControls.cancel()

        val isLoadingRadio: Boolean
            get() = nzikRadio.isLoading

        val isRadioActive: Boolean
            get() = commands.isRadioRunning()

        val radioActionTextRes: Int
            get() = nzikRadio.radioActionTextRes

        /** Whether the app-wide shuffle confirmation icon is currently visible. */
        val shuffleOkFlashActive: Boolean
            get() = notifications.shuffleOkFlashActive.value

        fun triggerShuffleOkFlash() = notifications.triggerShuffleOkFlash()

        fun startRadio(
            mediaItem: MediaItem,
            append: Boolean = false,
            endpoint: NavigationEndpoint.Endpoint.Watch? = null,
            isExplicit: Boolean = false
        ) {
            nzikRadio.startRadio(mediaItem, append, endpoint, isExplicit)
        }

        fun startRadio(
            song: Song,
            append: Boolean = false,
            endpoint: NavigationEndpoint.Endpoint.Watch? = null,
            isExplicit: Boolean = false
        ) = startRadio( song.asMediaItem, append, endpoint, isExplicit )

        fun stopRadio(showToast: Boolean = false) {
            nzikRadio.stopRadio(showToast = showToast)
        }

        @MainThread
        internal fun captureMenuQueueEdit(): MenuQueueEdits.Request? = commands.menuQueueEdits.capture()

        @MainThread
        internal fun onExplicitQueueClear() {
            commands.menuQueueEdits.invalidate()
            stopRadio()
        }

        private val audioOutputSwitch = AudioOutputSwitch(
            CoroutineScope(coroutineScope.coroutineContext + NzikDispatchers.UI),
        ) { player }

        @MainThread
        fun setPreferredAudioDevice(deviceId: Int?): Boolean =
            commands.setPreferredAudioDevice(deviceId, audioOutputSwitch)

        /** Pause with a fade, through the guarded facade. */
        @MainThread
        fun gracefulPause() = commands.gracefulPause()

        /** Resume with a fade, through the guarded facade. */
        @MainThread
        fun gracefulPlay() = commands.gracefulPlay()

        internal val canRestartFromSettings: Boolean
            get() = restart.canRestartFromSettings

        internal suspend fun awaitDestruction() = restart.awaitDestruction()

        internal suspend fun awaitDestructionStarted() = restart.awaitDestructionStarted()

        internal fun captureSettingsRestartPlayback(): SettingsRestartPlayback? =
            restart.captureSettingsRestartPlayback()

        internal suspend fun restoreSettingsRestartPlayback(playback: SettingsRestartPlayback) =
            restart.restoreSettingsRestartPlayback(playback)

        internal fun stopForSettingsRestart(cleanup: ((ActiveStreamingCleanup.BoundCache?) -> Unit)?) =
            restart.stopForSettingsRestart(cleanup)

        internal fun cancelSettingsRestartStop() = restart.cancelSettingsRestartStop()

        fun restartForegroundOrStop() {
            player.pause()
            stopSelf()
        }

        fun toggleLike() = commands.toggleLike()

        fun toggleDownload() = commands.toggleDownload()

        fun toggleRepeat() = commands.toggleRepeat()

        fun toggleShuffle() = commands.toggleShuffle()

        fun actionSearch() = commands.actionSearch()
    }

    @JvmInline
    value class Action(val value: String) {
        val pendingIntent: PendingIntent
            get() = PendingIntent.getBroadcast(
                appContext(),
                100,
                Intent(value).setPackage(appContext().packageName),
                PendingIntent.FLAG_UPDATE_CURRENT.or(PendingIntent.FLAG_IMMUTABLE)
            )

        companion object {

            val pause = Action("app.n_zik.android.pause")
            val play = Action("app.n_zik.android.play")
            val playPause = Action("app.n_zik.android.playPause")
            val next = Action("app.n_zik.android.next")
            val previous = Action("app.n_zik.android.previous")
            val like = Action("app.n_zik.android.like")
            val download = Action("app.n_zik.android.download")
            val playradio = Action("app.n_zik.android.playradio")
            val discover = Action("app.n_zik.android.discover")
            val shuffle = Action("app.n_zik.android.shuffle")
            val search = Action("app.n_zik.android.search")
            val repeat = Action("app.n_zik.android.repeat")

        }
    }

    companion object {
        var isRunning = false

        const val NotificationChannelId = "default_channel_id"

        /** A distinct request code keeps the widget refresh from replacing the session token. */
        const val OpenPlayerSessionActivityRequestCode = 501

        const val SleepTimerNotificationId = 1002
        const val SleepTimerNotificationChannelId = "sleep_timer_channel_id"

        const val ROOT = "root"
        const val SONG = "song"
        const val ARTIST = "artist"
        const val ALBUM = "album"
        const val PLAYLIST = "playlist"
        const val SEARCHED = "searched"

        /** The base (unsuffixed) streaming cache directory name, see [ProfileDataDirNames.MEDIA_CACHE_DIR]. */
        const val CACHE_DIRNAME = ProfileDataDirNames.MEDIA_CACHE_DIR

    }

}
