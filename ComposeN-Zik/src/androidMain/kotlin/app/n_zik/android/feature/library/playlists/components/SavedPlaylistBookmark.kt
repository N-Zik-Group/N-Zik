package app.n_zik.android.feature.library.playlists.components

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.feature.library.playlists.menu.online.canPushPlaylistBookmark
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.isPlaylistBookmarked
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.models.Playlist
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.sync.bindCreatedYouTubePlaylistMirror
import app.n_zik.android.data.sync.playlistSourceLock
import app.n_zik.android.data.sync.youtubePlaylistMirrorLock

/** Commits music playlist bookmarks from both the saved list and its details. */
internal fun launchSavedPlaylistBookmarkToggle(
    context: Context,
    playlist: Playlist,
    browseId: String,
    onFinished: () -> Unit,
) {
    val app = context.applicationContext
    val request = PlaylistBookmarkRequest.capture(app) ?: run {
        onFinished()
        return Toaster.e(R.string.common_error_title)
    }
    val wasBookmarked = isPlaylistBookmarked(playlist)
    val bookmarked = !wasBookmarked
    NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
        try {
            val updated = withContext(NzikDispatchers.DATA) {
                youtubePlaylistMirrorLock.withLock {
                    playlistSourceLock(request.owner, playlist.id).withLock {
                        request.updateSavedBookmark(app, playlist, browseId, wasBookmarked, bookmarked)
                    }
                }
            }
            if (!request.isCurrent()) return@launch
            if (updated == null) {
                Toaster.e(R.string.common_error_title)
                return@launch
            }
            Toaster.s(if (bookmarked) R.string.library_favorites_added else R.string.library_favorites_removed)
            if (bookmarked) MyDownloadHelper.downloadBookmarkedPlaylist(app, browseId, updated)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("PlaylistBookmark").e(error, "Failed to toggle playlist bookmark")
            if (request.isCurrent()) Toaster.e(R.string.common_error_title)
        } finally {
            onFinished()
        }
    }
}

private suspend fun PlaylistBookmarkRequest.updateSavedBookmark(
    app: Context,
    playlist: Playlist,
    browseId: String,
    wasBookmarked: Boolean,
    bookmarked: Boolean,
): Playlist? {
    if (!isCurrent()) return null
    val current = Database.playlistTable.findById(playlist.id).first()
        ?.takeIf { it.browseId == browseId && isPlaylistBookmarked(it) == wasBookmarked }
        ?: return null
    val mirror = Database.playlistSourceStateTable.find(current.id)
    val remoteId = browseId.removePrefix("VL")
    val accountKey = accountKey()
    if (mirror?.mirrorAccountKey != null &&
        (mirror.mirrorPlaylistId != remoteId || mirror.mirrorAccountKey != accountKey)
    ) return null
    if (!isCurrent()) return null
    return pushAndCommit(app, current, remoteId, bookmarked, accountKey)
}

private suspend fun PlaylistBookmarkRequest.pushAndCommit(
    app: Context,
    current: Playlist,
    remoteId: String,
    bookmarked: Boolean,
    accountKey: String?,
): Playlist? {
    val push = accountKey != null && canPushPlaylistBookmark(app)
    if (push) changeRemote(remoteId, bookmarked).getOrThrow()
    return commitSavedPlaylistBookmark(
        current, bookmarked,
        verifiedAccountKey = accountKey.takeIf { push && bookmarked && !current.isEditable },
        isCurrentProfile = this::isCurrent,
    )
}

/** Updates the latest row without overwriting metadata changed during a remote request. */
internal suspend fun commitSavedPlaylistBookmark(
    expected: Playlist,
    bookmarked: Boolean,
    verifiedAccountKey: String? = null,
    isCurrentProfile: () -> Boolean,
): Playlist? = Database.awaitWriteBatch {
    var saved: Playlist? = null
    transaction {
        if (!isCurrentProfile()) return@transaction
        val latest = playlistTable.findById(expected.id).first()
            ?.takeIf { it.browseId == expected.browseId && isPlaylistBookmarked(it) == isPlaylistBookmarked(expected) }
            ?: return@transaction
        val changed = latest.copy(isYoutubePlaylist = bookmarked)
        if (playlistTable.update(changed) > 0) {
            if (verifiedAccountKey != null) bindCreatedYouTubePlaylistMirror(changed, verifiedAccountKey)
            saved = changed
        }
    }
    saved
}
