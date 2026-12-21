package app.n_zik.android.playback.services.automotive.session.commands

import android.content.Context
import android.os.Bundle
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.guava.future

import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.playback.services.automotive.browse.AutoBrowseTree
import app.n_zik.android.core.coroutines.NzikDispatchers

@UnstableApi
internal class AutoSessionContainerDislikeCommands(
    private val context: Context,
    private val database: Database,
    private val scope: CoroutineScope,
    private val playbackReady: Deferred<Unit>?,
    private val autoBrowseTree: AutoBrowseTree,
    private val selectionRequestLock: Any,
    private val accessEpoch: () -> Long,
    private val browsedParents: Map<String, Int>,
) {
    private data class CurrentContainer(val action: String, val id: String, val owner: ProfileStorageIdentity)

    // The session callback holds the publication lock when publishing or invalidating entries.
    private val currentContainers = mutableMapOf<MediaSession.ControllerInfo, CurrentContainer>()

    fun clear() {
        currentContainers.clear()
    }

    fun removeController(controller: MediaSession.ControllerInfo) {
        currentContainers.remove(controller)
    }

    /** Called under the publication lock, for the browser that received this detail. */
    fun noteCurrentContainer(browser: MediaSession.ControllerInfo, parentId: String, profile: String) {
        val target = parseAutoFavoriteContainer(parentId)
        if (target == null) {
            currentContainers.remove(browser)
            return
        }
        val owner = ProfileWorkOwner.capture(context)?.takeIf { it.id == profile } ?: return
        currentContainers[browser] = CurrentContainer(target.action, target.id, owner)
    }

    fun dispatch(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        action: String,
        args: Bundle,
    ): ListenableFuture<SessionResult>? {
        if (action == AutoSessionConstants.ACTION_DISLIKE_ALBUM || action == AutoSessionConstants.ACTION_DISLIKE_ARTIST) {
            val target = synchronized(selectionRequestLock) { currentContainers[controller]?.takeIf { it.action == action } }
                ?: return Futures.immediateFuture(SessionResult(SessionError.ERROR_BAD_VALUE))
            return scope.future(NzikDispatchers.DATA) {
                playbackReady?.await()
                toggleAutoContainerDislike(database, context, target.owner, target.id, action) {
                    synchronized(selectionRequestLock) { currentContainers[controller] === target }
                }
            }
        }
        if (action == AutoSessionConstants.ACTION_REMOVE_CONTAINER_DISLIKE) {
            val mediaId = args.getString(MediaConstants.EXTRA_KEY_MEDIA_ID)
            if (mediaId.isNullOrBlank() || session !is MediaLibrarySession) {
                return Futures.immediateFuture(SessionResult(SessionError.ERROR_BAD_VALUE))
            }
            val epoch = accessEpoch()
            return scope.future(NzikDispatchers.DATA) {
                playbackReady?.await()
                val owner = ProfileWorkOwner.capture(context)
                val type = autoBrowseTree.dislikedContainerType(controller, mediaId)
                if (owner == null || type == null) return@future SessionResult(SessionError.ERROR_BAD_VALUE)
                removeAutoContainerDislike(
                    database, context, owner, mediaId, type, isCurrentEpoch = { accessEpoch() == epoch },
                ) {
                    val parents = synchronized(browsedParents) { browsedParents.keys.toList() }
                    parents.forEach { session.notifyChildrenChanged(it, Int.MAX_VALUE, null) }
                }
            }
        }
        return null
    }
}
