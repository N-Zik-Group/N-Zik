package app.n_zik.android.feature.library.playlists.actions

import java.security.MessageDigest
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.feature.library.playlists.components.loadCompletePodcastEpisodes
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.database.PlaylistSourceState
import app.n_zik.android.data.database.mappings.canRefreshPlaylist
import app.n_zik.android.data.database.mappings.isPodcastBrowseId
import app.n_zik.android.data.database.mappings.isReadOnlyPlaylistSource
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.SongPlaylistMap
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.asPodcastMediaItem
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.session.YouTubeSession
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.session.hasYouTubeAuthCookie
import app.n_zik.innertube.session.normalizeYouTubeDataSyncId
import app.n_zik.innertube.requests.playlist.PlaylistContinuationPage
import app.n_zik.innertube.requests.playlist.PlaylistPage
import app.n_zik.innertube.utils.collectPlaylistSongs
import app.n_zik.innertube.utils.completed
import app.n_zik.innertube.utils.hasCompleteMembership
import app.n_zik.android.utils.playlist.PlaylistSourceSnapshot
import app.n_zik.android.utils.playlist.readPlaylistSourceState
import app.n_zik.android.utils.playlist.snapshot
import app.n_zik.android.utils.playlist.writePlaylistSourceState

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

private val playlistSourceRefreshLocks = List(32) { Mutex() }

internal fun playlistSourceLock(owner: ProfileStorageIdentity, playlistId: Long): Mutex =
    playlistSourceRefreshLocks[(owner to playlistId).hashCode() and (playlistSourceRefreshLocks.size - 1)]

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
    if (source.any(MediaItem::isLocal)) return false
    if ((source.isEmpty() && !loaded.explicitlyEmpty) || source.any { it.mediaId.isBlank() }) return false
    return publishCompletePlaylistSource(context, owner, playlist, source, requestAllowed = {
        caller.isActive && requestAllowed()
    }) == PlaylistMirrorSyncResult.Refreshed
}

/** Serializes discovery of mirrors with confirmed remote playlist creation and publication. */
internal val youtubePlaylistMirrorLock = Mutex()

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

/** Derives a stable channel key without persisting account credentials in the library. */
internal suspend fun verifiedPlaylistMirrorAccountKey(session: YouTubeSession): String? {
    if (!hasYouTubeAuthCookie(session.cookie)) return null
    val routingId = normalizeYouTubeDataSyncId(session.dataSyncId) ?: try {
        Innertube.verifyYouTubeSession(session)?.dataSyncId ?: return null
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Timber.tag("PlaylistRefresh").w(error, "Could not verify the YouTube playlist account")
        return null
    }
    return MessageDigest.getInstance("SHA-256")
        .digest(routingId.toByteArray()).joinToString("") { "%02x".format(it) }
}

/** Records a verified mirror when publishing a playlist created on YouTube. */
internal suspend fun Database.bindCreatedYouTubePlaylistMirror(
    playlist: Playlist,
    accountKey: String,
    occurrences: Map<String, String?> = emptyMap(),
) {
    val browseId = checkNotNull(playlist.browseId)
    val remoteId = browseId.removePrefix("VL")
    val previous = playlistSourceStateTable.find(playlist.id)
    check(previous?.mirrorAccountKey == null ||
        (previous.mirrorAccountKey == accountKey && previous.mirrorPlaylistId == remoteId)) {
        "The playlist belongs to another YouTube account"
    }
    val state = PlaylistSourceState(
        playlistId = playlist.id,
        sourceBrowseId = browseId,
        provenance = previous?.takeIf { it.sourceBrowseId == browseId }?.provenance,
        mirrorAccountKey = accountKey,
        mirrorPlaylistId = remoteId,
    )
    val existing = playlistSourceStateTable.findMirror(accountKey, remoteId)
    check(existing == null || existing.id == playlist.id) { "YouTube playlist already has an account mirror" }
    if (occurrences.isEmpty()) playlistSourceStateTable.upsert(state)
    else writePlaylistSourceState(state, PlaylistSourceSnapshot().copy(confirmedAdditions = occurrences))
}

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
    val generation = Innertube.browseSessionGeneration.value
    val account = playlistYouTubeAccount()
    fun ownsSession() = generation == Innertube.browseSessionGeneration.value && ProfileWorkOwner.isBound(context, owner) &&
        playlistYouTubeAccount() == account && accountStillCurrent()
    val remoteId = browseId.removePrefix("VL")
    val mirror = mirrorAccountKey?.let { PlaylistMirrorIdentity(it, remoteId) }
    val existing = if (requested != null) {
        val state = Database.playlistSourceStateTable.find(requested.id)
        if (state?.mirrorAccountKey != null &&
            (state.mirrorAccountKey != mirror?.accountKey || state.mirrorPlaylistId != remoteId)
        ) return@withLock PlaylistMirrorSyncResult.Failed
        requested
    } else {
        if (mirror == null) return@withLock PlaylistMirrorSyncResult.Failed
        Database.playlistSourceStateTable.findMirror(mirror.accountKey, remoteId)
    }
    // Keep the original mirror reserved while the user links its local row to another source.
    if (existing != null && existing.browseId?.removePrefix("VL") != remoteId) {
        return@withLock if (requested == null) PlaylistMirrorSyncResult.Skipped else PlaylistMirrorSyncResult.Failed
    }
    val caller = currentCoroutineContext()

    suspend fun fetchAndPublish(): PlaylistMirrorSyncResult {
        if (!ownsSession()) return PlaylistMirrorSyncResult.Failed
        if (automatic && existing != null && Database.playlistTable.findById(existing.id).first()?.isAutoSync == false) {
            return PlaylistMirrorSyncResult.Skipped
        }
        val page = load(browseId)
        caller.ensureActive()
        if (!page.hasCompleteMembership()) return PlaylistMirrorSyncResult.Failed
        val items = page.songs.map(Innertube.SongItem::asMediaItem)
        if ((items.isEmpty() && !page.explicitlyEmpty) || items.any { it.mediaId.isBlank() || it.isLocal }) {
            return PlaylistMirrorSyncResult.Failed
        }
        return publishCompletePlaylistSource(context, owner, existing, items, {
            caller.isActive && ownsSession()
        }, mirror = mirror.takeIf { requested == null }, automatic = automatic) { latest ->
            val base = latest ?: Playlist(name = "", browseId = browseId, isYoutubePlaylist = true, isEditable = false)
            update(base, page)
        }
    }

    if (existing == null) fetchAndPublish()
    else playlistSourceLock(owner, existing.id).withLock { fetchAndPublish() }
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
    val sourceById = source.groupBy(MediaItem::mediaId)
    val occurrences = sourceById.mapValues { (_, items) -> items.map(MediaItem::playlistOccurrenceId) }
    Database.awaitWriteBatch {
        var result = PlaylistMirrorSyncResult.Failed
        transaction {
            if (!requestAllowed()) return@transaction
            val stored = expected?.let {
                playlistTable.findById(it.id).first()?.takeIf { found ->
                    found.browseId == it.browseId && found.isEditable == it.isEditable && canRefreshPlaylist(found)
                } ?: return@transaction
            }
            if (mirror != null && playlistSourceStateTable.findMirror(mirror.accountKey, mirror.remoteId)?.id != stored?.id) {
                return@transaction
            }
            if (automatic && stored?.isAutoSync == false) {
                result = PlaylistMirrorSyncResult.Skipped
                return@transaction
            }
            val target = if (update == null) checkNotNull(stored) else update(stored)
            val latest = if (stored == null) target.copy(id = playlistTable.insert(target)) else {
                if (target != stored) playlistTable.update(target)
                target
            }
            val state = if (stored == null) {
                PlaylistSourceState(
                    playlistId = latest.id,
                    sourceBrowseId = latest.browseId,
                    provenance = null,
                    mirrorAccountKey = mirror?.accountKey,
                    mirrorPlaylistId = mirror?.remoteId,
                )
            } else readPlaylistSourceState(context, owner, latest)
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

private suspend fun Database.mergePlaylistSource(
    playlist: Playlist,
    sourceById: Map<String, List<MediaItem>>,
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

    sourceById.values.forEach { representations ->
        val mediaItem = representations.first()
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
        if (songId in previousById) songPlaylistMapTable.deleteBySongId(songId, playlist.id)
    }
    val mappingUpdates = mutableListOf<SongPlaylistMap>()
    orderedIds.forEachIndexed { index, songId ->
        val previous = previousById[songId]
        val representations = sourceById[songId]
        val currentOccurrences = occurrences[songId]
        val occurrence = pendingAdds[songId] ?: currentOccurrences?.let {
            resolvePlaylistOccurrence(previous?.setVideoId, it)
        }
        if (previous == null) {
            songTable.insertIgnore(checkNotNull(representations).first().asSong)
            songPlaylistMapTable.mapAtPosition(songId, playlist.id, index, occurrence)
        } else {
            val updated = previous.copy(position = index, setVideoId = occurrence ?: previous.setVideoId)
            if (updated != previous) mappingUpdates.add(updated)
        }
    }
    if (mappingUpdates.isNotEmpty()) songPlaylistMapTable.updateReplace(mappingUpdates)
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
