package app.n_zik.android.feature.library.playlists.screen.loading

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import timber.log.Timber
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
import app.n_zik.android.design.state.persist.persist
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.themePreviewOnlinePlaylist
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
        if (currentBrowse.shouldSkipLoad(retryLoad, isMix)) return@LaunchedEffect

        initialLoadFailed.value = false
        try {
            val firstPage = currentBrowse?.page ?: firstPlaylistPage(browseId, isMix, browseParams, ownsBrowse)
            if (firstPage == null) {
                initialLoadFailed.value = true
                return@LaunchedEffect
            }
            if (!ownsBrowse()) return@LaunchedEffect
            initialPlaylistDetails.value = firstPage
            val load = PlaylistPageLoad(scope, currentBrowse, isMix, ownsBrowse) { cachedBrowse = it }
            load.resume(firstPage, browseId, continuationLoading) { checkingAlternative = true }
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
        currentBrowse.alternativeCount(checkingAlternative),
        currentBrowse?.stop,
        retry = {
            if (!isMix) continuationLoading.value = true
            retryLoad++
        },
    )
}

private fun PlaylistBrowseCache?.shouldSkipLoad(retryLoad: Int, isMix: Boolean) =
    this?.finalized == true || retryLoad == 0 && this?.shouldResumeOnEntry(isMix) == false

private fun PlaylistBrowseCache?.alternativeCount(checking: Boolean): Int? =
    if (checking) this?.webProgress?.loadedEntries ?: 0 else null

private suspend fun firstPlaylistPage(
    browseId: String,
    isMix: Boolean,
    browseParams: String?,
    ownsBrowse: () -> Boolean,
): PlaylistPage? = withCurrentPlaylistBrowse(ownsBrowse) {
    loadPlaylistFirstPage(browseId, allowGuestMixFallback = isMix, browseParams = browseParams)
}.getOrElse { error ->
    if (error is CancellationException) throw error
    Timber.tag("PlaylistSongList").w("Unable to load playlist tracks (%s)", error.javaClass.simpleName)
    null
}

private class PlaylistPageLoad(
    private val scope: PlaylistBrowseScope,
    currentBrowse: PlaylistBrowseCache?,
    private val isMix: Boolean,
    private val ownsBrowse: () -> Boolean,
    private val cache: (PlaylistBrowseCache) -> Unit,
) {
    private val mixBatchVisible = currentBrowse?.mixBatchVisible == true
    private val completedTokens = currentBrowse?.completedTokens.orEmpty().toMutableSet()
    private var webProgress = currentBrowse?.webProgress
    private var stop: PlaylistContinuationStop? = null

    suspend fun resume(
        firstPage: PlaylistPage,
        browseId: String,
        continuationLoading: MutableState<Boolean>,
        onAlternative: () -> Unit,
    ) {
        continuationLoading.value = firstPage.songsContinuation != null || firstPage.shouldTryPublicFallback
        checkpoint(firstPage)
        val primary = continuePlaylist(firstPage)
        val page = if (!isMix && primary.shouldTryPublicFallback) {
            onAlternative()
            loadAlternative(browseId, primary)
        } else primary
        if (!ownsBrowse()) return
        finish(primary, page)
    }

    private fun checkpoint(page: PlaylistPage) {
        cache(PlaylistBrowseCache(scope, page, completedTokens.toSet(), webProgress, mixBatchVisible = mixBatchVisible))
    }

    private suspend fun continuePlaylist(firstPage: PlaylistPage): PlaylistPage {
        if (firstPage.songsContinuation == null) return firstPage
        return loadPlaylistContinuations(
            firstPage,
            maxPages = if (isMix) MIX_CONTINUATION_BATCH_SIZE else null,
            completedTokens = completedTokens,
            onIncomplete = { stop = it },
            onCheckpoint = if (isMix && mixBatchVisible) null else ::checkpoint,
            requestAllowed = ownsBrowse,
        )
    }

    private suspend fun loadAlternative(browseId: String, primary: PlaylistPage): PlaylistPage =
        loadPublicPlaylistFallback(
            browseId = browseId,
            primary = primary,
            saved = webProgress,
            requestAllowed = ownsBrowse,
            onProgress = { progress ->
                webProgress = progress
                cache(PlaylistBrowseCache(scope, primary, completedTokens.toSet(), progress))
            },
            onIncomplete = { stop = it },
        )

    private fun finish(primary: PlaylistPage, page: PlaylistPage) {
        if (stop == null && !isMix && page.hasDeclaredShortfall) stop = PlaylistContinuationStop.DeclaredShortfall
        val finalized = stop != PlaylistContinuationStop.RequestFailed && stop != PlaylistContinuationStop.PageLimit
        // Retry WEB with its own checkpoint and the original Music ordering.
        val cachedPage = if (!finalized && webProgress != null) primary else page
        cache(PlaylistBrowseCache(scope, cachedPage, completedTokens.toSet(), webProgress, stop, finalized))
    }
}

internal fun PlaylistBrowseCache?.visiblePlaylistPage(isMix: Boolean, loading: Boolean): PlaylistPage? {
    if (this == null || (loading && (!isMix || !mixBatchVisible))) return null
    return if (finalized) page else webProgress?.let(page::useCompatiblePublicTracks) ?: page
}
