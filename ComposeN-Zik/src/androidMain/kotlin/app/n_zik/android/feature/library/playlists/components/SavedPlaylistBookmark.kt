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
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.models.Playlist
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.feature.library.playlists.actions.bindCreatedYouTubePlaylistMirror
import app.n_zik.android.feature.library.playlists.actions.playlistSourceLock
import app.n_zik.android.feature.library.playlists.actions.youtubePlaylistMirrorLock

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
                    playlistSourceLock(request.owner, playlist.id).withLock row@{
                        if (!request.isCurrent()) return@row null
                        val current = Database.playlistTable.findById(playlist.id).first()
                            ?.takeIf { it.browseId == browseId && isPlaylistBookmarked(it) == wasBookmarked }
                            ?: return@row null
                        val mirror = Database.playlistSourceStateTable.find(current.id)
                        val remoteId = browseId.removePrefix("VL")
                        val accountKey = request.accountKey()
                        if (mirror?.mirrorAccountKey != null &&
                            (mirror.mirrorPlaylistId != remoteId || mirror.mirrorAccountKey != accountKey)
                        ) return@row null
                        if (!request.isCurrent()) return@row null
                        val push = accountKey != null && canPushPlaylistBookmark(app)
                        if (push) request.changeRemote(remoteId, bookmarked).getOrThrow()
                        commitSavedPlaylistBookmark(
                            current, bookmarked,
                            verifiedAccountKey = accountKey.takeIf { push && bookmarked && !current.isEditable },
                            isCurrentProfile = request::isCurrent,
                        )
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
