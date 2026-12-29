package app.n_zik.android.feature.library.playlists.components

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.findMusicBookmarkByBrowseId
import app.n_zik.android.data.database.mappings.findMusicBookmarkRows
import app.n_zik.android.data.database.mappings.isPlaylistBookmarked
import app.n_zik.android.data.database.mappings.isPodcastBrowseId
import app.n_zik.android.data.database.tables.MusicPlaylistBookmarkRow
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.settings.encryptedPreferencesUpdateTrigger
import app.n_zik.android.data.sync.bindCreatedYouTubePlaylistMirror
import app.n_zik.android.data.sync.playlistSourceLock
import app.n_zik.android.data.sync.playlistYouTubeAccount
import app.n_zik.android.data.sync.verifiedPlaylistMirrorAccountKey
import app.n_zik.android.data.sync.youtubePlaylistMirrorLock
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.library.playlists.menu.actions.PlaylistOwner
import app.n_zik.android.feature.library.playlists.menu.actions.withSourcePlaylistOwner
import app.n_zik.android.feature.library.playlists.menu.online.canPushPlaylistBookmark
import app.n_zik.android.feature.rewind.data.RewindPlaylists.portablePlaylistName
import app.n_zik.android.models.Playlist
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.session.YouTubeSession

/** Captures the account and profile that requested the bookmark change. */
internal class PlaylistBookmarkRequest private constructor(
    val app: Context,
    val owner: ProfileStorageIdentity,
    private val session: YouTubeSession,
    private val accountGeneration: Int,
) {
    fun isCurrent(): Boolean = ProfileWorkOwner.isBound(app, owner) &&
        playlistYouTubeAccount() == session && encryptedPreferencesUpdateTrigger == accountGeneration

    suspend fun accountKey(): String? = verifiedPlaylistMirrorAccountKey(session)

    suspend fun changeRemote(remoteId: String, bookmarked: Boolean): Result<Unit> =
        YtMusic.withFavoriteSession(session) {
            if (isCurrent()) changePlaylist(remoteId, bookmarked)
            else Result.failure(IllegalStateException("The YouTube account changed"))
        }

    companion object {
        fun capture(context: Context): PlaylistBookmarkRequest? {
            val app = context.applicationContext
            val owner = ProfileWorkOwner.capture(app) ?: return null
            return PlaylistBookmarkRequest(app, owner, playlistYouTubeAccount(), encryptedPreferencesUpdateTrigger)
        }
    }
}

/** Observes only the active account's verified mirror and eligible legacy rows. */
@Composable
internal fun rememberOnlinePlaylistBookmark(context: Context, browseId: String): State<Playlist?> {
    val generation = encryptedPreferencesUpdateTrigger
    return key(context, browseId, generation) {
        val bookmark = remember {
            flow {
                val accountKey = if (isPodcastBrowseId(browseId)) null else {
                    val request = PlaylistBookmarkRequest.capture(context) ?: return@flow
                    val resolved = request.accountKey()
                    if (!request.isCurrent()) return@flow
                    resolved
                }
                emitAll(Database.playlistTable.findMusicBookmarkByBrowseId(browseId, accountKey))
            }
        }
        bookmark.collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)
    }
}

internal data class OnlinePlaylistBookmarkResult(val playlist: Playlist, val remoteSyncFailed: Boolean)

/** Changes only the scoped online favorite and retains its saved playlist and membership. */
internal suspend fun toggleOnlinePlaylistBookmark(
    request: PlaylistBookmarkRequest,
    draft: Playlist,
    wasBookmarked: Boolean,
    completeTracks: List<MediaItem>? = null,
): OnlinePlaylistBookmarkResult? = youtubePlaylistMirrorLock.withLock {
    if (!request.isCurrent()) return@withLock null
    val browseId = draft.browseId ?: return@withLock null
    val remoteId = browseId.removePrefix("VL")
    val accountKey = request.accountKey()
    if (!request.isCurrent()) return@withLock null
    val first = Database.playlistTable.findMusicBookmarkRows(browseId, accountKey).first().firstOrNull()

    val change = OnlineBookmarkChange(request, draft, browseId, remoteId, accountKey, wasBookmarked, completeTracks)

    val target = first?.takeIf { wasBookmarked || it.isAccountMirror || !it.playlist.isEditable }
    if (target == null) change.updateAndPush(first)
    else playlistSourceLock(request.owner, target.playlist.id).withLock { change.updateAndPush(first) }
}

private class OnlineBookmarkChange(
    private val request: PlaylistBookmarkRequest,
    private val draft: Playlist,
    private val browseId: String,
    private val remoteId: String,
    private val accountKey: String?,
    private val wasBookmarked: Boolean,
    private val completeTracks: List<MediaItem>?,
) {
    suspend fun updateAndPush(first: MusicPlaylistBookmarkRow?): OnlinePlaylistBookmarkResult? {
        val (updated, inserted) = save(first) ?: return null
        val remoteSyncFailed = if (inserted) {
            playlistSourceLock(request.owner, updated.id).withLock { push(updated, inserted) }
        } else push(updated, inserted)
        return OnlinePlaylistBookmarkResult(updated, remoteSyncFailed)
    }

    private suspend fun save(first: MusicPlaylistBookmarkRow?): Pair<Playlist, Boolean>? =
        Database.awaitWriteBatch {
            var saved: Pair<Playlist, Boolean>? = null
            transaction {
                if (!request.isCurrent()) return@transaction
                val rows = playlistTable.findMusicBookmarkRows(browseId, accountKey).first()
                val preferred = rows.firstOrNull()
                if (preferred?.playlist?.id != first?.playlist?.id ||
                    isPlaylistBookmarked(preferred?.playlist) != wasBookmarked || !request.isCurrent()
                ) return@transaction
                saved = updateBookmark(preferred, rows)
            }
            saved
        }

    private suspend fun Database.updateBookmark(
        preferred: MusicPlaylistBookmarkRow?,
        rows: List<MusicPlaylistBookmarkRow>,
    ): Pair<Playlist, Boolean>? {
        if (wasBookmarked && preferred != null) {
            val affected = if (preferred.isAccountMirror) listOf(preferred) else rows
            affected.filter { it.playlist.isYoutubePlaylist }.forEach {
                playlistTable.update(it.playlist.copy(isYoutubePlaylist = false))
            }
            return preferred.playlist.copy(isYoutubePlaylist = false) to false
        }
        if (preferred != null && (preferred.isAccountMirror || !preferred.playlist.isEditable)) {
            val changed = preferred.playlist.copy(isYoutubePlaylist = true)
            return if (playlistTable.update(changed) > 0) changed to false else null
        }
        val playlist = draft.copy(id = 0, browseId = "VL$remoteId", isYoutubePlaylist = true, isEditable = false)
        val created = playlist.copy(id = playlistTable.insert(playlist))
        if (!completeTracks.isNullOrEmpty()) mapIgnore(created, *completeTracks.toTypedArray())
        return created to true
    }

    private suspend fun push(updated: Playlist, inserted: Boolean): Boolean {
        if (accountKey == null || !request.isCurrent() || !canPushPlaylistBookmark(request.app)) return false
        if (!canStillPush(updated)) return false
        val pushed = request.changeRemote(remoteId, updated.isYoutubePlaylist)
        val error = pushed.exceptionOrNull()
        if (error is CancellationException) throw error
        if (error != null) {
            Timber.tag("PlaylistBookmark").w(error, "Could not push the playlist bookmark")
        } else if (inserted || (!wasBookmarked && !updated.isEditable)) {
            bindMirror(updated, accountKey)
        }
        return error != null
    }

    private suspend fun canStillPush(updated: Playlist): Boolean {
        val latest = Database.playlistTable.findById(updated.id).first()
        return latest != null && latest.browseId == updated.browseId && latest.isYoutubePlaylist == updated.isYoutubePlaylist &&
            request.isCurrent()
    }

    private suspend fun bindMirror(updated: Playlist, accountKey: String) {
        Database.transaction {
            val current = playlistTable.findById(updated.id).first()
            if (request.isCurrent() && current != null && current.browseId == updated.browseId && current.isYoutubePlaylist) {
                bindCreatedYouTubePlaylistMirror(current, accountKey)
            }
        }
    }
}

@UnstableApi
internal fun launchOnlinePlaylistBookmark(
    context: Context,
    browseId: String,
    title: String,
    sourceOwner: PlaylistOwner?,
    wasBookmarked: Boolean,
    completeImportTracks: List<Innertube.SongItem>?,
    visiblePlaylistSongs: List<Innertube.SongItem>,
    ownsBrowse: () -> Boolean,
    onPendingChanged: (Boolean) -> Unit,
) {
    if (!ownsBrowse()) return
    val request = PlaylistBookmarkRequest.capture(context) ?: return
    val draft = Playlist(
        name = request.app.portablePlaylistName(title),
        browseId = browseId,
    ).withSourcePlaylistOwner(sourceOwner)
    val completeTracks = completeImportTracks?.map(Innertube.SongItem::asMediaItem)
    val completeVisibleTracks = visiblePlaylistSongs.takeIf { completeTracks != null }
        ?.map(Innertube.SongItem::asMediaItem)

    onPendingChanged(true)
    NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
        try {
            if (!ownsBrowse()) return@launch
            val result = toggleOnlinePlaylistBookmark(request, draft, wasBookmarked, completeTracks)
                ?: return@launch
            val saved = result.playlist
            if (!request.isCurrent()) return@launch
            if (saved.isYoutubePlaylist) {
                MyDownloadHelper.downloadBookmarkedPlaylist(request.app, saved.browseId, saved, completeVisibleTracks)
            }
            if (request.isCurrent()) {
                if (result.remoteSyncFailed) {
                    Toaster.w(R.string.library_collection_favorites_sync_failed)
                } else {
                    Toaster.s(
                        if (saved.isYoutubePlaylist) R.string.library_favorites_added
                        else R.string.library_favorites_removed,
                    )
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("PlaylistBookmark").e(error, "Unable to update the online playlist bookmark")
            if (request.isCurrent()) Toaster.e(R.string.common_error_title)
        } finally {
            withContext(NzikDispatchers.UI) { onPendingChanged(false) }
        }
    }
}
