package app.n_zik.android.playback.services.automotive.browse.home

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

import app.n_zik.android.R
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.withPodcastSourceFallback
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.podcastEpisodeFallback
import app.n_zik.android.data.database.mappings.podcastSourceBrowseId
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.metadata.hasExplicitPrefix
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.maxSongsInQueueAndroidAutoKey
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.feature.home.screen.activity.allowedTitle
import app.n_zik.android.feature.library.options.MaxSongs
import app.n_zik.android.feature.rewind.data.RewindPlaylists.rewindDisplayName
import app.n_zik.android.integration.widgets.playlist.PlaylistQuickPickSource
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.access.AutoAccessPolicy
import app.n_zik.android.playback.services.automotive.artwork.AutoPlaylistArtwork
import app.n_zik.android.playback.services.automotive.browse.collections.DislikedExclusion
import app.n_zik.android.playback.services.automotive.browse.playlist.isUnmatchedPlaylistImport
import app.n_zik.android.playback.services.automotive.mapping.AutoMediaItemMapper.drawableUri
import app.n_zik.android.playback.services.automotive.mapping.CancellableAutoMediaItemMapper
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.playback.services.automotive.session.selection.retainAvailableLocalTracks
import app.n_zik.android.playback.services.isLocal

/** Adapts the widget's shared selection to playable queues or existing browse destinations. */
object AutoSuggestedQueueLoader {
    const val ROOT_ID = "AA_SUGGESTED"

    data class SuggestedQueue(
        val parentId: String,
        val title: String,
        val artworkUri: Uri?,
        val mediaType: Int,
        val items: List<MediaItem>,
        val browseId: String? = null,
    )

    /** The browse tree captures these queues only after checking its publication generation. */
    suspend fun load(
        context: Context,
        database: Database,
        downloadHelper: MyDownloadHelper,
        binder: PlayerServiceModern.Binder?,
    ): List<SuggestedQueue> = withContext(NzikDispatchers.DATA) {
        val access = AutoAccessPolicy(context, database, downloadHelper, binder)
        val excluded = DislikedExclusion.excludedSongIds(context, database)
        val parental = context.preferences.getBoolean(parentalControlEnabledKey, false)
        val limit = context.preferences.getEnum(maxSongsInQueueAndroidAutoKey, MaxSongs.Unlimited).toInt()
        PlaylistQuickPickSource.shared.select(context, database) { entry ->
            if ((entry.target is PlaylistQuickPickSource.Target.Artist || entry.target is PlaylistQuickPickSource.Target.Album) &&
                !allowedTitle(entry.title, parental)
            ) return@select null
            val playlist = (entry.target as? PlaylistQuickPickSource.Target.Playlist)?.let {
                database.playlistTable.findById(it.id).first()?.takeIf { current ->
                    allowedTitle(current.name, parental)
                } ?: return@select null
            }
            val playlistSource = podcastSourceBrowseId(playlist?.browseId)
            val (parentId, browseId, mediaType) = queueDestination(entry.target, playlistSource != null)
            val eligible = eligibleSuggestions(context, database, entry.target, access, excluded, parental, limit)
            if (eligible.isEmpty() && browseId == null) return@select null
            val uri = suggestionArtwork(context, database, parentId, entry, eligible.firstOrNull())
            val episodeFallback = playlist.podcastEpisodeFallback()
            val items = eligible.map {
                CancellableAutoMediaItemMapper.mapSongToMediaItem(it).withPodcastSourceFallback(episodeFallback)
            }
            val title = when {
                playlist != null -> context.rewindDisplayName(cleanPrefix(playlist.name))
                entry.target is PlaylistQuickPickSource.Target.Track -> items.single().mediaMetadata.title.toString()
                else -> cleanPrefix(entry.title)
            }
            SuggestedQueue(parentId, title, uri, mediaType, items, browseId)
        }
    }

    private fun queueDestination(
        target: PlaylistQuickPickSource.Target,
        podcast: Boolean,
    ): Triple<String, String?, Int> {
        return when (target) {
            PlaylistQuickPickSource.Target.Favorites -> Triple(AutoSessionConstants.ID_SONGS_FAVORITES,
                AutoSessionConstants.ID_SONGS_FAVORITES, MediaMetadata.MEDIA_TYPE_PLAYLIST)
            is PlaylistQuickPickSource.Target.Playlist -> Triple("${AutoSessionConstants.ID_PLAYLISTS_LOCAL}/${target.id}",
                "${PlayerServiceModern.PLAYLIST}/${target.id}",
                if (podcast) MediaMetadata.MEDIA_TYPE_PODCAST else MediaMetadata.MEDIA_TYPE_PLAYLIST)
            is PlaylistQuickPickSource.Target.Artist -> Triple("${AutoSessionConstants.ID_ARTISTS_LIBRARY}/${target.id}",
                "${PlayerServiceModern.ARTIST}/${target.id}", MediaMetadata.MEDIA_TYPE_ARTIST)
            is PlaylistQuickPickSource.Target.Album -> Triple("${AutoSessionConstants.ID_ALBUMS_LIBRARY}/${target.id}",
                "${PlayerServiceModern.ALBUM}/${target.id}", MediaMetadata.MEDIA_TYPE_ALBUM)
            is PlaylistQuickPickSource.Target.Track -> Triple("${AutoSessionConstants.ID_SONGS_ALL}/${target.song.id}",
                null, MediaMetadata.MEDIA_TYPE_MUSIC)
        }
    }

    private suspend fun eligibleSuggestions(
        context: Context,
        database: Database,
        target: PlaylistQuickPickSource.Target,
        access: AutoAccessPolicy,
        excluded: Set<String>,
        parental: Boolean,
        limit: Int,
    ): List<Song> {
        val sourceSongs = when (target) {
            PlaylistQuickPickSource.Target.Favorites -> database.songTable.allFavorites().first()
            is PlaylistQuickPickSource.Target.Playlist -> database.songPlaylistMapTable.sortSongsByPosition(target.id).first()
            is PlaylistQuickPickSource.Target.Artist -> database.songArtistMapTable.allSongsBy(target.id).first()
            is PlaylistQuickPickSource.Target.Album -> database.songAlbumMapTable.allSongsOf(target.id).first()
            is PlaylistQuickPickSource.Target.Track -> listOf(target.song)
        }
        val songs = sourceSongs.filter {
            !it.isUnmatchedPlaylistImport() && it.id !in excluded && (!parental || !it.title.hasExplicitPrefix())
        }
        val identities = songs.map { MediaItem.Builder().setMediaId(it.id).build() }
        return retainAvailableLocalTracks(context, access.eligible(identities))
            .take(limit).map { songs[it.index] }
    }

    private suspend fun suggestionArtwork(
        context: Context,
        database: Database,
        parentId: String,
        entry: PlaylistQuickPickSource.Entry,
        firstSong: Song?,
    ): Uri? {
        val artwork = entry.artworkSource
        val playlistCover = (entry.target as? PlaylistQuickPickSource.Target.Playlist)?.let {
            AutoPlaylistArtwork.uri(context, database, it.id)
                ?: drawableUri(context, R.drawable.playlist)
        }
        return playlistCover ?: when {
            entry.target == PlaylistQuickPickSource.Target.Favorites -> drawableUri(context, R.drawable.heart)
            !artwork.isNullOrBlank() || firstSong?.isLocal == true ->
                CancellableAutoMediaItemMapper.mapSongToMediaItem(
                    (firstSong ?: Song.makePlaceholder(parentId.substringAfterLast('/'))).copy(thumbnailUrl = artwork),
                ).mediaMetadata.artworkUri
            else -> drawableUri(context, R.drawable.ic_launcher_box)
        }
    }
}
