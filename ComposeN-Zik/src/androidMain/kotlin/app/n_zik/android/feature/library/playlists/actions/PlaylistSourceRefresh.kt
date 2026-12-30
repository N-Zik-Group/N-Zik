package app.n_zik.android.feature.library.playlists.actions

import kotlin.coroutines.CoroutineContext

import android.content.Context
import androidx.media3.common.MediaItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.database.PlaylistSourceState
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.asPodcastMediaItem
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.media.normalizedSongId
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.canRefreshPlaylist
import app.n_zik.android.data.database.mappings.isPodcastBrowseId
import app.n_zik.android.data.database.mappings.isReadOnlyPlaylistSource
import app.n_zik.android.data.database.readInBatches
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.sync.PlaylistSourceSnapshot
import app.n_zik.android.data.sync.playlistSourceLock
import app.n_zik.android.data.sync.playlistYouTubeAccount
import app.n_zik.android.data.sync.readPlaylistSourceState
import app.n_zik.android.data.sync.snapshot
import app.n_zik.android.data.sync.verifiedPlaylistMirrorAccountKey
import app.n_zik.android.data.sync.writePlaylistSourceState
import app.n_zik.android.data.sync.youtubePlaylistMirrorLock
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.library.playlists.components.loadCompletePodcastEpisodes
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.models.SongPlaylistMap
import app.n_zik.android.playback.services.isLocal
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.playlist.PlaylistContinuationPage
import app.n_zik.innertube.requests.playlist.PlaylistPage
import app.n_zik.innertube.session.YouTubeSession
import app.n_zik.innertube.utils.collectPlaylistSongs
import app.n_zik.innertube.utils.completed
import app.n_zik.innertube.utils.hasCompleteMembership

/** Fetches the complete source before permitting any local membership changes. */
internal suspend fun loadPlaylistSource(browseId: String): List<MediaItem>? = readPlaylistSource(browseId)?.items

private data class PlaylistSourceRead(val items: List<MediaItem>, val explicitlyEmpty: Boolean = false)

private suspend fun readPlaylistSource(browseId: String): PlaylistSourceRead? {
    if (isPodcastBrowseId(browseId)) {
        return PlaylistSourceRead(loadCompletePodcastEpisodes(browseId).map { it.asPodcastMediaItem(browseId) })
    }
    val page = YtMusic.getPlaylist(playlistId = browseId.removePrefix(MODIFIED_PREFIX)).getOrElse {
        if (it is CancellationException) throw it
        return null
    }
    return collectPlaylistSourcePages(page) { token ->
        YtMusic.getPlaylistContinuation(token, browseRequest = page.browseRequest).getOrElse {
            if (it is CancellationException) throw it
            null
        }
    }?.let { songs -> PlaylistSourceRead(songs.map(Innertube.SongItem::asMediaItem), page.explicitlyEmpty) }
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

internal suspend fun changeStoredPlaylistBrowseId(
    playlistId: Long,
    newId: String?,
    expectedOwner: ProfileStorageIdentity? = null,
    expectedPlaylist: Playlist? = null,
    onChanged: (Playlist) -> Unit = {},
): Boolean = withContext(NzikDispatchers.DATA) {
    val context = appContext()
    val owner = expectedOwner ?: ProfileWorkOwner.capture(context) ?: return@withContext false
    playlistSourceLock(owner, playlistId).withLock {
        Database.awaitWriteBatch {
            var changed: Playlist? = null
            transaction {
                if (!ProfileWorkOwner.isBound(context, owner)) return@transaction
                val previous = playlistTable.findById(playlistId).first() ?: return@transaction
                if (expectedPlaylist != null &&
                    (previous.id != expectedPlaylist.id || previous.browseId != expectedPlaylist.browseId)
                ) return@transaction
                if (playlistTable.updateBrowseId(playlistId, newId) == 0) return@transaction
                if (previous.browseId != newId) {
                    songPlaylistMapTable.clearSourceOccurrences(playlistId)
                    val state = playlistSourceStateTable.find(playlistId)
                        ?: PlaylistSourceState(playlistId, previous.browseId, provenance = null)
                    playlistSourceStateTable.upsert(state.copy(sourceBrowseId = newId, provenance = null))
                }
                changed = previous
            }
            changed?.let(onChanged)
            changed != null
        }
    }
}

internal suspend fun refreshPlaylistSource(
    playlist: Playlist,
    refreshAllowed: () -> Boolean = { true },
    load: (suspend (String) -> List<MediaItem>?)? = null,
): Boolean = withContext(NzikDispatchers.DATA) {
    val browseId = playlist.browseId ?: return@withContext false
    if (!refreshAllowed() || !canRefreshPlaylist(playlist)) return@withContext false
    val context = appContext()
    val owner = ProfileWorkOwner.capture(context) ?: return@withContext false
    val generation = Innertube.browseSessionGeneration.value
    val account = playlistYouTubeAccount()
    playlistSourceLock(owner, playlist.id).withLock {
        if (account != playlistYouTubeAccount() || !refreshAllowed() || !ProfileWorkOwner.isBound(context, owner)) return@withLock false
        val state = Database.playlistSourceStateTable.find(playlist.id)
        if (state?.mirrorAccountKey != null && state.mirrorPlaylistId == browseId.removePrefix("VL") &&
            state.mirrorAccountKey != verifiedPlaylistMirrorAccountKey(account)
        ) return@withLock false
        publishPlaylistSource(context, owner, playlist, browseId, requestAllowed = {
            generation == Innertube.browseSessionGeneration.value && refreshAllowed() &&
                ProfileWorkOwner.isBound(context, owner) && account == playlistYouTubeAccount()
        }, load)
    }
}

private suspend fun publishPlaylistSource(
    context: Context,
    owner: ProfileStorageIdentity,
    playlist: Playlist,
    browseId: String,
    requestAllowed: () -> Boolean,
    load: (suspend (String) -> List<MediaItem>?)?,
): Boolean {
    val caller = currentCoroutineContext()
    val loaded = if (load == null) readPlaylistSource(browseId) else load(browseId)?.let { PlaylistSourceRead(it) }
    caller.ensureActive()
    if (loaded == null) return false
    val source = loaded.items
    if (source.isEmpty() && !loaded.explicitlyEmpty) return false
    return publishCompletePlaylistSource(context, owner, playlist, source, requestAllowed = {
        caller.isActive && requestAllowed()
    }) == PlaylistMirrorSyncResult.Refreshed
}

/** Resolves the push target from verified ownership, or from pre-existing explicit bookmarks. */
internal suspend fun Playlist.storedYouTubePlaylistPushId(session: YouTubeSession): String? {
    val state = Database.playlistSourceStateTable.find(id) ?: return youtubePlaylistPushId()
    val accountKey = state.mirrorAccountKey ?: return youtubePlaylistPushId()
    val remoteId = state.mirrorPlaylistId ?: return null
    return remoteId.takeIf {
        browseId?.removePrefix("VL") == it && accountKey == verifiedPlaylistMirrorAccountKey(session)
    }
}

private data class PlaylistMirrorIdentity(val accountKey: String, val remoteId: String)

internal enum class PlaylistMirrorSyncResult { Refreshed, Skipped, Failed }

internal suspend fun refreshYouTubePlaylistMirror(
    context: Context,
    owner: ProfileStorageIdentity,
    browseId: String,
    mirrorAccountKey: String?,
    requested: Playlist? = null,
    load: suspend (String) -> PlaylistPage = { YtMusic.getPlaylist(it, forceAccount = true).completed().getOrThrow() },
    accountStillCurrent: () -> Boolean = { true },
    update: (Playlist, PlaylistPage) -> Playlist,
): Boolean = syncYouTubePlaylistMirror(
    context, owner, browseId, mirrorAccountKey, requested, load, accountStillCurrent, update = update,
) != PlaylistMirrorSyncResult.Failed

internal suspend fun syncYouTubePlaylistMirror(
    context: Context,
    owner: ProfileStorageIdentity,
    browseId: String,
    mirrorAccountKey: String?,
    requested: Playlist? = null,
    load: suspend (String) -> PlaylistPage = { YtMusic.getPlaylist(it, forceAccount = true).completed().getOrThrow() },
    accountStillCurrent: () -> Boolean = { true },
    automatic: Boolean = false,
    update: (Playlist, PlaylistPage) -> Playlist,
): PlaylistMirrorSyncResult = youtubePlaylistMirrorLock.withLock {
    if (!ProfileWorkOwner.isBound(context, owner) || !accountStillCurrent()) return@withLock PlaylistMirrorSyncResult.Failed
    val refresh = PlaylistMirrorRefresh(context, owner, browseId, accountStillCurrent, automatic, update)
    refresh.resolveAndPublish(requested, mirrorAccountKey, load)
}

private suspend fun Playlist.acceptsMirror(mirror: PlaylistMirrorIdentity?, remoteId: String): Boolean {
    val state = Database.playlistSourceStateTable.find(id)
    return state?.mirrorAccountKey == null ||
        (state.mirrorAccountKey == mirror?.accountKey && state.mirrorPlaylistId == remoteId)
}

private class PlaylistMirrorRefresh(
    private val context: Context,
    private val owner: ProfileStorageIdentity,
    private val browseId: String,
    private val accountStillCurrent: () -> Boolean,
    private val automatic: Boolean,
    private val update: (Playlist, PlaylistPage) -> Playlist,
) {
    private val generation = Innertube.browseSessionGeneration.value
    private val account = playlistYouTubeAccount()

    private fun ownsSession() = generation == Innertube.browseSessionGeneration.value && ProfileWorkOwner.isBound(context, owner) &&
        playlistYouTubeAccount() == account && accountStillCurrent()

    suspend fun resolveAndPublish(
        requested: Playlist?,
        mirrorAccountKey: String?,
        load: suspend (String) -> PlaylistPage,
    ): PlaylistMirrorSyncResult {
        val remoteId = browseId.removePrefix("VL")
        val mirror = mirrorAccountKey?.let { PlaylistMirrorIdentity(it, remoteId) }
        val existing = if (requested != null) {
            if (!requested.acceptsMirror(mirror, remoteId)) return PlaylistMirrorSyncResult.Failed
            requested
        } else {
            if (mirror == null) return PlaylistMirrorSyncResult.Failed
            Database.playlistSourceStateTable.findMirror(mirror.accountKey, remoteId)
        }
        // Keep the original mirror reserved while the user links its local row to another source.
        if (existing != null && existing.browseId?.removePrefix("VL") != remoteId) {
            return if (requested == null) PlaylistMirrorSyncResult.Skipped else PlaylistMirrorSyncResult.Failed
        }
        val caller = currentCoroutineContext()
        suspend fun fetchAndPublish() = publish(existing, mirror.takeIf { requested == null }, caller, load)

        return if (existing == null) fetchAndPublish()
        else playlistSourceLock(owner, existing.id).withLock { fetchAndPublish() }
    }

    private suspend fun publish(
        existing: Playlist?,
        mirror: PlaylistMirrorIdentity?,
        caller: CoroutineContext,
        load: suspend (String) -> PlaylistPage,
    ): PlaylistMirrorSyncResult {
        if (!ownsSession()) return PlaylistMirrorSyncResult.Failed
        if (automatic && existing != null && Database.playlistTable.findById(existing.id).first()?.isAutoSync == false) {
            return PlaylistMirrorSyncResult.Skipped
        }
        val page = load(browseId)
        caller.ensureActive()
        val items = page.completeMirrorItems() ?: return PlaylistMirrorSyncResult.Failed
        return publishCompletePlaylistSource(context, owner, existing, items, {
            caller.isActive && ownsSession()
        }, mirror = mirror, automatic = automatic) { latest ->
            val base = latest ?: Playlist(name = "", browseId = browseId, isYoutubePlaylist = true, isEditable = false)
            update(base, page)
        }
    }
}

private fun PlaylistPage.completeMirrorItems(): List<MediaItem>? {
    if (!hasCompleteMembership()) return null
    val items = songs.map(Innertube.SongItem::asMediaItem)
    if (items.isEmpty() && !explicitlyEmpty) return null
    return items
}

private data class PreparedPlaylistSource(
    val sourceById: Map<String, MediaItem>,
    val occurrences: Map<String, List<String?>>,
)

private fun preparePlaylistSource(source: List<MediaItem>): PreparedPlaylistSource? {
    val grouped = source.groupBy { item ->
        val id = item.normalizedSongId
        if (id.isBlank() || item.isLocal) return null
        id
    }
    val occurrences = grouped.mapValues { (_, items) -> items.map(MediaItem::playlistOccurrenceId) }
    // Preserve first-seen order and prefer the canonical item's metadata when aliases coexist.
    val sourceById = grouped.mapValues { (id, items) -> items.firstOrNull { it.mediaId == id } ?: items.first() }
    return PreparedPlaylistSource(sourceById, occurrences)
}

private suspend fun publishCompletePlaylistSource(
    context: Context,
    owner: ProfileStorageIdentity,
    expected: Playlist?,
    source: List<MediaItem>,
    requestAllowed: () -> Boolean,
    mirror: PlaylistMirrorIdentity? = null,
    automatic: Boolean = false,
    update: ((Playlist?) -> Playlist)? = null,
): PlaylistMirrorSyncResult = withContext(NonCancellable) {
    val (sourceById, occurrences) = preparePlaylistSource(source) ?: return@withContext PlaylistMirrorSyncResult.Failed
    Database.awaitWriteBatch {
        var result = PlaylistMirrorSyncResult.Failed
        transaction {
            if (!requestAllowed()) return@transaction
            val stored = expected?.let { refreshablePlaylist(it) ?: return@transaction }
            if (mirror != null && playlistSourceStateTable.findMirror(mirror.accountKey, mirror.remoteId)?.id != stored?.id) {
                return@transaction
            }
            if (automatic && stored?.isAutoSync == false) {
                result = PlaylistMirrorSyncResult.Skipped
                return@transaction
            }
            val latest = storeRefreshedPlaylist(stored, update)
            val state = if (stored == null) latest.initialSourceState(mirror)
                else readPlaylistSourceState(context, owner, latest)
            val snapshot = state.snapshot()
            val preserveEdits = latest.isEditable || stored?.isEditable == true || snapshot.hasMembershipHistory()
            mergePlaylistSource(latest, sourceById, occurrences, snapshot, preserveEdits)
            if (preserveEdits) writePlaylistSourceState(state, snapshot.observed(occurrences))
            else playlistSourceStateTable.upsert(state)
            result = PlaylistMirrorSyncResult.Refreshed
        }
        result
    }
}

private suspend fun Database.refreshablePlaylist(expected: Playlist): Playlist? =
    playlistTable.findById(expected.id).first()?.takeIf { found ->
        found.browseId == expected.browseId && found.isEditable == expected.isEditable && canRefreshPlaylist(found)
    }

private suspend fun Database.storeRefreshedPlaylist(
    stored: Playlist?,
    update: ((Playlist?) -> Playlist)?,
): Playlist {
    val target = if (update == null) checkNotNull(stored) else update(stored)
    if (stored == null) return target.copy(id = playlistTable.insert(target))
    if (target != stored) playlistTable.update(target)
    return target
}

private fun Playlist.initialSourceState(mirror: PlaylistMirrorIdentity?) =
    PlaylistSourceState(
        playlistId = id,
        sourceBrowseId = browseId,
        provenance = null,
        mirrorAccountKey = mirror?.accountKey,
        mirrorPlaylistId = mirror?.remoteId,
    )

private suspend fun Database.mergePlaylistSource(
    playlist: Playlist,
    sourceById: Map<String, MediaItem>,
    occurrences: Map<String, List<String?>>,
    snapshot: PlaylistSourceSnapshot,
    preserveEdits: Boolean,
) {
    val previousSourceIds = snapshot.songIds
    val locallyAdded = snapshot.localAdditions
    val locallyRemoved = snapshot.localRemovals
    val pendingAdds = snapshot.confirmedAdditions
    val pendingRemovals = snapshot.confirmedRemovals
    val previousById = songPlaylistMapTable.mappingsByPosition(playlist.id).associateBy { it.songId }
    val staleRemovals = pendingRemovals.filter { (id, removed) ->
        occurrences[id].orEmpty().any { it == removed || it == null }
    }.keys
    val removedIds = if (preserveEdits) previousSourceIds - sourceById.keys - locallyAdded - pendingAdds.keys
        else previousById.keys - sourceById.keys
    val orderedIds = if (preserveEdits || isReadOnlyPlaylistSource(playlist)) {
        val previousSource = previousSourceIds - (pendingRemovals.keys - staleRemovals)
        val knownIds = previousById.keys + previousSource + locallyRemoved + staleRemovals
        previousById.keys.filterNot(removedIds::contains) + sourceById.keys.filterNot(knownIds::contains)
    } else sourceById.keys.toList()

    val storedSongs = sourceById.keys.readInBatches(songTable::findByIdsDirect).associateBy(Song::id)
    refreshSourceMetadata(sourceById, storedSongs)
    for (ids in removedIds.intersect(previousById.keys).chunked(500)) {
        songPlaylistMapTable.removeMemberships(playlist.id, ids)
    }
    val mappingUpdates = mutableListOf<SongPlaylistMap>()
    orderedIds.forEachIndexed { index, songId ->
        val previous = previousById[songId]
        val currentOccurrences = occurrences[songId]
        val occurrence = pendingAdds[songId] ?: currentOccurrences?.let {
            resolvePlaylistOccurrence(previous?.setVideoId, it)
        }
        if (previous == null) {
            if (songId !in storedSongs) songTable.insertIgnore(sourceById.getValue(songId).asSong)
            songPlaylistMapTable.mapAtPosition(songId, playlist.id, index, occurrence)
        } else {
            val updated = previous.copy(position = index, setVideoId = occurrence ?: previous.setVideoId)
            if (updated != previous) mappingUpdates.add(updated)
        }
    }
    if (mappingUpdates.isNotEmpty()) songPlaylistMapTable.updateReplace(mappingUpdates)
}

private suspend fun Database.refreshSourceMetadata(
    sourceById: Map<String, MediaItem>,
    storedSongs: Map<String, Song>,
) {
    for ((songId, item) in sourceById) {
        val existing = storedSongs[songId] ?: continue
        val fetched = item.asSong
        val podcast = fetched.podcastBrowseId
        if (existing.podcastBrowseId == null && podcast != null) {
            songTable.setPodcastSourceIfMissing(songId, podcast)
        }
        val sourceTitle = item.mediaMetadata.title?.toString()
        if (!sourceTitle.isNullOrBlank() && sourceTitle != "null" &&
            !existing.title.startsWith(MODIFIED_PREFIX, ignoreCase = true) && existing.title != fetched.title
        ) {
            songTable.updateTitle(songId, fetched.title)
        }
    }
}

internal fun MediaItem.playlistOccurrenceId(): String? =
    mediaMetadata.extras?.getString("setVideoId")?.takeIf(String::isNotBlank)

internal fun resolvePlaylistOccurrence(stored: String?, occurrences: List<String?>): String? =
    stored?.takeIf(occurrences::contains) ?: occurrences.distinct().singleOrNull()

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
