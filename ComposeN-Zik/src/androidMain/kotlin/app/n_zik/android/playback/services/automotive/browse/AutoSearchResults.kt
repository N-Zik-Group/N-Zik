package app.n_zik.android.playback.services.automotive.browse

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import timber.log.Timber

import app.n_zik.android.playback.services.automotive.browse.handlers.autoSearchCategories
import app.n_zik.android.utils.getActiveProfile

@UnstableApi
internal class AutoSearchResults(
    private val context: Context,
    private val browseTree: AutoBrowseTree,
    private val selectionRequestLock: Any,
    private val isOnline: () -> Boolean,
) {
    fun search(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> {
        if (!isOnline()) return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_NOT_SUPPORTED))
        Timber.tag("AutoSessionCallback").d("onSearch: $query")
        browseTree.clearCache()
        session.notifySearchResultChanged(browser, query, autoSearchCategories(context, query).size, params)
        return Futures.immediateFuture(LibraryResult.ofVoid(params))
    }

    fun results(
        query: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        if (page < 0 || pageSize <= 0) return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
        if (!isOnline()) return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.of(), params))
        return synchronized(selectionRequestLock) {
            val profile = getActiveProfile(context)
            val results = PaginationHelper.slice(autoSearchCategories(context, query), page, pageSize)
            browseTree.retainFolders(results, profile)
            Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(results), params))
        }
    }
}
