package app.n_zik.android.data.sync

import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import timber.log.Timber
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.database.PlaylistSourceState
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.models.Playlist
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.session.YouTubeSession
import app.n_zik.innertube.session.hasYouTubeAuthCookie
import app.n_zik.innertube.session.normalizeYouTubeDataSyncId

private val playlistSourceRefreshLocks = List(32) { Mutex() }

internal fun playlistSourceLock(owner: ProfileStorageIdentity, playlistId: Long): Mutex =
    playlistSourceRefreshLocks[(owner to playlistId).hashCode() and (playlistSourceRefreshLocks.size - 1)]

/** Serializes discovery of mirrors with confirmed remote playlist creation and publication. */
internal val youtubePlaylistMirrorLock = Mutex()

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
