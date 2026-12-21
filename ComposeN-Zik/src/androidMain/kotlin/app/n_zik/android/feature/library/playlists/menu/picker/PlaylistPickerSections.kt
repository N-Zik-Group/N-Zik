package app.n_zik.android.feature.library.playlists.menu.picker

import app.n_zik.android.data.database.mappings.canEditPlaylistMembership
import app.n_zik.android.data.database.mappings.isPlaylistBookmarked
import app.n_zik.android.data.database.mappings.isYouTubePlaylistSource
import app.n_zik.android.R
import app.n_zik.android.data.metadata.MONTHLY_PREFIX
import app.n_zik.android.data.metadata.PINNED_PREFIX
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.models.Playlist
import app.n_zik.android.data.models.library.PlaylistPreview
import app.n_zik.android.feature.home.screen.library.matchesOnDevicePlaylist

internal fun isPlaylistPickerTarget(playlist: Playlist, localDestinationsOnly: Boolean): Boolean =
    canEditPlaylistMembership(playlist) &&
        (!localDestinationsOnly || !isYouTubePlaylistSource(playlist.browseId, playlist.isYoutubePlaylist))

internal fun isPlaylistPickerVisible(playlist: Playlist): Boolean =
    canEditPlaylistMembership(playlist) || isPlaylistBookmarked(playlist)

internal fun isYouTubePlaylistPickerEntry(playlist: Playlist): Boolean =
    isYouTubePlaylistSource(playlist.browseId, playlist.isYoutubePlaylist)

internal fun isPinnedPlaylistPickerVisible(playlist: Playlist, online: Boolean): Boolean =
    playlist.name.startsWith(PINNED_PREFIX, ignoreCase = true) &&
        (online || !playlist.isYoutubePlaylist || !isYouTubePlaylistPickerEntry(playlist) || !canEditPlaylistMembership(playlist))

internal data class PlaylistPickerSections(
    val all: List<PlaylistPreview>,
    val pinned: List<PlaylistPreview>,
    val youtube: List<PlaylistPreview>,
    val local: List<PlaylistPreview>,
    val device: List<PlaylistPreview>,
) {
    fun groups(): List<Pair<Int, List<PlaylistPreview>>> = listOf(
        R.string.playlist_pinned_title to pinned,
        R.string.sync_youtube_playlists_title to youtube,
        R.string.library_on_device_title to device,
        R.string.library_playlists_title to local,
    )
}

internal fun playlistPickerSections(
    previews: List<PlaylistPreview>,
    online: Boolean,
    devicePlaylistIds: Set<Long> = emptySet(),
    availableDevicePlaylistIds: Set<Long> = emptySet(),
): PlaylistPickerSections {
    val visible = previews.filter {
        val playlist = it.playlist
        !RewindPlaylists.isRewind(playlist.cleanName()) && isPlaylistPickerVisible(playlist)
    }
    val ordinary = visible.filter {
        !it.playlist.name.startsWith(PINNED_PREFIX, ignoreCase = true) &&
            !it.playlist.name.startsWith(MONTHLY_PREFIX, ignoreCase = true) &&
            !isYouTubePlaylistPickerEntry(it.playlist)
    }
    val pinned = visible.filter { isPinnedPlaylistPickerVisible(it.playlist, online) }
    val youtube = visible.filter {
        isYouTubePlaylistPickerEntry(it.playlist) &&
            (online || !it.playlist.isYoutubePlaylist || !canEditPlaylistMembership(it.playlist))
    }
    val local = ordinary.filterNot { it.playlist.id in devicePlaylistIds }
    val allIds = (pinned + youtube + local).mapTo(HashSet()) { it.playlist.id }
    return PlaylistPickerSections(
        all = visible.filter { it.playlist.id in allIds || it.playlist.matchesOnDevicePlaylist(devicePlaylistIds) },
        pinned = pinned,
        youtube = youtube,
        local = local,
        device = visible.filter { it.playlist.matchesOnDevicePlaylist(availableDevicePlaylistIds) },
    )
}
