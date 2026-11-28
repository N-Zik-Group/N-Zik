package app.n_zik.android.components.playlist

import android.content.Context
import androidx.media3.common.MediaItem
import app.n_zik.android.MODIFIED_PREFIX
import app.n_zik.android.appContext
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import app.n_zik.android.core.profiles.ProfileWorkOwner
import app.n_zik.android.core.profiles.profileDataPrefs
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.utils.asMediaItem
import app.n_zik.android.utils.asPodcastMediaItem
import app.n_zik.android.utils.asSong
import app.n_zik.android.utils.playlistPushAllowed
import app.n_zik.android.utils.youtubePlaylistPushId
import app.n_zik.android.utils.syncPushPlaylistKey
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.R
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.canRefreshPlaylist
import app.n_zik.android.core.database.isPodcastBrowseId
import app.n_zik.android.core.database.isReadOnlyPlaylistSource
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.PlaylistContinuationPage
import app.n_zik.innertube.requests.PlaylistPage
import app.n_zik.innertube.utils.collectPlaylistSongs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber

/** Fetches the complete source before permitting any local membership changes. */
internal suspend fun loadPlaylistSource(browseId: String): List<MediaItem>? {
    if (isPodcastBrowseId(browseId)) {
        return loadCompletePodcastEpisodes(browseId).map { it.asPodcastMediaItem(browseId) }
    }
    val page = YtMusic.getPlaylist(playlistId = browseId.removePrefix(MODIFIED_PREFIX)).getOrElse {
        if (it is CancellationException) throw it
        return null
    }
    return collectPlaylistSourcePages(page) { token ->
        YtMusic.getPlaylistContinuation(token).getOrElse {
            if (it is CancellationException) throw it
            null
        }
    }
        ?.map(Innertube.SongItem::asMediaItem)
}

internal suspend fun collectPlaylistSourcePages(
    page: PlaylistPage,
    loadNext: suspend (String) -> PlaylistContinuationPage?,
): List<Innertube.SongItem>? = try {
    page.collectPlaylistSongs(maxPages = 1000) { token ->
        requireNotNull(loadNext(token)) { "Missing playlist continuation page" }
    }
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: IllegalArgumentException) {
    null
}

private val playlistSourceRefreshLocks = List(32) { Mutex() }

private fun playlistSourceLock(owner: ProfileStorageIdentity, playlistId: Long): Mutex =
    playlistSourceRefreshLocks[(owner to playlistId).hashCode() and (playlistSourceRefreshLocks.size - 1)]

internal suspend fun seedImportedPlaylistSource(
    context: Context,
    owner: ProfileStorageIdentity,
    playlist: Playlist,
    songs: List<Song>,
): Unit = withContext(NzikDispatchers.DATA) {
    val browseId = playlist.browseId ?: return@withContext
    if (!playlist.isEditable || !canRefreshPlaylist(playlist) || songs.isEmpty() ||
        songs.any { it.id.isBlank() || it.isLocal }) return@withContext
    playlistSourceLock(owner, playlist.id).withLock {
        if (!ProfileWorkOwner.isBound(context, owner)) return@withLock
        val latest = Database.playlistTable.findById(playlist.id).first() ?: return@withLock
        if (latest.browseId != browseId || !latest.isEditable) return@withLock
        PlaylistSourceSnapshot.open(context, owner, playlist.id, browseId)?.seed(songs.map(Song::id).toSet())
    }
}

internal suspend fun changeStoredPlaylistBrowseId(
    playlistId: Long,
    newId: String?,
    onChanged: (Playlist) -> Unit = {},
): Boolean = withContext(NzikDispatchers.DATA) {
    val context = appContext()
    val owner = ProfileWorkOwner.capture(context) ?: return@withContext false
    playlistSourceLock(owner, playlistId).withLock {
        Database.awaitWriteBatch {
            if (!ProfileWorkOwner.isBound(context, owner)) return@awaitWriteBatch false
            val previous = playlistTable.findById(playlistId).first() ?: return@awaitWriteBatch false
            if (previous.browseId != newId &&
                PlaylistSourceSnapshot.open(context, owner, playlistId, previous.browseId)?.discard() != true
            ) return@awaitWriteBatch false
            if (playlistTable.updateBrowseId(playlistId, newId) == 0) return@awaitWriteBatch false
            onChanged(previous)
            true
        }
    }
}

internal suspend fun refreshPlaylistSource(
    playlist: Playlist,
    refreshAllowed: () -> Boolean = { true },
    load: suspend (String) -> List<MediaItem>? = ::loadPlaylistSource,
): Boolean = withContext(NzikDispatchers.DATA) {
    val browseId = playlist.browseId ?: return@withContext false
    if (!refreshAllowed() || !canRefreshPlaylist(playlist)) return@withContext false
    val context = appContext()
    val owner = ProfileWorkOwner.capture(context) ?: return@withContext false
    playlistSourceLock(owner, playlist.id).withLock {
        if (!refreshAllowed() || !ProfileWorkOwner.isBound(context, owner)) return@withLock false
        publishPlaylistSource(context, owner, playlist, browseId, requestAllowed = {
            refreshAllowed() && ProfileWorkOwner.isBound(context, owner)
        }, load)
    }
}

private suspend fun publishPlaylistSource(
    context: Context,
    owner: ProfileStorageIdentity,
    playlist: Playlist,
    browseId: String,
    requestAllowed: () -> Boolean,
    load: suspend (String) -> List<MediaItem>?,
): Boolean {
    val caller = currentCoroutineContext()
    val loaded = load(browseId)
    caller.ensureActive()
    val source = loaded
        ?.filterNot(MediaItem::isLocal)
        ?.takeIf { items -> items.isNotEmpty() && items.none { it.mediaId.isBlank() } }
        ?: return false
    val sourceById = source.distinctBy(MediaItem::mediaId).associateBy(MediaItem::mediaId)
    // Finish once SQL starts, including publishing the source snapshot after the commit.
    return withContext(NonCancellable) {
        publishCompletePlaylistSource(context, owner, playlist, browseId, { caller.isActive && requestAllowed() }, sourceById)
    }
}

private suspend fun publishCompletePlaylistSource(
    context: Context,
    owner: ProfileStorageIdentity,
    playlist: Playlist,
    browseId: String,
    requestAllowed: () -> Boolean,
    sourceById: Map<String, MediaItem>,
): Boolean {
    var snapshot: PlaylistSourceSnapshot? = null
    var refreshed = false
    Database.transaction {
        val latest = playlistTable.findById(playlist.id).first() ?: return@transaction
        if (!requestAllowed() || latest.browseId != browseId || latest.isEditable != playlist.isEditable ||
            !canRefreshPlaylist(latest)) return@transaction
        val preserveLocalMembership = latest.isEditable &&
            (latest.youtubePlaylistPushId() == null ||
                !profileDataPrefs(context, owner.id).getBoolean(syncPushPlaylistKey, false) ||
                !playlistPushAllowed(context))
        snapshot = if (latest.isEditable) PlaylistSourceSnapshot.open(context, owner, latest.id, browseId) else null
        val previousSourceIds = snapshot?.previousIds().orEmpty()
        val departed = previousSourceIds - sourceById.keys
        val mappings = songPlaylistMapTable.mappingsByPosition(latest.id)
        val previousById = mappings.associateBy { it.songId }
        val removedIds = if (preserveLocalMembership) {
            // Retire provenance before applying removals so a stale file cannot delete local re-additions.
            if (departed.isNotEmpty() && snapshot?.discard() == true) departed else emptySet()
        } else {
            previousById.keys - sourceById.keys
        }
        val orderedIds = if (preserveLocalMembership || isReadOnlyPlaylistSource(latest)) {
            val knownIds = if (preserveLocalMembership) previousById.keys + previousSourceIds else previousById.keys
            previousById.keys.filterNot(removedIds::contains) + sourceById.keys.filterNot(knownIds::contains)
        } else sourceById.keys.toList()
        sourceById.values.forEach { mediaItem ->
            val fetched = mediaItem.asSong
            fetched.podcastBrowseId?.let { songTable.setPodcastSourceIfMissing(fetched.id, it) }
            val sourceTitle = mediaItem.mediaMetadata.title?.toString()
            if (!sourceTitle.isNullOrBlank() && sourceTitle != "null") {
                val existing = songTable.findByIdDirect(fetched.id)
                if (existing != null && !existing.title.startsWith(MODIFIED_PREFIX, ignoreCase = true) &&
                    existing.title != fetched.title) {
                    songTable.updateTitle(existing.id, fetched.title)
                }
            }
        }
        removedIds.forEach { songId ->
            if (songId in previousById) songPlaylistMapTable.deleteBySongId(songId, latest.id)
        }
        orderedIds.forEachIndexed { index, songId ->
            val previous = previousById[songId]
            if (previous == null) {
                songTable.insertIgnore(sourceById.getValue(songId).asSong)
                songPlaylistMapTable.mapAtPosition(songId, latest.id, index)
            } else if (previous.position != index) {
                songPlaylistMapTable.updatePosition(latest.id, songId, index)
            }
        }
        refreshed = true
    }
    if (refreshed) snapshot?.remember(sourceById.keys)
    return refreshed
}

/** Starts a source-only refresh; automatic opening refresh avoids transient toast noise. */
fun launchPlaylistSourceRefresh(playlist: Playlist?, scope: CoroutineScope, silent: Boolean = false) {
    if (playlist == null || !canRefreshPlaylist(playlist)) return
    scope.launch(NzikDispatchers.DATA) {
        try {
            val refreshed = refreshPlaylistSource(playlist)
            if (!silent) {
                if (refreshed) Toaster.done() else Toaster.e(R.string.common_error_title)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("PlaylistRefresh").e(error, "Unable to refresh playlist source")
            if (!silent) Toaster.e(R.string.common_error_title)
        }
    }
}
