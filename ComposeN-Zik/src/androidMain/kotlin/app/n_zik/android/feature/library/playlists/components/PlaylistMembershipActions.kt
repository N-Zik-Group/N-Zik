package app.n_zik.android.feature.library.playlists.components

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.canEditPlaylistMembership
import app.n_zik.android.data.database.mappings.canRefreshPlaylist
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.sync.PlaylistEditThrottle
import app.n_zik.android.data.sync.PlaylistSourceSnapshot
import app.n_zik.android.data.sync.playlistSourceLock
import app.n_zik.android.data.sync.playlistYouTubeAccount
import app.n_zik.android.data.sync.readPlaylistSourceState
import app.n_zik.android.data.sync.snapshot
import app.n_zik.android.data.sync.writePlaylistSourceState
import app.n_zik.android.feature.library.playlists.actions.playlistPushAllowed
import app.n_zik.android.feature.library.playlists.actions.resolvePlaylistOccurrence
import app.n_zik.android.feature.library.playlists.actions.storedYouTubePlaylistPushId
import app.n_zik.android.feature.player.options.QueueSwipeAction
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.SongPlaylistMap
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.session.YouTubeSession
import app.n_zik.innertube.utils.completed

/** Deleting the saved source is distinct from removing its selected songs. */
fun canOfferPlaylistDeleteAction(playlist: Playlist?, selectionActive: Boolean, hasStoredSelection: Boolean): Boolean =
    playlist != null && (!selectionActive || (hasStoredSelection && canEditPlaylistMembership(playlist)))

/** Returns whether the current playlist view allows membership edits. */
internal fun canEditPlaylistMembershipInView(playlist: Playlist?, forceOnDevice: Boolean): Boolean =
    !forceOnDevice && playlist?.let(::canEditPlaylistMembership) == true

/** Removes the destructive swipe itself, including its icon and animation trigger. */
internal fun playlistMembershipSwipeAction(membershipEditable: Boolean, requested: QueueSwipeAction): QueueSwipeAction =
    if (requested == QueueSwipeAction.RemoveFromQueue && !membershipEditable) QueueSwipeAction.NoAction else requested

internal data class PlaylistRemovalResult(val removed: Int, val failed: Int)

internal suspend fun removeStoredPlaylistSongs(
    expected: Playlist,
    songIds: List<String>,
    owner: ProfileStorageIdentity,
): PlaylistRemovalResult {
    val context = appContext()
    val ids = songIds.distinct()
    val session = playlistYouTubeAccount()
    return playlistSourceLock(owner, expected.id).withLock {
        fun unavailable() = PlaylistRemovalResult(0, ids.size)
        if (!ProfileWorkOwner.isBound(context, owner)) return@withLock unavailable()
        val playlist = Database.playlistTable.findById(expected.id).first() ?: return@withLock unavailable()
        val removal = PlaylistSongRemoval(context, owner, session, expected, playlist)
        if (!removal.matches(playlist)) return@withLock unavailable()
        val requestedIds = ids.toHashSet()
        val mappings = Database.songPlaylistMapTable.mappingsByPosition(playlist.id)
            .filter { it.songId in requestedIds }
        if (mappings.isEmpty()) return@withLock PlaylistRemovalResult(0, 0)
        val remoteId = if (playlistPushAllowed(context)) playlist.storedYouTubePlaylistPushId(session) else null
        if (remoteId == null) {
            val removed = removal.store(mappings.map { it.songId }.toSet(), remote = false)
            return@withLock PlaylistRemovalResult(removed, mappings.size - removed)
        }
        removal.removeRemote(remoteId, mappings) ?: unavailable()
    }
}

private class PlaylistSongRemoval(
    private val context: Context,
    private val owner: ProfileStorageIdentity,
    private val session: YouTubeSession,
    private val expected: Playlist,
    private val playlist: Playlist,
) {
    fun matches(current: Playlist) = current.browseId == expected.browseId &&
        current.isYoutubePlaylist == expected.isYoutubePlaylist && canEditPlaylistMembership(current)

    private fun ownsSession() = ProfileWorkOwner.isBound(context, owner) && playlistYouTubeAccount() == session

    suspend fun store(removedIds: Set<String>, remote: Boolean, occurrence: String? = null): Int = try {
        withContext(NonCancellable) {
            Database.awaitWriteBatch {
                val committedIds = mutableSetOf<String>()
                transaction {
                    val current = playlistTable.findById(playlist.id).first() ?: return@transaction
                    if (!ProfileWorkOwner.isBound(context, owner) || !matches(current) ||
                        (remote && !ownsSession())) return@transaction
                    removedIds.forEach {
                        if (songPlaylistMapTable.deleteBySongId(it, playlist.id) > 0) committedIds += it
                    }
                    recordRemovals(current, committedIds, occurrence)
                }
                committedIds.size
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Timber.tag("PlaylistMembership").w(error, "Could not save playlist removals")
        0
    }

    private suspend fun Database.recordRemovals(current: Playlist, committedIds: Set<String>, occurrence: String?) {
        if (committedIds.isNotEmpty() && canRefreshPlaylist(current)) {
            val state = readPlaylistSourceState(context, owner, current)
            writePlaylistSourceState(state, state.snapshot().withRemovals(committedIds, occurrence))
        }
    }

    suspend fun removeRemote(remoteId: String, mappings: List<SongPlaylistMap>): PlaylistRemovalResult? {
        val remoteSongs = loadOccurrences(remoteId) ?: return null
        val snapshot = Database.readPlaylistSourceState(context, owner, playlist).snapshot()
        var removed = 0
        for (mapping in mappings) {
            val occurrences = remoteSongs[mapping.songId].orEmpty().map { it.setVideoId }
            PlaylistEditThrottle.throttle(remoteId)
            if (!mayRemoveRemote()) break
            removed += removeOccurrence(remoteId, mapping, occurrences, snapshot)
        }
        return PlaylistRemovalResult(removed, mappings.size - removed)
    }

    private suspend fun loadOccurrences(remoteId: String): Map<String, List<Innertube.SongItem>>? {
        if (!ownsSession() || !isNetworkConnected(context)) return null
        val page = YtMusic.getPlaylist(remoteId, forceAccount = true).completed().getOrElse { error ->
            if (error is CancellationException) throw error
            Timber.tag("PlaylistMembership").w(error, "Unable to look up playlist occurrences")
            return null
        }
        if (page.isEditable != true || page.songs.any { it.key.isBlank() }) return null
        return page.songs.groupBy { it.key }
    }

    private suspend fun mayRemoveRemote(): Boolean {
        val current = Database.playlistTable.findById(playlist.id).first() ?: return false
        return ownsSession() && matches(current) && playlistPushAllowed(context) && isNetworkConnected(context)
    }

    private suspend fun removeOccurrence(
        remoteId: String,
        mapping: SongPlaylistMap,
        occurrences: List<String?>,
        snapshot: PlaylistSourceSnapshot,
    ): Int {
        val stored = mapping.setVideoId
        val awaitingObservation = mapping.songId in snapshot.confirmedAdditions
        if (stored != null && !awaitingObservation && occurrences.isEmpty()) {
            return store(setOf(mapping.songId), remote = true, occurrence = stored)
        }
        if (stored == null && occurrences.isEmpty() && mapping.songId in snapshot.localAdditions) {
            return store(setOf(mapping.songId), remote = true)
        }
        val occurrence = if (stored != null) stored.takeIf { awaitingObservation || it in occurrences }
            else resolvePlaylistOccurrence(null, occurrences)
        if (occurrence == null) return 0
        if (!confirmRemoval(remoteId, mapping.songId, occurrence)) return 0
        return store(setOf(mapping.songId), remote = true, occurrence = occurrence)
    }

    private suspend fun confirmRemoval(remoteId: String, songId: String, occurrence: String): Boolean {
        val error = YtMusic.removePlaylistOccurrence(remoteId, songId, occurrence).exceptionOrNull()
        if (error is CancellationException) throw error
        if (error == null) return true
        Timber.tag("PlaylistMembership").w(error, "YouTube did not confirm playlist removal")
        return false
    }
}
