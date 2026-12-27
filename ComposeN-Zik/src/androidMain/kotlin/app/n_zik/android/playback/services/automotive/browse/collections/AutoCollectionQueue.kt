package app.n_zik.android.playback.services.automotive.browse.collections

import android.content.Context
import androidx.media3.common.MediaItem

import app.n_zik.android.feature.home.screen.library.storedPreviews
import app.n_zik.android.feature.home.screen.loadHomeLibraryGroupItems
import app.n_zik.android.feature.home.screen.loadHomeParentItems
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.podcastEpisodeFallback
import app.n_zik.android.data.ondevice.isDeviceAlbumId
import app.n_zik.android.data.ondevice.isDeviceArtistId
import app.n_zik.android.data.ondevice.scanDeviceLibrary
import app.n_zik.android.data.metadata.hasExplicitPrefix
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.automotive.browse.handlers.autoOriginParent
import app.n_zik.android.playback.services.automotive.browse.handlers.loadAutoHomeAlbums
import app.n_zik.android.playback.services.automotive.browse.handlers.loadAutoHomeArtists
import app.n_zik.android.playback.services.automotive.access.AutoAccessPolicy
import app.n_zik.android.playback.services.automotive.session.selection.AutoCollectionSource
import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.playback.services.automotive.browse.playlist.isUnmatchedPlaylistImport
import app.n_zik.android.playback.services.automotive.browse.playlist.loadAutoLibraryPlaylists

internal data class AutoCollectionTrack(
    val song: Song,
    val history: AutoCollectionSource,
    val podcastSource: String? = null,
    val playbackAlbum: Boolean = false,
)

internal fun autoCollectionActionParent(actionId: String): String? {
    if (!AutoMediaIdContract.isQueueAction(actionId) || '/' in actionId) return null
    AutoMediaIdContract.playlistCategoryForAction(actionId)?.let { return it }
    val target = when (val parent = actionId.removeSuffix("_SHUFFLE").removeSuffix("_PLAY_ALL")) {
        AutoSessionConstants.ID_ALBUM_SHUFFLE.removeSuffix("_SHUFFLE") -> AutoSessionConstants.ID_ALBUMS_LIBRARY
        AutoSessionConstants.ID_ARTIST_SHUFFLE.removeSuffix("_SHUFFLE") -> AutoSessionConstants.ID_ARTISTS_LIBRARY
        else -> parent
    }
    return target.takeIf {
        when (autoOriginParent(it)) {
            AutoSessionConstants.ID_ALBUMS_LIBRARY, AutoSessionConstants.ID_ALBUMS_HISTORY, AutoSessionConstants.ID_ALBUMS_FAVORITES,
            AutoSessionConstants.ID_ALBUMS_DISLIKED, AutoSessionConstants.ID_ARTISTS_LIBRARY,
            AutoSessionConstants.ID_ARTISTS_HISTORY, AutoSessionConstants.ID_ARTISTS_FAVORITES, AutoSessionConstants.ID_ARTISTS_DISLIKED -> true
            else -> false
        }
    }
}

/** Play all and Shuffle share one decision only for this publication. */
internal suspend fun List<MediaItem>.filterCollectionActions(
    playable: suspend (String) -> Boolean,
): List<MediaItem> {
    val hasFolders by lazy(LazyThreadSafetyMode.NONE) { any { it.mediaMetadata.isBrowsable == true } }
    val availability = mutableMapOf<String, Boolean>()
    return filter { item ->
        val collection = autoCollectionActionParent(item.mediaId) ?: return@filter true
        hasFolders && availability.getOrPut(collection) { playable(collection) }
    }
}

internal suspend fun loadAutoCollectionQueue(
    context: Context,
    database: Database,
    category: String,
    excludedIds: Set<String>,
): List<AutoCollectionTrack> {
    val parental = context.preferences.getBoolean(parentalControlEnabledKey, false)
    val base = autoOriginParent(category)
    fun eligible(song: Song, includeDisliked: Boolean = false) =
        (includeDisliked || song.id !in excludedIds) && !song.isUnmatchedPlaylistImport() &&
            (!parental || !song.title.hasExplicitPrefix())

    return when (base) {
        AutoSessionConstants.ID_ALBUMS_LIBRARY, AutoSessionConstants.ID_ALBUMS_HISTORY, AutoSessionConstants.ID_ALBUMS_FAVORITES,
        AutoSessionConstants.ID_ALBUMS_DISLIKED -> {
            val albums = loadAutoHomeAlbums(context, database, category, queueAction = true).associateBy(Album::id)
            loadHomeLibraryGroupItems(
                albums.keys.toList(), database.songAlbumMapTable::songsForHomeAlbums, ::isDeviceAlbumId,
                loadDeviceGroups = { context.scanDeviceLibrary().albumSongIds },
            ) { id, song ->
                AutoCollectionTrack(song, AutoCollectionSource(albums.getValue(id)), playbackAlbum = !isDeviceAlbumId(id))
            }.filter { eligible(it.song, base == AutoSessionConstants.ID_ALBUMS_DISLIKED) }
        }
        AutoSessionConstants.ID_ARTISTS_LIBRARY, AutoSessionConstants.ID_ARTISTS_HISTORY, AutoSessionConstants.ID_ARTISTS_FAVORITES,
        AutoSessionConstants.ID_ARTISTS_DISLIKED -> {
            val artists = loadAutoHomeArtists(context, database, category).associateBy(Artist::id)
            loadHomeLibraryGroupItems(
                artists.keys.toList(), database.songArtistMapTable::songsForHomeArtists, ::isDeviceArtistId,
                loadDeviceGroups = { context.scanDeviceLibrary().artistSongIds },
            ) { id, song ->
                AutoCollectionTrack(song, AutoCollectionSource(artists.getValue(id)))
            }.filter { eligible(it.song, base == AutoSessionConstants.ID_ARTISTS_DISLIKED) }
        }
        else -> {
            val deviceIds = if (category == AutoSessionConstants.ID_PLAYLISTS_ON_DEVICE) {
                context.scanDeviceLibrary().songIds
            } else null
            val playlists = loadAutoLibraryPlaylists(context, database, category, deviceIds).storedPreviews()
            val sources = playlists.associate { it.playlist.id to it.playlist }
            loadHomeParentItems(sources.keys.toList(), database.songPlaylistMapTable::songsForHomePlaylists,
                include = { _, song -> eligible(song) && (deviceIds == null || (song.isLocal && song.id in deviceIds)) },
            ) { id, song ->
                val playlist = sources.getValue(id)
                AutoCollectionTrack(song, AutoCollectionSource(playlist), playlist.podcastEpisodeFallback())
            }
        }
    }
}

internal suspend fun AutoAccessPolicy.hasPlayableCollectionTrack(tracks: List<AutoCollectionTrack>, parentId: String): Boolean =
    tracks.isNotEmpty() && eligible(tracks.map { MediaItem.Builder().setMediaId(it.song.id).build() }, parentId).isNotEmpty()
