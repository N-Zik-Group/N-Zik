package app.n_zik.android.feature.podcast.components

import android.os.SystemClock
import android.util.LruCache
import app.n_zik.android.R
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.models.Playlist
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.isPodcastBrowseId
import app.n_zik.android.data.database.mappings.podcastSourceBrowseId
import app.n_zik.android.feature.library.playlists.components.loadCompletePodcastEpisodes
import app.n_zik.android.core.coroutines.NzikDispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

/** Removes a saved snapshot without recreating a row deleted by another surface. */
internal suspend fun removeSavedPodcastBookmark(
    playlistId: Long,
    expectedBrowseId: String? = null,
    isCurrentProfile: () -> Boolean = { true },
): PodcastBookmarkOperation? = withContext(NzikDispatchers.DATA) {
    var operation: PodcastBookmarkOperation? = null
    Database.transaction {
        if (!isCurrentProfile()) return@transaction
        val latest = playlistTable.findById(playlistId).first() ?: return@transaction
        if (!isPodcastBrowseId(latest.browseId) ||
            (expectedBrowseId != null && latest.browseId != expectedBrowseId)
        ) return@transaction
        operation = when (podcastBookmarkOperation(latest)) {
            PodcastBookmarkOperation.Remove -> PodcastBookmarkOperation.Remove.takeIf { playlistTable.delete(latest) > 0 }
            PodcastBookmarkOperation.ExistingImport -> PodcastBookmarkOperation.ExistingImport
            PodcastBookmarkOperation.Create -> null
        }
    }
    operation
}

/** Handles local podcast bookmarking without changing remote account-library flags. */
fun launchSavedPodcastBookmarkToggle(
    playlist: Playlist?,
    scope: CoroutineScope,
    onRemoved: () -> Unit,
    onExistingImport: () -> Unit,
    onFinished: () -> Unit = {},
): Boolean {
    if (playlist == null || !isPodcastBrowseId(playlist.browseId)) return false
    val context = appContext()
    val owner = ProfileWorkOwner.capture(context) ?: run {
        Toaster.e(R.string.common_error_title)
        onFinished()
        return true
    }
    val isCurrentProfile = { ProfileWorkOwner.isBound(context, owner) }
    scope.launch(NzikDispatchers.UI) {
        try {
            val operation = removeSavedPodcastBookmark(playlist.id, playlist.browseId, isCurrentProfile)
            if (!isCurrentProfile()) return@launch
            when (operation) {
                PodcastBookmarkOperation.ExistingImport -> onExistingImport()
                PodcastBookmarkOperation.Remove -> {
                    Toaster.done()
                    onRemoved()
                }
                else -> Toaster.e(R.string.common_error_title)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("PodcastBookmark").e(error, "Unable to remove saved podcast bookmark")
            if (isCurrentProfile()) Toaster.e(R.string.common_error_title)
        } finally {
            onFinished()
        }
    }
    return true
}

private data class VerifiedPodcastEpisodes(val checkedAt: Long, val ids: Set<String>)

private val verifiedPodcastEpisodes = LruCache<Pair<ProfileStorageIdentity, String>, VerifiedPodcastEpisodes>(4)
private const val podcastVerificationCacheMs = 5 * 60_000L

/** Repairs confirmed episode IDs in an editable import without changing its contents. */
internal suspend fun repairEditablePodcastOrigins(
    playlist: Playlist,
    repairAllowed: () -> Boolean = { true },
    loadEpisodeIds: (suspend (String) -> List<String>)? = null,
): Unit = withContext(NzikDispatchers.DATA) {
    val source = podcastSourceBrowseId(playlist.browseId) ?: return@withContext
    if (!playlist.isEditable || !repairAllowed()) return@withContext
    val context = appContext()
    val owner = ProfileWorkOwner.capture(context) ?: return@withContext
    val unknownIds = Database.songPlaylistMapTable.songsByPositionDirect(playlist.id)
        .filter { it.podcastBrowseId == null && !it.isLocal }.mapTo(HashSet()) { it.id }
    val canRepair = { repairAllowed() && ProfileWorkOwner.isBound(context, owner) }
    if (unknownIds.isEmpty() || !canRepair()) return@withContext

    val episodeIds = verifiedEpisodeIds(owner, source, loadEpisodeIds, canRepair)
    val confirmed = episodeIds.intersect(unknownIds)
    if (confirmed.isEmpty()) return@withContext
    storePodcastOrigins(playlist, source, confirmed, canRepair)
}

private suspend fun storePodcastOrigins(
    playlist: Playlist,
    source: String,
    confirmed: Set<String>,
    canRepair: () -> Boolean,
) {
    Database.transaction {
        if (!canRepair()) return@transaction
        val current = playlistTable.findById(playlist.id).first()
        if (current?.browseId != playlist.browseId || current?.isEditable != true) return@transaction
        for (ids in confirmed.chunked(500)) {
            songTable.repairPodcastSources(playlist.id, source, ids)
        }
    }
}

private suspend fun verifiedEpisodeIds(
    owner: ProfileStorageIdentity,
    source: String,
    loadEpisodeIds: (suspend (String) -> List<String>)?,
    canCache: () -> Boolean,
): Set<String> {
    if (loadEpisodeIds != null) return loadEpisodeIds(source).toSet()
    val cacheKey = owner to source
    val cached = verifiedPodcastEpisodes.get(cacheKey)
    if (cached != null && SystemClock.elapsedRealtime() - cached.checkedAt < podcastVerificationCacheMs) {
        return cached.ids
    }

    val ids = loadCompletePodcastEpisodes(source).mapTo(HashSet()) { it.videoId }
    if (canCache()) {
        verifiedPodcastEpisodes.put(cacheKey, VerifiedPodcastEpisodes(SystemClock.elapsedRealtime(), ids))
    }
    return ids
}
