package app.n_zik.android.data.sync

import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.profiles.storage.boundProcessStorageIdentity
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.settings.encryptedPreferencesUpdateTrigger
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.syncShowDetailsKey
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.feature.library.playlists.actions.playlistYouTubeAccount
import app.n_zik.android.feature.library.playlists.actions.pushQueuedYouTubePlaylists
import app.n_zik.android.core.media.string
import app.n_zik.innertube.session.YouTubeSession

sealed class SyncOperation {
    data object FullSync : SyncOperation()
    data class SinglePlaylist(val browseId: String, val playlistId: Long) : SyncOperation()

    // Pushes (App → YTM)
    data class PushLikedSongs(val force: Boolean = false) : SyncOperation()
    data class PushAlbumBookmarks(val force: Boolean = false) : SyncOperation()
    data class PushArtistFollows(val force: Boolean = false) : SyncOperation()
    data class PushPlaylists(val force: Boolean = false) : SyncOperation()
    data class PushEpisodes(val force: Boolean = false) : SyncOperation()
}

private val SyncOperation.labelRes: Int
    get() = when (this) {
        SyncOperation.FullSync -> R.string.sync_data_with_ytm_account
        is SyncOperation.SinglePlaylist -> R.string.library_playlists_title
        is SyncOperation.PushLikedSongs -> R.string.sync_push_song_like
        is SyncOperation.PushAlbumBookmarks -> R.string.sync_push_album_bookmark
        is SyncOperation.PushArtistFollows -> R.string.sync_push_artist_follow
        is SyncOperation.PushPlaylists -> R.string.sync_push_playlist
        is SyncOperation.PushEpisodes -> R.string.sync_push_episode
    }

data class SyncItemStatus(
    val state: String = "idle",
    val detail: SyncStatusDetail? = null
)

data class SyncStatus(
    val isRunning: Boolean = false,
    val currentOperationLabel: Int? = null,
    val likedSongs: SyncItemStatus = SyncItemStatus(),
    val librarySongs: SyncItemStatus = SyncItemStatus(),
    val uploadedSongs: SyncItemStatus = SyncItemStatus(),
    val likedAlbums: SyncItemStatus = SyncItemStatus(),
    val uploadedAlbums: SyncItemStatus = SyncItemStatus(),
    val artists: SyncItemStatus = SyncItemStatus(),
    val playlists: SyncItemStatus = SyncItemStatus(),
    val episodes: SyncItemStatus = SyncItemStatus(),
    val pushLikedSongs: SyncItemStatus = SyncItemStatus(),
    val pushAlbumBookmarks: SyncItemStatus = SyncItemStatus(),
    val pushArtistFollows: SyncItemStatus = SyncItemStatus(),
    val pushPlaylists: SyncItemStatus = SyncItemStatus(),
    val pushEpisodes: SyncItemStatus = SyncItemStatus()
)

private val _syncStatus = MutableStateFlow(SyncStatus())
val syncStatus: StateFlow<SyncStatus> = _syncStatus

private data class SyncAccount(
    val owner: ProfileStorageIdentity,
    val session: YouTubeSession,
    val generation: Int,
) {
    fun isCurrent(): Boolean = ProfileWorkOwner.isBound(appContext(), owner) &&
        playlistYouTubeAccount() == session && encryptedPreferencesUpdateTrigger == generation
}

private data class QueuedSync(val operation: SyncOperation, val account: SyncAccount) {
    val key get() = operation.coalescingKey() to account
}

private var syncChannel = Channel<QueuedSync>(Channel.BUFFERED)
private val syncScope = NzikDispatchers.fireAndForget(NzikDispatchers.DATA)
@Volatile private var processingJob: kotlinx.coroutines.Job? = null
private val syncMutex = Mutex()
private val startLock = Any()
internal class SyncDetailCapture : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<SyncDetailCapture>

    var detail: SyncStatusDetail? = null
}

// Coalescing: track queued operation keys to prevent duplicates
private val queuedOperationKeys = java.util.concurrent.ConcurrentHashMap.newKeySet<Pair<String, SyncAccount>>()

private fun SyncOperation.coalescingKey(): String = when (this) {
    is SyncOperation.FullSync -> "full"
    is SyncOperation.SinglePlaylist -> "playlist:${playlistId}:${browseId}"
    is SyncOperation.PushLikedSongs -> "push:likedSongs"
    is SyncOperation.PushAlbumBookmarks -> "push:albumBookmarks"
    is SyncOperation.PushArtistFollows -> "push:artistFollows"
    is SyncOperation.PushPlaylists -> "push:playlists"
    is SyncOperation.PushEpisodes -> "push:episodes"
}

internal suspend fun <T> withSyncRetry(
    maxRetries: Int = 3,
    initialDelay: Long = 1000L,
    shouldRetry: (Exception) -> Boolean = { true },
    block: suspend () -> T
): T {
    var currentDelay = initialDelay
    repeat(maxRetries - 1) { attempt ->
        try {
            return block()
        } catch (e: Exception) {
            if (e is CancellationException || !shouldRetry(e)) throw e
            Timber.tag("SyncYTMusicUtils").w("Retry ${attempt + 1}/$maxRetries after ${currentDelay}ms: ${e.javaClass.simpleName}")
            kotlinx.coroutines.delay(currentDelay)
            currentDelay *= 2
        }
    }
    return block()
}

private fun startSyncQueue() {
    synchronized(startLock) {
        if (processingJob?.isActive == true) return
        processingJob = syncScope.launch {
            for (request in syncChannel) {
                val (operation, account) = request
                queuedOperationKeys.remove(request.key)

                if (operation is SyncOperation.SinglePlaylist && ("full" to account) in queuedOperationKeys) {
                    Timber.tag("SyncYTMusicUtils").d("Skipping ${operation.javaClass.simpleName} because a full sync is queued")
                    continue
                }

                syncMutex.lock()
                try {
                    if (!account.isCurrent()) continue
                    _syncStatus.update { it.copy(isRunning = true, currentOperationLabel = operation.labelRes) }
                    executeOperation(operation, account)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.tag("SyncYTMusicUtils").e("Sync operation failed (%s, %s)", operation.javaClass.simpleName, e.javaClass.simpleName)
                } finally {
                    _syncStatus.update { it.copy(isRunning = false, currentOperationLabel = null) }
                    syncMutex.unlock()
                }
            }
        }
    }
}

fun queueSync(operation: SyncOperation) {
    val owner = boundProcessStorageIdentity() ?: return
    val account = SyncAccount(owner, playlistYouTubeAccount(), encryptedPreferencesUpdateTrigger)
    val request = QueuedSync(operation, account)
    if (!queuedOperationKeys.add(request.key)) {
        Timber.tag("SyncYTMusicUtils").d("Skipping duplicate sync operation: ${operation.javaClass.simpleName}")
        return // Already queued
    }
    startSyncQueue()
    val result = syncChannel.trySend(request)
    if (result.isFailure) {
        queuedOperationKeys.remove(request.key)
        Timber.tag("SyncYTMusicUtils").w("Failed to enqueue sync operation: ${operation.javaClass.simpleName}")
    }
}

fun cancelAllSyncs() {
    processingJob?.cancel()
    processingJob = null
    queuedOperationKeys.clear()
    syncChannel.cancel()
    syncChannel = Channel(Channel.BUFFERED)
    _syncStatus.value = SyncStatus()
    Timber.tag("SyncYTMusicUtils").d("All sync operations cancelled")
}

private suspend fun trackSyncItem(
    replace: SyncStatus.(SyncItemStatus) -> SyncStatus,
    operation: suspend () -> Boolean,
): Boolean {
    val capture = SyncDetailCapture()
    _syncStatus.update { it.replace(SyncItemStatus("syncing")) }
    try {
        val succeeded = withContext(capture) {
            withSyncRetry {
                capture.detail = null
                operation()
            }
        }
        val state = if (succeeded) "idle" else "error"
        _syncStatus.update { it.replace(SyncItemStatus(state, capture.detail)) }
        return succeeded
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        val detail = capture.detail ?: SyncStatusDetail.Text(R.string.common_error_unknown)
        _syncStatus.update { it.replace(SyncItemStatus("error", detail)) }
        throw e
    }
}

private suspend fun executeOperation(operation: SyncOperation, account: SyncAccount) {
    when (operation) {
        is SyncOperation.FullSync -> {
            if (!canImportFromYTM()) return
            val showDetails = appContext().preferences.getBoolean(syncShowDetailsKey, true)
            val imported = listOf(
                trackSyncItem({ item -> copy(likedSongs = item) }) { importYTMLikedSongs(force = true, showDetails = showDetails) },
                trackSyncItem({ item -> copy(librarySongs = item) }) { importYTMLibrarySongs(force = true, showDetails = showDetails) },
                trackSyncItem({ item -> copy(uploadedSongs = item) }) { importYTMUploadedSongs(force = true, showDetails = showDetails) },
                trackSyncItem({ item -> copy(likedAlbums = item) }) { importYTMLikedAlbums(force = true, showDetails = showDetails) },
                trackSyncItem({ item -> copy(uploadedAlbums = item) }) { importYTMUploadedAlbums(force = true, showDetails = showDetails) },
                trackSyncItem({ item -> copy(artists = item) }) { importYTMSubscribedChannels(force = true, showDetails = showDetails) },
                trackSyncItem({ item -> copy(playlists = item) }) { importYTMPlaylists(force = true, showDetails = showDetails) },
                trackSyncItem({ item -> copy(episodes = item) }) { importYTMEpisodesForLater(force = true, showDetails = showDetails) },
            )
            if (imported.all { it }) setLastSyncTime()
        }
        is SyncOperation.SinglePlaylist -> {
            val playlist = Database.playlistTable.findById(operation.playlistId).first()
            if (playlist != null && playlist.browseId == operation.browseId && account.isCurrent()) {
                trackSyncItem({ item -> copy(playlists = item) }) {
                    account.isCurrent() && ytmPrivatePlaylistSync(playlist, account.owner)
                }
            }
        }

        // Push requires both the selected direction and the individual switches.
        is SyncOperation.PushLikedSongs -> if (canPushToYTM()) trackSyncItem({ item -> copy(pushLikedSongs = item) }) {
            pushYTMLikedSongs(operation.force, account.owner, account.session, account::isCurrent)
        }
        is SyncOperation.PushAlbumBookmarks -> if (canPushToYTM()) trackSyncItem({ item -> copy(pushAlbumBookmarks = item) }) {
            pushYTMAlbumBookmarks(operation.force, account::isCurrent)
        }
        is SyncOperation.PushArtistFollows -> if (canPushToYTM()) trackSyncItem({ item -> copy(pushArtistFollows = item) }) {
            pushYTMArtistFollows(operation.force, account::isCurrent)
        }
        is SyncOperation.PushPlaylists -> if (canPushToYTM()) trackSyncItem({ item -> copy(pushPlaylists = item) }) {
            account.isCurrent() && pushQueuedYouTubePlaylists(operation.force, account.owner, account.session)
        }
        is SyncOperation.PushEpisodes -> if (canPushToYTM()) trackSyncItem({ item -> copy(pushEpisodes = item) }) {
            pushYTMSavedEpisodes(force = operation.force, requestAllowed = account::isCurrent)
        }
    }
}
