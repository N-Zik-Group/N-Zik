package app.n_zik.android.feature.library.playlists.components

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.canEditPlaylistMembership
import app.n_zik.android.data.database.mappings.canRefreshPlaylist
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.feature.player.options.QueueSwipeAction
import app.n_zik.android.models.Playlist
import app.n_zik.android.data.sync.PlaylistEditThrottle
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.feature.library.playlists.actions.playlistPushAllowed
import app.n_zik.android.feature.library.playlists.actions.playlistSourceLock
import app.n_zik.android.feature.library.playlists.actions.playlistYouTubeAccount
import app.n_zik.android.feature.library.playlists.actions.readPlaylistSourceState
import app.n_zik.android.feature.library.playlists.actions.resolvePlaylistOccurrence
import app.n_zik.android.feature.library.playlists.actions.snapshot
import app.n_zik.android.feature.library.playlists.actions.storedYouTubePlaylistPushId
import app.n_zik.android.feature.library.playlists.actions.writePlaylistSourceState
import app.n_zik.innertube.YtMusic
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
        fun matches(current: Playlist) = current.browseId == expected.browseId &&
            current.isYoutubePlaylist == expected.isYoutubePlaylist && canEditPlaylistMembership(current)
        if (!matches(playlist)) return@withLock unavailable()
        val requestedIds = ids.toHashSet()
        val mappings = Database.songPlaylistMapTable.mappingsByPosition(playlist.id)
            .filter { it.songId in requestedIds }
        if (mappings.isEmpty()) return@withLock PlaylistRemovalResult(0, 0)
        val remoteId = if (playlistPushAllowed(context)) playlist.storedYouTubePlaylistPushId(session) else null
        fun ownsSession() = ProfileWorkOwner.isBound(context, owner) && playlistYouTubeAccount() == session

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
                        if (committedIds.isNotEmpty() && canRefreshPlaylist(current)) {
                            val state = readPlaylistSourceState(context, owner, current)
                            writePlaylistSourceState(state, state.snapshot().withRemovals(committedIds, occurrence))
                        }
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

        if (remoteId == null) {
            val removed = store(mappings.map { it.songId }.toSet(), remote = false)
            return@withLock PlaylistRemovalResult(removed, mappings.size - removed)
        }
        if (!ownsSession() || !isNetworkConnected(context)) return@withLock unavailable()
        val page = YtMusic.getPlaylist(remoteId, forceAccount = true).completed().getOrElse { error ->
            if (error is CancellationException) throw error
            Timber.tag("PlaylistMembership").w(error, "Unable to look up playlist occurrences")
            return@withLock unavailable()
        }
        if (page.isEditable != true || page.songs.any { it.key.isBlank() }) return@withLock unavailable()
        val remoteSongs = page.songs.groupBy { it.key }
        val snapshot = Database.readPlaylistSourceState(context, owner, playlist).snapshot()
        val localAdditions = snapshot.localAdditions
        val confirmedAdditions = snapshot.confirmedAdditions
        var removed = 0
        for (mapping in mappings) {
            val occurrences = remoteSongs[mapping.songId].orEmpty().map { it.setVideoId }
            PlaylistEditThrottle.throttle(remoteId)
            val current = Database.playlistTable.findById(playlist.id).first() ?: break
            if (!ownsSession() || !matches(current) || !playlistPushAllowed(context) || !isNetworkConnected(context)) break
            val stored = mapping.setVideoId
            val awaitingObservation = mapping.songId in confirmedAdditions
            if (stored != null && !awaitingObservation && occurrences.isEmpty()) {
                removed += store(setOf(mapping.songId), remote = true, occurrence = stored)
                continue
            }
            if (stored == null && occurrences.isEmpty() && mapping.songId in localAdditions) {
                removed += store(setOf(mapping.songId), remote = true)
                continue
            }
            val occurrence = if (stored != null) stored.takeIf { awaitingObservation || it in occurrences }
                else resolvePlaylistOccurrence(null, occurrences)
            if (occurrence == null) continue
            val error = YtMusic.removePlaylistOccurrence(remoteId, mapping.songId, occurrence).exceptionOrNull()
            if (error is CancellationException) throw error
            if (error != null) {
                Timber.tag("PlaylistMembership").w(error, "YouTube did not confirm playlist removal")
                continue
            }
            removed += store(setOf(mapping.songId), remote = true, occurrence = occurrence)
        }
        PlaylistRemovalResult(removed, mappings.size - removed)
    }
}
