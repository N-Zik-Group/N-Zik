package app.n_zik.android.playback.services.automotive.session

import android.content.Context
import androidx.compose.ui.util.fastFilter
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.podcastEpisodeFallback
import app.n_zik.android.core.database.podcastSourceBrowseId
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.enums.MaxTopPlaylistItems
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.browse.handlers.AutoDeviceGroupsBrowseHandler
import app.n_zik.android.playback.services.automotive.browse.loadAutoFavorites
import app.n_zik.android.playback.services.automotive.browse.loadAutoPlaylistSongs
import app.n_zik.android.playback.services.automotive.models.AutoSearchState
import app.n_zik.android.playback.services.automotive.models.CancellableAutoMediaItemMapper
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.utils.MaxTopPlaylistItemsCustomValueKey
import app.n_zik.android.utils.MaxTopPlaylistItemsKey
import app.n_zik.android.utils.getEnum
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.withPodcastSourceFallback

/** Resolves playlist membership and media metadata for Android Auto playback requests. */
@UnstableApi
internal class AutoPlaylistPlaybackSource(
    private val context: Context,
    private val database: Database,
    private val downloadHelper: MyDownloadHelper,
    private val deviceGroupsHandler: AutoDeviceGroupsBrowseHandler,
    private val isCached: (songId: String) -> Boolean,
) {
    suspend fun episodeFallback(playlistId: String): String? =
        playlistId.toLongOrNull()?.let { database.playlistTable.findById(it).first().podcastEpisodeFallback() }
            ?: podcastSourceBrowseId(playlistId)

    suspend fun queueItems(playlistId: String, songs: List<Song>): List<MediaItem> {
        if (songs.isEmpty()) return emptyList()
        val episodeFallback = episodeFallback(playlistId)
        val parent = AutoMediaIdContract.deviceGroupFromAction(playlistId) ?: "${PlayerServiceModern.PLAYLIST}/$playlistId"
        val source = autoCollectionSource(database, parent)
        return songs.map { song ->
            val item = CancellableAutoMediaItemMapper.mapSongToMediaItem(song, loadArtwork = song.isLocal)
                .withPodcastSourceFallback(episodeFallback)
            source?.tag(item) ?: item.withAutoOrigin(parent, online = false)
        }
    }

    suspend fun songs(playlistId: String): List<Song> = when (playlistId) {
        AutoSessionConstants.ID_FAVORITES -> loadAutoFavorites(context, database, downloadHelper)
        AutoSessionConstants.ID_CACHED -> database.songTable.all().first()
            .fastFilter { isCached(it.id) }
            .reversed()
        AutoSessionConstants.ID_TOP -> database.eventTable.findSongsMostPlayedBetween(
            from = 0,
            limit = context.preferences.getEnum(MaxTopPlaylistItemsKey, MaxTopPlaylistItems.`10`)
                .toInt(context.preferences.getInt(MaxTopPlaylistItemsCustomValueKey, 10)),
        ).first()
        AutoSessionConstants.ID_ONDEVICE -> database.songTable.allOnDevice().first()
        AutoSessionConstants.ID_DOWNLOADED -> {
            downloadHelper.getDownloadManager(context)
            val downloads = downloadHelper.downloads.value
            database.songTable.all(excludeHidden = false).map { songs ->
                songs.fastFilter { downloads[it.id]?.state == Download.STATE_COMPLETED }
                    .sortedByDescending { downloads[it.id]?.updateTimeMs ?: 0L }
            }.first()
        }
        // Online playlists keep their songs scoped by playlist id so queues
        // never mix previously opened playlists (issue #777).
        else -> {
            val devicePlaylistId = AutoMediaIdContract.devicePlaylistFromAction(playlistId)
            val deviceGroup = AutoMediaIdContract.deviceGroupFromAction(playlistId)
            val localId = playlistId.toLongOrNull()
            when {
                deviceGroup != null -> deviceGroupsHandler.songs(deviceGroup, context, database)
                devicePlaylistId != null ->
                    loadAutoPlaylistSongs(context, database, downloadHelper, devicePlaylistId, onDeviceOnly = true)
                localId != null -> loadAutoPlaylistSongs(context, database, downloadHelper, localId)
                else -> AutoSearchState.playlistSongsById[playlistId].orEmpty()
            }
        }
    }

    suspend fun currentSavedSongIds(parentId: String, playlistId: Long): Set<String> {
        if (parentId.substringBefore('/') == AutoSessionConstants.ID_PLAYLISTS_LOCAL) {
            // The dashboard's capture owns the order, independently of the detail view's sort.
            return database.songPlaylistMapTable.songIdsInPlaylist(playlistId).toHashSet()
        }
        return loadAutoPlaylistSongs(
            context,
            database,
            downloadHelper,
            playlistId,
            onDeviceOnly = AutoMediaIdContract.isDevicePlaylistSection(parentId.substringAfterLast('/')),
        ).mapTo(HashSet(), Song::id)
    }
}
