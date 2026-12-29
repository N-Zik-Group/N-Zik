package app.n_zik.android.playback.services.automotive.session.library

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.SessionError

import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.artwork.withSessionDisplayTitle
import app.n_zik.android.playback.services.automotive.access.AutoAccessPolicy
import app.n_zik.android.playback.services.automotive.access.AutoParentalControl
import app.n_zik.android.playback.services.automotive.artwork.AutoCardArtwork
import app.n_zik.android.playback.services.automotive.browse.AutoBrowseTree
import app.n_zik.android.playback.services.automotive.browse.playlist.showsUnavailableLibraryTracks
import app.n_zik.android.playback.services.automotive.mapping.CancellableAutoMediaItemMapper
import app.n_zik.android.playback.services.automotive.selection.AutoSelectionStore
import app.n_zik.android.playback.services.automotive.session.artwork.refreshAutoArtistCredits
import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract
import app.n_zik.android.playback.services.automotive.session.selection.retainScannedAutoTracks
import app.n_zik.android.playback.services.automotive.session.selection.usesScannedAutoTracks

@UnstableApi
internal class AutoSessionItemLookup(
    private val context: Context,
    private val database: Database,
    private val autoBrowseTree: AutoBrowseTree,
    private val currentBinder: () -> PlayerServiceModern.Binder?,
    private val accessPolicy: () -> AutoAccessPolicy,
    private val accessEpoch: () -> Long,
    private val selectionRequestLock: Any,
    private val browsedParents: MutableMap<String, Int>,
) {
    suspend fun resolve(mediaId: String): LibraryResult<MediaItem> {
        val requestProfile = getActiveProfile(context)
        val epoch = accessEpoch()
        val folder = autoBrowseTree.folder(mediaId, currentBinder())
        if (folder != null) {
            return resolveFolder(mediaId, folder, requestProfile, epoch)
        }
        val scopedAction = AutoMediaIdContract.isScopedAction(mediaId)
        if (AutoMediaIdContract.isScopedSelection(mediaId) || scopedAction) {
            return resolveSelection(mediaId, scopedAction, requestProfile, epoch)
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
        if (getActiveProfile(context) != requestProfile || epoch != accessEpoch()) {
            return LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }
        return if (credited != null && AutoParentalControl(context).allowsItem(credited)) {
            LibraryResult.ofItem(AutoCardArtwork.browserItem(context, requestProfile, credited.withSessionDisplayTitle()), null)
        } else LibraryResult.ofError(SessionError.ERROR_UNKNOWN)
    }

    private fun resolveFolder(
        mediaId: String,
        folder: MediaItem,
        requestProfile: String,
        epoch: Long,
    ): LibraryResult<MediaItem> {
        return synchronized(selectionRequestLock) {
            if (getActiveProfile(context) != requestProfile || epoch != accessEpoch()) {
                LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
            } else {
                synchronized(browsedParents) {
                    browsedParents.putIfAbsent(mediaId, Int.MAX_VALUE)
                    while (browsedParents.size > 32) browsedParents.remove(browsedParents.keys.first())
                }
                LibraryResult.ofItem(AutoCardArtwork.browserItem(context, requestProfile, folder), null)
            }
        }
    }

    private suspend fun resolveSelection(
        mediaId: String,
        scopedAction: Boolean,
        requestProfile: String,
        epoch: Long,
    ): LibraryResult<MediaItem> {
        val selection = (if (scopedAction) autoBrowseTree.selectionStore.resolveAction(mediaId)
            else autoBrowseTree.selectionStore.resolve(mediaId))
            ?: return LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        val item = if (scopedAction) autoBrowseTree.retainedAction(mediaId)
            ?: return LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
            else selection.items[selection.startIndex].buildUpon().setMediaId(mediaId).build()
        if (!isSelectionAvailable(selection, scopedAction)) return LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        val credited = refreshAutoArtistCredits(context, database, requestProfile, listOf(item)).single()
        val retained = if (scopedAction) autoBrowseTree.selectionStore.resolveAction(mediaId)
            else autoBrowseTree.selectionStore.resolve(mediaId)
        if (getActiveProfile(context) != requestProfile || epoch != accessEpoch() ||
            retained?.items !== selection.items) {
            return LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }
        if (!scopedAction && !AutoParentalControl(context).allowsItem(credited)) {
            return LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }
        return LibraryResult.ofItem(AutoCardArtwork.browserItem(context, requestProfile, credited.withSessionDisplayTitle()), null)
    }

    private suspend fun isSelectionAvailable(selection: AutoSelectionStore.Selection, scopedAction: Boolean): Boolean {
        val candidates = if (scopedAction) selection.items else listOf(selection.items[selection.startIndex])
        val access = accessPolicy()
        val eligible = if (!scopedAction && showsUnavailableLibraryTracks(selection.parentId)) access.permitted(candidates, selection.parentId)
            else access.eligible(candidates, selection.parentId)
        val present = if (usesScannedAutoTracks(selection.parentId)) retainScannedAutoTracks(context, eligible) else eligible
        return present.isNotEmpty()
    }
}
