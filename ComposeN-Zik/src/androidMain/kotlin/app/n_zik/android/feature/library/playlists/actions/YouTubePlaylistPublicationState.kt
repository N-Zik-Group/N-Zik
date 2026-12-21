package app.n_zik.android.feature.library.playlists.actions

import app.n_zik.innertube.transport.InnertubeHttpException
import app.n_zik.innertube.requests.playlist.PlaylistPage

internal const val UNLINKED_YOUTUBE_PLAYLIST_PREFIX = "youtubeUnlinkedPlaylist:"

internal fun pendingYouTubePlaylistMarker(generation: String, accountKey: String, playlistId: Long): String =
    "$UNLINKED_YOUTUBE_PLAYLIST_PREFIX$generation:$accountKey:$playlistId"

internal fun pendingYouTubePlaylistRemoteId(
    key: String,
    value: String,
    generation: String,
    accountKey: String?,
): String? {
    if (!key.startsWith(UNLINKED_YOUTUBE_PLAYLIST_PREFIX)) return null
    val record = key.removePrefix(UNLINKED_YOUTUBE_PLAYLIST_PREFIX)
    val scope = record.substringBefore(':')
    if (scope != generation && !scope.startsWith("$generation~")) return null
    val parts = record.substringAfter(':', "").split(':')
    val remote = when {
        parts.size == 1 && scope == generation && parts[0].toLongOrNull() != null -> value
        parts.size == 2 && parts[0] == accountKey && parts[1].toLongOrNull() != null ->
            PendingYouTubePlaylist.decode(value)?.remoteId
        else -> null
    }
    return remote?.removePrefix("VL")?.takeIf(String::isNotBlank)
}

internal fun isDefinitivePlaylistCreationRejection(error: Throwable): Boolean =
    error is InnertubeHttpException && error.operation == "createPlaylist" &&
        error.status.value in setOf(400, 401, 403, 404, 405, 413, 422)

internal data class PendingYouTubePlaylist(val remoteId: String, val confirmedCount: Int) {
    fun encode(): String = "$remoteId:$confirmedCount"

    companion object {
        fun decode(value: String): PendingYouTubePlaylist? {
            val remoteId = value.substringBefore(':')
            val confirmedCount = value.substringAfter(':', "").toIntOrNull() ?: return null
            return PendingYouTubePlaylist(remoteId, confirmedCount)
                .takeIf { remoteId.isNotBlank() && confirmedCount >= 0 }
        }
    }
}

/** A prior upload is safe to extend only if the remote order is the exact published prefix. */
internal fun recoverYouTubePlaylistOccurrences(
    expectedIds: List<String>,
    remoteOccurrences: List<Pair<String, String?>>,
    confirmedCount: Int,
): Map<String, String?>? {
    if (confirmedCount < 0 || remoteOccurrences.size !in confirmedCount..expectedIds.size ||
        remoteOccurrences.indices.any { remoteOccurrences[it].first != expectedIds[it] } ||
        remoteOccurrences.distinctBy { it.first }.size != remoteOccurrences.size
    ) return null
    return remoteOccurrences.toMap()
}

internal fun canResumeYouTubePlaylist(
    remote: PlaylistPage,
    expectedTitle: String?,
    authenticatedChannelId: String?,
): Boolean =
    !authenticatedChannelId.isNullOrBlank() &&
        remote.playlist.channel?.endpoint?.browseId == authenticatedChannelId &&
        remote.isEditable == true && (expectedTitle == null || remote.playlist.title == expectedTitle) &&
        (remote.songs.isNotEmpty() || remote.explicitlyEmpty)
