package app.n_zik.android.feature.home.screen.shortcuts

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

import app.n_zik.android.core.media.localHomeSection
import app.n_zik.android.MainActivity
import app.n_zik.android.R
import app.n_zik.android.app.navigation.graph.onlinePlaylistRoute
import app.n_zik.android.design.state.persist.findActivityNullable
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.feature.library.options.BuiltInPlaylist
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.data.recommendations.QuickPicksRepository
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.playback.controls.forcePlayAtIndex
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.core.media.isExplicit
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.feature.home.screen.feed.sections.homeQueueLimit
import app.n_zik.android.feature.home.screen.feed.state.currentHomeAccountIdentity
import app.n_zik.android.feature.home.screen.playback.shortcutTracks
import app.n_zik.android.components.ui.screens.home.shortcuts.HomeShortcut

internal fun shortcutIcon(type: String): Int = when (type) {
    "favorites" -> R.drawable.heart
    "downloaded" -> R.drawable.downloaded
    "cached" -> R.drawable.server
    "disliked" -> R.drawable.heart_dislike
    "top" -> R.drawable.trending
    "onDevice" -> R.drawable.folder
    "playlist", "youtubePlaylist" -> R.drawable.playlist
    "rewind", "rewindPlaylist" -> R.drawable.calendar
    "artist" -> R.drawable.person
    "album" -> R.drawable.album
    "podcast", "episode" -> R.drawable.podcast
    "history" -> R.drawable.history
    "statistics" -> R.drawable.stats_chart
    "moods" -> R.drawable.radio
    "newAlbums" -> R.drawable.sparkles
    "queue" -> R.drawable.enqueue
    "listenTogether" -> R.drawable.people
    else -> R.drawable.musical_notes
}

internal fun shortcutFilter(type: String): BuiltInPlaylist? = when (type) {
    "favorites" -> BuiltInPlaylist.Favorites
    "downloaded" -> BuiltInPlaylist.Downloaded
    "cached" -> BuiltInPlaylist.Offline
    "top" -> BuiltInPlaylist.Top
    "onDevice" -> BuiltInPlaylist.OnDevice
    "all" -> BuiltInPlaylist.All
    "disliked" -> BuiltInPlaylist.Disliked
    else -> null
}

internal fun HomeShortcut.route(): String? = when (type) {
    "playlist", "rewindPlaylist" -> "${NavRoutes.localPlaylist.name}/$id"
    "youtubePlaylist" -> onlinePlaylistRoute(id)
    "artist" -> "${NavRoutes.artist.name}/${Uri.encode(id)}"
    "album" -> "${NavRoutes.album.name}/${Uri.encode(id)}"
    "podcast" -> "${NavRoutes.podcast.name}/${Uri.encode(id)}"
    "moods" -> NavRoutes.moodsPage.name
    "newAlbums" -> NavRoutes.newAlbums.name
    "history" -> NavRoutes.history.name
    "statistics" -> NavRoutes.statistics.name
    "rewind" -> NavRoutes.rewindHome.name
    "queue" -> NavRoutes.queue.name
    "listenTogether" -> NavRoutes.listenTogether.name
    else -> null
}

internal fun NavController.openHomeShortcut(shortcut: HomeShortcut) {
    val activity = context.findActivityNullable() as? MainActivity ?: return
    val owner = ProfileWorkOwner.capture(activity) ?: return
    currentBackStackEntry?.lifecycleScope?.launch(NzikDispatchers.UI.immediate) {
        deliverHomeShortcut(shortcut, activity, owner) { activity.binder }
    }
}

@OptIn(UnstableApi::class)
internal suspend fun quickPickQueue(app: Context) =
    QuickPicksRepository.widgetSongs(app).map { it.asMediaItem.fromSurface(PlaybackSurface.QuickPicks) }

@OptIn(UnstableApi::class)
internal suspend fun NavController.deliverHomeShortcut(
    shortcut: HomeShortcut,
    app: Context,
    owner: ProfileStorageIdentity,
    currentBinder: () -> PlayerServiceModern.Binder?,
) {
    if (!ProfileWorkOwner.isBound(app, owner)) return
    shortcutFilter(shortcut.type)?.let { filter ->
        if (currentDestination?.route != NavRoutes.home.name && !popBackStack(NavRoutes.home.name, false)) {
            navigate(NavRoutes.home.name) { launchSingleTop = true }
        }
        currentBackStackEntry?.savedStateHandle?.set("homeSongShortcut", filter.name)
        return
    }
    shortcut.route()?.let { navigate(it) { launchSingleTop = true }; return }
    val quick = shortcut.type == "quickPick"
    val account = currentHomeAccountIdentity()
    try {
        val binder = withTimeoutOrNull(10000L) { snapshotFlow(currentBinder).filterNotNull().first() }
            ?: run { Toaster.e(R.string.player_no_song_found); return }
        val items = withContext(NzikDispatchers.DATA) {
            if (quick) quickPickQueue(app)
            else shortcutTracks(listOf(shortcut)).map {
                it.fromSurface(PlaybackSurface.Home, localHomeSection("quick_access"))
            }
        }
        if (!ProfileWorkOwner.isBound(app, owner) || currentBinder() !== binder || account != currentHomeAccountIdentity()) return
        val safe = if (app.preferences.getBoolean(parentalControlEnabledKey, false)) items.filterNot { it.isExplicit } else items
        val index = safe.indexOfFirst { it.mediaId == shortcut.id }
        if (index < 0) {
            Toaster.e(R.string.player_no_song_found)
            return
        }
        val limit = homeQueueLimit().coerceAtLeast(1)
        val start = index.coerceAtMost((safe.size - limit).coerceAtLeast(0))
        binder.stopRadio()
        binder.player.forcePlayAtIndex(safe.drop(start).take(limit), index - start)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Timber.tag("HomeShortcut").w("Unable to open shortcut (%s)", error.javaClass.simpleName)
        Toaster.e(R.string.player_no_song_found)
    }
}
