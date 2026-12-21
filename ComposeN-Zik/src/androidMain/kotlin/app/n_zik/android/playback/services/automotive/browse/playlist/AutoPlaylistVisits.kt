package app.n_zik.android.playback.services.automotive.browse.playlist

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.feature.podcast.components.repairEditablePodcastOrigins
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.SavedPlaylistSongMetadata
import app.n_zik.android.data.database.mappings.podcastSourceBrowseId
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.profiles.storage.boundProcessStorageIdentity
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.feature.library.playlists.actions.PlaylistRefreshPreferences
import app.n_zik.android.feature.library.playlists.actions.refreshPlaylistSource

internal fun isAutoSavedPlaylistParent(parentId: String): Boolean =
    parentId == PlayerServiceModern.ROOT || parentId == PlayerServiceModern.PLAYLIST ||
        parentId.startsWith("PLAYLISTS_") || parentId.startsWith("ID_PLAYLISTS_") ||
        savedPlaylistDetailId(parentId) != null

internal fun savedPlaylistDetailId(parentId: String): Long? {
    val parts = parentId.split('/')
    if (parts.firstOrNull() != PlayerServiceModern.PLAYLIST ||
        !(parts.size == 2 || parts.size == 3 && AutoMediaIdContract.isPlaylistSection(parts[2]))
    ) return null
    return parts[1].toLongOrNull()
}

/** The phone's All views keep their library membership regardless of network access. */
internal fun showsUnavailableLibraryTracks(parentId: String): Boolean =
    parentId == AutoSessionConstants.ID_SONGS_ALL ||
        (savedPlaylistDetailId(parentId) != null && !AutoMediaIdContract.isDevicePlaylistSection(parentId.substringAfterLast('/')))

/** Membership changes are published by Room's playlist observer. */
internal fun Flow<List<SavedPlaylistSongMetadata>>.savedPlaylistMetadataChanges(): Flow<Unit> = flow {
    var previous = emptyMap<String, SavedPlaylistSongMetadata>()
    distinctUntilChanged().collect { current ->
        val hasMetadataChange = current.any { song -> previous[song.id]?.let { it != song } == true }
        previous = current.associateBy(SavedPlaylistSongMetadata::id)
        if (hasMetadataChange) emit(Unit)
    }
}

/** Notification-driven reloads do not constitute a new opening of an existing subscription. */
internal class AutoPlaylistVisits<Browser> {
    private val subscriptions = mutableMapOf<Pair<Browser, Long>, MutableSet<String>>()

    @Synchronized
    fun enter(browser: Browser, parentId: String): Long? {
        val playlistId = savedPlaylistDetailId(parentId) ?: return null
        if (AutoMediaIdContract.isDevicePlaylistSection(parentId.substringAfterLast('/'))) return null
        val parents = subscriptions.getOrPut(browser to playlistId) { mutableSetOf() }
        val first = parents.isEmpty()
        parents += parentId
        return playlistId.takeIf { first }
    }

    @Synchronized
    fun contains(browser: Browser, parentId: String): Boolean {
        val playlistId = savedPlaylistDetailId(parentId) ?: return false
        return subscriptions[browser to playlistId]?.contains(parentId) == true
    }

    @Synchronized
    fun leave(browser: Browser, parentId: String) {
        val playlistId = savedPlaylistDetailId(parentId) ?: return
        val key = browser to playlistId
        val parents = subscriptions[key] ?: return
        parents -= parentId
        if (parents.isEmpty()) subscriptions.remove(key)
    }

    @Synchronized
    fun leave(browser: Browser) {
        subscriptions.keys.removeAll { it.first == browser }
    }
}

/** Coalesces concurrent refreshes for the same playlist in the same profile. */
internal class AutoPlaylistVisitRefresh(
    private val context: Context,
    private val database: Database,
    private val scope: CoroutineScope,
) {
    private val openingPlaylistRefreshes = mutableSetOf<Pair<String, Long>>()

    fun refresh(
        playlistId: Long,
        profile: String,
        hasCurrentAccess: () -> Boolean,
    ) {
        val owner = boundProcessStorageIdentity()?.takeIf { it.id == profile } ?: return
        val key = profile to playlistId
        val canRefresh = {
            hasCurrentAccess() && ProfileWorkOwner.isBound(context, owner)
        }
        if (!synchronized(openingPlaylistRefreshes) { openingPlaylistRefreshes.add(key) }) return
        scope.launch(NzikDispatchers.DATA) {
            try {
                if (!canRefresh()) return@launch
                val playlist = database.playlistTable.findById(playlistId).first() ?: return@launch
                if (playlist.isEditable && podcastSourceBrowseId(playlist.browseId) != null) {
                    repairEditablePodcastOrigins(playlist, repairAllowed = canRefresh)
                    return@launch
                }
                val preferences = PlaylistRefreshPreferences(context)
                refreshPlaylistSource(playlist, refreshAllowed = {
                    canRefresh() && preferences.get(playlist)
                })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("AutoSessionCallback").w(error, "Unable to refresh the opened playlist")
            } finally {
                synchronized(openingPlaylistRefreshes) { openingPlaylistRefreshes.remove(key) }
            }
        }
    }
}
