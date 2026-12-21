package app.n_zik.android.playback.services.automotive.session.selection

import androidx.media3.common.MediaItem
import kotlinx.coroutines.flow.first

import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.podcastSourceBrowseId
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Playlist
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.browse.home.HOME_GROUP
import app.n_zik.android.playback.services.automotive.browse.home.HOME_MOOD
import app.n_zik.android.playback.services.automotive.browse.handlers.autoOriginParent
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.core.media.hasHistorySource
import app.n_zik.android.core.media.withHistorySource

internal class AutoCollectionSource(
    private val type: String,
    val id: String,
    val title: String?,
    private val thumbnail: String? = null,
) {
    constructor(album: Album) : this("album", album.id, album.cleanTitle(), album.thumbnailUrl)
    constructor(artist: Artist) : this("artist", artist.id, artist.cleanName(), artist.thumbnailUrl)
    constructor(playlist: Playlist) : this("playlist", playlist.id.toString(), playlist.cleanName())

    fun tag(item: MediaItem): MediaItem =
        if (title == null && thumbnail == null && item.hasHistorySource(type, id)) item
        else item.withHistorySource(type, id, title, thumbnail)
}

internal suspend fun autoCollectionSource(database: Database, parentId: String): AutoCollectionSource? {
    val token = parentId.substringAfter('/', "").substringBefore('/').takeIf(String::isNotBlank) ?: return null
    val group = if (parentId.substringBefore('/') == PlayerServiceModern.PLAYLIST) {
        AutoMediaIdContract.deviceGroupFromAction(token)
    } else null
    val id = if (group == null) token else group.substringAfter('/', "").takeIf(String::isNotBlank) ?: return null
    return when ((group ?: parentId).substringBefore('/')) {
        PlayerServiceModern.ALBUM, AutoSessionConstants.ID_ALBUMS_ONDEVICE, AutoSessionConstants.ID_ALBUMS_LIBRARY ->
            database.albumTable.findByIdDirect(id)?.let(::AutoCollectionSource) ?: AutoCollectionSource("album", id, null)
        PlayerServiceModern.ARTIST, AutoSessionConstants.ID_ARTISTS_ONDEVICE, AutoSessionConstants.ID_ARTISTS_LIBRARY ->
            database.artistTable.findByIdDirect(id)?.let(::AutoCollectionSource) ?: AutoCollectionSource("artist", id, null)
        PlayerServiceModern.PLAYLIST, AutoSessionConstants.ID_PLAYLISTS_LOCAL -> {
            val localId = id.toLongOrNull() ?: AutoMediaIdContract.devicePlaylistFromAction(id)
            when {
                localId != null -> database.playlistTable.findById(localId).first()?.let(::AutoCollectionSource)
                id in builtInPlaylists -> null
                podcastSourceBrowseId(id) != null -> AutoCollectionSource("podcast", id.removePrefix(MODIFIED_PREFIX), null)
                else -> AutoCollectionSource("youtubePlaylist", id.removePrefix(MODIFIED_PREFIX), null)
            }
        }
        else -> null
    }
}

internal fun MediaItem.withAutoOrigin(
    parentId: String,
    online: Boolean,
    homeGroup: String? = mediaMetadata.extras?.getString(HOME_GROUP),
): MediaItem {
    val root = parentId.substringBefore('/')
    val category = if (root == PlayerServiceModern.PLAYLIST) {
        parentId.substringAfter('/', "").substringBefore('/')
    } else autoOriginParent(root)
    val surface = when (category) {
        AutoSessionConstants.ID_QUICK_PICKS -> when (homeGroup?.substringBefore(':')) {
            null, "tips" -> PlaybackSurface.QuickPicks
            "charts" -> PlaybackSurface.Charts
            "history" -> PlaybackSurface.History
            "my_top" -> PlaybackSurface.Top
            "moods", "moods_genres" -> PlaybackSurface.Moods
            else -> PlaybackSurface.Home
        }
        AutoSessionConstants.ID_SEARCH_SONGS, AutoSessionConstants.ID_SEARCH_VIDEOS, PlayerServiceModern.SEARCHED ->
            if (online) PlaybackSurface.OnlineSearch else PlaybackSurface.LocalSearch
        AutoSessionConstants.ID_SONGS_FAVORITES, AutoSessionConstants.ID_FAVORITES ->
            return withHistorySource("favorites", null, null).fromSurface(PlaybackSurface.Songs)
        AutoSessionConstants.ID_SONGS_ALL, PlayerServiceModern.SONG -> PlaybackSurface.Songs
        AutoSessionConstants.ID_SONGS_DOWNLOADED, AutoSessionConstants.ID_DOWNLOADED -> PlaybackSurface.Downloads
        AutoSessionConstants.ID_SONGS_CACHED, AutoSessionConstants.ID_CACHED -> PlaybackSurface.Cached
        AutoSessionConstants.ID_SONGS_DISLIKED -> PlaybackSurface.Disliked
        AutoSessionConstants.ID_SONGS_TOP, AutoSessionConstants.ID_TOP -> PlaybackSurface.Top
        AutoSessionConstants.ID_SONGS_HISTORY -> PlaybackSurface.History
        AutoSessionConstants.ID_SONGS_DEVICE_FOLDERS, AutoSessionConstants.ID_SONGS_ONDEVICE,
        AutoSessionConstants.ID_ONDEVICE -> PlaybackSurface.Device
        else -> if (parentId.startsWith(HOME_MOOD)) PlaybackSurface.Moods else return this
    }
    return fromSurface(surface)
}

private val builtInPlaylists = setOf(
    AutoSessionConstants.ID_FAVORITES,
    AutoSessionConstants.ID_CACHED,
    AutoSessionConstants.ID_TOP,
    AutoSessionConstants.ID_ONDEVICE,
    AutoSessionConstants.ID_DOWNLOADED,
)
