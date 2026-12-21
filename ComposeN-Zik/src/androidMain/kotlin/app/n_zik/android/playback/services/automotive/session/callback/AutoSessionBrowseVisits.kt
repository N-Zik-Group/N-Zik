package app.n_zik.android.playback.services.automotive.session.callback

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract
import app.n_zik.android.data.database.Database
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.browse.playlist.AutoPlaylistVisitRefresh
import app.n_zik.android.playback.services.automotive.browse.playlist.AutoPlaylistVisits
import app.n_zik.android.playback.services.automotive.browse.handlers.isAutoFavoritesParent
import app.n_zik.android.playback.services.automotive.browse.playlist.isAutoSavedPlaylistParent
import app.n_zik.android.data.sync.LikedSongsImportOwner
import app.n_zik.android.data.settings.autosyncLikesKey
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.sync.importYTMLikedSongs
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.showFavoritesPlaylistKey

@UnstableApi
internal class AutoSessionBrowseVisits(
    private val context: Context,
    database: Database,
    private val scope: CoroutineScope,
    private val selectionRequestLock: Any,
    private val accessEpoch: () -> Long,
    private val online: () -> Boolean,
    private val recordBrowse: (String, String) -> Unit,
    private val browsedParents: Map<String, Int>,
) {
    private val playlistVisits = AutoPlaylistVisits<MediaSession.ControllerInfo>()
    private val playlistVisitRefresh = AutoPlaylistVisitRefresh(context, database, scope)
    private val favoritesVisits = mutableSetOf<Pair<MediaSession.ControllerInfo, String>>()

    fun disconnect(controller: MediaSession.ControllerInfo, removeCurrentContainer: () -> Unit) {
        playlistVisits.leave(controller)
        synchronized(selectionRequestLock) {
            favoritesVisits.removeAll { it.first == controller }
            removeCurrentContainer()
        }
    }

    fun unsubscribe(browser: MediaSession.ControllerInfo, parentId: String) {
        playlistVisits.leave(browser, parentId)
        if (isAutoFavoritesParent(parentId)) {
            synchronized(selectionRequestLock) { favoritesVisits.removeAll { it.first == browser } }
        }
    }

    fun subscribe(
        browser: MediaSession.ControllerInfo,
        parentId: String,
        subscription: ListenableFuture<LibraryResult<Void>>,
    ): ListenableFuture<LibraryResult<Void>> {
        if (!isAutoSavedPlaylistParent(parentId)) return subscription
        val profile = getActiveProfile(context)
        val epoch = accessEpoch()
        val playlistId = playlistVisits.enter(browser, parentId)
        return scope.future(NzikDispatchers.UI) {
            val result = subscription.await()
            if (result.resultCode != LibraryResult.RESULT_SUCCESS) {
                playlistVisits.leave(browser, parentId)
            } else if (getActiveProfile(context) == profile && accessEpoch() == epoch) {
                recordBrowse(profile, parentId)
                // Saved rows render independently of the network refresh.
                if (playlistId != null && playlistVisits.contains(browser, parentId)) {
                    playlistVisitRefresh.refresh(playlistId, profile) {
                        accessEpoch() == epoch && online()
                    }
                }
            }
            result
        }
    }

    fun favoritesOwner(parentId: String, profile: String, firstPage: Boolean): LikedSongsImportOwner? {
        if (!firstPage || !isAutoFavoritesParent(parentId) ||
            !context.preferences.getBoolean(autosyncLikesKey, false) ||
            !context.preferences.getBoolean(showFavoritesPlaylistKey, true) || !online()
        ) return null
        return LikedSongsImportOwner.capture(context)?.takeIf { it.profile.id == profile }
    }

    /** Called under the same lock as publication of the first page. */
    fun favoritesPublished(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        requestProfile: String,
        parentId: String,
        owner: LikedSongsImportOwner?,
    ) {
        val visit = browser to requestProfile
        if (!isAutoFavoritesParent(parentId)) {
            favoritesVisits.remove(visit)
        } else if (owner != null && favoritesVisits.add(visit)) {
            refreshFavoritesOnVisit(session, owner)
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
}
