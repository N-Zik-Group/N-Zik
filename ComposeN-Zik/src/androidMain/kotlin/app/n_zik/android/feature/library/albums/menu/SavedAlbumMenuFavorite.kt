package app.n_zik.android.feature.library.albums.menu

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.settings.options.SyncDirection
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.syncPushAlbumBookmarkKey
import app.n_zik.android.data.sync.getSyncDirection
import app.n_zik.android.data.sync.isYouTubeSyncEnabled
import app.n_zik.android.data.sync.showFavoriteChange
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.library.playlists.components.PlaylistBookmarkRequest
import app.n_zik.android.models.Album

internal data class AlbumMenuFavoriteChange(val previous: Boolean?, val current: Boolean?, val previousFetch: Long?)

/** Reads the states and cached fetch time from the same transaction as the toggle. */
internal suspend fun changeSavedAlbumFavorite(
    albumId: String,
    allowDislike: Boolean,
    acceptPrevious: (Boolean?) -> Boolean = { true },
): AlbumMenuFavoriteChange? {
    var change: AlbumMenuFavoriteChange? = null
    Database.transaction {
        val album = albumTable.findByIdDirect(albumId) ?: return@transaction
        val previous = albumTable.likeState(albumId).first()
        if (!acceptPrevious(previous)) return@transaction
        val updated = if (allowDislike) albumTable.rotateLikeState(albumId)
            else albumTable.bookmarkState(albumId, previous != true)
        if (updated > 0) change = AlbumMenuFavoriteChange(previous, albumTable.likeState(albumId).first(), album.lastFetch)
    }
    return change
}

private val albumMenuFavoriteLock = Mutex()

private suspend fun PlaylistBookmarkRequest.pushAlbumChange(
    playlistId: String?,
    previous: Boolean?,
    allowDislike: Boolean,
): Result<Unit> {
    val remote = onlineAlbumBookmarkChange(previous, allowDislike)
    if (remote == null || playlistId == null || OfflineMode.enabled(app) ||
        !isYouTubeSyncEnabled() || !app.preferences.getBoolean(syncPushAlbumBookmarkKey, false) ||
        getSyncDirection() == SyncDirection.YT_TO_APP || !isNetworkConnected(app)
    ) return Result.success(Unit)
    return changeRemote(playlistId, remote)
}

internal fun toggleAlbumMenuFavorite(
    context: Context,
    profile: String,
    album: Album,
    allowDislike: Boolean,
    onlineEntry: Boolean = false,
    sourcePlaylistId: String? = null,
) {
    val request = PlaylistBookmarkRequest.capture(context) ?: return Toaster.e(R.string.library_collection_favorites_update_failed)
    if (request.owner.id != profile) return
    NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
        albumMenuFavoriteLock.withLock {
            try {
                if (!request.isCurrent()) return@withLock
                val playlistId = sourcePlaylistId ?: album.sourcePlaylistId()
                val change = request.updateAlbumFavorite(album, playlistId, allowDislike, onlineEntry)
                if (!request.isCurrent()) return@withLock
                if (change == null) return@withLock Toaster.e(R.string.library_collection_favorites_update_failed)
                val syncFailed = !onlineEntry && request.pushSavedFavoriteFailed(playlistId, change.previous, allowDislike)
                request.finishAlbumFavorite(album, change, syncFailed)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("AlbumItemMenu").e(error, "Unable to update album bookmark")
                if (request.isCurrent()) Toaster.e(R.string.library_collection_favorites_update_failed)
            }
        }
    }
}

private fun PlaylistBookmarkRequest.finishAlbumFavorite(album: Album, change: AlbumMenuFavoriteChange, syncFailed: Boolean) {
    if (!isCurrent()) return
    if (change.current == true) MyDownloadHelper.downloadBookmarkedAlbum(app, album.id, change.previousFetch)
    if (syncFailed) Toaster.w(R.string.library_collection_favorites_sync_failed)
    else showFavoriteChange(change.previous, change.current, album.title)
}

private fun Album.sourcePlaylistId(): String? = shareUrl?.let {
    Uri.parse(it).takeIf(Uri::isHierarchical)?.getQueryParameter("list")
}?.takeIf(String::isNotBlank)

private suspend fun PlaylistBookmarkRequest.updateAlbumFavorite(
    album: Album,
    playlistId: String?,
    allowDislike: Boolean,
    onlineEntry: Boolean,
): AlbumMenuFavoriteChange? {
    val previousOnlineState = if (onlineEntry) {
        Database.albumTable.insertIgnore(album)
        val previous = Database.albumTable.likeState(album.id).first()
        pushAlbumChange(playlistId, previous, allowDislike).getOrThrow()
        previous
    } else null
    return Database.awaitWriteBatch {
        if (!isCurrent()) return@awaitWriteBatch null
        changeSavedAlbumFavorite(album.id, allowDislike) { !onlineEntry || it == previousOnlineState }
    }
}

private suspend fun PlaylistBookmarkRequest.pushSavedFavoriteFailed(
    playlistId: String?,
    previous: Boolean?,
    allowDislike: Boolean,
): Boolean = pushAlbumChange(playlistId, previous, allowDislike).onFailure { error ->
    if (error is CancellationException) throw error
    Timber.tag("AlbumItemMenu").w(error, "Failed to push album bookmark")
}.isFailure
