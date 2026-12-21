package app.n_zik.android.playback.services.automotive.browse.handlers

import android.content.Context
import androidx.compose.ui.util.fastFilter
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.feature.library.playlists.menu.online.OnlinePlaylistCheckpoint
import app.n_zik.android.feature.library.playlists.menu.online.OnlinePlaylistContent
import app.n_zik.android.feature.library.playlists.menu.online.fromOnlinePlaylist
import app.n_zik.android.feature.library.playlists.menu.online.loadOnlinePlaylistContent
import app.n_zik.android.feature.home.screen.ondevice.getProfileLocalSongs
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.podcastEpisodeFallback
import app.n_zik.android.data.database.mappings.podcastSourceBrowseId
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.hasExplicitPrefix
import app.n_zik.android.data.ondevice.isDeviceLibraryEnabled
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.Preference
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.feature.library.options.OnDeviceSongSortBy
import app.n_zik.android.feature.library.options.SongSortBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.browse.cache.AutoCatalogueCheckpointStore
import app.n_zik.android.playback.services.automotive.browse.cache.AutoCatalogueScope
import app.n_zik.android.playback.services.automotive.browse.playlist.loadAutoFavorites
import app.n_zik.android.playback.services.automotive.browse.playlist.loadAutoPlaylistSongs
import app.n_zik.android.playback.services.automotive.browse.playlist.loadAutoTopPlaylist
import app.n_zik.android.playback.services.automotive.browse.playlist.showAutoDevicePlaylists
import app.n_zik.android.playback.services.automotive.models.access.AutoAccessPolicy
import app.n_zik.android.playback.services.automotive.models.mapping.AutoMediaItemMapper.browsableMediaItem
import app.n_zik.android.playback.services.automotive.models.mapping.AutoMediaItemMapper.drawableUri
import app.n_zik.android.playback.services.automotive.models.selection.AutoSearchState
import app.n_zik.android.playback.services.automotive.models.mapping.CancellableAutoMediaItemMapper
import app.n_zik.android.playback.services.automotive.models.access.autoCached
import app.n_zik.android.playback.services.automotive.models.access.autoDownloads
import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.core.media.withPodcastSource
import app.n_zik.android.core.media.withPodcastSourceFallback
import app.n_zik.innertube.Innertube

class PlaylistDetailHandler internal constructor(
    private val loadOnlineContent: suspend (String, () -> Boolean, OnlinePlaylistCheckpoint?) -> OnlinePlaylistContent? =
        { browseId, allowed, checkpoint -> loadOnlinePlaylistContent(browseId, fetchAllowed = allowed, checkpoint = checkpoint) },
) : BrowseHandler {
    private val onlineCheckpoints = AutoCatalogueCheckpointStore<OnlinePlaylistCheckpoint>()

    override fun invalidateAccess() = onlineCheckpoints.clear()

    override fun handles(parentId: String): Boolean {
        if (!parentId.startsWith("${PlayerServiceModern.PLAYLIST}/")) return false
        val parts = parentId.split("/")
        if (parts.size == 2) return true
        if (parts.size != 3) return false
        return if (parts[1].toLongOrNull() != null) AutoMediaIdContract.isPlaylistSection(parts[2])
            else parts[2] == RETRY || parts[2] == RETRY_AGAIN
    }

    override suspend fun getChildren(
        parentId: String,
        context: Context,
        database: Database,
        downloadHelper: MyDownloadHelper,
        binder: PlayerServiceModern.Binder?
    ): List<MediaItem> {
        val parts = parentId.split("/")
        val playlistId = parts[1]
        playlistId.toLongOrNull()?.let { localId ->
            val section = parts.getOrNull(2)
            if (section == AutoMediaIdContract.ON_DEVICE_PLAYLIST_ROW && !showAutoDevicePlaylists(context)) return emptyList()
            val deviceOnly = AutoMediaIdContract.isDevicePlaylistSection(section)
            val songs = loadAutoPlaylistSongs(context, database, downloadHelper, localId, onDeviceOnly = deviceOnly)
            val deviceSongs = if (section == null && context.isDeviceLibraryEnabled() && songs.any { it.isLocal }) {
                loadAutoPlaylistSongs(context, database, downloadHelper, localId, onDeviceOnly = true)
            } else emptyList()
            if (section == null && deviceSongs.isNotEmpty()) {
                fun folder(sectionId: String, label: Int, icon: Int, count: Int) = browsableMediaItem(
                    "$parentId/$sectionId", context.getString(label), count.toString(),
                    drawableUri(context, icon), MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS, parentId,
                )
                return listOf(
                    folder(AutoMediaIdContract.PLAYLIST_SECTION_ALL, R.string.common_option_all, R.drawable.library, songs.size),
                    folder(AutoMediaIdContract.PLAYLIST_SECTION_DEVICE, R.string.library_on_device_title, R.drawable.folder, deviceSongs.size),
                )
            }
            if (songs.isEmpty()) return emptyList()
            val action = if (deviceOnly) AutoMediaIdContract.devicePlaylistAction(localId) else playlistId
            val episodeFallback = database.playlistTable.findById(localId).first().podcastEpisodeFallback()
            return listOf(AutoSessionConstants.shuffleItem(context, AutoMediaIdContract.playlistShuffle(action))) +
                songs.map { song ->
                    CancellableAutoMediaItemMapper.mapSongToMediaItem(song, parentId, loadArtwork = song.isLocal)
                        .withPodcastSourceFallback(episodeFallback)
                }
        }
        // The shuffle item must carry the playlist id so queue resolution can
        // find the right song list (issue #777).
        val shuffleItem = AutoSessionConstants.shuffleItem(context, AutoMediaIdContract.playlistShuffle(playlistId))
        val listFlow = when (playlistId) {
            AutoSessionConstants.ID_FAVORITES -> flowOf(loadAutoFavorites(context, database, downloadHelper))
            AutoSessionConstants.ID_CACHED -> {
                val sortBy = context.preferences.getEnum(Preference.HOME_SONGS_OFFLINE_SORT_BY.key, SongSortBy.Title)
                val sortOrder = context.preferences.getEnum(Preference.HOME_SONGS_OFFLINE_SORT_ORDER.key, SortOrder.Ascending)
                database.songTable.cachedCandidates(sortBy, sortOrder).map { songs ->
                    songs.fastFilter { binder?.cache?.autoCached(it.id) == true }
                }
            }
            AutoSessionConstants.ID_TOP -> {
                val sortBy = context.preferences.getEnum(Preference.HOME_SONGS_TOP_SORT_BY.key, SongSortBy.Title)
                val sortOrder = context.preferences.getEnum(Preference.HOME_SONGS_TOP_SORT_ORDER.key, SortOrder.Ascending)
                val ordered = database.songTable.sortAll(sortBy, sortOrder, excludeHidden = true).first()
                val topIds = loadAutoTopPlaylist(
                    context, database, AutoAccessPolicy(context, database, downloadHelper, binder),
                    ordered.mapTo(HashSet()) { it.id },
                ).mapTo(HashSet()) { it.id }
                flowOf(ordered.filter { it.id in topIds })
            }
            AutoSessionConstants.ID_ONDEVICE -> {
                val sortBy = context.preferences.getEnum(Preference.HOME_ON_DEVICE_SONGS_SORT_BY.key, OnDeviceSongSortBy.Title)
                val sortOrder = context.preferences.getEnum(Preference.HOME_ON_DEVICE_SONGS_SORT_ORDER.key, SortOrder.Ascending)
                context.getProfileLocalSongs(sortBy, sortOrder).map { songs -> songs.keys.toList() }
            }
            AutoSessionConstants.ID_DOWNLOADED -> {
                val sortBy = context.preferences.getEnum(Preference.HOME_SONGS_DOWNLOADED_SORT_BY.key, SongSortBy.Title)
                val sortOrder = context.preferences.getEnum(Preference.HOME_SONGS_DOWNLOADED_SORT_ORDER.key, SortOrder.Ascending)
                downloadHelper.getDownloadManager(context)
                val downloads = downloadHelper.autoDownloads(binder?.downloadCache ?: downloadHelper.boundDownloadCache())
                database.songTable.sortAll(sortBy, sortOrder, excludeHidden = false).map { songs ->
                    songs.fastFilter { song -> song.id in downloads }
                }
            }
            else -> return onlinePlaylistItems(parentId, playlistId, context, AutoAccessPolicy(context, database, downloadHelper, binder))
        }
        return listOf(shuffleItem) + listFlow.first().map { song -> CancellableAutoMediaItemMapper.mapSongToMediaItem(song, parentId, loadArtwork = song.isLocal) }
    }

    private suspend fun onlinePlaylistItems(
        parentId: String,
        playlistId: String,
        context: Context,
        access: AutoAccessPolicy,
    ): List<MediaItem> {
        val profile = getActiveProfile(context)
        val generation = Innertube.browseSessionGeneration.value
        val canLoad = {
            access.online && profile == getActiveProfile(context) && generation == Innertube.browseSessionGeneration.value
        }
        if (!canLoad()) return emptyList()
        val browseId = playlistId.removePrefix(MODIFIED_PREFIX)
        // The retry folder and the original detail page share one provider checkpoint.
        val sourceParent = "${PlayerServiceModern.PLAYLIST}/$playlistId"
        val podcastId = podcastSourceBrowseId(browseId)
        val content = onlineCheckpoints.load(
            AutoCatalogueScope(profile, generation), sourceParent, canLoad, OnlinePlaylistContent::checkpoint,
        ) { checkpoint ->
            loadOnlineContent(browseId, canLoad, checkpoint)
        }
        currentCoroutineContext().ensureActive()
        if (!canLoad()) return emptyList()
        if (content == null || content.songs == null) {
            Timber.tag("PlaylistDetailHandler").w("Unable to load complete online collection")
            val label = when {
                content == null -> R.string.common_load_failed
                podcastId != null -> R.string.podcast_episodes_incomplete
                else -> R.string.playlist_source_incomplete
            }
            val retry = if (parentId.endsWith("/$RETRY")) RETRY_AGAIN else RETRY
            return listOf(
                browsableMediaItem(
                    "$sourceParent/$retry", context.getString(R.string.common_action_retry), context.getString(label),
                    drawableUri(context, R.drawable.folder), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
                )
            )
        }
        val parentalControl = context.preferences.getBoolean(parentalControlEnabledKey, false)
        val unknownRatings = content.songsRatingUnknownIds
        val songs = content.songs
            .filterNot { parentalControl && (it.title.hasExplicitPrefix() || it.id in unknownRatings) }
            .distinctBy { it.id }
        val rows = songs.map { song ->
            CancellableAutoMediaItemMapper.mapSongToMediaItem(song, sourceParent)
                .withPodcastSource(podcastId)
                .fromOnlinePlaylist(browseId, content.title, content.thumbnailUrl)
        }
        currentCoroutineContext().ensureActive()
        if (!canLoad()) return emptyList()
        AutoSearchState.playlistSongsById = AutoSearchState.playlistSongsById + (playlistId to songs)
        if (rows.isEmpty()) return emptyList()
        return listOf(AutoSessionConstants.shuffleItem(context, AutoMediaIdContract.playlistShuffle(playlistId))) + rows
    }

    private companion object {
        const val RETRY = "retry"
        const val RETRY_AGAIN = "retry_again"
    }
}
