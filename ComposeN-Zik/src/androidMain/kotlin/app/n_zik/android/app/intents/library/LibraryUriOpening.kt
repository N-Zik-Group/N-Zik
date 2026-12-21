package app.n_zik.android.app.intents.library

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.snapshotFlow
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

import app.n_zik.android.feature.home.screen.shortcuts.deliverHomeShortcut
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.BuildConfig
import app.n_zik.android.R
import app.n_zik.android.data.database.Database
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.feature.listentogether.session.invite.openListenTogetherInvite
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.core.media.withHistorySource
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.playback.controls.forcePlay
import app.n_zik.android.playback.controls.forcePlayFromBeginning
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.app.intents.links.remoteAlbumLinkRoute
import app.n_zik.android.app.intents.links.resolveRemoteTrackLink
import app.n_zik.android.app.intents.widgets.homeWidgetShortcut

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
