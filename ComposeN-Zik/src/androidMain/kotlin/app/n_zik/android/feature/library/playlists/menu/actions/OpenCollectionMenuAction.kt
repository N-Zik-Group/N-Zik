package app.n_zik.android.feature.library.playlists.menu.actions

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.n_zik.android.R
import app.n_zik.android.design.menu.actions.isCurrentMenu
import app.n_zik.android.design.menu.actions.navigateToMenuEntity
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.app.navigation.graph.LibraryBrowseDestination
import app.n_zik.android.app.navigation.graph.LibraryBrowseKind
import app.n_zik.android.app.navigation.graph.collectionMenuOnlineRoute
import app.n_zik.android.app.navigation.graph.onlinePlaylistBrowseIdFromLink
import app.n_zik.android.app.navigation.graph.onlinePlaylistDestination
import app.n_zik.android.app.navigation.graph.resolveLibraryBrowseDestination
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.preferences

/** Opens the linked online source without redirecting to a saved local copy. */
internal class OpenCollectionMenuAction(
    private val navController: NavController,
    private val menuState: MenuState,
    private val browseId: String,
    @param:DrawableRes override val iconId: Int,
    private val onNavigate: () -> Unit = {},
    private val useExactSource: Boolean = false,
) : MenuIcon, Descriptive {
    private val podcast = onlinePlaylistDestination(browseId) == NavRoutes.podcast
    override val messageId: Int
        get() = if (podcast) R.string.podcast_action_open else R.string.playlist_action_open

    @get:Composable
    override val menuIconTitle: String get() = stringResource(messageId)

    override fun onShortClick() {
        val context = appContext()
        val owner = ProfileWorkOwner.capture(context) ?: return
        if (!ProfileWorkOwner.isBound(context, owner)) return
        val menuKey = menuState.transitionKey
        NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
            val kind = if (podcast) LibraryBrowseKind.Podcast else LibraryBrowseKind.Playlist
            val resolved = if (useExactSource) LibraryBrowseDestination(browseId)
                else resolveLibraryBrowseDestination(browseId, kind, context.preferences.all)
            val sourceId = onlinePlaylistBrowseIdFromLink(resolved.browseId.removePrefix(MODIFIED_PREFIX))
            withContext(NzikDispatchers.UI) {
                if (menuState.isCurrentMenu(menuKey) && ProfileWorkOwner.isBound(context, owner)) {
                    navigateToMenuEntity(
                        navController, menuState, onlinePlaylistDestination(sourceId), sourceId,
                        route = collectionMenuOnlineRoute(sourceId),
                        onNavigate = onNavigate,
                        reopenCurrent = resolved.localPlaylistId != null,
                    )
                }
            }
        }
    }
}
