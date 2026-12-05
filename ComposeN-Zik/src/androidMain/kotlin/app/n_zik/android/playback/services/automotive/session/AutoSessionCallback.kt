package app.n_zik.android.playback.services.automotive.session

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.media.MediaBrowserService.BrowserRoot
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.withContext
import kotlinx.coroutines.cancel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import timber.log.Timber

import app.n_zik.android.playback.services.hasCompleteStreamingEntry
import app.n_zik.android.playback.services.withSessionDisplayTitle
import app.n_zik.innertube.utils.from
import app.n_zik.android.core.network.utils.NetworkQualityHelper
import app.n_zik.android.enums.MaxSongs
import app.n_zik.android.utils.getEnum
import app.n_zik.android.utils.maxSongsInQueueAndroidAutoKey
import app.n_zik.android.utils.LikedSongsImportOwner
import app.n_zik.android.utils.autosyncLikesKey
import app.n_zik.android.utils.importYTMLikedSongs
import app.n_zik.android.utils.showFavoritesPlaylistKey
import app.n_zik.android.utils.preferences
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.podcastSourceBrowseId
import app.n_zik.android.components.podcast.repairEditablePodcastOrigins
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.playback.services.automotive.browse.PaginationHelper
import app.n_zik.android.playback.services.automotive.browse.AutoBrowseTree
import app.n_zik.android.playback.services.automotive.browse.handlers.isAutoFavoritesParent
import app.n_zik.android.playback.services.automotive.browse.handlers.autoSearchCategories
import app.n_zik.android.components.playlist.refreshPlaylistSource
import app.n_zik.android.core.profiles.ProfileWorkOwner
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import app.n_zik.android.core.profiles.boundProcessStorageIdentity
import app.n_zik.android.playback.services.automotive.browse.isAutoSavedPlaylistParent
import app.n_zik.android.playback.services.automotive.browse.showsUnavailableLibraryTracks
import app.n_zik.android.playback.services.automotive.browse.AutoPlaylistVisits
import app.n_zik.android.playback.services.automotive.models.AutoAccessPolicy
import app.n_zik.android.playback.services.automotive.models.AutoParentalControl
import app.n_zik.android.playback.services.automotive.models.CancellableAutoMediaItemMapper
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.android.utils.playlist.PlaylistRefreshPreferences
import app.n_zik.android.playback.services.diagnostics.PLAYBACK_DIAG_TAG
import app.n_zik.android.playback.services.diagnostics.SEEK_PLAYER_COMMANDS
import app.n_zik.android.playback.services.diagnostics.seekCommandName
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.BuildConfig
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
    private val playlistVisits = AutoPlaylistVisits<MediaSession.ControllerInfo>()
    private val openingPlaylistRefreshes = mutableSetOf<Pair<String, Long>>()
    private val selectionRequestLock = Any()
    private var deferredStartupRestore: (() -> Unit)? = null
    private val startupHandler = Handler(Looper.getMainLooper())
    private val queueApplicationOwner = AutoQueueApplicationOwner(::postDeferredStartupRestore)
    private var pendingRequest: AutoQueueApplicationOwner.Request? = null

    internal fun wrapPlayer(player: Player): Player = queueApplicationOwner.wrap(player)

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
    private val playlistPlaybackSource = AutoPlaylistPlaybackSource(
        context, database, downloadHelper, autoBrowseTree.deviceGroupsHandler,
    ) { songId ->
        ::binder.isInitialized && binder.cache.hasCompleteStreamingEntry(songId)
    }
    private val selectionResolver = AutoSelectionResolver(
        context, database, downloadHelper, autoBrowseTree, playlistPlaybackSource, ::accessPolicy,
        currentBinder = { if (::binder.isInitialized) binder else null },
    )
    private val favoritesVisits = mutableSetOf<Pair<MediaSession.ControllerInfo, String>>()

    private data class CurrentContainer(val action: String, val id: String, val owner: ProfileStorageIdentity)
    private val currentContainers = mutableMapOf<MediaSession.ControllerInfo, CurrentContainer>()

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

    private fun refreshPlaylistOnVisit(
        playlistId: Long,
        profile: String,
        epoch: Long,
    ) {
        val owner = boundProcessStorageIdentity()?.takeIf { it.id == profile } ?: return
        val key = profile to playlistId
        val canRefresh = {
            accessEpoch.get() == epoch && accessPolicy().online && ProfileWorkOwner.isBound(context, owner)
        }
        if (!synchronized(openingPlaylistRefreshes) { openingPlaylistRefreshes.add(key) }) return
        scope.launch(NzikDispatchers.DATA) {
            try {
                if (!canRefresh()) return@launch
                val playlist = database.playlistTable.findById(playlistId).first() ?: return@launch
                if (playlist.isEditable && podcastSourceBrowseId(playlist.browseId) != null) {
                    repairEditablePodcastOrigins(playlist, repairAllowed = canRefresh)
                    return@launch
                }
                val preferences = PlaylistRefreshPreferences(context)
                refreshPlaylistSource(playlist, refreshAllowed = {
                    canRefresh() && preferences.get(playlist)
                })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("AutoSessionCallback").w(error, "Unable to refresh the opened playlist")
            } finally {
                synchronized(openingPlaylistRefreshes) { openingPlaylistRefreshes.remove(key) }
            }
        }
    }

    /** Synchronous ownership invalidation also catches rapid profile or offline round trips. */
    internal fun invalidatePublication() = invalidatePublication(networkChange = false)

    private fun invalidatePublication(networkChange: Boolean) {
        synchronized(selectionRequestLock) {
            val epoch = accessEpoch.incrementAndGet()
            currentContainers.clear()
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
        playlistVisits.leave(controller)
        synchronized(selectionRequestLock) {
            favoritesVisits.removeAll { it.first == controller }
            currentContainers.remove(controller)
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
        val subscription = super.onSubscribe(session, browser, parentId, params)
        if (!isAutoSavedPlaylistParent(parentId)) return subscription
        val profile = getActiveProfile(context)
        val epoch = accessEpoch.get()
        val playlistId = playlistVisits.enter(browser, parentId)
        return scope.future(NzikDispatchers.UI) {
            val result = subscription.await()
            if (result.resultCode != LibraryResult.RESULT_SUCCESS) {
                playlistVisits.leave(browser, parentId)
            } else if (getActiveProfile(context) == profile && accessEpoch.get() == epoch) {
                savedPlaylistObserver.recordBrowse(profile, parentId)
                // Saved rows render independently of the network refresh.
                if (playlistId != null && playlistVisits.contains(browser, parentId)) {
                    refreshPlaylistOnVisit(playlistId, profile, epoch)
                }
            }
            result
        }
    }

    override fun onUnsubscribe(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
    ): ListenableFuture<LibraryResult<Void>> {
        playlistVisits.leave(browser, parentId)
        if (isAutoFavoritesParent(parentId)) {
            synchronized(selectionRequestLock) { favoritesVisits.removeAll { it.first == browser } }
        }
        return super.onUnsubscribe(session, browser, parentId)
    }

    fun release() {
        synchronized(selectionRequestLock) { deferredStartupRestore = null }
        synchronized(selectionRequestLock) {
            currentContainers.clear()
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
        if (BuildConfig.DEBUG && Timber.treeCount > 0) {
            runCatching {
                val hints = controller.connectionHints
                val keys = hints.keySet().sorted().take(32)
                Timber.tag("AutoConnection").d(
                    "client=%s uid=%d version=%d interface=%d trusted=%s verified=%s maxItemCommands=%d hintKeys=%s standardHints=%s",
                    controller.packageName, controller.uid, controller.controllerVersion, controller.interfaceVersion,
                    controller.isTrusted, controller.isPackageNameVerified, controller.maxCommandsForMediaItems,
                    keys, standardBrowseHints(hints),
                )
            }.onFailure { Timber.tag("AutoConnection").d("Connection diagnostics unavailable") }
        }
        val defaultSessionCommands = controllerCommands.defaultsFor(session)
        synchronized(selectionRequestLock) { currentContainers.remove(controller) }
        return Futures.immediateFuture(controllerCommands.accept(controller, defaultSessionCommands))
    }

    private fun standardBrowseHints(hints: Bundle?): List<String> = listOf(
        BrowserRoot.EXTRA_SUGGESTED, BrowserRoot.EXTRA_RECENT, BrowserRoot.EXTRA_OFFLINE,
        MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
        MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE,
        MediaConstants.EXTRAS_KEY_ROOT_CHILDREN_LIMIT,
        MediaConstants.EXTRA_KEY_ROOT_CHILDREN_BROWSABLE_ONLY,
        "androidx.media.MediaBrowserCompat.Extras.KEY_ROOT_CHILDREN_SUPPORTED_FLAGS",
        "android.media.browse.CONTENT_STYLE_SUPPORTED",
    ).mapNotNull { key ->
        @Suppress("DEPRECATION")
        val value = hints?.get(key)
        if (value is Boolean || value is Int) "$key=$value" else null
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
    ): ListenableFuture<LibraryResult<Void>> {
        if (!accessPolicy().online) return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_NOT_SUPPORTED))
        Timber.tag("AutoSessionCallback").d("onSearch: $query")
        autoBrowseTree.clearCache()
        session.notifySearchResultChanged(browser, query, autoSearchCategories(context, query).size, params)
        return Futures.immediateFuture(LibraryResult.ofVoid(params))
    }

    override fun onGetSearchResult(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: MediaLibraryService.LibraryParams?
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        if (page < 0 || pageSize <= 0) return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
        if (!accessPolicy().online) return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.of(), params))
        return synchronized(selectionRequestLock) {
            val profile = getActiveProfile(context)
            val results = PaginationHelper.slice(autoSearchCategories(context, query), page, pageSize)
            autoBrowseTree.retainFolders(results, profile)
            Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(results), params))
        }
    }

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> {
        val action = customCommand.customAction
        if (action == AutoSessionConstants.ACTION_DISLIKE_ALBUM || action == AutoSessionConstants.ACTION_DISLIKE_ARTIST) {
            val target = synchronized(selectionRequestLock) { currentContainers[controller]?.takeIf { it.action == action } }
                ?: return Futures.immediateFuture(SessionResult(SessionError.ERROR_BAD_VALUE))
            return scope.future(NzikDispatchers.DATA) {
                playbackReady?.await()
                try {
                    val changed = database.awaitWriteBatch {
                        val stillOwned = synchronized(selectionRequestLock) { currentContainers[controller] === target }
                        if (!stillOwned || !ProfileWorkOwner.isBound(context, target.owner) ||
                            Database.FILE_NAME != Database.fileNameForProfile(target.owner.id)
                        ) return@awaitWriteBatch 0
                        if (action == AutoSessionConstants.ACTION_DISLIKE_ALBUM) albumTable.toggleDislike(target.id)
                        else artistTable.toggleDislike(target.id)
                    }
                    SessionResult(if (changed > 0) SessionResult.RESULT_SUCCESS else SessionError.ERROR_BAD_VALUE)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Timber.tag("AutoSessionCallback").w(error, "Could not change container dislike")
                    SessionResult(SessionError.ERROR_UNKNOWN)
                }
            }
        }
        if (customCommand.customAction == AutoSessionConstants.ACTION_REMOVE_CONTAINER_DISLIKE) {
            val mediaId = args.getString(MediaConstants.EXTRA_KEY_MEDIA_ID)
            if (mediaId.isNullOrBlank() || session !is MediaLibrarySession) {
                return Futures.immediateFuture(SessionResult(SessionError.ERROR_BAD_VALUE))
            }
            val epoch = accessEpoch.get()
            return scope.future(NzikDispatchers.DATA) {
                playbackReady?.await()
                val owner = ProfileWorkOwner.capture(context)
                val type = autoBrowseTree.dislikedContainerType(controller, mediaId)
                if (owner == null || type == null) return@future SessionResult(SessionError.ERROR_BAD_VALUE)
                try {
                    val changed = database.awaitWriteBatch {
                        if (accessEpoch.get() != epoch || !ProfileWorkOwner.isBound(context, owner)) return@awaitWriteBatch 0
                        val id = mediaId.substringAfter('/', "")
                        when (type) {
                            MediaMetadata.MEDIA_TYPE_ALBUM -> albumTable.removeDislike(id)
                            MediaMetadata.MEDIA_TYPE_ARTIST -> artistTable.removeDislike(id)
                            else -> 0
                        }
                    }
                    if (changed == 0) return@future SessionResult(SessionError.ERROR_BAD_VALUE)
                    if (ProfileWorkOwner.isBound(context, owner)) {
                        val parents = synchronized(browsedParents) { browsedParents.keys.toList() }
                        parents.forEach { session.notifyChildrenChanged(it, Int.MAX_VALUE, null) }
                    }
                    SessionResult(SessionResult.RESULT_SUCCESS)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Timber.tag("AutoSessionCallback").w(error, "Could not remove container dislike")
                    SessionResult(SessionError.ERROR_UNKNOWN)
                }
            }
        }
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
        when (customCommand.customAction) {
            AutoSessionConstants.ACTION_TOGGLE_LIKE -> toggleLike()
            AutoSessionConstants.ACTION_TOGGLE_DOWNLOAD -> toggleDownload()
            AutoSessionConstants.ACTION_TOGGLE_SHUFFLE -> toggleShuffle()
            AutoSessionConstants.ACTION_TOGGLE_REPEAT_MODE -> toggleRepeat()
            AutoSessionConstants.ACTION_START_RADIO -> startRadio()
            AutoSessionConstants.ACTION_SEARCH -> actionSearch()
            // Issue #866 (gh-866): discover command button - routed through the service so the
            // central NZikRadio.toggleDiscover() guest guard + radio/auto-fill precheck apply.
            AutoSessionConstants.ACTION_TOGGLE_DISCOVER -> toggleDiscover()
        }
        return SessionResult(SessionResult.RESULT_SUCCESS)
    }

    @OptIn(UnstableApi::class)
    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        val suggested = AutoLibraryRootPolicy.useSuggestedRoot(
            packageName = browser.packageName,
            isSuggested = params?.isSuggested == true,
            isRecent = params?.isRecent == true,
            isOffline = params?.isOffline == true,
        )
        val resultParams = AutoLibraryRootPolicy.responseParams(params, suggested)
        if (BuildConfig.DEBUG && Timber.treeCount > 0) {
            runCatching {
                Timber.tag("AutoLibraryRoot").d(
                    "client=%s suggested=%s recent=%s offline=%s selectedSuggested=%s responseSuggested=%s extraKeys=%s standardHints=%s",
                    browser.packageName, params?.isSuggested, params?.isRecent, params?.isOffline,
                    suggested, resultParams?.isSuggested,
                    params?.extras?.keySet()?.sorted()?.take(32), standardBrowseHints(params?.extras),
                )
            }.onFailure { Timber.tag("AutoLibraryRoot").d("Root diagnostics unavailable") }
        }
        return Futures.immediateFuture(
            LibraryResult.ofItem(autoBrowseTree.rootItem(suggested = suggested), resultParams)
        )
    }

    @OptIn(UnstableApi::class)
    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        if (BuildConfig.DEBUG && Timber.treeCount > 0) {
            runCatching {
                val hints = browser.connectionHints
                Timber.tag("AutoLibraryChildren").d(
                    "client=%s uid=%d version=%d interface=%d parent=%s page=%d pageSize=%d suggested=%s recent=%s offline=%s hintKeys=%s standardHints=%s requestHints=%s",
                    browser.packageName, browser.uid, browser.controllerVersion, browser.interfaceVersion,
                    parentId, page, pageSize, params?.isSuggested, params?.isRecent, params?.isOffline,
                    hints.keySet().sorted().take(32), standardBrowseHints(hints), standardBrowseHints(params?.extras),
                )
            }.onFailure { Timber.tag("AutoLibraryChildren").d("Children diagnostics unavailable") }
        }
        if (page < 0 || pageSize <= 0) return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
        val waitingForStartup = playbackReady?.isCompleted == false
        val initialProfile = getActiveProfile(context)
        val initialEpoch = synchronized(selectionRequestLock) {
            synchronized(browsedParents) {
                // Remember first requests before scheduling their load so access changes
                // can notify even a parent whose first result is still in flight.
                browsedParents.putIfAbsent(parentId, Int.MAX_VALUE)
                while (browsedParents.size > 32) browsedParents.remove(browsedParents.keys.first())
                accessEpoch.get()
            }
        }
        return scope.future(NzikDispatchers.DATA) {
            playbackReady?.await()
            val requestProfile = if (waitingForStartup) getActiveProfile(context) else initialProfile
            var epoch = if (waitingForStartup) accessEpoch.get() else initialEpoch
            val pageId = AutoMediaIdContract.parsePage(parentId)
            val pageIndex = pageId?.index ?: -1
            val actualParentId = pageId?.parentId ?: parentId
            val favoritesParent = isAutoFavoritesParent(actualParentId)
            val favoritesOwner = if (page == 0 && pageId == null && favoritesParent &&
                context.preferences.getBoolean(autosyncLikesKey, false) &&
                context.preferences.getBoolean(showFavoritesPlaylistKey, true) && accessPolicy().online
            ) LikedSongsImportOwner.capture(context)?.takeIf { it.profile.id == requestProfile } else null
            savedPlaylistObserver.recordBrowse(requestProfile, actualParentId)
            repeat(2) { attempt ->
                if (getActiveProfile(context) != requestProfile) {
                    return@future LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
                }
                val retained = if (page > 0) autoBrowseTree.retainedChildren(parentId, browser) else null
                val revision = if (retained == null) autoBrowseTree.savedPlaylistRevision(actualParentId) else null
                val list = retained ?: autoBrowseTree.getChildren(
                    parentId, pageIndex, if (::binder.isInitialized) binder else null, browser, retainVisible = false,
                )
                val visible = PaginationHelper.slice(list, page, pageSize)
                val credited = refreshAutoArtistCredits(context, database, requestProfile, visible)
                val parentalControl = AutoParentalControl(context)
                val permitted = credited.filterIndexed { index, item ->
                    item.mediaMetadata.isPlayable != true || AutoMediaIdContract.isQueueAction(item.mediaId) ||
                        (parentalControl.allowsItem(visible[index]) && parentalControl.allowsItem(item))
                }
                val retryEpoch = synchronized(selectionRequestLock) {
                    // Publish counts, subscriptions and sliced rows in the same access epoch.
                    val currentEpoch = accessEpoch.get()
                    val sameProfile = getActiveProfile(context) == requestProfile
                    if (epoch == currentEpoch && sameProfile && autoBrowseTree.selectionStore.retains(list)) {
                        val published = autoBrowseTree.publishChildren(
                            parentId, browser, revision, list.takeIf { retained == null },
                        ) {
                            if (page == 0) noteCurrentContainer(browser, actualParentId, requestProfile)
                            autoBrowseTree.retainFolders(visible, requestProfile)
                            synchronized(browsedParents) {
                                browsedParents[parentId] = list.size
                                while (browsedParents.size > 32) browsedParents.remove(browsedParents.keys.first())
                            }
                            LibraryResult.ofItemList(ImmutableList.copyOf(permitted.map { it.withSessionDisplayTitle() }), params)
                        }
                        if (published != null) {
                            if (page == 0 && pageId == null) {
                                val visit = browser to requestProfile
                                if (!favoritesParent) {
                                    favoritesVisits.remove(visit)
                                } else if (favoritesOwner != null && favoritesVisits.add(visit)) {
                                    refreshFavoritesOnVisit(session, favoritesOwner)
                                }
                            }
                            return@future published
                        }
                    }
                    // Rebuild an invalidated first page without reinterpreting an already delivered page.
                    currentEpoch.takeIf {
                        attempt == 0 && page == 0 && sameProfile && lastExplicitAccessInvalidation <= epoch &&
                            (epoch < currentEpoch || (revision != null && revision != autoBrowseTree.savedPlaylistRevision(actualParentId)))
                    }
                } ?: return@future LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
                epoch = retryEpoch
            }
            LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }
    }

    private fun refreshFavoritesOnVisit(session: MediaLibrarySession, owner: LikedSongsImportOwner) {
        scope.launch(NzikDispatchers.DATA) {
            if (!importYTMLikedSongs(owner, showDetails = false) || !owner.isCurrent(context)) return@launch
            withContext(NzikDispatchers.UI) {
                if (!owner.isCurrent(context)) return@withContext
                val parents = synchronized(browsedParents) {
                    browsedParents.keys.filter { parent ->
                        parent == PlayerServiceModern.SONG ||
                            isAutoFavoritesParent(AutoMediaIdContract.parsePage(parent)?.parentId ?: parent)
                    }
                }
                parents.forEach { session.notifyChildrenChanged(it, Int.MAX_VALUE, null) }
            }
        }
    }

    /** Called under the publication lock, for the browser that received this detail. */
    private fun noteCurrentContainer(browser: MediaSession.ControllerInfo, parentId: String, profile: String) {
        val parts = parentId.split('/', limit = 3)
        val action = when (parts.first()) {
            PlayerServiceModern.ALBUM, AutoSessionConstants.ID_ALBUMS_ONDEVICE ->
                AutoSessionConstants.ACTION_DISLIKE_ALBUM.takeIf { parts.size == 2 }
            PlayerServiceModern.ARTIST -> AutoSessionConstants.ACTION_DISLIKE_ARTIST
            AutoSessionConstants.ID_ARTISTS_ONDEVICE -> AutoSessionConstants.ACTION_DISLIKE_ARTIST.takeIf { parts.size == 2 }
            else -> null
        }
        val id = parts.getOrNull(1)?.takeIf(String::isNotBlank)
        if (action == null || id == null) {
            currentContainers.remove(browser)
            return
        }
        val owner = ProfileWorkOwner.capture(context)?.takeIf { it.id == profile } ?: return
        currentContainers[browser] = CurrentContainer(action, id, owner)
    }

    @OptIn(UnstableApi::class)
    override fun onGetItem(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> = scope.future(NzikDispatchers.DATA) {
        playbackReady?.await()
        val requestProfile = getActiveProfile(context)
        val epoch = accessEpoch.get()
        val folder = autoBrowseTree.folder(mediaId, if (::binder.isInitialized) binder else null)
        if (folder != null) {
            return@future synchronized(selectionRequestLock) {
                if (getActiveProfile(context) != requestProfile || epoch != accessEpoch.get()) {
                    LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
                } else {
                    synchronized(browsedParents) {
                        browsedParents.putIfAbsent(mediaId, Int.MAX_VALUE)
                        while (browsedParents.size > 32) browsedParents.remove(browsedParents.keys.first())
                    }
                    LibraryResult.ofItem(folder, null)
                }
            }
        }
        val scopedAction = AutoMediaIdContract.isScopedAction(mediaId)
        if (AutoMediaIdContract.isScopedSelection(mediaId) || scopedAction) {
            val selection = (if (scopedAction) autoBrowseTree.selectionStore.resolveAction(mediaId)
                else autoBrowseTree.selectionStore.resolve(mediaId))
                ?: return@future LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
            val item = if (scopedAction) autoBrowseTree.retainedAction(mediaId)
                ?: return@future LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
                else selection.items[selection.startIndex].buildUpon().setMediaId(mediaId).build()
            val candidates = if (scopedAction) selection.items else listOf(selection.items[selection.startIndex])
            val access = accessPolicy()
            val eligible = if (!scopedAction && showsUnavailableLibraryTracks(selection.parentId)) access.permitted(candidates, selection.parentId)
                else access.eligible(candidates, selection.parentId)
            val present = if (usesScannedAutoTracks(selection.parentId)) retainScannedAutoTracks(context, eligible) else eligible
            if (present.isEmpty()) return@future LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
            val credited = refreshAutoArtistCredits(context, database, requestProfile, listOf(item)).single()
            val retained = if (scopedAction) autoBrowseTree.selectionStore.resolveAction(mediaId)
                else autoBrowseTree.selectionStore.resolve(mediaId)
            if (getActiveProfile(context) != requestProfile || epoch != accessEpoch.get() ||
                retained?.items !== selection.items) {
                return@future LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
            }
            if (!scopedAction && !AutoParentalControl(context).allowsItem(credited)) {
                return@future LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
            }
            return@future LibraryResult.ofItem(credited.withSessionDisplayTitle(), null)
        }
        val songId = mediaId.split('/').lastOrNull() ?: mediaId
        val item = database.songTable.findByIdDirect(songId)?.let { song ->
            if (mediaId.contains('/')) {
                CancellableAutoMediaItemMapper.mapSongToMediaItem(song, mediaId.substringBeforeLast('/'), loadArtwork = true)
            } else CancellableAutoMediaItemMapper.mapSongToMediaItem(song, loadArtwork = true)
        }
        val eligible = item?.let { accessPolicy().eligible(listOf(it)).isNotEmpty() } ?: false
        val credited = if (eligible && item != null) {
            refreshAutoArtistCredits(context, database, requestProfile, listOf(item)).single()
        } else null
        if (getActiveProfile(context) != requestProfile || epoch != accessEpoch.get()) {
            return@future LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }
        if (credited != null && AutoParentalControl(context).allowsItem(credited)) LibraryResult.ofItem(credited.withSessionDisplayTitle(), null)
            else LibraryResult.ofError(SessionError.ERROR_UNKNOWN)
    }
    // Mapping and queue resolution perform disk work; Media3 receives the result on its own thread.
    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = synchronized(selectionRequestLock) {
        val request = queueApplicationOwner.begin()
        pendingRequest = request
        pendingSelection?.cancel(true)
        scope.future(NzikDispatchers.DATA) {
            playbackReady?.await()
            val requestProfile = getActiveProfile(context)
            val epoch = accessEpoch.get()
            val selectedId = mediaItems.getOrNull(if (startIndex == -1) 0 else startIndex)?.mediaId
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
            val maxSongs = context.preferences.getEnum(maxSongsInQueueAndroidAutoKey, MaxSongs.Unlimited).toInt()
            val limited = result.limitQueue(maxSongs)
            val enriched = enrichAutoQueueDurations(limited.mediaItems) { ids ->
                database.songTable.findByIdsDirect(ids)
            }
            val credited = refreshAutoArtistCredits(context, database, requestProfile, enriched)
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
        val configuredLimit = context.preferences.getEnum(maxSongsInQueueAndroidAutoKey, MaxSongs.Unlimited)
        val resumeLimit = if (configuredLimit != MaxSongs.Unlimited && mediaSession.isAutoCompanionController(controller)) {
            configuredLimit.toInt()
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
