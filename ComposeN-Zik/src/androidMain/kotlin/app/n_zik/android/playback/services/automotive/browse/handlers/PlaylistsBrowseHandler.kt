package app.n_zik.android.playback.services.automotive.browse.handlers

import android.content.Context
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import kotlinx.coroutines.flow.first
import app.n_zik.android.R
import app.n_zik.android.feature.settings.dialog.home.libraryPlaylistChipOrder
import app.n_zik.android.feature.home.screen.library.LibraryPlaylistRow
import app.n_zik.android.feature.home.screen.library.YOUTUBE_LIBRARY_FILTER_KEY
import app.n_zik.android.feature.home.screen.library.YouTubeLibraryFilter
import app.n_zik.android.feature.home.screen.library.historyRows
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.PlaylistLinkKind
import app.n_zik.android.data.database.mappings.playlistLinkKind
import app.n_zik.android.data.metadata.PINNED_PREFIX
import app.n_zik.android.data.ondevice.scanDeviceLibrary
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.feature.rewind.data.RewindPlaylists.rewindDisplayName
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.homePlaylistsOrderKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.feature.library.options.PlaylistSortBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Playlist
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.browse.playlist.autoDevicePlaylistCounts
import app.n_zik.android.playback.services.automotive.browse.playlist.autoLibraryPlaylistScope
import app.n_zik.android.playback.services.automotive.browse.playlist.autoPlaylistCategoryVisible
import app.n_zik.android.playback.services.automotive.browse.playlist.loadAutoLibraryPlaylists
import app.n_zik.android.playback.services.automotive.browse.playlist.showAutoDevicePlaylists
import app.n_zik.android.playback.services.automotive.browse.playlist.visibleAutoLibraryPlaylists
import app.n_zik.android.playback.services.automotive.models.mapping.AutoMediaItemMapper.browsableMediaItem
import app.n_zik.android.playback.services.automotive.models.mapping.AutoMediaItemMapper.drawableUri
import app.n_zik.android.playback.services.automotive.models.artwork.AutoPlaylistArtwork
import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants

class PlaylistsBrowseHandler : BrowseHandler {
    override fun handles(parentId: String): Boolean = parentId == PlayerServiceModern.PLAYLIST ||
        parentId.startsWith("PLAYLISTS_") || parentId.startsWith("ID_PLAYLISTS_")

    override suspend fun getChildren(
        parentId: String,
        context: Context,
        database: Database,
        downloadHelper: MyDownloadHelper,
        binder: PlayerServiceModern.Binder?,
    ): List<MediaItem> {
        if (!autoPlaylistCategoryVisible(context, parentId)) return emptyList()
        return when (parentId) {
            PlayerServiceModern.PLAYLIST -> libraryRoot(context, database)
            AutoSessionConstants.ID_PLAYLISTS_YT -> {
                val previews = database.playlistTable.allAsPreview().first()
                val selected = context.preferences.getEnum(YOUTUBE_LIBRARY_FILTER_KEY, YouTubeLibraryFilter.All)
                YouTubeLibraryFilter.entries.sortedByDescending { it == selected }.map { filter ->
                    val id = youtubeGroupId(filter)
                    folder(context, id, filter.labelRes, filter.iconRes,
                        visibleAutoLibraryPlaylists(autoLibraryPlaylistScope(context, id), id, previews).size)
                }
            }
            AutoSessionConstants.ID_PLAYLISTS_REWIND -> {
                val rewind = RewindPlaylists.visibility(context)
                if (!RewindPlaylists.rowVisible(rewind.monthlyEnabled, rewind.yearlyEnabled)) {
                    return playlistItems(context, database, parentId)
                }
                val previews = database.playlistTable.allAsPreview().first()
                val selected = context.preferences.getEnum(RewindPlaylists.REWIND_PLAYLISTS_FILTER_KEY, RewindPlaylists.Filter.All)
                RewindPlaylists.Filter.entries.sortedByDescending { it == selected }.map { filter ->
                    val id = rewindGroupId(filter)
                    folder(context, id, rewindGroupLabel(filter), rewindGroupIcon(filter),
                        visibleAutoLibraryPlaylists(autoLibraryPlaylistScope(context, id), id, previews).size)
                }
            }
            AutoSessionConstants.ID_PLAYLISTS_HISTORY,
            AutoSessionConstants.ID_PLAYLISTS_LOCAL,
            AutoSessionConstants.ID_PLAYLISTS_ON_DEVICE,
            AutoSessionConstants.ID_PLAYLISTS_PINNED,
            AutoSessionConstants.ID_PLAYLISTS_YT_ALL,
            AutoSessionConstants.ID_PLAYLISTS_YT_PLAYLISTS,
            AutoSessionConstants.ID_PLAYLISTS_YT_PODCASTS,
            AutoSessionConstants.ID_PLAYLISTS_REWIND_ALL,
            AutoSessionConstants.ID_PLAYLISTS_REWIND_MONTH,
            AutoSessionConstants.ID_PLAYLISTS_REWIND_YEAR -> playlistItems(context, database, parentId)
            else -> emptyList()
        }
    }

    private suspend fun playlistItems(context: Context, database: Database, parentId: String): List<MediaItem> {
        val deviceOnly = parentId == AutoSessionConstants.ID_PLAYLISTS_ON_DEVICE
        val rows = loadAutoLibraryPlaylists(context, database, parentId)
        if (deviceOnly && rows.isEmpty()) return emptyList()
        val hasStored = rows.any { it is LibraryPlaylistRow.Stored }
        val deviceIds = if (deviceOnly || !hasStored) emptySet() else database.songPlaylistMapTable.onDeviceOnlyPlaylistIds().first().toSet()
        val playlists = rows.map { row ->
            if (row is LibraryPlaylistRow.Online) {
                return@map browsableMediaItem(
                    "${PlayerServiceModern.PLAYLIST}/${row.browseId}", row.name, null,
                    row.thumbnail?.toUri() ?: drawableUri(context, R.drawable.ytmusic),
                    MediaMetadata.MEDIA_TYPE_PLAYLIST,
                )
            }
            val preview = (row as LibraryPlaylistRow.Stored).preview
            val playlist = preview.playlist
            val playlistId = "${PlayerServiceModern.PLAYLIST}/${playlist.id}"
            val countResource = if (playlistLinkKind(playlist.browseId) == PlaylistLinkKind.YouTubePodcast) {
                R.plurals.sync_detail_episodes
            } else R.plurals.library_song_count
            val artwork = AutoPlaylistArtwork.uri(context, database, playlist.id)
                ?: drawableUri(context, localPlaylistIcon(playlist, deviceOnly || playlist.id in deviceIds))
            browsableMediaItem(
                if (deviceOnly) "$playlistId/${AutoMediaIdContract.ON_DEVICE_PLAYLIST_ROW}" else playlistId,
                context.rewindDisplayName(playlist.cleanName()),
                context.resources.getQuantityString(countResource, preview.songCount, preview.songCount),
                artwork,
                MediaMetadata.MEDIA_TYPE_PLAYLIST,
            ).let { item ->
                val author = playlist.displayAuthorName()?.takeIf(String::isNotBlank)
                if (author == null) item else item.buildUpon()
                    .setMediaMetadata(item.mediaMetadata.buildUpon().setArtist(author).build()).build()
            }
        }
        if (!hasStored) return playlists
        return listOf(AutoSessionConstants.shuffleItem(context, "${parentId}_SHUFFLE")) + playlists
    }

    private suspend fun libraryRoot(context: Context, database: Database): List<MediaItem> {
        val previews = database.playlistTable.allAsPreview().first()
        val deviceIds = if (showAutoDevicePlaylists(context)) {
            autoDevicePlaylistCounts(database, context.scanDeviceLibrary().songIds).keys
        } else emptySet()
        fun count(id: String) = visibleAutoLibraryPlaylists(autoLibraryPlaylistScope(context, id), id, previews, deviceIds).size
        val categories = mutableMapOf(
            "all" to folder(context, AutoSessionConstants.ID_PLAYLISTS_LOCAL, R.string.common_option_all,
                R.drawable.library, count(AutoSessionConstants.ID_PLAYLISTS_LOCAL)),
            "on_device" to folder(context, AutoSessionConstants.ID_PLAYLISTS_ON_DEVICE, R.string.library_on_device_title,
                R.drawable.folder, count(AutoSessionConstants.ID_PLAYLISTS_ON_DEVICE)),
            "pinned_playlists" to folder(context, AutoSessionConstants.ID_PLAYLISTS_PINNED, R.string.playlist_pinned_title,
                R.drawable.pin_filled, count(AutoSessionConstants.ID_PLAYLISTS_PINNED)),
            "rewind" to folder(context, AutoSessionConstants.ID_PLAYLISTS_REWIND, R.string.rewind_title,
                R.drawable.musical_notes, count(AutoSessionConstants.ID_PLAYLISTS_REWIND)),
            "yt_playlists" to folder(context, AutoSessionConstants.ID_PLAYLISTS_YT, R.string.library_youtube_playlists_label,
                R.drawable.ytmusic, count(AutoSessionConstants.ID_PLAYLISTS_YT)),
        )
        val historyId = AutoSessionConstants.ID_PLAYLISTS_HISTORY
        if (autoPlaylistCategoryVisible(context, historyId)) {
            val history = autoLibraryPlaylistScope(context, historyId).historyRows(
                previews, database.eventTable.historyPlaylistSources().first(), PlaylistSortBy.LastPlayed, SortOrder.Descending,
            )
            categories["history"] = folder(context, historyId, R.string.library_history_title, R.drawable.history, history.size)
        }
        val order = libraryPlaylistChipOrder(context.preferences.getString(homePlaylistsOrderKey, "").orEmpty())
        return order.mapNotNull(categories::get).filter { autoPlaylistCategoryVisible(context, it.mediaId) }
    }

    private fun folder(context: Context, id: String, label: Int, icon: Int, count: Int): MediaItem =
        browsableMediaItem(id, context.getString(label), count.toString(), drawableUri(context, icon),
            MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS)

    private fun youtubeGroupId(filter: YouTubeLibraryFilter): String = when (filter) {
        YouTubeLibraryFilter.All -> AutoSessionConstants.ID_PLAYLISTS_YT_ALL
        YouTubeLibraryFilter.Playlists -> AutoSessionConstants.ID_PLAYLISTS_YT_PLAYLISTS
        YouTubeLibraryFilter.Podcasts -> AutoSessionConstants.ID_PLAYLISTS_YT_PODCASTS
    }

    private fun rewindGroupId(filter: RewindPlaylists.Filter): String = when (filter) {
        RewindPlaylists.Filter.Month -> AutoSessionConstants.ID_PLAYLISTS_REWIND_MONTH
        RewindPlaylists.Filter.Year -> AutoSessionConstants.ID_PLAYLISTS_REWIND_YEAR
        RewindPlaylists.Filter.All -> AutoSessionConstants.ID_PLAYLISTS_REWIND_ALL
    }

    private fun rewindGroupLabel(filter: RewindPlaylists.Filter): Int = when (filter) {
        RewindPlaylists.Filter.Month -> R.string.rewind_filter_month
        RewindPlaylists.Filter.Year -> R.string.rewind_filter_year
        RewindPlaylists.Filter.All -> R.string.common_option_all
    }

    private fun rewindGroupIcon(filter: RewindPlaylists.Filter): Int = when (filter) {
        RewindPlaylists.Filter.Month -> R.drawable.stat_month
        RewindPlaylists.Filter.Year -> R.drawable.stat_year
        RewindPlaylists.Filter.All -> R.drawable.musical_notes
    }

    private fun localPlaylistIcon(playlist: Playlist, onDevice: Boolean): Int {
        val rewindIcon = RewindPlaylists.iconForPlaylist(playlist.cleanName())
        return when {
        onDevice -> R.drawable.folder
        playlistLinkKind(playlist.browseId) == PlaylistLinkKind.YouTubePodcast -> R.drawable.podcast
        playlist.name.startsWith(PINNED_PREFIX, true) -> R.drawable.pin_filled
        rewindIcon != null -> rewindIcon
        playlist.browseId?.startsWith("SPOTIFY_IMPORT") == true -> R.drawable.spotify
        playlist.browseId?.startsWith("RIPLAY_IMPORT") == true -> R.drawable.riplay
        playlistLinkKind(playlist.browseId) == PlaylistLinkKind.YouTubePlaylist -> R.drawable.ytmusic
        else -> R.drawable.ic_launcher
        }
    }
}
