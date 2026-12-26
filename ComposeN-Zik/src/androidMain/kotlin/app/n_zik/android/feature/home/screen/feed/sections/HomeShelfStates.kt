package app.n_zik.android.feature.home.screen.feed.sections

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle

import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.database.state.BookmarkStateManager
import app.n_zik.android.data.database.state.LikeStateManager
import app.n_zik.android.data.database.state.PlaylistStateManager
import app.n_zik.innertube.Innertube

internal data class MixedShelfKeys(
    val albums: List<String>,
    val artists: List<String>,
    val playlists: List<String>,
    val videos: List<String>,
)

internal fun mixedShelfKeys(items: List<Innertube.Item?>): MixedShelfKeys {
    val albums = mutableListOf<String>()
    val artists = mutableListOf<String>()
    val playlists = mutableListOf<String>()
    val videos = mutableListOf<String>()
    for (item in items) {
        when (item) {
            is Innertube.AlbumItem -> albums.add(item.key)
            is Innertube.ArtistItem -> artists.add(item.key)
            is Innertube.PlaylistItem -> playlists.add(item.key)
            is Innertube.VideoItem -> videos.add(item.key)
            is Innertube.SongItem, null -> Unit
        }
    }
    return MixedShelfKeys(albums, artists, playlists, videos)
}

// Keep the State handles so only visible cards reading a changed map have to recompose.
@Stable
internal class MixedShelfStates(
    val albums: State<Map<String, Boolean?>>,
    val artists: State<Map<String, Boolean?>>,
    val playlists: State<Map<String, Boolean>>,
    val videoLikes: State<Map<String, Boolean?>>,
)

@Composable
internal fun rememberMixedShelfStates(items: List<Innertube.Item?>): MixedShelfStates {
    val keys = remember(items) { mixedShelfKeys(items) }
    val albums = remember(keys.albums) {
        BookmarkStateManager.getAlbumBookmarkStates(keys.albums)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    val artists = remember(keys.artists) {
        BookmarkStateManager.getArtistBookmarkStates(keys.artists)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    val playlists = remember(keys.playlists) {
        BookmarkStateManager.getPlaylistBookmarkStates(keys.playlists)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    val videoLikes = remember(keys.videos) {
        LikeStateManager.getLikeStates(keys.videos)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    return remember(albums, artists, playlists, videoLikes) {
        MixedShelfStates(albums, artists, playlists, videoLikes)
    }
}

@Stable
internal class SongShelfStates(
    val likes: State<Map<String, Boolean?>>,
    val membership: State<Map<String, Boolean>>,
)

@Composable
internal fun rememberSongShelfStates(ids: List<String>): SongShelfStates {
    val likes = remember(ids) {
        LikeStateManager.getLikeStates(ids)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    val membership = remember(ids) {
        PlaylistStateManager.getPlaylistStates(ids)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    return remember(likes, membership) { SongShelfStates(likes, membership) }
}
