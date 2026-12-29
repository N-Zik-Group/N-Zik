package app.n_zik.android.playback.services.automotive.session.callback

import java.util.concurrent.atomic.AtomicLong

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.guava.future
import timber.log.Timber

import app.n_zik.android.BuildConfig
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.artwork.visibleSessionItem
import app.n_zik.android.playback.services.artwork.withSessionDisplayTitle
import app.n_zik.android.playback.services.automotive.artwork.AutoCardArtwork
import app.n_zik.android.playback.services.automotive.browse.AutoBrowseTree
import app.n_zik.android.playback.services.automotive.session.artwork.prepareAutoBrowsePage
import app.n_zik.android.playback.services.automotive.session.commands.AutoSessionContainerDislikeCommands
import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract
import app.n_zik.android.playback.services.automotive.session.contract.standardBrowseHints
import app.n_zik.android.playback.services.automotive.session.library.AutoLibraryRootPolicy
import app.n_zik.android.playback.services.automotive.session.library.AutoSavedPlaylistObserver

@UnstableApi
internal class AutoSessionBrowseRequests(
    private val context: Context,
    private val database: Database,
    private val scope: CoroutineScope,
    private val playbackReady: Deferred<Unit>?,
    private val autoBrowseTree: AutoBrowseTree,
    private val currentBinder: () -> PlayerServiceModern.Binder?,
    private val selectionRequestLock: Any,
    private val accessEpoch: AtomicLong,
    private val lastExplicitAccessInvalidation: () -> Long,
    private val browsedParents: MutableMap<String, Int>,
    private val browseVisits: AutoSessionBrowseVisits,
    private val savedPlaylistObserver: AutoSavedPlaylistObserver,
    private val containerDislikeCommands: AutoSessionContainerDislikeCommands,
) {
    fun root(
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
            LibraryResult.ofItem(autoBrowseTree.rootItem(suggested = suggested).visibleSessionItem(), resultParams)
        )
    }

    @OptIn(UnstableApi::class)
    fun children(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        logChildren(browser, parentId, page, pageSize, params)
        if (page < 0 || pageSize <= 0) return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
        val waitingForStartup = playbackReady?.isCompleted == false
        val initialProfile = getActiveProfile(context)
        val initialEpoch = rememberRequest(parentId)
        return scope.future(NzikDispatchers.DATA) {
            playbackReady?.await()
            val requestProfile = if (waitingForStartup) getActiveProfile(context) else initialProfile
            val epoch = if (waitingForStartup) accessEpoch.get() else initialEpoch
            loadChildren(session, browser, parentId, page, pageSize, params, requestProfile, epoch)
        }
    }

    @OptIn(UnstableApi::class)
    private fun logChildren(
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: MediaLibraryService.LibraryParams?,
    ) {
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
    }

    private fun rememberRequest(parentId: String): Long {
        return synchronized(selectionRequestLock) {
            synchronized(browsedParents) {
                // Access changes must notify a first page still in flight.
                browsedParents.putIfAbsent(parentId, Int.MAX_VALUE)
                while (browsedParents.size > 32) browsedParents.remove(browsedParents.keys.first())
                accessEpoch.get()
            }
        }
    }

    private suspend fun loadChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: MediaLibraryService.LibraryParams?,
        requestProfile: String,
        initialEpoch: Long,
    ): LibraryResult<ImmutableList<MediaItem>> {
        var epoch = initialEpoch
        val pageId = AutoMediaIdContract.parsePage(parentId)
        val pageIndex = pageId?.index ?: -1
        val actualParentId = pageId?.parentId ?: parentId
        val searchOwner = autoBrowseTree.searchOwnerForParent(actualParentId)
        val favoritesOwner = browseVisits.favoritesOwner(actualParentId, requestProfile, firstPage = page == 0 && pageId == null)
        savedPlaylistObserver.recordBrowse(requestProfile, actualParentId)
        repeat(2) { attempt ->
            if (!isCurrentRequest(requestProfile, actualParentId, searchOwner)) {
                return LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
            }
            val retained = if (page > 0) autoBrowseTree.retainedChildren(parentId, browser) else null
            val revision = if (retained == null) autoBrowseTree.savedPlaylistRevision(actualParentId) else null
            val list = retained ?: autoBrowseTree.getChildren(
                parentId, pageIndex, currentBinder(), browser, retainVisible = false,
            )
            val (visible, permitted) = prepareAutoBrowsePage(
                context, database, requestProfile, list, page, pageSize,
            )
            val retryEpoch = synchronized(selectionRequestLock) {
                // Publish counts, subscriptions and sliced rows in the same access epoch.
                val currentEpoch = accessEpoch.get()
                val sameProfile = getActiveProfile(context) == requestProfile
                if (canPublish(epoch, currentEpoch, sameProfile, list)) {
                    val published = autoBrowseTree.publishChildren(
                        parentId, browser, revision, list.takeIf { retained == null }, searchOwner,
                    ) {
                        if (page == 0) containerDislikeCommands.noteCurrentContainer(browser, actualParentId, requestProfile)
                        autoBrowseTree.retainFolders(visible, requestProfile)
                        synchronized(browsedParents) {
                            browsedParents[parentId] = list.size
                            while (browsedParents.size > 32) browsedParents.remove(browsedParents.keys.first())
                        }
                        val projected = AutoCardArtwork.browserRows(
                            context, requestProfile, permitted.map { it.withSessionDisplayTitle() },
                            nativeIcons = actualParentId == PlayerServiceModern.ROOT,
                        )
                        LibraryResult.ofItemList(ImmutableList.copyOf(projected), params)
                    }
                    if (published != null) {
                        if (page == 0 && pageId == null) {
                            browseVisits.favoritesPublished(session, browser, requestProfile, actualParentId, favoritesOwner)
                        }
                        return published
                    }
                }
                retryEpoch(attempt, page, sameProfile, epoch, currentEpoch, revision, actualParentId)
            } ?: return LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
            epoch = retryEpoch
        }
        return LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
    }

    private fun canPublish(epoch: Long, currentEpoch: Long, sameProfile: Boolean, list: List<MediaItem>): Boolean =
        epoch == currentEpoch && sameProfile && autoBrowseTree.selectionStore.retains(list)

    private fun isCurrentRequest(profile: String, parentId: String, searchOwner: String?): Boolean =
        getActiveProfile(context) == profile && searchOwner == autoBrowseTree.searchOwnerForParent(parentId)

    private fun retryEpoch(
        attempt: Int,
        page: Int,
        sameProfile: Boolean,
        epoch: Long,
        currentEpoch: Long,
        revision: Long?,
        actualParentId: String,
    ): Long? {
        // Rebuild an invalidated first page without reinterpreting an already delivered page.
        return currentEpoch.takeIf {
            attempt == 0 && page == 0 && sameProfile && lastExplicitAccessInvalidation() <= epoch &&
                (epoch < currentEpoch || (revision != null && revision != autoBrowseTree.savedPlaylistRevision(actualParentId)))
        }
    }
}
