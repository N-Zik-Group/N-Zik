package app.n_zik.android.playback.services.automotive.session

import app.n_zik.android.playback.services.hasCachedStream
import app.n_zik.android.playback.services.withSessionDisplayTitle
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.media.MediaBrowserService.BrowserRoot
import androidx.annotation.OptIn
import androidx.compose.ui.util.fastFilter
import androidx.compose.ui.util.fastMap
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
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
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.relatedPage
import app.n_zik.innertube.utils.from
import app.n_zik.innertube.YtMusic
import kotlinx.coroutines.withContext
import kotlinx.coroutines.cancel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import app.n_zik.android.core.network.utils.NetworkQualityHelper
import androidx.media3.session.SessionCommands
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.enums.MaxSongs
import app.n_zik.android.enums.MaxTopPlaylistItems
import app.n_zik.android.enums.SongSortBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Song
import app.n_zik.android.repository.QuickPicksRepository
import app.n_zik.android.utils.asSong
import app.n_zik.android.utils.getEnum
import app.n_zik.android.enums.DurationInMinutes
import app.n_zik.android.utils.excludeSongsWithDurationLimitKey
import app.n_zik.android.utils.isExcludedByDuration
import app.n_zik.android.utils.maxSongsInQueueAndroidAutoKey
import app.n_zik.android.utils.MaxTopPlaylistItemsCustomValueKey
import app.n_zik.android.utils.MaxTopPlaylistItemsKey
import app.n_zik.android.utils.LikedSongsImportOwner
import app.n_zik.android.utils.autosyncLikesKey
import app.n_zik.android.utils.importYTMLikedSongs
import app.n_zik.android.utils.showFavoritesPlaylistKey
import app.n_zik.android.playback.services.automotive.browse.handlers.autoHomeTabIds
import app.n_zik.android.utils.withPodcastSourceFallback
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.withPlaybackAlbum
import app.n_zik.android.components.settings.accounts.isYouTubeLoggedIn
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.podcastEpisodeFallback
import app.n_zik.android.core.database.podcastSourceBrowseId
import app.n_zik.android.components.podcast.repairEditablePodcastOrigins
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.playback.services.automotive.browse.PaginationHelper
import app.n_zik.android.playback.services.automotive.browse.AutoBrowseTree
import app.n_zik.android.playback.services.automotive.browse.autoCollectionActionParent
import app.n_zik.android.playback.services.automotive.browse.loadAutoCollectionQueue
import app.n_zik.android.playback.services.automotive.browse.handlers.autoOriginParent
import app.n_zik.android.playback.services.automotive.browse.handlers.loadAutoHomeSongs
import app.n_zik.android.playback.services.automotive.browse.handlers.isAutoFavoritesParent
import app.n_zik.android.playback.services.automotive.browse.handlers.isAutoDeviceFolderParent
import app.n_zik.android.playback.services.automotive.browse.handlers.loadAutoDeviceFolder
import app.n_zik.android.components.ui.screens.home.onDevice.localSongRefreshRequests
import app.n_zik.android.components.playlist.refreshPlaylistSource
import app.n_zik.android.core.profiles.ProfileWorkOwner
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import app.n_zik.android.core.profiles.boundProcessStorageIdentity
import app.n_zik.android.playback.services.automotive.browse.loadAutoFavorites
import app.n_zik.android.playback.services.automotive.browse.loadAutoPlaylistSongs
import app.n_zik.android.playback.services.automotive.browse.isAutoSavedPlaylistParent
import app.n_zik.android.playback.services.automotive.browse.isUnmatchedPlaylistImport
import app.n_zik.android.playback.services.automotive.browse.savedPlaylistDetailId
import app.n_zik.android.playback.services.automotive.browse.showsUnavailableLibraryTracks
import app.n_zik.android.playback.services.automotive.browse.savedPlaylistMetadataChanges
import app.n_zik.android.playback.services.automotive.browse.AutoPlaylistVisits
import app.n_zik.android.playback.services.automotive.DislikedExclusion
import app.n_zik.android.playback.services.automotive.models.AutoMediaItemMapper
import app.n_zik.android.playback.services.automotive.models.AutoAccessPolicy
import app.n_zik.android.playback.services.automotive.models.AutoParentalControl
import app.n_zik.android.playback.services.automotive.models.AutoSearchState
import app.n_zik.android.playback.services.automotive.models.SessionMediaItemMapper
import app.n_zik.android.playback.services.automotive.models.CancellableAutoMediaItemMapper
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.android.utils.playlist.PlaylistRefreshPreferences
import app.n_zik.android.playback.services.automotive.session.AutoSessionConstants.ID_QUICK_PICKS
import app.n_zik.android.playback.services.diagnostics.PLAYBACK_DIAG_TAG
import app.n_zik.android.playback.services.diagnostics.SEEK_PLAYER_COMMANDS
import app.n_zik.android.playback.services.diagnostics.seekCommandName
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.R
import app.n_zik.android.appTextResources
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
    private var playlistObservationJob: Job? = null
    private data class PlaylistBrowseScope(val profile: String, val detailIds: Set<Long>)
    private val playlistBrowseScope = MutableStateFlow<PlaylistBrowseScope?>(null)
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
    private val favoritesVisits = mutableSetOf<Pair<MediaSession.ControllerInfo, String>>()

    private data class CurrentContainer(val action: String, val id: String, val owner: ProfileStorageIdentity)
    private val currentContainers = mutableMapOf<MediaSession.ControllerInfo, CurrentContainer>()

    private fun accessPolicy() = AutoAccessPolicy(context, database, downloadHelper, if (::binder.isInitialized) binder else null)

    private val connectionCommands = mutableMapOf<MediaSession.ControllerInfo, Pair<SessionCommands, Player.Commands>>()

    @kotlin.OptIn(ExperimentalCoroutinesApi::class)
    internal fun observeRepository(session: MediaLibrarySession, onNetworkChange: () -> Unit) {
        observationJob?.cancel()
        playlistObservationJob?.cancel()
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
        playlistObservationJob = scope.launch {
            playlistBrowseScope.map { it?.profile }.distinctUntilChanged().collectLatest { profile ->
                if (profile == null) return@collectLatest
                val metadataChanges = playlistBrowseScope.map { browse ->
                    browse?.takeIf { it.profile == profile }?.detailIds.orEmpty()
                }.distinctUntilChanged().flatMapLatest { ids ->
                    if (ids.isEmpty()) emptyFlow() else database.songPlaylistMapTable.observeSavedPlaylistSongMetadata(ids)
                }.savedPlaylistMetadataChanges().flowOn(NzikDispatchers.DATA)
                merge(
                    database.observeSavedPlaylistChanges().map { Unit },
                    localSongRefreshRequests.forProfile(profile).drop(1).map { Unit },
                    metadataChanges,
                ).collect {
                    notifySavedPlaylistChildren(session, profile)
                }
            }
        }
    }

    private fun observePlaylistBrowse(profile: String, actualParentId: String) {
        if (!isAutoSavedPlaylistParent(actualParentId) || getActiveProfile(context) != profile) return
        val detailId = savedPlaylistDetailId(actualParentId)
        playlistBrowseScope.update { browse ->
            val detailIds = browse?.takeIf { it.profile == profile }?.detailIds.orEmpty()
            val updatedIds = if (detailId == null || detailId in detailIds) detailIds
                else (detailIds + detailId).toList().takeLast(32).toSet()
            PlaylistBrowseScope(profile, updatedIds)
        }
    }

    private fun notifySavedPlaylistChildren(session: MediaLibrarySession, profile: String) {
        if (getActiveProfile(context) != profile) return
        autoBrowseTree.invalidateSavedPlaylistContent()
        val playlistParents = synchronized(browsedParents) {
            browsedParents.keys.filter { parent ->
                isAutoSavedPlaylistParent(AutoMediaIdContract.parsePage(parent)?.parentId ?: parent)
            }.onEach { browsedParents[it] = Int.MAX_VALUE }
        }
        playlistParents.forEach { session.notifyChildrenChanged(it, Int.MAX_VALUE, null) }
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
        connectionCommands.forEach { (controller, commands) ->
            session.setAvailableCommands(controller, commandsForAccess(commands.first), commands.second)
        }
    }

    private fun commandsForAccess(commands: SessionCommands): SessionCommands {
        val access = accessPolicy()
        return commands.buildUpon().apply {
            NETWORK_COMMANDS.filterNot { access.allowsCommand(it.customAction) }.forEach { remove(it) }
            if (!access.online) {
                remove(SessionCommand.COMMAND_CODE_LIBRARY_SEARCH)
                remove(SessionCommand.COMMAND_CODE_LIBRARY_GET_SEARCH_RESULT)
            }
        }.build()
    }

    fun refreshArtwork(session: MediaLibrarySession) {
        autoBrowseTree.refreshArtwork()
        notifyKnownChildren(session)
    }

    internal suspend fun refreshChangedArtwork(session: MediaLibrarySession) {
        val profile = getActiveProfile(context)
        val changes = withContext(NzikDispatchers.DATA) { autoBrowseTree.refreshChangedArtwork() }
        if (getActiveProfile(context) != profile) return
        changes.forEach { change ->
            val browser = change.browser as? MediaSession.ControllerInfo ?: return@forEach
            session.notifyChildrenChanged(browser, change.parentId, change.itemCount, null)
        }
    }

    private fun notifyKnownChildren(session: MediaLibrarySession, accessChanged: Boolean = false) {
        val parents = synchronized(browsedParents) { browsedParents.toMutableMap() }
        val online = accessPolicy().online
        if (accessChanged || PlayerServiceModern.ROOT in parents) {
            parents[PlayerServiceModern.ROOT] = autoHomeTabIds(context).size
        }
        // Offline direct requests may have recorded zero. Discovery is invalidated on
        // reconnect/art refresh; never advertise that stale zero as the online item count.
        parents.replaceAll { parent, count ->
            val actualParent = AutoMediaIdContract.parsePage(parent)?.parentId ?: parent
            if (actualParent == ID_QUICK_PICKS) {
                if (online) Int.MAX_VALUE else 0
            } else count
        }
        parents.forEach { (parent, count) -> session.notifyChildrenChanged(parent, count, null) }
    }

    override fun onDisconnected(session: MediaSession, controller: MediaSession.ControllerInfo) {
        connectionCommands.remove(controller)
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
                observePlaylistBrowse(profile, parentId)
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

    private companion object {
        val NETWORK_COMMANDS = listOf(AutoSessionConstants.CommandToggleDownload, AutoSessionConstants.CommandStartRadio,
            AutoSessionConstants.CommandSearch, AutoSessionConstants.CommandToggleDiscover)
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
        playlistObservationJob?.cancel()
        autoBrowseTree.selectionStore.clear()
        connectionCommands.clear()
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
        // Preserve the previous controller policy; the guarded player still limits commands.
        val defaultSessionCommands = if (session is MediaLibrarySession) {
            MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
        } else {
            MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
        }
        synchronized(selectionRequestLock) { currentContainers.remove(controller) }
        val result = MediaSession.ConnectionResult.accept(
            defaultSessionCommands.buildUpon()
                .add(AutoSessionConstants.CommandToggleDownload)
                .add(AutoSessionConstants.CommandToggleLike)
                .add(AutoSessionConstants.CommandToggleShuffle)
                .add(AutoSessionConstants.CommandToggleRepeatMode)
                .add(AutoSessionConstants.CommandStartRadio)
                .add(AutoSessionConstants.CommandSearch)
                .add(AutoSessionConstants.CommandToggleDiscover)
                .add(AutoSessionConstants.CommandDislikeAlbum)
                .add(AutoSessionConstants.CommandDislikeArtist)
                .add(AutoSessionConstants.CommandRemoveContainerDislike)
                .build(),
            MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
                .add(Player.COMMAND_PLAY_PAUSE)
                .add(Player.COMMAND_PREPARE)
                .add(Player.COMMAND_STOP)
                .build()
        )
        connectionCommands[controller] = result.availableSessionCommands to result.availablePlayerCommands
        return Futures.immediateFuture(MediaSession.ConnectionResult.accept(
            commandsForAccess(result.availableSessionCommands), result.availablePlayerCommands
        ))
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
        session.notifySearchResultChanged(browser, query, searchCategories(query).size, params)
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
            val results = PaginationHelper.slice(searchCategories(query), page, pageSize)
            autoBrowseTree.retainFolders(results, profile)
            Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(results), params))
        }
    }

    private fun searchCategories(query: String): List<MediaItem> {
        val labels = appTextResources()
        return listOf(
            AutoMediaItemMapper.browsableMediaItem("${AutoSessionConstants.ID_SEARCH_SONGS}/$query", labels.getString(R.string.library_songs_title), null, AutoMediaItemMapper.drawableUri(context, R.drawable.musical_notes), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
            AutoMediaItemMapper.browsableMediaItem("${AutoSessionConstants.ID_SEARCH_ALBUMS}/$query", labels.getString(R.string.library_albums_title), null, AutoMediaItemMapper.drawableUri(context, R.drawable.album), MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS),
            AutoMediaItemMapper.browsableMediaItem("${AutoSessionConstants.ID_SEARCH_ARTISTS}/$query", labels.getString(R.string.library_artists_title), null, AutoMediaItemMapper.drawableUri(context, R.drawable.people), MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS),
            AutoMediaItemMapper.browsableMediaItem("${AutoSessionConstants.ID_SEARCH_VIDEOS}/$query", labels.getString(R.string.search_videos_title), null, AutoMediaItemMapper.drawableUri(context, R.drawable.video), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
            AutoMediaItemMapper.browsableMediaItem("${AutoSessionConstants.ID_SEARCH_PLAYLISTS}/$query", labels.getString(R.string.library_playlists_title), null, AutoMediaItemMapper.drawableUri(context, R.drawable.library), MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
            AutoMediaItemMapper.browsableMediaItem("${AutoSessionConstants.ID_SEARCH_FEATURED}/$query", labels.getString(R.string.search_featured_title), null, AutoMediaItemMapper.drawableUri(context, R.drawable.featured_playlist), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
            AutoMediaItemMapper.browsableMediaItem("${AutoSessionConstants.ID_SEARCH_PODCASTS}/$query", labels.getString(R.string.podcast_title), null, AutoMediaItemMapper.drawableUri(context, R.drawable.podcast), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
        )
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
        // Media3 publishes these response flags as legacy BrowserRoot extras.
        val resultParams = if (suggested && params?.isSuggested != true) {
            MediaLibraryService.LibraryParams.Builder()
                .setSuggested(true)
                .setRecent(params?.isRecent == true)
                .setOffline(params?.isOffline == true)
                .setExtras(Bundle(params?.extras ?: Bundle.EMPTY))
                .build()
        } else params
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
            observePlaylistBrowse(requestProfile, actualParentId)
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
            val resolved = onSetMediaItemsInternal(mediaSession, controller, mediaItems, startIndex, startPositionMs)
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

    private suspend fun onSetMediaItemsInternal(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): MediaSession.MediaItemsWithStartPosition {
        val requestedIndex = if (startIndex == -1) 0 else startIndex
        val selectedId = mediaItems.getOrNull(requestedIndex)?.mediaId
            ?: return MediaSession.MediaItemsWithStartPosition(emptyList(), 0, startPositionMs)
        if (selectedId == MediaItem.DEFAULT_MEDIA_ID) {
            val resolved = AutoPlaybackRequestResolver(context, database, accessPolicy())
                .resolve(mediaItems[requestedIndex].requestMetadata)
            return MediaSession.MediaItemsWithStartPosition(resolved, 0, startPositionMs)
        }
        val scopedAction = AutoMediaIdContract.isScopedAction(selectedId)
        if (AutoMediaIdContract.isScopedSelection(selectedId) || scopedAction) {
            val selection = if (scopedAction) autoBrowseTree.selectionStore.resolveAction(selectedId)
                else autoBrowseTree.selectionStore.resolve(selectedId)
            if (selection == null) {
                Timber.tag("AutoSessionCallback").w("Expired or invalid automotive selection: %s", selectedId)
                return MediaSession.MediaItemsWithStartPosition(emptyList(), 0, startPositionMs)
            }
            val deviceGroupDetail = autoBrowseTree.deviceGroupsHandler.detailParent(selection.parentId) != null
            val deviceFolder = isAutoDeviceFolderParent(selection.parentId)
            val allowed = accessPolicy().eligible(selection.items, selection.parentId).let { eligible ->
                if (usesScannedAutoTracks(selection.parentId)) return@let retainScannedAutoTracks(context, eligible)
                val parentParts = selection.parentId.split('/')
                val playlistId = savedPlaylistPlaybackId(selection.parentId)
                val devicePlaylist = AutoMediaIdContract.isDevicePlaylistSection(parentParts.getOrNull(2))
                val currentIds = when {
                    deviceFolder -> {
                        val folder = loadAutoDeviceFolder(
                            context, database, selection.parentId, DislikedExclusion.excludedSongIds(context, database),
                        )
                        folder?.let { (path, songs) ->
                            songs.asSequence().filter { it.value == path }.mapTo(HashSet()) { it.key.id }
                        }.orEmpty()
                    }
                    deviceGroupDetail ->
                        autoBrowseTree.deviceGroupsHandler.songs(selection.parentId, context, database)
                            .mapTo(HashSet(), Song::id)
                    playlistId != null -> loadCurrentSavedPlaylistSongIds(selection.parentId, playlistId)
                    else -> null
                }
                val retained = if (currentIds == null) eligible else eligible.filter { (_, item) ->
                    AutoAccessPolicy.canonicalId(item) in currentIds
                }
                val ordinaryPlaylist = playlistId != null && !devicePlaylist
                if (ordinaryPlaylist || parentParts.first() == PlayerServiceModern.ALBUM) {
                    retainAvailableLocalTracks(context, retained)
                } else retained
            }
            val currentSelection = if (scopedAction) autoBrowseTree.selectionStore.resolveAction(selectedId)
                else autoBrowseTree.selectionStore.resolve(selectedId)
            if (currentSelection == null || currentSelection.items !== selection.items || currentSelection.startIndex != selection.startIndex) {
                Timber.tag("AutoSessionCallback").w("Automotive selection invalidated during queue resolution")
                return MediaSession.MediaItemsWithStartPosition(emptyList(), 0, startPositionMs)
            }
            val shuffle = scopedAction && AutoMediaIdContract.isShuffle(selectedId)
            val detailCollection = deviceGroupDetail || when (selection.parentId.substringBefore('/', missingDelimiterValue = "")) {
                PlayerServiceModern.PLAYLIST, PlayerServiceModern.ALBUM, PlayerServiceModern.ARTIST -> true
                else -> false
            }
            val playable = if (deviceGroupDetail || (shuffle && detailCollection)) {
                val excluded = DislikedExclusion.excludedSongIds(context, database)
                allowed.filter { (_, item) ->
                    AutoAccessPolicy.canonicalId(item) !in excluded &&
                        (!deviceGroupDetail || isWithinDeviceGroupDurationLimit(item))
                }
            } else allowed
            val selectedIndex = if (scopedAction && playable.isNotEmpty()) 0
                else playable.indexOfFirst { it.index == selection.startIndex }
            if (selectedIndex < 0) {
                Timber.tag("AutoSessionCallback").w("Selected song excluded from automotive queue: %s", selectedId)
                return MediaSession.MediaItemsWithStartPosition(emptyList(), 0, startPositionMs)
            }
            val ordered = playable.map { it.value }
            val queue = if (shuffle) ordered.shuffled() else ordered
            return MediaSession.MediaItemsWithStartPosition(queue, selectedIndex, if (scopedAction) 0 else startPositionMs)
        }
        val playlistShuffle = AutoMediaIdContract.parsePlaylistShuffle(selectedId)
        val playlistPlayAll = AutoMediaIdContract.parsePlaylistPlayAll(selectedId)
        val collectionCategory = autoCollectionActionParent(selectedId)
        val actionParent = when {
            playlistShuffle != null -> "${PlayerServiceModern.PLAYLIST}/$playlistShuffle"
            playlistPlayAll != null -> "${PlayerServiceModern.PLAYLIST}/$playlistPlayAll"
            selectedId == AutoSessionConstants.ID_LUCKY_SHUFFLE -> AutoSessionConstants.ID_QUICK_PICKS
            selectedId.endsWith("_SHUFFLE") -> selectedId.removeSuffix("_SHUFFLE")
            selectedId.endsWith("_PLAY_ALL") -> selectedId.removeSuffix("_PLAY_ALL")
            else -> null
        }
        if (actionParent != null && collectionCategory == null && !AutoMediaIdContract.isDeviceGroupCategoryAction(selectedId)) {
            val displayed = autoBrowseTree.selectionStore.itemsForParent(actionParent)
            if (!displayed.isNullOrEmpty()) {
                val eligibleItems = accessPolicy().eligible(displayed, actionParent)
                val allowedItems = if (actionParent == ID_QUICK_PICKS) retainScannedAutoTracks(context, eligibleItems)
                    else eligibleItems
                val allowed = allowedItems.map { it.value }.let { eligible ->
                    if (playlistShuffle == null) eligible else {
                        val excluded = DislikedExclusion.excludedSongIds(context, database)
                        eligible.filter { AutoAccessPolicy.canonicalId(it) !in excluded }
                    }
                }
                val queue = if (AutoMediaIdContract.isShuffle(selectedId)) allowed.shuffled() else allowed
                return MediaSession.MediaItemsWithStartPosition(queue, 0, 0)
            }
        }
        if (AutoMediaIdContract.isDeviceGroupCategoryAction(selectedId)) {
            val token = playlistPlayAll ?: playlistShuffle ?: return MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0)
            val group = AutoMediaIdContract.deviceGroupFromAction(token)
                ?: return MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0)
            val songs = autoBrowseTree.deviceGroupsHandler.playableSongs(group, context, database)
            val playable = playlistQueueItems(token, songs)
            val ordered = if (AutoMediaIdContract.isShuffle(selectedId)) playable.shuffled() else playable
            return MediaSession.MediaItemsWithStartPosition(ordered, 0, 0)
        }
        if (playlistPlayAll != null) {
            val parentalControl = AutoParentalControl(context)
            val songs = playlistSongs(playlistPlayAll).filter { parentalControl.allowsTitle(it.title) }
            return MediaSession.MediaItemsWithStartPosition(playlistQueueItems(playlistPlayAll, songs), 0, 0)
        }
        val excludedIds = DislikedExclusion.excludedSongIds(context, database)
        if (selectedId == AutoSessionConstants.ID_LUCKY_SHUFFLE || selectedId == AutoSessionConstants.ID_LUCKY_SHUFFLE.replace("_SHUFFLE", "_PLAY_ALL")) {
            val parentalControl = AutoParentalControl(context)
            val quickPicks = QuickPicksRepository.trendingList.value +
                QuickPicksRepository.relatedPage.value?.songs.orEmpty().map { it.asSong }
            val allowed = retainScannedAutoSongs(context, quickPicks).distinctBy { it.id }.filter {
                !it.isUnmatchedPlaylistImport() && parentalControl.allowsTitle(it.title)
            }
            val songs = allowed.ifEmpty {
                retainScannedAutoSongs(context,
                    database.songTable.sortAll(SongSortBy.DateAdded, SortOrder.Descending, excludeHidden = true).first())
                    .filter { !it.isUnmatchedPlaylistImport() && it.id !in excludedIds && parentalControl.allowsTitle(it.title) }
            }
            val ordered = if (AutoMediaIdContract.isShuffle(selectedId)) songs.shuffled() else songs
            val items = ordered.map { CancellableAutoMediaItemMapper.mapSongToMediaItem(it, loadArtwork = it.isLocal) }
            return MediaSession.MediaItemsWithStartPosition(items, 0, 0)
        }
        if (collectionCategory == null && AutoMediaIdContract.isQueueAction(selectedId) && !selectedId.contains('/')) {
            val category = when (val target = selectedId.removeSuffix("_SHUFFLE").removeSuffix("_PLAY_ALL")) {
                AutoSessionConstants.ID_SONG_SHUFFLE.removeSuffix("_SHUFFLE") -> AutoSessionConstants.ID_SONGS_ALL
                else -> target
            }
            val base = autoOriginParent(category)
            val queue = when (base) {
                AutoSessionConstants.ID_SONGS_ALL,
                AutoSessionConstants.ID_SONGS_FAVORITES,
                AutoSessionConstants.ID_SONGS_DOWNLOADED,
                AutoSessionConstants.ID_SONGS_ONDEVICE,
                AutoSessionConstants.ID_SONGS_CACHED,
                AutoSessionConstants.ID_SONGS_TOP,
                AutoSessionConstants.ID_SONGS_HISTORY,
                AutoSessionConstants.ID_SONGS_DISLIKED -> loadAutoHomeSongs(
                    context, database, downloadHelper, if (::binder.isInitialized) binder else null, category, excludedIds,
                )
                else -> null
            }
            if (queue != null) {
                val ordered = if (AutoMediaIdContract.isShuffle(selectedId)) queue.shuffled() else queue
                val items = ordered.map { CancellableAutoMediaItemMapper.mapSongToMediaItem(it, loadArtwork = it.isLocal) }
                val eligible = accessPolicy().eligible(items, category).map { it.value }
                return MediaSession.MediaItemsWithStartPosition(eligible, 0, 0)
            }
        }
        if (collectionCategory != null) {
            val tracks = loadAutoCollectionQueue(context, database, collectionCategory, excludedIds)
            val items = tracks.map { (song, source, album) ->
                val item = CancellableAutoMediaItemMapper.mapSongToMediaItem(song, loadArtwork = song.isLocal)
                    .withPodcastSourceFallback(source)
                if (album == null) item else item.withPlaybackAlbum(album.id, album.cleanTitle())
            }
            val allowed = accessPolicy().eligible(items, collectionCategory).map { it.value }
            val queue = if (AutoMediaIdContract.isShuffle(selectedId)) allowed.shuffled() else allowed
            return MediaSession.MediaItemsWithStartPosition(queue, 0, 0)
        }
        // The shuffle item carries the playlist id ("PLAYLIST_SHUFFLE/{playlistId}")
        // so the right song list can be resolved (issue #777).
        if (playlistShuffle != null) {
            val parentalControl = AutoParentalControl(context)
            val songs = playlistSongs(playlistShuffle).filter { it.id !in excludedIds && parentalControl.allowsTitle(it.title) }
            if (songs.isNotEmpty()) {
                return MediaSession.MediaItemsWithStartPosition(playlistQueueItems(playlistShuffle, songs.shuffled()), 0, 0)
            }
            Timber.tag("AutoSessionCallback").w("Empty playlist shuffle queue: mediaId=%s", selectedId)
        }

        var queryList = emptyList<Song>()
        var startIdx = startIndex
        var selectedAlbumId: String? = null
        var selectedPlaylistToken: String? = null
        runCatching {
            var songId = ""
            val mediaId = selectedId
            val paths = mediaId.split("/")
            when (autoOriginParent(paths.first())) {
                AutoSessionConstants.ID_QUICK_PICKS -> {
                    songId = paths[1]
                    val trending = database.eventTable.findSongsMostPlayedBetween(from = 0, limit = 500).first()
                    val relatedSeed = trending.firstOrNull { !it.isLocal }
                    val relatedSongs = if (accessPolicy().online && relatedSeed != null) {
                        Innertube.relatedPage(videoId = relatedSeed.id, setLogin = isYouTubeLoggedIn() && Innertube.useLoginForBrowse)?.getOrNull()?.songs?.map { it.asSong } ?: emptyList()
                    } else emptyList()
                    val ytmQuickPicks = if (accessPolicy().online && isYouTubeLoggedIn() && Innertube.useLoginForBrowse) {
                        YtMusic.getQuickPicks(setLogin = true).getOrNull()?.map { it.asSong } ?: emptyList()
                    } else emptyList()
                    Timber.tag("AutoSessionCallback").d("Quick picks play list loaded -> trending: ${trending.size}, related: ${relatedSongs.size}, ytb: ${ytmQuickPicks.size}")
                    queryList = retainScannedAutoSongs(context, (ytmQuickPicks + trending + relatedSongs).distinctBy { it.id })
                }
                // Triple dislike exclusion (parity): search results accumulated from
                // detail pages can include songs by disliked artists/albums.
                AutoSessionConstants.ID_SEARCH_SONGS -> { songId = AutoMediaIdContract.parseSearchSelection(mediaId).orEmpty(); queryList = AutoSearchState.searchedSongs.filter { it.id !in excludedIds } }
                AutoSessionConstants.ID_SEARCH_VIDEOS -> { songId = AutoMediaIdContract.parseSearchSelection(mediaId).orEmpty(); queryList = AutoSearchState.searchedVideos.map { it.asSong } }
                PlayerServiceModern.SEARCHED -> { songId = paths[1]; queryList = AutoSearchState.searchedSongs.filter { it.id !in excludedIds } }
                PlayerServiceModern.SONG -> { songId = paths[1]; queryList = database.songTable.all().first().filter { it.id !in excludedIds } }
                AutoSessionConstants.ID_SONGS_ALL,
                AutoSessionConstants.ID_SONGS_FAVORITES,
                AutoSessionConstants.ID_SONGS_DOWNLOADED,
                AutoSessionConstants.ID_SONGS_ONDEVICE,
                AutoSessionConstants.ID_SONGS_CACHED,
                AutoSessionConstants.ID_SONGS_TOP,
                AutoSessionConstants.ID_SONGS_DISLIKED -> {
                    songId = paths[1]
                    queryList = loadAutoHomeSongs(context, database, downloadHelper,
                        if (::binder.isInitialized) binder else null, paths.first(), excludedIds)
                }
                AutoSessionConstants.ID_ALBUMS_ONDEVICE, AutoSessionConstants.ID_ARTISTS_ONDEVICE -> {
                    val selection = AutoMediaIdContract.parseSongSelection(mediaId, paths.first())
                    if (selection != null && selection.section == null) {
                        songId = selection.songId
                        queryList = autoBrowseTree.deviceGroupsHandler.playableSongs(
                            "${paths.first()}/${selection.containerId}", context, database,
                        )
                    }
                }
                PlayerServiceModern.ARTIST -> {
                    // MediaId contract: "artist/{artistId}/{songId}" or
                    // "artist/{artistId}/{section}/{songId}" (issue #777).
                    val selection = AutoMediaIdContract.parseSongSelection(mediaId, PlayerServiceModern.ARTIST)
                    if (selection == null) {
                        Timber.tag("AutoSessionCallback").w("Unresolvable artist selection: mediaId=%s", mediaId)
                    } else {
                        songId = selection.songId
                        val artistSongs = if (selection.section != null) emptyList() else database.songArtistMapTable.allSongsBy(selection.containerId).first()
                        queryList = artistSongs
                    }
                }
                PlayerServiceModern.ALBUM -> {
                    val selection = AutoMediaIdContract.parseSongSelection(mediaId, PlayerServiceModern.ALBUM)
                    if (selection == null) {
                        Timber.tag("AutoSessionCallback").w("Unresolvable album selection: mediaId=%s", mediaId)
                    } else {
                        songId = selection.songId
                        selectedAlbumId = selection.containerId
                        queryList = database.songAlbumMapTable.allSongsOf(selection.containerId).first()
                    }
                }
                PlayerServiceModern.PLAYLIST -> {
                    val selection = AutoMediaIdContract.parseSongSelection(mediaId, PlayerServiceModern.PLAYLIST)
                    if (selection == null) {
                        Timber.tag("AutoSessionCallback").w("Unresolvable playlist selection: mediaId=%s", mediaId)
                    } else {
                        val playlistId = selection.containerId
                        songId = selection.songId
                        val token = if (AutoMediaIdContract.isDevicePlaylistSection(selection.section)) {
                            playlistId.toLongOrNull()?.let(AutoMediaIdContract::devicePlaylistAction)
                        } else playlistId
                        selectedPlaylistToken = token
                        queryList = token?.let { playlistSongs(it) }.orEmpty()
                    }
                }
            }
            val selectedIndex = queryList.indexOfFirst { song -> song.id == songId }
            if (selectedIndex < 0) {
                Timber.tag("AutoSessionCallback").w("Selected song absent from queue: %s", mediaId)
                queryList = emptyList()
                startIdx = 0
            } else startIdx = selectedIndex
        }.onFailure { error ->
            if (error is CancellationException) throw error
            Timber.tag("AutoSessionCallback").w(error, "Unable to resolve automotive selection: %s", selectedId)
            queryList = emptyList()
            startIdx = 0
        }
        val albumId = selectedAlbumId
        val albumTitle = albumId?.let { database.albumTable.findByIdDirect(it)?.cleanTitle() }
        val playlistSource = selectedPlaylistToken?.takeIf { queryList.isNotEmpty() }?.let { playlistEpisodeFallback(it) }
        val queue = queryList.map { song ->
            val item = CancellableAutoMediaItemMapper.mapSongToMediaItem(song, loadArtwork = song.isLocal)
            if (albumId != null) item.withPlaybackAlbum(albumId, albumTitle) else item.withPodcastSourceFallback(playlistSource)
        }
        return MediaSession.MediaItemsWithStartPosition(queue, startIdx, startPositionMs)
    }

    private fun isWithinDeviceGroupDurationLimit(item: MediaItem): Boolean {
        val limit = context.preferences.getEnum(excludeSongsWithDurationLimitKey, DurationInMinutes.Disabled)
        return limit == DurationInMinutes.Disabled || !item.isExcludedByDuration(limit)
    }

    private suspend fun playlistEpisodeFallback(playlistId: String): String? =
        playlistId.toLongOrNull()?.let { database.playlistTable.findById(it).first().podcastEpisodeFallback() }
            ?: podcastSourceBrowseId(playlistId)

    private suspend fun playlistQueueItems(playlistId: String, songs: List<Song>): List<MediaItem> {
        if (songs.isEmpty()) return emptyList()
        val episodeFallback = playlistEpisodeFallback(playlistId)
        return songs.map { song ->
            CancellableAutoMediaItemMapper.mapSongToMediaItem(song, loadArtwork = song.isLocal).withPodcastSourceFallback(episodeFallback)
        }
    }

    private suspend fun playlistSongs(playlistId: String): List<Song> = when (playlistId) {
        AutoSessionConstants.ID_FAVORITES -> loadAutoFavorites(context, database, downloadHelper)
        AutoSessionConstants.ID_CACHED -> database.formatTable.allWithSongs().map { fl -> fl.fastFilter { itf -> ::binder.isInitialized && binder.cache.hasCachedStream(itf.song.id, itf.format.contentLength) }.reversed().fastMap { itf -> itf.song } }.first()
        AutoSessionConstants.ID_TOP -> database.eventTable.findSongsMostPlayedBetween(from = 0, limit = context.preferences.getEnum(MaxTopPlaylistItemsKey, MaxTopPlaylistItems.`10`).toInt(context.preferences.getInt(MaxTopPlaylistItemsCustomValueKey, 10))).first()
        AutoSessionConstants.ID_ONDEVICE -> database.songTable.allOnDevice().first()
        AutoSessionConstants.ID_DOWNLOADED -> {
            downloadHelper.getDownloadManager(context)
            val downloads = downloadHelper.downloads.value
            database.songTable.all(excludeHidden = false).map { fl -> fl.fastFilter { s -> downloads[s.id]?.state == Download.STATE_COMPLETED }.sortedByDescending { s -> downloads[s.id]?.updateTimeMs ?: 0L } }.first()
        }
        // Online playlists keep their songs scoped by playlist id so queues
        // never mix previously opened playlists (issue #777).
        else -> {
            val devicePlaylistId = AutoMediaIdContract.devicePlaylistFromAction(playlistId)
            val deviceGroup = AutoMediaIdContract.deviceGroupFromAction(playlistId)
            val localId = playlistId.toLongOrNull()
            when {
                deviceGroup != null -> autoBrowseTree.deviceGroupsHandler.songs(deviceGroup, context, database)
                devicePlaylistId != null ->
                    loadAutoPlaylistSongs(context, database, downloadHelper, devicePlaylistId, onDeviceOnly = true)
                localId != null -> loadAutoPlaylistSongs(context, database, downloadHelper, localId)
                else -> AutoSearchState.playlistSongsById[playlistId].orEmpty()
            }
        }
    }

    private fun savedPlaylistPlaybackId(parentId: String): Long? =
        savedPlaylistDetailId(parentId) ?: parentId
            .takeIf { it.substringBefore('/') == AutoSessionConstants.ID_PLAYLISTS_LOCAL }
            ?.substringAfter('/', missingDelimiterValue = "")
            ?.toLongOrNull()

    private suspend fun loadCurrentSavedPlaylistSongIds(parentId: String, playlistId: Long): Set<String> {
        if (parentId.substringBefore('/') == AutoSessionConstants.ID_PLAYLISTS_LOCAL) {
            // The dashboard's capture owns the order, independently of the detail view's sort.
            return database.songPlaylistMapTable.songIdsInPlaylist(playlistId).toHashSet()
        }
        return loadAutoPlaylistSongs(
            context, database, downloadHelper, playlistId,
            onDeviceOnly = AutoMediaIdContract.isDevicePlaylistSection(parentId.substringAfterLast('/')),
        ).mapTo(HashSet(), Song::id)
    }

    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>
    ): ListenableFuture<MutableList<MediaItem>> = scope.future(NzikDispatchers.DATA) {
        playbackReady?.await()
        val requestProfile = getActiveProfile(context)
        val epoch = accessEpoch.get()
        val retained = mutableListOf<Pair<String, List<MediaItem>>>()
        val mappedItems = mediaItems.fastMap { item ->
            val songId = item.mediaId.split('/').lastOrNull() ?: item.mediaId
            if (AutoMediaIdContract.isScopedSelection(item.mediaId)) {
                val selection = autoBrowseTree.selectionStore.resolve(item.mediaId)
                if (selection == null) null else {
                    retained += item.mediaId to selection.items
                    val selected = selection.items[selection.startIndex]
                    selected to selection.parentId
                }
            } else {
                (database.songTable.findById(songId).first()?.let(SessionMediaItemMapper::baseMediaItem)
                    ?: item.buildUpon().setMediaId(songId).build()) to null
            }
        }.filterNotNull()
        // Parent policies have two eligibility classes. Filter each class once, then restore
        // request indices rather than regrouping output (which would reorder duplicates).
        val accepted = BooleanArray(mappedItems.size)
        val policy = accessPolicy()
        mappedItems.withIndex().groupBy { (_, entry) ->
            entry.second?.let(AutoAccessPolicy::reappliesExclusions) == true
        }.values.forEach { group ->
            policy.eligible(group.map { it.value.first }, group.first().value.second).forEach {
                accepted[group[it.index].index] = true
            }
        }
        val playlistMembership = mutableMapOf<String, Set<String>>()
        val eligibleItems = mappedItems.withIndex().mapNotNull { (index, entry) ->
            if (!accepted[index]) return@mapNotNull null
            val (item, parentId) = entry
            val playlistId = parentId?.let(::savedPlaylistPlaybackId)
            if (playlistId != null && parentId != null) {
                val currentIds = playlistMembership.getOrPut(parentId) {
                    loadCurrentSavedPlaylistSongIds(parentId, playlistId)
                }
                if (AutoAccessPolicy.canonicalId(item) !in currentIds) return@mapNotNull null
            }
            IndexedValue(index, item)
        }
        val (scannedTracks, otherTracks) = eligibleItems.partition { (index, _) ->
            mappedItems[index].second?.let(::usesScannedAutoTracks) == true
        }
        val availableTracks = retainScannedAutoTracks(context, scannedTracks) +
            retainAvailableLocalTracks(context, otherTracks)
        val credited = refreshAutoArtistCredits(
            context, database, requestProfile, availableTracks.sortedBy { it.index }.map { it.value },
        )
        if (getActiveProfile(context) != requestProfile || epoch != accessEpoch.get() || retained.any { (id, items) ->
                autoBrowseTree.selectionStore.resolve(id)?.items !== items
            }) {
            Timber.tag("AutoSessionCallback").w("Profile or capture changed before automotive append publication")
            return@future mutableListOf()
        }
        val parentalControl = AutoParentalControl(context)
        credited.filter(parentalControl::allowsItem).toMutableList()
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
