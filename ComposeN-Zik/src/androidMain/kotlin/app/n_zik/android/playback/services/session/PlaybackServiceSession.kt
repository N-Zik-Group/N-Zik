package app.n_zik.android.playback.services.session

import android.content.SharedPreferences
import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import timber.log.Timber

import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.artwork.SessionArtworkPlayer
import app.n_zik.android.playback.services.metadata.bindPlaybackIdentity
import app.n_zik.android.playback.services.metadata.bindStoredDurationSelections
import app.n_zik.android.playback.services.metadata.notifyStoredDurationPlayerChanged
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.playback.services.automotive.browse.handlers.isAutoRewindPreference
import app.n_zik.android.playback.services.automotive.models.artwork.ArtworkRevisions
import app.n_zik.android.playback.services.automotive.session.callback.AutoSessionCallback
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.persistentQueueKey
import app.n_zik.android.data.settings.preferences

@UnstableApi
internal class PlaybackServiceSession(
    private val service: PlayerServiceModern,
    playbackReady: CompletableDeferred<Unit>,
) {
    lateinit var mediaSession: MediaLibrarySession
    val hasSession: Boolean
        get() = ::mediaSession.isInitialized
    // The token stays valid for this service instance. A restarted service rejects old notification taps.
    val openPlayerToken = System.currentTimeMillis()
    var mediaLibrarySessionCallback: AutoSessionCallback =
        AutoSessionCallback(service, Database, MyDownloadHelper, playbackReady)

    internal fun observeSessionArtwork() {
        sessionArtworkJob?.cancel()
        sessionArtworkJob = service.coroutineScope.launch(NzikDispatchers.UI) {
            ArtworkRevisions.changes.collect {
                (mediaSession.player as? SessionArtworkPlayer)?.refreshChangedArtwork()
                mediaLibrarySessionCallback.refreshChangedArtwork(mediaSession)
            }
        }
    }

    private fun bindPlaybackTrackIdentity(sessionPlayer: SessionArtworkPlayer) {
        playbackIdentityJob?.cancel()
        val profile = getActiveProfile(service)
        if (Database.FILE_NAME != Database.fileNameForProfile(profile)) return
        playbackIdentityJob = service.player.bindPlaybackIdentity(
            scope = service.coroutineScope,
            songs = Database.songTable,
            profile = profile,
            ownsProfile = { getActiveProfile(service) == profile },
            originalId = { service.preferences.getString("old_browse_id_$it", null) },
            onCurrentItem = { item -> service.events.refreshCurrentTrackIdentity(item, sessionPlayer) },
            onPlaybackMarkers = { markers, changed ->
                service.policy.committedPlaybackMarkers = markers
                if (changed.isNotEmpty() && service.preferences.getBoolean(parentalControlEnabledKey, false)) {
                    service.policy.refreshParentalPlaybackPolicy(true, changed)
                }
            },
        )
    }

    private fun buildLibrarySession(sessionPlayer: Player): MediaLibrarySession =
        createPlaybackLibrarySession(service, sessionPlayer, mediaLibrarySessionCallback, service.coroutineScope, openPlayerToken)

    private var sessionArtworkJob: Job? = null
    private var playbackIdentityJob: Job? = null

    private var autoBrowseRefreshJob: Job? = null
    private val autoRewindPreferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (isAutoRewindPreference(key)) refreshAutomotiveBrowse()
    }

    fun refreshAutomotiveBrowse() {
        if (!::mediaSession.isInitialized || service.playbackLifecycle.isDestroying) return
        autoBrowseRefreshJob?.cancel()
        autoBrowseRefreshJob = service.coroutineScope.refreshDebouncedAutomotiveBrowse(
            invalidatePublication = { mediaLibrarySessionCallback.invalidatePublication() },
            publishAccess = { mediaLibrarySessionCallback.publishAccess(mediaSession) },
        )
    }

    fun refreshAutomotiveSearch() {
        if (!::mediaSession.isInitialized || service.playbackLifecycle.isDestroying) return
        mediaLibrarySessionCallback.invalidateSearchPublication(mediaSession)
    }

    fun refreshSessionAccess() {
        if (!::mediaSession.isInitialized) return
        service.coroutineScope.refreshPlaybackSessionAccess(
            invalidatePublication = { mediaLibrarySessionCallback.invalidatePublication() },
            sessionPlayer = { mediaSession.player },
            publishAccess = { mediaLibrarySessionCallback.publishAccess(mediaSession) },
            updateNotification = { service.notifications.updateDefaultNotification() },
        )
    }

    fun initialize() {
        mediaLibrarySessionCallback.apply {
            binder = service.binder
            toggleLike = service::toggleLike
            toggleDownload = service::toggleDownload
            toggleRepeat = service::toggleRepeat
            toggleShuffle = service::toggleShuffle
            startRadio = service::startRadio
            callPause = service.binder::gracefulPause
            actionSearch = service.binder::actionSearch
            // Issue #866 (gh-866): discover command button (notification + AA overflow).
            toggleDiscover = service::toggleDiscover
        }

        // Media3 uses the global session activity for notification taps. Its one-shot token opens the player.
        // The dedicated request code prevents the widget from overwriting the token: PendingIntent ignores extras.
        // AutoSessionCallback supplies a separate override so Android Auto keeps its native session UI.
        val sessionPlayer = SessionArtworkPlayer(mediaLibrarySessionCallback.wrapPlayer(service.players.guestGuardPlayer))
        if (::mediaSession.isInitialized) {
            // Keep the token and legacy browser binder acquired during startup.
            mediaSession.player = sessionPlayer
        } else {
            mediaSession = buildLibrarySession(sessionPlayer)
        }
        bindPlaybackTrackIdentity(sessionPlayer)

        mediaLibrarySessionCallback.observeRepository(mediaSession) {
            (mediaSession.player as? SessionArtworkPlayer)?.refreshArtwork()
            service.notifications.updateDefaultNotification()
        }
        ResolvedSessionDuration.bind(service.coroutineScope, service.playerUpdateTrigger) { mediaSession.player }
        bindStoredDurationSelections(service.coroutineScope, service.playerUpdateTrigger) { service.players.guestGuardPlayer }

        observeSessionArtwork()
    }

    fun initializeWaitingSession() {
        if (hasSession) return
        // Legacy MediaBrowser needs a session binder and a synchronous root on connect.
        // Keep Play available for saved queues so Media3 can wait for resumption.
        val commands = if (service.preferences.getBoolean(persistentQueueKey, false)) {
            Player.Commands.Builder()
                .add(Player.COMMAND_PLAY_PAUSE)
                .add(Player.COMMAND_SET_MEDIA_ITEM)
                .build()
        } else Player.Commands.EMPTY
        val waitingPlayer = object : SimpleBasePlayer(Looper.getMainLooper()) {
            override fun getState(): State = State.Builder().setAvailableCommands(commands).build()

            override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> =
                Futures.immediateVoidFuture()
        }
        mediaSession = buildLibrarySession(waitingPlayer)
    }

    fun rebindMediaSessionPlayer(target: Player): Boolean {
        if (service.playbackLifecycle.isDestroying || target !== service.player) return false
        // Issue #881 (gh-881), Phase 3 Fix B (review patch): detach the OLD coalescer before
        // rebuilding the facade - its settle job (<= 1 s) could otherwise fire against the
        // fading player, which cleanupCrossfade() releases later bypassing the wrapper chain.
        return runCatching {
            service.players.currentSeekCoalescer?.detach()
            service.players.guestGuardPlayer = service.players.createGuestGuardPlayer(target)
            notifyStoredDurationPlayerChanged()
            val sessionPlayer = SessionArtworkPlayer(mediaLibrarySessionCallback.wrapPlayer(service.players.guestGuardPlayer))
            mediaSession.player = sessionPlayer
            bindPlaybackTrackIdentity(sessionPlayer)
            ResolvedSessionDuration.notifyResolved()
        }.onFailure {
            Timber.tag("PlayerServiceModern").e(it, "Failed to rebind MediaSession player")
        }.isSuccess
    }

    fun refreshAccessCommands() = mediaLibrarySessionCallback.refreshAccessCommands(mediaSession)

    fun refreshArtwork() {
        (mediaSession.player as? SessionArtworkPlayer)?.refreshArtwork()
        mediaLibrarySessionCallback.refreshArtwork(mediaSession)
    }

    fun registerRewindListener() = DataStoreUtils.prefs(service)
        .registerOnSharedPreferenceChangeListener(autoRewindPreferenceListener)

    fun unregisterRewindListener() = DataStoreUtils.prefs(service)
        .unregisterOnSharedPreferenceChangeListener(autoRewindPreferenceListener)

    fun cancelPlaybackIdentity() {
        playbackIdentityJob?.cancel()
    }

    fun cancelArtworkObservation() {
        sessionArtworkJob?.cancel()
    }

    fun cancelBrowseRefresh() {
        autoBrowseRefreshJob?.cancel()
    }
}
