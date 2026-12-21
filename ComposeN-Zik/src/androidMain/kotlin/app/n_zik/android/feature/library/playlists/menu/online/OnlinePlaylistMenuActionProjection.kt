package app.n_zik.android.feature.library.playlists.menu.online

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import app.n_zik.android.R
import app.n_zik.android.design.menu.actions.openExternalMenuLink
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.menu.state.withMenuClick
import app.n_zik.android.app.navigation.tabs.toolbar.Clickable
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.data.database.mappings.PlaylistLinkKind
import app.n_zik.android.data.database.mappings.playlistLinkKind
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.models.Playlist
import app.n_zik.android.feature.library.playlists.menu.actions.OpenCollectionMenuAction
import app.n_zik.android.feature.library.playlists.menu.actions.PlaylistOwner
import app.n_zik.android.feature.library.playlists.menu.actions.playlistOwnerAction
import app.n_zik.android.feature.library.playlists.menu.actions.sourcePlaylistOwner

internal fun onlinePlaylistMenuSections(
    context: Context,
    navController: NavController,
    menuState: MenuState,
    sourceId: String,
    offlineMode: Boolean,
    ownsSource: () -> Boolean,
    localPlaylist: Playlist?,
    ownerChannel: PlaylistOwner?,
    displayAuthor: String?,
    shareUrl: String?,
    hasSongs: Boolean,
    playbackActions: List<MenuIcon>,
    addToPlaylist: MenuIcon,
    downloadAll: MenuIcon,
    deleteAll: MenuIcon,
    rename: MenuIcon,
    renameAuthor: MenuIcon,
    changePlaylistId: MenuIcon,
    youtubeEditor: MenuIcon?,
): List<OnlinePlaylistMenuSection> {
    val navigationActions = buildList<MenuIcon> {
        if (!offlineMode) {
            val openSource = OpenCollectionMenuAction(navController, menuState, sourceId, R.drawable.open, useExactSource = true)
            add(
                openSource.withMenuClick(
                    enabledWhen = { ownsSource() && !OfflineMode.enabled(context) },
                    onClick = openSource::onShortClick,
                ),
            )
        }
        val savedOwner = localPlaylist?.sourcePlaylistOwner()
        val sourceOwner = ownerChannel?.takeIf { !it.endpoint?.browseId.isNullOrBlank() }
        val displayOwner = displayAuthor?.takeIf(String::isNotBlank)?.let { PlaylistOwner(it, null) }
        val navigationOwner = if (!savedOwner?.endpoint?.browseId.isNullOrBlank()) {
            savedOwner
        } else {
            sourceOwner?.copy(name = savedOwner?.name ?: sourceOwner.name ?: displayAuthor)
                ?: savedOwner ?: displayOwner
        }
        playlistOwnerAction(navigationOwner, navController, menuState)?.let(::add)
        if (!offlineMode && shareUrl != null) add(object : MenuIcon, Descriptive, Clickable {
            override val iconId: Int = R.drawable.play
            override val messageId: Int = R.string.player_action_listen_on_youtube_music
            @get:Composable override val menuIconTitle: String get() = stringResource(messageId)
            override fun onShortClick() {
                if (openExternalMenuLink {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(shareUrl)))
                }) {
                    menuState.hide()
                }
            }
            override fun onLongClick() {}
        })
    }
    return listOfNotNull(
        OnlinePlaylistMenuSection(R.string.common_playback_section_title, playbackActions),
        OnlinePlaylistMenuSection(
            R.string.library_management_section_title,
            buildList {
                add(addToPlaylist)
                youtubeEditor?.let(::add)
                if (!offlineMode || hasSongs) add(downloadAll)
                add(deleteAll)
                if (localPlaylist != null) {
                    add(rename)
                    add(renameAuthor)
                    if (playlistLinkKind(localPlaylist.browseId) == PlaylistLinkKind.YouTubePlaylist) {
                        add(changePlaylistId)
                    }
                }
            },
        ),
        OnlinePlaylistMenuSection(R.string.common_navigation_section_title, navigationActions).takeIf { it.actions.isNotEmpty() },
    )
}
