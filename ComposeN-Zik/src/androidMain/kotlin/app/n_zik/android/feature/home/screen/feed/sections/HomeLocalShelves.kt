package app.n_zik.android.feature.home.screen.feed.sections

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import timber.log.Timber

import app.n_zik.android.data.metadata.PINNED_PREFIX
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewDemo
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewSession
import app.n_zik.android.feature.home.screen.songs.eligibleTopSongs
import app.n_zik.android.feature.home.screen.songs.projectHomeLibrarySongs
import app.n_zik.android.design.state.persist.persist
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.ondevice.deviceLibraryEnabled
import app.n_zik.android.data.ondevice.observeDeviceLibrary
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.data.settings.options.DurationInMinutes
import app.n_zik.android.feature.library.options.MaxTopPlaylistItems
import app.n_zik.android.models.Artist
import app.n_zik.android.data.models.library.PlaylistPreview
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.data.settings.MaxTopPlaylistItemsCustomValueKey
import app.n_zik.android.data.settings.MaxTopPlaylistItemsKey
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.excludeSongsWithDurationLimitKey
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.rememberPreference

@Composable
internal fun rememberQuickPicksFollowedArtists(preview: ThemePreviewSession?, manualRevision: Int): List<Artist>? {
    val artistsState = persist<List<Artist>?>("home/quickpicks/local/artists")
    val artistsFlow = remember(preview) {
        if (preview != null) flowOf(emptyList())
        else Database.artistTable.sortFollowingByName().distinctUntilChanged().catch { error ->
            Timber.tag("HomeFeed").w(error, "Could not read followed artists")
            emit(artistsState.value.orEmpty())
        }
    }
    return collectHomeLocalShelf("artists", manualRevision, artistsState, artistsFlow)
}

@Composable
internal fun rememberQuickPicksTopSongs(preview: ThemePreviewSession?, manualRevision: Int): List<Song>? {
    val maxTopPlaylistItems by rememberPreference(MaxTopPlaylistItemsKey, MaxTopPlaylistItems.`10`)
    val maxTopPlaylistItemsCustomValue by rememberPreference(MaxTopPlaylistItemsCustomValueKey, 10)
    val myTopSongsState = persist<List<Song>?>("home/quickpicks/local/myTopSongs")
    val context = LocalContext.current
    val enabled = preview == null && deviceLibraryEnabled()
    val duration by rememberPreference(excludeSongsWithDurationLimitKey, DurationInMinutes.Disabled)
    val parental by rememberPreference(parentalControlEnabledKey, false)
    val limit = maxTopPlaylistItems.toInt(maxTopPlaylistItemsCustomValue)
    val myTopSongsFlow = remember(context, preview, enabled, duration, parental, limit) {
        if (preview != null) flowOf(ThemePreviewDemo.songs.take(8))
        else Database.eventTable.findSongsMostPlayedBetween(from = 0L).combine(
            if (enabled) context.observeDeviceLibrary().map { it.songIds } else flowOf(emptySet<String>()),
        ) { songs, ids ->
            projectHomeLibrarySongs(songs, ids).eligibleTopSongs(limit, duration, parental)
        }.catch { error ->
            Timber.tag("HomeFeed").w(error, "Could not read top songs")
            emit(myTopSongsState.value.orEmpty().filterNot { it.isLocal }.eligibleTopSongs(limit, duration, parental))
        }
    }
    return collectHomeLocalShelf("myTopSongs", manualRevision, myTopSongsState, myTopSongsFlow)
}

@Composable
internal fun rememberQuickPicksRewindPlaylists(preview: ThemePreviewSession?, manualRevision: Int): List<PlaylistPreview>? {
    val rewindState = persist<List<PlaylistPreview>?>("home/quickpicks/local/rewind")
    val rewindFlow = remember(preview) {
        if (preview != null) flowOf(emptyList())
        else Database.playlistTable.sortPreviewsByName()
            .map { list ->
                list.filter { item ->
                    !item.playlist.isYoutubePlaylist &&
                        !item.playlist.name.startsWith(PINNED_PREFIX, true) &&
                        RewindPlaylists.isRewind(item.playlist.name)
                }
            }
            .distinctUntilChanged()
            .catch { error ->
                Timber.tag("HomeFeed").w(error, "Could not read Rewind playlists")
                emit(rewindState.value.orEmpty())
            }
    }
    return collectHomeLocalShelf("rewind", manualRevision, rewindState, rewindFlow)
}

@Composable
private fun <T> collectHomeLocalShelf(
    slot: String,
    revision: Int,
    cache: MutableState<T?>,
    flow: Flow<T>,
): T? {
    val completedRevision = persist("home/quickpicks/local/$slot/revision", 0)
    val result = key(revision) {
        flow.collectAsStateWithLifecycle<T?>(
            initialValue = cache.value.takeIf { completedRevision.value == revision },
            context = NzikDispatchers.DATA,
        ).value
    }
    LaunchedEffect(revision, result) {
        if (result != null) {
            cache.value = result
            completedRevision.value = revision
        }
    }
    return result
}
