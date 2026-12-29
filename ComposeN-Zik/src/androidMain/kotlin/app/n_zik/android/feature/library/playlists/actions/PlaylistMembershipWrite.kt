package app.n_zik.android.feature.library.playlists.actions

import android.content.Context
import androidx.media3.common.MediaItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.app.runtime.appTextResources
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.PlaylistAddResult
import app.n_zik.android.data.database.mappings.PlaylistLinkKind
import app.n_zik.android.data.database.mappings.addTracksToStoredPlaylist
import app.n_zik.android.data.database.mappings.canAddTracksToPlaylist
import app.n_zik.android.data.database.mappings.canEditPlaylistMembership
import app.n_zik.android.data.database.mappings.canRefreshPlaylist
import app.n_zik.android.data.database.mappings.playlistLinkKind
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.syncPushPlaylistKey
import app.n_zik.android.data.sync.PlaylistEditThrottle
import app.n_zik.android.data.sync.canPushToYTM
import app.n_zik.android.data.sync.canPushYouTubePlaylistSongs
import app.n_zik.android.data.sync.isYouTubeSyncEnabled
import app.n_zik.android.data.sync.playlistSourceLock
import app.n_zik.android.data.sync.playlistYouTubeAccount
import app.n_zik.android.data.sync.readPlaylistSourceState
import app.n_zik.android.data.sync.snapshot
import app.n_zik.android.data.sync.writePlaylistSourceState
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.utils.completed

private const val MAX_YOUTUBE_PLAYLIST_SONGS = 5_000
private const val PROGRESS_INTERVAL = 50

internal fun fitsYouTubePlaylist(remoteSize: Int, pending: List<Song>, remoteIds: Set<String>): Boolean =
    pending.count { it.id !in remoteIds } <= MAX_YOUTUBE_PLAYLIST_SONGS - remoteSize

internal fun shouldPushPlaylistChanges(syncEnabled: Boolean, canPush: Boolean, pushPlaylists: Boolean): Boolean =
    syncEnabled && canPush && pushPlaylists

internal fun playlistPushAllowed(context: Context) =
    context.preferences.getBoolean(syncPushPlaylistKey, false) && isYouTubeSyncEnabled() && canPushToYTM()

internal fun Playlist.youtubePlaylistPushId(): String? = browseId?.takeIf {
    isYoutubePlaylist && !it.startsWith(MODIFIED_PREFIX) &&
        playlistLinkKind(it) == PlaylistLinkKind.YouTubePlaylist
}?.removePrefix("VL")

/** Returns null after reporting a partial or failed remote edit. */
internal suspend fun addPlaylistItemsFromMenu(
    confirmedPlaylist: Playlist,
    mediaItems: List<MediaItem>,
    localDestinationsOnly: Boolean = false,
    owner: ProfileStorageIdentity? = ProfileWorkOwner.capture(appContext()),
    requestAllowed: () -> Boolean = { true },
): PlaylistAddResult? {
    val mediaBySong = mediaItems.associateBy { it.asSong.id }
    return addSongsToPlaylist(
        confirmedPlaylist,
        mediaItems.map(MediaItem::asSong),
        owner,
        recordAddition = true,
        localDestinationsOnly = localDestinationsOnly || mediaItems.any(MediaItem::isLocal),
        requestAllowed = requestAllowed,
    ) { songs ->
        songs.forEach { insertIgnore(mediaBySong.getValue(it.id)) }
    }
}

internal fun Playlist.hasSameMembershipSource(other: Playlist): Boolean =
    browseId == other.browseId && isYoutubePlaylist == other.isYoutubePlaylist

internal fun Map<String, String>.matchesRemovedOccurrence(key: String, occurrence: String?): Boolean =
    occurrence != null && get(key) == occurrence

internal suspend fun addSongsToPlaylist(
    confirmedPlaylist: Playlist,
    songs: List<Song>,
    owner: ProfileStorageIdentity? = ProfileWorkOwner.capture(appContext()),
    localDestinationsOnly: Boolean = songs.any(Song::isLocal),
    mergeExistingMetadata: Boolean = false,
    recordAddition: Boolean = false,
    requestAllowed: () -> Boolean = { true },
    beforeStore: suspend Database.(List<Song>) -> Unit = {},
): PlaylistAddResult? {
    if (songs.isEmpty()) return PlaylistAddResult.Empty
    if (owner == null) return PlaylistAddResult.Unavailable
    val write = PlaylistMembershipWrite(
        appContext(), owner, confirmedPlaylist, localDestinationsOnly, recordAddition, requestAllowed, beforeStore,
    )
    return playlistSourceLock(owner, confirmedPlaylist.id).withLock {
        write.add(songs, mergeExistingMetadata)
    }
}

private class PlaylistMembershipWrite(
    private val context: Context,
    private val owner: ProfileStorageIdentity,
    private val confirmedPlaylist: Playlist,
    private val localDestinationsOnly: Boolean,
    private val recordAddition: Boolean,
    private val requestAllowed: () -> Boolean,
    private val beforeStore: suspend Database.(List<Song>) -> Unit,
) {
    private val playlistId = confirmedPlaylist.id
    private val session = playlistYouTubeAccount()

    private fun ownsRequest() = ProfileWorkOwner.isBound(context, owner) && requestAllowed()

    private fun ownsSession() = ownsRequest() && playlistYouTubeAccount() == session

    private suspend fun writablePlaylist(expected: Playlist): Playlist? {
        val latest = Database.playlistTable.findById(playlistId).first() ?: return null
        return latest.takeIf {
            it.hasSameMembershipSource(expected) && canAddTracksToPlaylist(it, localDestinationsOnly)
        }
    }

    suspend fun add(songs: List<Song>, mergeExistingMetadata: Boolean): PlaylistAddResult? {
        if (!ownsRequest()) return PlaylistAddResult.Unavailable
        val playlist = writablePlaylist(confirmedPlaylist) ?: return PlaylistAddResult.Unavailable
        val existingIds = Database.songPlaylistMapTable.songIdsInPlaylist(playlistId).toHashSet()
        val unique = songs.distinctBy(Song::id)
        val (pending, existing) = unique.partition { it.id !in existingIds }
        if (pending.isEmpty() && !mergeExistingMetadata) return PlaylistAddResult.AlreadyPresent
        val remoteId = if (pending.isNotEmpty() && playlistPushAllowed(context)) {
            playlist.storedYouTubePlaylistPushId(session)
        } else null
        if (remoteId == null) {
            val metadata = if (mergeExistingMetadata) unique else pending
            return withContext(NonCancellable) { store(playlist, pending, remote = false, metadata = metadata) }
        }
        val matches = remoteMatches(playlist, remoteId, pending) ?: return null
        if (mergeExistingMetadata && existing.isNotEmpty()) {
            val stored = withContext(NonCancellable) { store(playlist, emptyList(), remote = true, metadata = existing) }
            if (stored == PlaylistAddResult.Unavailable) return stored
        }
        return publishSongs(playlist, remoteId, pending, matches)
    }

    private suspend fun store(
        playlist: Playlist,
        songsToAdd: List<Song>,
        remote: Boolean,
        occurrence: String? = null,
        metadata: List<Song> = songsToAdd,
    ): PlaylistAddResult = Database.awaitWriteBatch {
        var result = PlaylistAddResult.Unavailable
        val ids = songsToAdd.map(Song::id).toSet()
        transaction {
            if (!ownsRequest() || (remote && !ownsSession())) return@transaction
            val latest = writablePlaylist(playlist) ?: return@transaction
            beforeStore(metadata)
            result = if (songsToAdd.isEmpty()) PlaylistAddResult.AlreadyPresent
                else addTracksToStoredPlaylist(playlistId, songsToAdd, localDestinationsOnly, recordAddition)
            if (result != PlaylistAddResult.Added) return@transaction
            if (occurrence != null) recordOccurrence(songsToAdd.single(), occurrence)
            if (canRefreshPlaylist(latest)) {
                val state = readPlaylistSourceState(context, owner, latest)
                writePlaylistSourceState(state, state.snapshot().withAdditions(ids, remote, occurrence))
            }
        }
        result
    }

    private suspend fun Database.recordOccurrence(song: Song, occurrence: String) {
        val map = songPlaylistMapTable.findById(song.id, playlistId).first() ?: return
        songPlaylistMapTable.updateReplace(listOf(map.copy(setVideoId = occurrence)))
    }

    private suspend fun remoteMatches(
        playlist: Playlist,
        remoteId: String,
        pending: List<Song>,
    ): Map<String, List<Innertube.SongItem>>? {
        if (!ownsSession() || !isNetworkConnected(context) || !canPushYouTubePlaylistSongs(pending.map(Song::id))) {
            Toaster.e(R.string.sync_youtube_playlist_add_failed)
            return null
        }
        val fetched = YtMusic.getPlaylist(remoteId, forceAccount = true).completed().getOrElse { error ->
            if (error is CancellationException) throw error
            Timber.tag("Utils").w("Could not check remote playlist before adding tracks (%s)", error.javaClass.simpleName)
            Toaster.e(R.string.sync_youtube_playlist_add_failed)
            return null
        }
        if (fetched.isEditable != true || fetched.songs.any { it.key.isBlank() }) {
            Toaster.e(R.string.sync_youtube_playlist_add_failed)
            return null
        }
        val removed = Database.readPlaylistSourceState(context, owner, playlist).snapshot().confirmedRemovals
        val remoteSongs = fetched.songs.filterNot { removed.matchesRemovedOccurrence(it.key, it.setVideoId) }
            .groupBy { it.key }
        if (!fitsYouTubePlaylist(fetched.songs.size, pending, remoteSongs.keys)) {
            Toaster.e(R.string.playlist_youtube_song_limit_message)
            return null
        }
        return remoteSongs
    }

    private suspend fun canContinue(playlist: Playlist): Boolean {
        val current = Database.playlistTable.findById(playlistId).first() ?: return false
        return ownsSession() && playlistPushAllowed(context) && isNetworkConnected(context) &&
            current.hasSameMembershipSource(playlist) && canEditPlaylistMembership(current)
    }

    private suspend fun publishSongs(
        playlist: Playlist,
        remoteId: String,
        pending: List<Song>,
        remoteSongs: Map<String, List<Innertube.SongItem>>,
    ): PlaylistAddResult? {
        var confirmedCount = 0
        val resources = appTextResources()
        if (pending.size > PROGRESS_INTERVAL) {
            Toaster.i(resources.getQuantityString(R.plurals.sync_youtube_playlist_songs_adding, pending.size, pending.size))
        }
        for ((index, song) in pending.withIndex()) {
            PlaylistEditThrottle.throttle(remoteId)
            if (!canContinue(playlist)) break
            val matches = remoteSongs[song.id]
            val result = if (matches == null) YtMusic.addPlaylistOccurrence(remoteId, song.id)
                else Result.success(resolvePlaylistOccurrence(null, matches.map { it.setVideoId }))
            val error = result.exceptionOrNull()
            if (error is CancellationException) throw error
            if (error == null) {
                if (!storeConfirmation(playlist, song, result.getOrNull())) break
                confirmedCount++
            } else {
                Timber.tag("Utils").w("Failed to add a track to the YouTube playlist (%s)", error.javaClass.simpleName)
            }
            if ((index + 1) % PROGRESS_INTERVAL == 0 && index < pending.lastIndex) {
                Toaster.i(R.string.sync_youtube_songs_remaining, formatArgs = arrayOf((pending.size - index - 1).toString()))
            }
        }
        if (confirmedCount == pending.size) return PlaylistAddResult.Added
        if (confirmedCount > 0) {
            Toaster.n(resources.getQuantityString(R.plurals.sync_youtube_playlist_songs_added, confirmedCount, confirmedCount))
        }
        Toaster.e(R.string.sync_youtube_playlist_add_failed)
        return null
    }

    private suspend fun storeConfirmation(playlist: Playlist, song: Song, occurrence: String?): Boolean = try {
        withContext(NonCancellable) {
            store(playlist, listOf(song), remote = true, occurrence = occurrence)
        } != PlaylistAddResult.Unavailable
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Timber.tag("Utils").w("Could not store a confirmed YouTube playlist addition (%s)", failure.javaClass.simpleName)
        false
    }
}
