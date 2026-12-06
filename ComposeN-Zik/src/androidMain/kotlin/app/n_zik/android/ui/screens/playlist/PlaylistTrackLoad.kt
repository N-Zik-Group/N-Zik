package app.n_zik.android.ui.screens.playlist

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import timber.log.Timber

import app.n_zik.android.components.settings.appearance.preview.themePreviewOnlinePlaylist
import app.n_zik.android.compose.persist.persist
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.PlaylistPage

internal class PlaylistTrackLoad(
    val page: PlaylistPage?,
    val initialPlaylistDetails: State<PlaylistPage?>,
    val loadedSongsCount: State<Int>,
    val initialLoadFailed: State<Boolean>,
    val continuationLoading: State<Boolean>,
    val continuationStop: State<PlaylistContinuationStop?>,
    val retry: () -> Unit,
)

@Composable
internal fun rememberPlaylistTrackLoad(
    browseId: String,
    browseScope: PlaylistBrowseScope?,
    isPreview: Boolean,
    isMix: Boolean,
    parentalControlEnabled: State<Boolean>,
    ownsBrowse: () -> Boolean,
): PlaylistTrackLoad {
    var cachedBrowse by persist<PlaylistBrowseCache>("playlist/$browseId/scopedPage")
    val currentBrowse = cachedBrowse?.forScope(browseScope)
    val playlistPage = currentBrowse?.page
    val initialPlaylistDetails = remember(browseId) { mutableStateOf<PlaylistPage?>(null) }
    val loadedSongsCount = remember(browseId) { mutableIntStateOf(0) }
    val initialLoadFailed = remember(browseId) { mutableStateOf(false) }
    val continuationLoading = remember(browseId) { mutableStateOf(false) }
    val continuationStop = remember(browseId) { mutableStateOf<PlaylistContinuationStop?>(null) }
    var retryLoad by remember(browseId) { mutableIntStateOf(0) }

    LaunchedEffect(browseId, browseScope, retryLoad) {
        if (isPreview) {
            val demo = themePreviewOnlinePlaylist()
            cachedBrowse = PlaylistBrowseCache(null, demo)
            loadedSongsCount.value = demo.songs.size
            return@LaunchedEffect
        }
        val scope = browseScope ?: return@LaunchedEffect
        val cachedPage = playlistPage
        if (cachedPage != null && cachedPage.songsContinuation == null) return@LaunchedEffect

        initialLoadFailed.value = false
        try {
            val firstPage = cachedPage ?: withCurrentPlaylistBrowse(ownsBrowse) {
                loadPlaylistFirstPage(browseId, allowGuestMixFallback = isMix)
            }.getOrElse { error ->
                if (error is CancellationException) throw error
                Timber.tag("PlaylistSongList").w(error, "Unable to load playlist tracks")
                initialLoadFailed.value = true
                return@LaunchedEffect
            }

            if (!ownsBrowse()) return@LaunchedEffect
            initialPlaylistDetails.value = firstPage
            val loadedKeys = mutableSetOf<String>()
            val showProgress: (List<Innertube.SongItem>) -> Unit = { songs ->
                songs.forEach { song ->
                    if (!parentalControlEnabled.value || !song.explicit) loadedKeys.add(song.key)
                }
                loadedSongsCount.value = loadedKeys.size
            }
            showProgress(firstPage.songs)
            continuationLoading.value = firstPage.songsContinuation != null
            continuationStop.value = null
            val completedTokens = currentBrowse?.completedMixTokens.orEmpty().toMutableSet()
            if (isMix) cachedBrowse = PlaylistBrowseCache(scope, firstPage, completedTokens.toSet())
            val page = loadPlaylistContinuations(
                firstPage,
                maxPages = if (isMix) MIX_CONTINUATION_BATCH_SIZE else PLAYLIST_CONTINUATION_LIMIT,
                completedTokens = completedTokens,
                onIncomplete = { continuationStop.value = it },
                onSongsLoaded = showProgress,
                requestAllowed = ownsBrowse,
            )
            if (ownsBrowse()) {
                cachedBrowse = PlaylistBrowseCache(scope, page, if (isMix) completedTokens.toSet() else emptySet())
            }
        } finally {
            continuationLoading.value = false
        }
    }

    return PlaylistTrackLoad(
        playlistPage,
        initialPlaylistDetails,
        loadedSongsCount,
        initialLoadFailed,
        continuationLoading,
        continuationStop,
        retry = { retryLoad++ },
    )
}
