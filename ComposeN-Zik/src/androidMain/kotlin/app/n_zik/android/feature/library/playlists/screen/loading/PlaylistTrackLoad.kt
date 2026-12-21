package app.n_zik.android.feature.library.playlists.screen.loading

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

import app.n_zik.android.feature.settings.components.appearance.preview.rendering.themePreviewOnlinePlaylist
import app.n_zik.android.design.state.persist.persist
import app.n_zik.android.data.youtube.playlist.MIX_CONTINUATION_BATCH_SIZE
import app.n_zik.android.data.youtube.playlist.PlaylistBrowseCache
import app.n_zik.android.data.youtube.playlist.PlaylistBrowseScope
import app.n_zik.android.data.youtube.playlist.PlaylistContinuationStop
import app.n_zik.android.data.youtube.playlist.hasDeclaredShortfall
import app.n_zik.android.data.youtube.playlist.loadPlaylistContinuations
import app.n_zik.android.data.youtube.playlist.loadPlaylistFirstPage
import app.n_zik.android.data.youtube.playlist.loadPublicPlaylistFallback
import app.n_zik.android.data.youtube.playlist.shouldTryPublicFallback
import app.n_zik.android.data.youtube.playlist.useCompatiblePublicTracks
import app.n_zik.android.data.youtube.playlist.withCurrentPlaylistBrowse
import app.n_zik.innertube.requests.playlist.PlaylistPage

internal class PlaylistTrackLoad(
    val page: PlaylistPage?,
    val latestPage: () -> PlaylistPage?,
    val initialPlaylistDetails: State<PlaylistPage?>,
    val initialLoadFailed: State<Boolean>,
    val continuationLoading: State<Boolean>,
    val loadedEntries: Int,
    val checkedAlternativeEntries: Int?,
    val continuationStop: PlaylistContinuationStop?,
    val retry: () -> Unit,
)

@Composable
internal fun rememberPlaylistTrackLoad(
    browseId: String,
    browseScope: PlaylistBrowseScope?,
    isPreview: Boolean,
    isMix: Boolean,
    ownsBrowse: () -> Boolean,
    browseParams: String? = null,
): PlaylistTrackLoad {
    val sourceKey = browseParams?.let { "$browseId/$it" } ?: browseId
    var cachedBrowse by persist<PlaylistBrowseCache>("playlist/$sourceKey/scopedPage")
    val currentBrowse = cachedBrowse?.forScope(browseScope)
    val initialPlaylistDetails = remember(browseId, browseScope) { mutableStateOf<PlaylistPage?>(null) }
    val initialLoadFailed = remember(browseId, browseScope) { mutableStateOf(false) }
    val continuationLoading = remember(browseId, browseScope) {
        mutableStateOf(!isMix && currentBrowse?.shouldResumeOnEntry(isMix = false) == true)
    }
    var retryLoad by remember(browseId, browseScope) { mutableIntStateOf(0) }
    var checkingAlternative by remember(browseId, browseScope) { mutableStateOf(false) }

    LaunchedEffect(browseId, browseScope, retryLoad, isPreview) {
        if (isPreview) {
            val demo = themePreviewOnlinePlaylist()
            cachedBrowse = PlaylistBrowseCache(null, demo, finalized = true)
            return@LaunchedEffect
        }
        val scope = browseScope ?: return@LaunchedEffect
        if (currentBrowse?.finalized == true || retryLoad == 0 && currentBrowse?.shouldResumeOnEntry(isMix) == false) {
            return@LaunchedEffect
        }

        initialLoadFailed.value = false
        try {
            val firstPage = currentBrowse?.page ?: withCurrentPlaylistBrowse(ownsBrowse) {
                loadPlaylistFirstPage(browseId, allowGuestMixFallback = isMix, browseParams = browseParams)
            }.getOrElse { error ->
                if (error is CancellationException) throw error
                Timber.tag("PlaylistSongList").w("Unable to load playlist tracks (%s)", error.javaClass.simpleName)
                initialLoadFailed.value = true
                return@LaunchedEffect
            }
            if (!ownsBrowse()) return@LaunchedEffect
            initialPlaylistDetails.value = firstPage
            val mixBatchVisible = currentBrowse?.mixBatchVisible == true
            val completedTokens = currentBrowse?.completedTokens.orEmpty().toMutableSet()
            var webProgress = currentBrowse?.webProgress
            var stop: PlaylistContinuationStop? = null
            var primary = firstPage
            continuationLoading.value = firstPage.songsContinuation != null || firstPage.shouldTryPublicFallback
            cachedBrowse = PlaylistBrowseCache(scope, firstPage, completedTokens.toSet(), webProgress,
                mixBatchVisible = mixBatchVisible)

            if (firstPage.songsContinuation != null) {
                primary = loadPlaylistContinuations(
                    firstPage,
                    maxPages = if (isMix) MIX_CONTINUATION_BATCH_SIZE else null,
                    completedTokens = completedTokens,
                    onIncomplete = { stop = it },
                    onCheckpoint = if (isMix && mixBatchVisible) null else { checkpoint ->
                        cachedBrowse = PlaylistBrowseCache(scope, checkpoint, completedTokens.toSet(), webProgress,
                            mixBatchVisible = mixBatchVisible)
                    },
                    requestAllowed = ownsBrowse,
                )
            }
            var page = primary
            if (!isMix && primary.shouldTryPublicFallback) {
                checkingAlternative = true
                page = loadPublicPlaylistFallback(
                    browseId = browseId,
                    primary = primary,
                    saved = webProgress,
                    requestAllowed = ownsBrowse,
                    onProgress = { progress ->
                        webProgress = progress
                        cachedBrowse = PlaylistBrowseCache(scope, primary, completedTokens.toSet(), progress)
                    },
                    onIncomplete = { stop = it },
                )
            }
            if (!ownsBrowse()) return@LaunchedEffect
            if (stop == null && !isMix && page.hasDeclaredShortfall) stop = PlaylistContinuationStop.DeclaredShortfall
            val finalized = stop != PlaylistContinuationStop.RequestFailed && stop != PlaylistContinuationStop.PageLimit
            // Retry WEB with its own checkpoint and the original Music ordering.
            val cachedPage = if (!finalized && webProgress != null) primary else page
            cachedBrowse = PlaylistBrowseCache(scope, cachedPage, completedTokens.toSet(), webProgress, stop, finalized)
        } finally {
            checkingAlternative = false
            continuationLoading.value = false
        }
    }

    return PlaylistTrackLoad(
        currentBrowse.visiblePlaylistPage(isMix, continuationLoading.value),
        { cachedBrowse?.forScope(browseScope).visiblePlaylistPage(isMix, continuationLoading.value) },
        initialPlaylistDetails,
        initialLoadFailed,
        continuationLoading,
        currentBrowse?.loadedEntries ?: 0,
        if (checkingAlternative) currentBrowse?.webProgress?.loadedEntries ?: 0 else null,
        currentBrowse?.stop,
        retry = {
            if (!isMix) continuationLoading.value = true
            retryLoad++
        },
    )
}

internal fun PlaylistBrowseCache?.visiblePlaylistPage(isMix: Boolean, loading: Boolean): PlaylistPage? {
    if (this == null || (loading && (!isMix || !mixBatchVisible))) return null
    return if (finalized) page else webProgress?.let(page::useCompatiblePublicTracks) ?: page
}
