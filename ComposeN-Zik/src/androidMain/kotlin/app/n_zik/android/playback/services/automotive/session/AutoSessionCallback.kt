package app.n_zik.android.playback.services.automotive.session

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.cancel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import timber.log.Timber

import app.n_zik.android.playback.services.hasCompleteStreamingEntry
import app.n_zik.android.core.network.utils.NetworkQualityHelper
import app.n_zik.android.core.database.Database
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.playback.services.automotive.browse.AutoBrowseTree
import app.n_zik.android.playback.services.automotive.browse.AutoSearchResults
import app.n_zik.android.playback.services.automotive.models.AutoAccessPolicy
import app.n_zik.android.playback.services.automotive.models.AutoParentalControl
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.android.playback.services.diagnostics.PLAYBACK_DIAG_TAG
import app.n_zik.android.playback.services.diagnostics.SEEK_PLAYER_COMMANDS
import app.n_zik.android.playback.services.diagnostics.seekCommandName
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.utils.coroutines.NzikDispatchers

@UnstableApi
class AutoSessionCallback(
    val context: Context,
    val database: Database,
    val downloadHelper: MyDownloadHelper,
    private val playbackReady: Deferred<Unit>? = null,
) : MediaLibrarySession.Callback {
    private val scope = NzikDispatchers.fireAndForget(NzikDispatchers.UI)
    private var observationJob: Job? = null
    private val savedPlaylistObserver = AutoSavedPlaylistObserver(scope, database, activeProfile = { getActiveProfile(context) })
    private val selectionRequestLock = Any()
    private var deferredStartupRestore: (() -> Unit)? = null
    private val startupHandler = Handler(Looper.getMainLooper())
    private val queueApplicationOwner = AutoQueueApplicationOwner(::postDeferredStartupRestore)
    private var pendingRequest: AutoQueueApplicationOwner.Request? = null
    private var activeSession: MediaSession? = null

    internal fun wrapPlayer(player: Player): Player = queueApplicationOwner.wrap(player, ::appendQueueLimit)

    private fun appendQueueLimit(): Int {
        val configured = context.autoQueueLimit()
        if (configured == Int.MAX_VALUE) return configured
        val session = activeSession ?: return Int.MAX_VALUE
        val controller = session.controllerForCurrentRequest ?: return Int.MAX_VALUE
        return if (session.isAutoCompanionController(controller)) configured else Int.MAX_VALUE
    }

    private fun postDeferredStartupRestore() {
        startupHandler.post {
            synchronized(selectionRequestLock) {
                if (pendingRequest?.let(queueApplicationOwner::pending) != true) {
                    val restore = deferredStartupRestore
                    deferredStartupRestore = null
                    restore?.invoke()
                }
            }
        }
    }

    internal fun restoreStartupQueueIfUnowned(restore: () -> Unit) {
        synchronized(selectionRequestLock) {
            if (pendingRequest?.let(queueApplicationOwner::pending) == true) deferredStartupRestore = restore
            else restore()
        }
    }
    private var pendingSelection: ListenableFuture<MediaSession.MediaItemsWithStartPosition>? = null
    private val accessEpoch = java.util.concurrent.atomic.AtomicLong()
    private var lastExplicitAccessInvalidation = 0L
    private val browsedParents = linkedMapOf<String, Int>()
    lateinit var binder: PlayerServiceModern.Binder
    var toggleLike: () -> Unit = {}
    var toggleDownload: () -> Unit = {}
    var toggleRepeat: () -> Unit = {}
    var toggleShuffle: () -> Unit = {}
    var startRadio: () -> Unit = {}
    var callPause: () -> Unit = {}
    var actionSearch: () -> Unit = {}
    // Issue #866 (gh-866): discover command button (notification + AA overflow).
    var toggleDiscover: () -> Unit = {}

    private val autoBrowseTree = AutoBrowseTree(context, database, downloadHelper)
    private val autoSearchResults = AutoSearchResults(context, autoBrowseTree, selectionRequestLock) { accessPolicy().online }
    private val playlistPlaybackSource = AutoPlaylistPlaybackSource(
        context, database, downloadHelper, autoBrowseTree.deviceGroupsHandler,
    ) { songId ->
        ::binder.isInitialized && binder.cache.hasCompleteStreamingEntry(songId)
    }
    private val itemLookup = AutoSessionItemLookup(
        context = context,
        database = database,
        autoBrowseTree = autoBrowseTree,
        currentBinder = { if (::binder.isInitialized) binder else null },
        accessPolicy = ::accessPolicy,
        accessEpoch = accessEpoch::get,
        selectionRequestLock = selectionRequestLock,
        browsedParents = browsedParents,
    )
    private val selectionResolver = AutoSelectionResolver(
        context, database, downloadHelper, autoBrowseTree, playlistPlaybackSource, ::accessPolicy,
        currentBinder = { if (::binder.isInitialized) binder else null },
    )
    private val browseVisits = AutoSessionBrowseVisits(
        context = context,
        database = database,
        scope = scope,
        selectionRequestLock = selectionRequestLock,
        accessEpoch = accessEpoch::get,
        online = { accessPolicy().online },
        recordBrowse = savedPlaylistObserver::recordBrowse,
        browsedParents = browsedParents,
    )

    private val containerDislikeCommands = AutoSessionContainerDislikeCommands(
        context, database, scope, playbackReady, autoBrowseTree,
        selectionRequestLock, accessEpoch::get, browsedParents,
    )

    private val browseRequests = AutoSessionBrowseRequests(
        context, database, scope, playbackReady, autoBrowseTree,
        currentBinder = { if (::binder.isInitialized) binder else null },
        selectionRequestLock = selectionRequestLock,
        accessEpoch = accessEpoch,
        lastExplicitAccessInvalidation = { lastExplicitAccessInvalidation },
        browsedParents = browsedParents,
        browseVisits = browseVisits,
        savedPlaylistObserver = savedPlaylistObserver,
        containerDislikeCommands = containerDislikeCommands,
    )

    private fun accessPolicy() = AutoAccessPolicy(context, database, downloadHelper, if (::binder.isInitialized) binder else null)

    private val controllerCommands = AutoControllerCommands(::accessPolicy)

    internal fun observeRepository(session: MediaLibrarySession, onNetworkChange: () -> Unit) {
        observationJob?.cancel()
        savedPlaylistObserver.stop()
        var online = accessPolicy().online
        // A controller may have connected before the real player and network observer were installed.
        refreshAccessCommands(session)
        observationJob = scope.launch {
            NetworkQualityHelper.observeConnection(context).collect { connected ->
                if (connected != online) {
                    online = connected
                    invalidatePublication(networkChange = true)
                    publishAccess(session)
                    onNetworkChange()
                }
            }
        }
        savedPlaylistObserver.start { profile -> notifySavedPlaylistChildren(session, profile) }
    }

    private fun notifySavedPlaylistChildren(session: MediaLibrarySession, profile: String) {
        publishAutoSavedPlaylistChildren(session, profile, context, autoBrowseTree, browsedParents)
    }

    /** Synchronous ownership invalidation also catches rapid profile or offline round trips. */
    internal fun invalidatePublication() = invalidatePublication(networkChange = false)

    internal fun invalidateSearchPublication(session: MediaLibrarySession) {
        val parents = synchronized(selectionRequestLock) {
            if (queueApplicationOwner.invalidatePendingSearch()) {
                pendingSelection?.cancel(true)
                pendingSelection = null
            }
            autoBrowseTree.invalidateSearch()
            synchronized(browsedParents) {
                browsedParents.keys.filter(autoBrowseTree::isSearchParent).onEach { parent ->
                    browsedParents[parent] = Int.MAX_VALUE
                }
            }
        }
        parents.forEach { session.notifyChildrenChanged(it, Int.MAX_VALUE, null) }
    }

    private fun invalidatePublication(networkChange: Boolean) {
        synchronized(selectionRequestLock) {
            val epoch = accessEpoch.incrementAndGet()
            containerDislikeCommands.clear()
            if (!networkChange) lastExplicitAccessInvalidation = epoch
            queueApplicationOwner.invalidate()
            pendingSelection?.cancel(true)
            pendingSelection = null
            autoBrowseTree.invalidateAccess()
            // Provider/policy invalidation makes previously browsed counts unknown too.
            synchronized(browsedParents) { browsedParents.replaceAll { _, _ -> Int.MAX_VALUE } }
        }
    }

    /** Invalidates pending publications and updates visible commands after policy changes. */
    fun invalidateAccess(session: MediaLibrarySession) {
        invalidatePublication()
        publishAccess(session)
    }

    internal fun publishAccess(session: MediaLibrarySession) {
        refreshAccessCommands(session)
        notifyKnownChildren(session, accessChanged = true)
    }

    internal fun refreshAccessCommands(session: MediaLibrarySession) {
        controllerCommands.refresh(session)
    }

    fun refreshArtwork(session: MediaLibrarySession) {
        autoBrowseTree.refreshArtwork()
        notifyKnownChildren(session)
    }

    internal suspend fun refreshChangedArtwork(session: MediaLibrarySession) {
        publishChangedAutoArtwork(session, context, autoBrowseTree)
    }

    private fun notifyKnownChildren(session: MediaLibrarySession, accessChanged: Boolean = false) {
        val parents = synchronized(browsedParents) { browsedParents.toMutableMap() }
        val online = accessPolicy().online
        publishAutoKnownChildren(session, context, parents, online, accessChanged)
    }

    override fun onDisconnected(session: MediaSession, controller: MediaSession.ControllerInfo) {
        controllerCommands.remove(controller)
        browseVisits.disconnect(controller) {
            containerDislikeCommands.removeController(controller)
        }
        autoBrowseTree.releaseBrowser(controller)
        super.onDisconnected(session, controller)
    }

    override fun onSubscribe(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> {
        return browseVisits.subscribe(browser, parentId, super.onSubscribe(session, browser, parentId, params))
    }

    override fun onUnsubscribe(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
    ): ListenableFuture<LibraryResult<Void>> {
        browseVisits.unsubscribe(browser, parentId)
        return super.onUnsubscribe(session, browser, parentId)
    }

    fun release() {
        activeSession = null
        synchronized(selectionRequestLock) { deferredStartupRestore = null }
        synchronized(selectionRequestLock) {
            containerDislikeCommands.clear()
            queueApplicationOwner.invalidate()
            pendingSelection?.cancel(true)
            pendingSelection = null
        }
        queueApplicationOwner.release()
        observationJob?.cancel()
        savedPlaylistObserver.stop()
        autoBrowseTree.selectionStore.clear()
        controllerCommands.clear()
        scope.cancel()
    }

    override fun onConnectAsync(
        session: MediaSession,
        controller: MediaSession.ControllerInfo
    ): ListenableFuture<MediaSession.ConnectionResult> {
        activeSession = session
        logAutoConnection(controller)
        val defaultSessionCommands = controllerCommands.defaultsFor(session)
        synchronized(selectionRequestLock) { containerDislikeCommands.removeController(controller) }
        return Futures.immediateFuture(controllerCommands.accept(controller, defaultSessionCommands))
    }

    override fun onPostConnect(
        session: MediaSession,
        controller: MediaSession.ControllerInfo
    ) {
        super.onPostConnect(session, controller)
        // Media3 registers the controller after the connection result is accepted.
        if (session.isAutoCompanionController(controller)) {
            session.setSessionActivity(controller, null)
        }
    }

    /** Issue #881 (gh-881): observe seek commands requested by AOSP-interop session controllers */
    // onPlayerCommandRequest is @Deprecated in media3 1.10.1 - it is still the ONLY AOSP-interop
    // hook available (the legacy onSeek* overrides are gone), so the diagnostic stays on it.
    @Suppress("DEPRECATION")
    override fun onPlayerCommandRequest(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        playerCommand: Int
    ): Int {
        if (playerCommand in SEEK_PLAYER_COMMANDS) {
            Timber.tag(PLAYBACK_DIAG_TAG).d(
                "SEEK_SESSION op=%s controller=%s",
                seekCommandName(playerCommand),
                controller.javaClass.simpleName,
            )
        }
        // Default handler inherited from the MediaSession.Callback parent (MediaLibrarySession.Callback
        // declares only browse commands) - pure pass-through, zero behavior change.
        return super.onPlayerCommandRequest(session, controller, playerCommand)
    }

    override fun onSearch(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: MediaLibraryService.LibraryParams?
    ): ListenableFuture<LibraryResult<Void>> = autoSearchResults.search(session, browser, query, params)

    override fun onGetSearchResult(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: MediaLibraryService.LibraryParams?
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = autoSearchResults.results(query, page, pageSize, params)

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> {
        containerDislikeCommands.dispatch(session, controller, customCommand.customAction, args)?.let { return it }
        val readiness = playbackReady
        if (readiness != null && !readiness.isCompleted) {
            return scope.future(NzikDispatchers.UI) {
                readiness.await()
                handleCustomCommand(customCommand)
            }
        }
        if (readiness?.isCancelled == true) {
            return Futures.immediateFuture(SessionResult(SessionError.ERROR_INVALID_STATE))
        }
        return Futures.immediateFuture(handleCustomCommand(customCommand))
    }

    private fun handleCustomCommand(customCommand: SessionCommand): SessionResult {
        if (!accessPolicy().allowsCommand(customCommand.customAction)) {
            return SessionResult(SessionError.ERROR_NOT_SUPPORTED)
        }
        dispatchAutoPlaybackCommand(
            action = customCommand.customAction,
            toggleLike = { toggleLike() },
            toggleDownload = { toggleDownload() },
            toggleShuffle = { toggleShuffle() },
            toggleRepeat = { toggleRepeat() },
            startRadio = { startRadio() },
            actionSearch = { actionSearch() },
            toggleDiscover = { toggleDiscover() },
        )
        return SessionResult(SessionResult.RESULT_SUCCESS)
    }

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> = browseRequests.root(browser, params)

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
        browseRequests.children(session, browser, parentId, page, pageSize, params)

    @OptIn(UnstableApi::class)
    override fun onGetItem(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> = scope.future(NzikDispatchers.DATA) {
        playbackReady?.await()
        itemLookup.resolve(mediaId)
    }
    // Mapping and queue resolution perform disk work; Media3 receives the result on its own thread.
    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = synchronized(selectionRequestLock) {
        val selected = mediaItems.getOrNull(if (startIndex == -1) 0 else startIndex)
        val request = queueApplicationOwner.begin(
            voiceSearch = selected != null && selected.mediaId == MediaItem.DEFAULT_MEDIA_ID &&
                selected.requestMetadata.mediaUri == null && !selected.requestMetadata.searchQuery.isNullOrBlank(),
        )
        pendingRequest = request
        pendingSelection?.cancel(true)
        scope.future(NzikDispatchers.DATA) {
            playbackReady?.await()
            val requestProfile = getActiveProfile(context)
            val epoch = accessEpoch.get()
            val selectedId = selected?.mediaId
            val scopedAction = selectedId?.let(AutoMediaIdContract::isScopedAction) == true
            val capture = selectedId?.let {
                if (scopedAction) autoBrowseTree.selectionStore.resolveAction(it)
                else autoBrowseTree.selectionStore.resolve(it)
            }
            val resolved = selectionResolver.resolve(mediaItems, startIndex, startPositionMs)
            val eligible = accessPolicy().eligible(resolved.mediaItems)
            val retainedIndex = eligible.indexOfFirst { it.index == resolved.startIndex }
            val result = if (retainedIndex < 0) {
                MediaSession.MediaItemsWithStartPosition(emptyList(), 0, startPositionMs)
            } else MediaSession.MediaItemsWithStartPosition(eligible.map { it.value }, retainedIndex, resolved.startPositionMs)
            val limited = result.limitQueue(context.autoQueueLimit())
            val credited = enrichAutoSelectionMetadata(context, database, requestProfile, limited, capture != null)
            val currentCapture = selectedId?.let {
                if (scopedAction) autoBrowseTree.selectionStore.resolveAction(it)
                else autoBrowseTree.selectionStore.resolve(it)
            }
            val parentalControl = AutoParentalControl(context)
            if (getActiveProfile(context) != requestProfile || epoch != accessEpoch.get() ||
                (capture != null && currentCapture?.items !== capture.items)) {
                Timber.tag("AutoSessionCallback").w("Access or capture changed before automotive queue publication")
                throw CancellationException("Automotive queue publication invalidated")
            }
            parentalControl.permittedQueue(
                credited,
                limited.startIndex,
                limited.startPositionMs,
            )
        }.let { queueApplicationOwner.future(it, request, queueApplicationOwner.applicationLooper) }
            .also { pendingSelection = it }
    }

    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>
    ): ListenableFuture<MutableList<MediaItem>> = scope.future(NzikDispatchers.DATA) {
        playbackReady?.await()
        val requestProfile = getActiveProfile(context)
        val epoch = accessEpoch.get()
        resolveAutoQueueAppend(
            context, database, mediaItems, requestProfile, epoch, autoBrowseTree.selectionStore,
            playlistPlaybackSource, ::accessPolicy, accessEpoch::get,
        )
    }
    @Deprecated("Deprecated in Java")
    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
        onPlaybackResumption(mediaSession, controller, true)

    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        isForPlayback: Boolean,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = synchronized(selectionRequestLock) {
        // Metadata-only recent-item requests must not supersede a pending explicit selection.
        // Play may arrive while an explicit selection still resolves and the player is empty.
        // Reuse that replacement even when saved-queue resumption is disabled.
        val configuredLimit = context.autoQueueLimit()
        val resumeLimit = if (configuredLimit != Int.MAX_VALUE && mediaSession.isAutoCompanionController(controller)) {
            configuredLimit
        } else Int.MAX_VALUE
        if (!isForPlayback) return@synchronized loadPlaybackResumption(resumeLimit)
        if (pendingSelection?.isCancelled == false && pendingRequest?.let(queueApplicationOwner::pending) == true) {
            pendingRequest?.let(queueApplicationOwner::requestPlayback)
            pendingSelection?.let { return@synchronized it }
        }
        val request = queueApplicationOwner.begin()
        pendingRequest = request
        queueApplicationOwner.future(loadPlaybackResumption(resumeLimit), request, queueApplicationOwner.applicationLooper)
            .also { pendingSelection = it }
    }

    private fun loadPlaybackResumption(maxSongs: Int): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
        loadAutoQueueResumption(context, database, scope, playbackReady, accessEpoch, ::accessPolicy, maxSongs)
}
