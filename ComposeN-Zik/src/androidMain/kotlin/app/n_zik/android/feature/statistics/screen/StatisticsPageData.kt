package app.n_zik.android.feature.statistics.screen

import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

import app.n_zik.android.data.metadata.EXPLICIT_PREFIX
import app.n_zik.android.data.database.state.BookmarkStateManager
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.state.LikeStateManager
import app.n_zik.android.data.database.state.PlaylistStateManager
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.data.models.library.PlaylistPreview
import app.n_zik.android.models.Song
import app.n_zik.android.core.coroutines.NzikDispatchers

internal data class StatisticsPageData(
    val songResults: List<Song>?,
    val artistResults: List<Artist>?,
    val albumResults: List<Album>?,
    val playlistResults: List<PlaylistPreview>?,
    val totalPlayTimes: Long?,
    val distinctSongsPlayedCount: Int?,
    val likeStatesMap: Map<String, Boolean?>,
    val playlistStatesMap: Map<String, Boolean>,
    val downloadStatesMap: Map<String, DownloadedStateMedia>,
    val artistBookmarkStatesMap: Map<String, Boolean?>,
    val albumBookmarkStatesMap: Map<String, Boolean?>,
)

@OptIn(UnstableApi::class)
@Composable
internal fun collectStatisticsPageData(
    from: Long,
    limit: Int,
    parentalControlEnabled: Boolean,
): StatisticsPageData {
    val artistResults by remember(from, limit) {
        Database.eventTable
                .findArtistsMostPlayedBetween(
                    from = from,
                    limit = limit
                )
                .distinctUntilChanged()
    }.collectAsStateWithLifecycle<List<Artist>?>(null, context = NzikDispatchers.DATA)
    val albumResults by remember(from, limit) {
        Database.eventTable
                .findAlbumsMostPlayedBetween(
                    from = from,
                    limit = limit
                )
                .distinctUntilChanged()
    }.collectAsStateWithLifecycle<List<Album>?>(null, context = NzikDispatchers.DATA)
    val playlistResults by remember(from, limit) {
        Database.eventTable
                .findPlaylistMostPlayedBetweenAsPreview(
                    from = from,
                    limit = limit
                )
                .distinctUntilChanged()
    }.collectAsStateWithLifecycle<List<PlaylistPreview>?>(null, context = NzikDispatchers.DATA)
    val artists = artistResults.orEmpty()
    val albums = albumResults.orEmpty()
    val playlists = playlistResults.orEmpty()
    val totalPlayTimesFlow = remember(from) {
        Database.eventTable
            .getTotalPlayTimeBetween(from = from)
            .distinctUntilChanged()
    }
    val totalPlayTimes by totalPlayTimesFlow.collectAsStateWithLifecycle<Long?>(null, context = NzikDispatchers.DATA)

    val distinctSongsPlayedCountFlow = remember(from) {
        Database.eventTable
            .countDistinctSongsPlayedBetween(from = from)
            .distinctUntilChanged()
    }
    val distinctSongsPlayedCount by distinctSongsPlayedCountFlow.collectAsStateWithLifecycle<Int?>(null, context = NzikDispatchers.DATA)

    val songsWithLikeStates by remember(from, parentalControlEnabled, limit) {
        // Multiply in Long and cap to avoid Int overflow (Unlimited or large Custom values)
        val fetchLimit = (limit.toLong() *
            (if (parentalControlEnabled) 5L else 1L))
            .coerceAtMost(Int.MAX_VALUE.toLong())
            .toInt()
        Database.eventTable
            .findSongsMostPlayedBetween(
                from = from,
                limit = fetchLimit
            )
            .distinctUntilChanged()
            .map { list ->
                list.filter { !parentalControlEnabled || !it.title.startsWith(EXPLICIT_PREFIX, true) }
                    .take(limit)
            }
            .flatMapLatest { songsList ->
                val songIds = songsList.map { it.id }
                if (songIds.isEmpty()) {
                    flowOf(Pair(emptyList<Song>(), emptyMap<String, Boolean?>()))
                } else {
                    LikeStateManager.getLikeStates(songIds)
                        .map { likeMap -> Pair(songsList, likeMap) }
                }
            }
    }.collectAsStateWithLifecycle<Pair<List<Song>, Map<String, Boolean?>>?>(null, context = NzikDispatchers.DATA)

    val songs = songsWithLikeStates?.first.orEmpty()
    val songIds = remember(songs) { songs.map { it.id } }
    val playlistStatesMap by remember(songIds) {
        PlaylistStateManager.getPlaylistStates(songIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

    // Download state cache
    val downloadsMapState by MyDownloadHelper.visibleDownloads.collectAsStateWithLifecycle(initialValue = MyDownloadHelper.visibleDownloads.value, context = NzikDispatchers.DATA)
    val downloadedIds by remember {
        derivedStateOf {
            downloadsMapState.values
                .filter { it.state == Download.STATE_COMPLETED }
                .mapTo(HashSet()) { it.request.id }
        }
    }
    val downloadStatesMap by remember {
        derivedStateOf {
            songs.associate { song ->
                song.id to when {
                    song.id in downloadedIds -> DownloadedStateMedia.DOWNLOADED
                    else -> DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED
                }
            }
        }
    }

    val artistBookmarkIds = remember(artists) { artists.map { it.id } }
    val artistBookmarkStatesMap by remember(artistBookmarkIds) {
        BookmarkStateManager.getArtistBookmarkStates(artistBookmarkIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    val albumBookmarkIds = remember(albums) { albums.map { it.id } }
    val albumBookmarkStatesMap by remember(albumBookmarkIds) {
        BookmarkStateManager.getAlbumBookmarkStates(albumBookmarkIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    val playlistBookmarkIds = remember(playlists) { playlists.map { it.playlist.id.toString() } }
    @Suppress("UNUSED_VARIABLE")
    val playlistBookmarkStatesMap by remember(playlistBookmarkIds) {
        BookmarkStateManager.getPlaylistBookmarkStates(playlistBookmarkIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

    return StatisticsPageData(
        songResults = songsWithLikeStates?.first,
        artistResults = artistResults,
        albumResults = albumResults,
        playlistResults = playlistResults,
        totalPlayTimes = totalPlayTimes,
        distinctSongsPlayedCount = distinctSongsPlayedCount,
        likeStatesMap = songsWithLikeStates?.second.orEmpty(),
        playlistStatesMap = playlistStatesMap,
        downloadStatesMap = downloadStatesMap,
        artistBookmarkStatesMap = artistBookmarkStatesMap,
        albumBookmarkStatesMap = albumBookmarkStatesMap,
    )
}
