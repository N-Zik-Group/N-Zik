package app.n_zik.android.feature.library.albums.screen.details

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.accounts.isYouTubeSyncEnabled
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.DualIcon
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.data.database.Database
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.sync.showFavoriteChange
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.settings.options.DislikeMode
import app.n_zik.android.data.settings.options.SyncDirection
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.excludeDislikedAlbumsKey
import app.n_zik.android.data.sync.getSyncDirection
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.syncPushAlbumBookmarkKey
import app.n_zik.innertube.YtMusic

@Composable
fun AlbumBookmark(
    albumId: String,
    localOnly: Boolean = false,
): MenuIcon = object : MenuIcon, Descriptive, DualIcon {
    val preview = LocalThemePreview.current
    val likeState by remember(albumId, preview) {
        if (preview != null) flowOf(null) else Database.albumTable.likeState( albumId )
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)

    val album by remember(albumId, preview) {
        if (preview != null) flowOf(null) else Database.albumTable.findById( albumId )
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)

    val showDisliked = rememberPreference(excludeDislikedAlbumsKey, DislikeMode.Enabled).value.isEnabled

    override val iconId: Int = when(likeState) {
        true -> R.drawable.bookmark
        false -> R.drawable.bookmark_slash
        null -> R.drawable.bookmark_outline
    }
    override val secondIconId: Int = R.drawable.bookmark_outline
    override var isFirstIcon: Boolean = likeState != null
    override val messageId: Int = R.string.album_action_bookmark
    override val color: Color
        @Composable
        get() = when(likeState) {
            true -> colorPalette().accent
            false -> colorPalette().red
            null -> colorPalette().text
        }
    override val menuIconTitle: String
        @Composable
        get() = stringResource( messageId )

    override fun onShortClick() {
        NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
            val previousState = likeState
            val pushAlbumBookmark = appContext().preferences.getBoolean(syncPushAlbumBookmarkKey, false)
            val syncDir = getSyncDirection()
            val cachedAlbumFetch = Database.albumTable.findByIdDirect(albumId)?.lastFetch
            val changed = try {
                if (showDisliked) Database.albumTable.rotateLikeState(albumId)
                else Database.albumTable.toggleBookmark(albumId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("AlbumBookmark").w(error, "Unable to update the album bookmark")
                0
            }
            if (changed == 0) {
                Toaster.e(R.string.library_collection_favorites_update_failed)
                return@launch
            }
            var remoteSyncFailed = false
            // Only sync to YouTube if NOT disliked (dislike is local only)
            if (!localOnly && previousState != false && isYouTubeSyncEnabled() && pushAlbumBookmark && syncDir != SyncDirection.YT_TO_APP) {
                val playlistId = album?.shareUrl
                    ?.substringAfter("list=")
                    ?.takeIf { it.isNotBlank() }
                if (playlistId != null) {
                    remoteSyncFailed = if (!isNetworkConnected(appContext())) {
                        true
                    } else {
                        val remote = if (previousState == true) YtMusic.removelikePlaylistOrAlbum(playlistId)
                            else YtMusic.likePlaylistOrAlbum(playlistId)
                        val error = remote.exceptionOrNull()
                        if (error is CancellationException) throw error
                        error != null
                    }
                }
            }
            if (!localOnly && Database.albumTable.isBookmarked(albumId).first()) {
                MyDownloadHelper.downloadBookmarkedAlbum(appContext(), albumId, cachedAlbumFetch)
            }
            val newState = if (showDisliked) {
                when(previousState) {
                    true -> false // bookmarked → disliked
                    false -> null // disliked → neutral
                    null -> true  // neutral → bookmarked
                }
            } else {
                when(previousState) {
                    true -> null  // bookmarked → neutral
                    false -> true // disliked → bookmarked
                    null -> true  // neutral → bookmarked
                }
            }
            if (remoteSyncFailed) Toaster.w(R.string.library_collection_favorites_sync_failed)
            else showFavoriteChange(previousState, newState, album?.title)
        }
    }
}
