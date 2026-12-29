package app.n_zik.android.feature.library.songs.components

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.isUserEditedPlaybackAlbumId
import app.n_zik.android.core.media.localTrackTag
import app.n_zik.android.core.media.selectOnlinePlaybackAlbumId
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.ondevice.isDeviceAlbumId
import app.n_zik.android.models.Album
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.playback.nextPage

internal data class TrackAlbumLink(val album: Album, val route: String = album.id) {
    fun menuRoute(): String {
        val params = route.substringAfter("?params=", "")
        val destination = "${NavRoutes.album.name}/${Uri.encode(album.id)}"
        return if (params.isBlank()) destination else "$destination?params=${Uri.encode(params)}"
    }
}

internal suspend fun resolveTrackAlbumLink(
    song: Song,
    albumId: String? = null,
    albumTitle: String? = null,
    onOnlineLookup: suspend () -> Unit = {},
): TrackAlbumLink? {
    val explicit = albumId?.takeIf { it.isNotBlank() && isDeviceAlbumId(it) == song.isLocal }
    val albums = Database.songAlbumMapTable.findAlbumsOfDirect(song.id)
    val edited = albums.singleOrNull { isDeviceAlbumId(it.id) == song.isLocal && isUserEditedPlaybackAlbumId(it.id) }
    if (explicit != null) {
        val link = explicitTrackAlbumLink(song, explicit, edited, albumTitle)
        if (link != null) return link
    }

    if (song.isLocal) {
        return albums.firstOrNull { isDeviceAlbumId(it.id) && localTrackTag(it.title) != null }?.let { TrackAlbumLink(it) }
    }
    edited?.let { return TrackAlbumLink(it) }

    val exact = lookupTrackAlbum(song, albums, onOnlineLookup)
    val endpoint = exact?.endpoint
    val selectedId = selectOnlinePlaybackAlbumId(null, endpoint?.browseId, albums.map(Album::id)) ?: return null
    val selected = albums.firstOrNull { it.id == selectedId }
        ?: Database.albumTable.findByIdDirect(selectedId)
        ?: Album(selectedId, exact?.name)
    val params = endpoint?.params?.takeIf { selectedId == endpoint.browseId && it.isNotBlank() }
    return TrackAlbumLink(selected, if (params != null) "$selectedId?params=$params" else selectedId)
}

private suspend fun explicitTrackAlbumLink(
    song: Song,
    explicit: String,
    edited: Album?,
    albumTitle: String?,
): TrackAlbumLink? {
    val album = Database.findEditedAlbumLink(song.id, explicit)
        ?: edited
        ?: Database.albumTable.findByIdDirect(explicit)
    if (!song.isLocal) return TrackAlbumLink(album ?: Album(explicit, albumTitle))
    if (album != null && localTrackTag(album.title) != null) return TrackAlbumLink(album)
    return null
}

private suspend fun lookupTrackAlbum(
    song: Song,
    albums: List<Album>,
    onOnlineLookup: suspend () -> Unit,
) = if (song.id.length == 11) {
    val context = appContext()
    if (!OfflineMode.enabled(context) && NetworkQualityHelper.isNetworkConnected(context)) {
        onOnlineLookup()
        Innertube.nextPage(videoId = song.id)
            ?.onFailure {
                if (it is CancellationException) throw it
                Timber.tag("TrackAlbumLink").w("Album lookup failed (%s)", it.javaClass.simpleName)
            }
            ?.getOrNull()
            ?.itemsPage?.items
            ?.firstOrNull { it.info?.endpoint?.videoId == song.id }
            ?.album?.takeIf { !it.endpoint?.browseId.isNullOrBlank() }
            ?: if (albums.isEmpty()) searchExactTrackSongs(song).mapNotNull { it.album }
                .filter { it.endpoint?.browseId?.startsWith("MPRE") == true }
                .distinctBy { it.endpoint?.browseId }.singleOrNull()
            else null
    } else null
} else null

@Composable
internal fun rememberTrackAlbumLink(
    song: Song,
    albumId: String? = null,
    albumTitle: String? = null
): State<TrackAlbumLink?> = key(song.id, albumId, albumTitle) {
    val initial = albumId
        ?.takeIf { it.isNotBlank() && !song.isLocal && !isDeviceAlbumId(it) }
        ?.let { TrackAlbumLink(Album(it, albumTitle)) }
    produceState(initial) {
        value = withContext(NzikDispatchers.DATA) {
            try {
                resolveTrackAlbumLink(song, albumId, albumTitle)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Timber.tag("TrackAlbumLink").w(error, "Album lookup failed for ${song.id}")
                initial
            }
        }
    }
}
