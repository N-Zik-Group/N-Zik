package app.n_zik.android.feature.library.songs.components

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.design.menu.actions.isCurrentMenu
import app.n_zik.android.design.menu.actions.navigateToMenuEntity
import app.n_zik.android.design.menu.actions.openDestination
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.localTrackTag

@Composable
internal fun rememberGoToAlbum(
    navController: NavController,
    song: Song,
    menuState: MenuState,
    albumLink: TrackAlbumLink?,
    albumId: String? = null,
    albumTitle: String? = null,
    onNavigate: () -> Unit = {},
): MenuIcon {
    val currentLink = rememberUpdatedState(albumLink)
    val online = NetworkQualityHelper.isNetworkAvailableComposable(LocalContext.current)
    return remember(navController, song, menuState, albumId, albumTitle, onNavigate) {
        GoToAlbum(navController, song, menuState, albumId, albumTitle, onNavigate, { currentLink.value }, { online.value })
    }
}

internal fun canOpenTrackAlbum(hasLink: Boolean, searchQuery: String?, online: Boolean): Boolean =
    hasLink || (online && !searchQuery.isNullOrBlank())

internal class GoToAlbum(
    private val navController: NavController,
    private val song: Song,
    private val menuState: MenuState,
    private val albumId: String? = null,
    private val albumTitle: String? = null,
    private val onNavigate: () -> Unit,
    private val currentLink: () -> TrackAlbumLink?,
    private val isOnline: () -> Boolean,
) : MenuIcon, Descriptive {
    private val searchQuery = if (song.isLocal) {
        trackAlbumSearchQuery(localTrackTag(albumTitle), localTrackTag(song.title), localTrackTag(song.artistsText))
    } else trackAlbumSearchQuery(albumTitle, song.title, song.artistsText)

    override val isEnabled: Boolean
        get() = canOpenTrackAlbum(currentLink() != null, searchQuery, isOnline())

    override val iconId: Int = R.drawable.album
    override val messageId: Int = R.string.album_action_open
    override val menuIconTitle: String
        @Composable
        get() = stringResource(messageId)

    override fun onShortClick() {
        if (!isEnabled) return
        val knownLink = currentLink()
        val menuKey = menuState.transitionKey
        NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
            val album = try {
                resolveTrackAlbumLink(song, albumId, albumTitle) {
                    withContext(NzikDispatchers.UI) {
                        if (menuState.isCurrentMenu(menuKey)) Toaster.i(R.string.metadata_link_searching)
                    }
                } ?: knownLink
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Timber.tag("GoToAlbum").w(error, "Album lookup failed for ${song.id}")
                knownLink
            }
            withContext(NzikDispatchers.UI) {
                if (!menuState.isCurrentMenu(menuKey)) return@withContext
                if (album != null) {
                    if (navigateToMenuEntity(
                        navController, menuState, NavRoutes.album, album.album.id,
                        album.menuRoute(),
                    )) onNavigate()
                } else if (openTrackMetadataSearch(navController, searchQuery, TrackMetadataSearch.Album, menuState)) {
                    menuState.hide()
                    onNavigate()
                }
            }
        }
    }
}

internal enum class TrackMetadataSearch(val tabIndex: Int) {
    Album(1),
    Artist(2),
}

internal fun trackAlbumSearchQuery(album: String?, song: String?, artist: String?): String? {
    metadataSearchTerm(album)?.let { return it }
    val title = metadataSearchTerm(song)
    val credit = metadataSearchTerm(artist)?.takeUnless { title?.contains(it, ignoreCase = true) == true }
    return listOfNotNull(title, credit).joinToString(" ").takeIf(String::isNotBlank)
}

private fun metadataSearchTerm(value: String?): String? =
    cleanPrefix(value.orEmpty()).trim().takeUnless {
        it.isBlank() || it.equals("null", ignoreCase = true)
    }

internal fun openTrackMetadataSearch(
    navController: NavController,
    text: String?,
    kind: TrackMetadataSearch,
    menuState: MenuState? = null,
    onNavigationFailure: () -> Unit = { Toaster.e(R.string.common_load_failed) },
): Boolean {
    val query = metadataSearchTerm(text) ?: return false
    val context = appContext()
    val local = OfflineMode.enabled(context) || !NetworkQualityHelper.isNetworkConnected(context)
    val route = trackMetadataSearchRoute(query, kind, local)
    if (route == null) {
        Toaster.w(R.string.common_load_failed_no_connection)
        return false
    }
    if (menuState?.onDestinationOpened != null) {
        val opened = menuState.openDestination(reportFailure = onNavigationFailure) { navController.navigate(route) }
        if (opened) Toaster.i(R.string.metadata_link_manual_required)
        return opened
    }
    Toaster.i(R.string.metadata_link_manual_required)
    navController.navigate(route)
    return true
}

internal fun trackMetadataSearchRoute(query: String, kind: TrackMetadataSearch, local: Boolean): String? =
    when {
        !local -> "${NavRoutes.searchResults.name}/${Uri.encode(query)}?tab=${kind.tabIndex}"
        kind == TrackMetadataSearch.Artist -> "${NavRoutes.search.name}?text=${Uri.encode(query)}&local=true"
        else -> null
    }
