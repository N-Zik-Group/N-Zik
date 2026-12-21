package app.n_zik.android.intents

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.snapshotFlow
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

import app.n_zik.android.components.ui.screens.home.shortcuts.deliverHomeShortcut
import app.n_zik.android.core.profiles.ProfileWorkOwner
import app.n_zik.android.BuildConfig
import app.n_zik.android.R
import app.n_zik.android.core.database.Database
import app.n_zik.android.utils.toast.Toaster
import app.n_zik.android.listentogether.openListenTogetherInvite
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.utils.media.PlaybackSurface
import app.n_zik.android.utils.media.fromSurface
import app.n_zik.android.utils.media.withHistorySource
import app.n_zik.android.utils.media.asMediaItem
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.player.forcePlay
import app.n_zik.android.utils.player.forcePlayFromBeginning
import app.n_zik.android.core.settings.parentalControlEnabledKey
import app.n_zik.android.core.settings.preferences

@OptIn(UnstableApi::class)
internal suspend fun Context.openLibraryUri(
    navController: NavController,
    uri: Uri,
    currentBinder: () -> PlayerServiceModern.Binder?,
) {
    if (uri.scheme == "nzik-widget") {
        val owner = ProfileWorkOwner.capture(this) ?: return
        val shortcut = uri.homeWidgetShortcut(owner) ?: return
        navController.deliverHomeShortcut(shortcut, this, owner, currentBinder)
        return
    }
    val destination = libraryLinkDestination(uri)
    if (destination !is LibraryLinkDestination.Theme && destination !is LibraryLinkDestination.Invite) {
        Toaster.n(
            getString(R.string.common_external_link_loading_format, BuildConfig.APP_NAME),
            duration = Toast.LENGTH_LONG,
        )
    }

    when (destination) {
        is LibraryLinkDestination.Theme -> destination.route?.let { route ->
            navController.navigate(route) { launchSingleTop = true }
        }
        is LibraryLinkDestination.Invite -> openListenTogetherInvite(navController, destination.roomCode)
        is LibraryLinkDestination.Route -> navController.navigate(destination.route)
        is LibraryLinkDestination.RemoteAlbum -> {
            navController.navigate(remoteAlbumLinkRoute(destination.playlistBrowseId))
        }
        LibraryLinkDestination.Favorites -> {
            val mediaItems = withContext(NzikDispatchers.DATA) {
                Database.songTable.allFavorites().first().map {
                    it.asMediaItem.withHistorySource("favorites", null, null).fromSurface(PlaybackSurface.Link)
                }
            }
            if (mediaItems.isNotEmpty()) {
                val validBinder = snapshotFlow { currentBinder() }.filterNotNull().first()
                validBinder.player.forcePlayFromBeginning(mediaItems)
            }
        }
        is LibraryLinkDestination.Video -> {
            val track = withContext(NzikDispatchers.DATA) { resolveRemoteTrackLink(destination.id) } ?: return
            if (track.explicit != false && preferences.getBoolean(parentalControlEnabledKey, false)) {
                Toaster.w(R.string.parental_control_is_enabled)
            } else {
                val validBinder = snapshotFlow { currentBinder() }.filterNotNull().first()
                validBinder.player.forcePlay(track.item.fromSurface(PlaybackSurface.Link))
            }
        }
        LibraryLinkDestination.Unsupported -> Unit
    }
}
