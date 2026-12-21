package app.n_zik.android.data.downloads.utils.metadata

import android.content.Context
import android.content.SharedPreferences
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.PlaylistLinkKind
import app.n_zik.android.data.database.mappings.playlistLinkKind
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.ondevice.isDeviceAlbumId
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.models.Playlist
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.data.settings.autoDownloadSongKey
import app.n_zik.android.data.settings.autoDownloadSongWhenAlbumBookmarkedKey
import app.n_zik.android.data.settings.autoDownloadSongWhenLikedKey
import app.n_zik.android.data.settings.autoDownloadSongWhenPlaylistBookmarkedKey
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.feature.library.playlists.actions.loadPlaylistSource
import app.n_zik.android.data.settings.preferences
import app.n_zik.innertube.YtMusic

@UnstableApi
internal fun enqueueNewlyLikedSong(
    context: Context,
    mediaItem: MediaItem,
    enqueue: (MediaItem, ProfileDownloadCommands) -> Unit,
) {
    val owner = favoriteDownloadOwner(context, autoDownloadSongWhenLikedKey) ?: return
    enqueue(mediaItem, owner)
}

@UnstableApi
internal fun removeNewlyUnlikedSong(
    context: Context,
    mediaItem: MediaItem,
    remove: (MediaItem) -> Unit,
) {
    if (favoriteDownloadOwner(context, autoDownloadSongWhenLikedKey) != null) {
        remove(mediaItem)
    }
}

@UnstableApi
internal fun enqueueBookmarkedAlbumTracks(
    context: Context,
    scope: CoroutineScope,
    albumId: String,
    previousAlbumFetch: Long?,
    enqueue: (MediaItem, ProfileDownloadCommands) -> Unit,
) {
    if (isDeviceAlbumId(albumId)) return
    val owner = favoriteDownloadOwner(context, autoDownloadSongWhenAlbumBookmarkedKey) ?: return
    scope.launch {
        if (owner != ProfileDownloadCommands.capture(context)) return@launch
        val items = selectBookmarkedAlbumTracks(albumId, previousAlbumFetch) {
            owner == ProfileDownloadCommands.capture(context)
        }
        if (owner != ProfileDownloadCommands.capture(context)) return@launch
        if (items.isEmpty()) Toaster.e(R.string.downloads_failed)
        items.forEach { enqueue(it, owner) }
    }
}

@UnstableApi
internal suspend fun enqueueBookmarkedPlaylistTracks(
    context: Context,
    browseId: String?,
    playlist: Playlist?,
    completeTracks: List<MediaItem>?,
    enqueue: (MediaItem, ProfileDownloadCommands) -> Unit,
) {
    if (browseId == null || playlistLinkKind(browseId) != PlaylistLinkKind.YouTubePlaylist) return
    if (browseId.removePrefix("VL") in listOf("LM", "SE")) return
    val owner = favoriteDownloadOwner(context, autoDownloadSongWhenPlaylistBookmarkedKey) ?: return
    if (owner != ProfileDownloadCommands.capture(context)) return
    val mediaItems = selectBookmarkedPlaylistTracks(browseId, playlist, completeTracks) {
        owner == ProfileDownloadCommands.capture(context)
    } ?: return
    mediaItems.forEach { enqueue(it, owner) }
}

@UnstableApi
internal fun favoriteDownloadOwner(context: Context, categoryKey: String): ProfileDownloadCommands? {
    if (!isFavoriteAutoDownloadEnabled(context.preferences, categoryKey) || !isNetworkConnected(context)) {
        return null
    }
    return ProfileDownloadCommands.capture(context)
}

internal fun isFavoriteAutoDownloadEnabled(preferences: SharedPreferences, categoryKey: String): Boolean =
    preferences.getBoolean(autoDownloadSongKey, false) && preferences.getBoolean(categoryKey, false)

/** Reuses nonempty cached tracks after a previous album fetch. */
internal suspend fun selectBookmarkedAlbumTracks(
    albumId: String,
    previousAlbumFetch: Long?,
    canContinue: () -> Boolean = { true },
): List<MediaItem> {
    val cached = Database.songAlbumMapTable.allSongsOfDirect(albumId).map { it.asMediaItem }
    val hasFullCache = cached.isNotEmpty() && previousAlbumFetch != null
    val mediaItems = if (hasFullCache) cached else {
        YtMusic.getAlbum(albumId.removePrefix(MODIFIED_PREFIX), canContinue = canContinue).onFailure { error ->
            if (error is CancellationException) throw error
            Timber.tag("MyDownloadHelper").w(error, "Unable to load tracks for bookmarked album")
        }.getOrNull()?.takeIf { it.songsComplete }?.songs.orEmpty().map { it.asMediaItem }
    }
    return mediaItems.distinctBy(MediaItem::mediaId)
}

/** Returns null when the download owner changes while a remote playlist is loading. */
internal suspend fun selectBookmarkedPlaylistTracks(
    browseId: String,
    playlist: Playlist?,
    completeTracks: List<MediaItem>?,
    isCurrentOwner: () -> Boolean,
): List<MediaItem>? {
    val saved = playlist?.let { Database.songPlaylistMapTable.songsByPositionDirect(it.id) }
        .orEmpty().map { it.asMediaItem }
    val mediaItems = completeTracks ?: if (playlist?.isEditable == true) saved else {
        val remote = loadPlaylistSource(browseId)
        if (!isCurrentOwner()) return null
        chooseBookmarkedPlaylistTracks(remote, saved) {
            Timber.tag("MyDownloadHelper").w("Unable to load full tracks for bookmarked playlist")
            Toaster.e(R.string.downloads_failed)
        }
    }
    return mediaItems.distinctBy(MediaItem::mediaId)
}

internal fun chooseBookmarkedPlaylistTracks(
    remote: List<MediaItem>?,
    saved: List<MediaItem>,
    onIncomplete: () -> Unit,
): List<MediaItem> {
    if (remote != null) return remote
    onIncomplete()
    return saved.filterNot { it.isLocal }
}
