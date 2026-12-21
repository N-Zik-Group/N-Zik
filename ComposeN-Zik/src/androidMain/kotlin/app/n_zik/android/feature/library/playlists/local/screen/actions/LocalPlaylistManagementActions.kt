package app.n_zik.android.feature.library.playlists.local.screen.actions

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.navigation.NavController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.presence.RenderAboveMenu
import app.n_zik.android.feature.library.playlists.dialog.ChangePlaylistBrowseIdDialog
import app.n_zik.android.feature.library.playlists.dialog.ChangePlaylistCoverDialog
import app.n_zik.android.feature.library.playlists.dialog.RenamePlaylistAuthorDialog
import app.n_zik.android.feature.library.playlists.dialog.RenamePlaylistDialog
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.feature.library.playlists.components.launchSavedPlaylistBookmarkToggle
import app.n_zik.android.feature.podcast.components.launchSavedPodcastBookmarkToggle
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewSession
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.data.database.mappings.canBookmarkPlaylist
import app.n_zik.android.data.database.mappings.isPlaylistBookmarked
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.findPlaylistThumbnail
import app.n_zik.android.data.profiles.storage.playlistThumbnailProfile
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.models.Playlist
import app.n_zik.android.design.menu.actions.Bookmark
import app.n_zik.android.design.items.Playlist
import app.n_zik.android.design.menu.actions.ResetThumbnail
import app.n_zik.android.design.menu.actions.ThumbnailPicker
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.feature.library.playlists.actions.resetPlaylistThumbnail

@Composable
internal fun rememberLocalPlaylistBookmark(
    context: Context,
    playlistId: Long,
    playlist: Playlist?,
    forceShimmer: Boolean,
    coroutineScope: CoroutineScope,
    navController: NavController,
): Button {
    var bookmarkPending by remember(playlistId) { mutableStateOf(false) }
    return Bookmark(isBookmarked = isPlaylistBookmarked(playlist), enabled = !forceShimmer && !bookmarkPending) {
        val target = playlist ?: return@Bookmark
        val browseId = target.browseId ?: return@Bookmark
        if (bookmarkPending || !canBookmarkPlaylist(target)) return@Bookmark
        bookmarkPending = true
        if (launchSavedPodcastBookmarkToggle(
                target, coroutineScope,
                onRemoved = { navController.popBackStack() },
                onExistingImport = { NavRoutes.podcast.navigateHere(navController, browseId) },
                onFinished = { bookmarkPending = false },
            )) return@Bookmark
        launchSavedPlaylistBookmarkToggle(context, target, browseId) {
            bookmarkPending = false
        }
    }
}

internal class LocalPlaylistCoverActions(
    private val changePlaylistCover: ChangePlaylistCoverDialog,
    val thumbnailPicker: Button,
    val resetThumbnail: Button,
) {
    @Composable fun Render() = changePlaylistCover.Render()
}

@Composable
internal fun rememberLocalPlaylistCoverActions(
    context: Context,
    playlistId: Long,
    playlist: Playlist?,
    preview: ThemePreviewSession?,
    profileOwner: ProfileStorageIdentity?,
    thumbnailUrl: MutableState<String>,
    coroutineScope: CoroutineScope,
): LocalPlaylistCoverActions {
    val changePlaylistCover = ChangePlaylistCoverDialog(
        getPlaylistId = { playlistId.takeIf { playlist?.id == it } },
        getThumbnail = { thumbnailUrl.value.takeIf(String::isNotBlank) },
        setThumbnail = { thumbnailUrl.value = it },
    )
    val thumbnailPicker = ThumbnailPicker { changePlaylistCover.showDialog() }

    val resetThumbnail = ResetThumbnail {
        if (thumbnailUrl.value.isEmpty()) {
            Toaster.w( R.string.thumbnail_empty )
        } else if (profileOwner != null && playlist?.id == playlistId && preview == null) {
            coroutineScope.launch {
                if (resetPlaylistThumbnail(context, profileOwner, playlistId)) {
                    Toaster.s(R.string.thumbnail_remove_success)
                    thumbnailUrl.value = ""
                } else {
                    Toaster.e(R.string.thumbnail_remove_failed)
                }
            }
        }
    }
    return LocalPlaylistCoverActions(changePlaylistCover, thumbnailPicker, resetThumbnail)
}

@Composable
internal fun LoadLocalPlaylistCover(
    context: Context,
    playlistId: Long,
    preview: ThemePreviewSession?,
    thumbnailUrl: MutableState<String>,
) {
    val thumbnailProfile = playlistThumbnailProfile(context)
    LaunchedEffect(playlistId, thumbnailProfile, preview) {
        if (preview != null) return@LaunchedEffect
        thumbnailUrl.value = withContext(NzikDispatchers.DATA) {
            findPlaylistThumbnail(context, playlistId, thumbnailProfile)?.toURI()?.toString().orEmpty()
        }
    }
}

internal class LocalPlaylistMetadataActions(
    val renameDialog: RenamePlaylistDialog,
    val renameAuthorDialog: RenamePlaylistAuthorDialog,
    val changeBrowseIdDialog: ChangePlaylistBrowseIdDialog,
) {
    @Composable
    fun Render(menuState: MenuState) {
        renameDialog.RenderAboveMenu(menuState)
        renameAuthorDialog.RenderAboveMenu(menuState)
        changeBrowseIdDialog.RenderAboveMenu(menuState)
    }
}

@Composable
internal fun rememberLocalPlaylistMetadataActions(playlist: () -> Playlist?): LocalPlaylistMetadataActions =
    LocalPlaylistMetadataActions(
        RenamePlaylistDialog(playlist),
        RenamePlaylistAuthorDialog(playlist),
        ChangePlaylistBrowseIdDialog(getPlaylist = playlist),
    )
