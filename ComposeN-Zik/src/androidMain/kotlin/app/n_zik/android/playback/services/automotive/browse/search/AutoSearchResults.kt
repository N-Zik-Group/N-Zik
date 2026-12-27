package app.n_zik.android.playback.services.automotive.browse.search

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

import app.n_zik.android.playback.services.automotive.artwork.AutoCardArtwork
import app.n_zik.android.playback.services.automotive.browse.handlers.autoSearchCategories
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.playback.services.automotive.browse.AutoBrowseTree
import app.n_zik.android.playback.services.automotive.browse.pagination.PaginationHelper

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
        browseTree.clearCache()
        session.notifySearchResultChanged(browser, query, autoSearchCategories(context, query, isOnline()).size, params)
        return Futures.immediateFuture(LibraryResult.ofVoid(params))
    }

    fun results(
        query: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        if (page < 0 || pageSize <= 0) return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
        return synchronized(selectionRequestLock) {
            val profile = getActiveProfile(context)
            val results = PaginationHelper.slice(autoSearchCategories(context, query, isOnline()), page, pageSize)
            browseTree.retainFolders(results, profile)
            val rows = AutoCardArtwork.browserRows(context, profile, results, nativeIcons = true)
            Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(rows), params))
        }
    }
}
