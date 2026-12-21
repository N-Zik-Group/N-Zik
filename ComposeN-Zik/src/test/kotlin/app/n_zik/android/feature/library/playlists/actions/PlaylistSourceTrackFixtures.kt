package app.n_zik.android.feature.library.playlists.actions

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import io.mockk.mockk
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.requests.playlist.PlaylistPage

internal object PlaylistSourceTrackFixtures {

    fun media(id: String) = MediaItem.Builder().setMediaId(id)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(id).build()).build()

    fun remoteSong(id: String, occurrence: String? = null) = Innertube.SongItem(
        info = Innertube.Info(id, NavigationEndpoint.Endpoint.Watch(videoId = id)),
        authors = null, album = null, durationText = null, thumbnail = null, setVideoId = occurrence,
    )

    fun remotePage(vararg tracks: Innertube.SongItem, continuation: String? = null) =
        PlaylistPage(mockk(), null, tracks.toList(), continuation, null, isEditable = true)
}
