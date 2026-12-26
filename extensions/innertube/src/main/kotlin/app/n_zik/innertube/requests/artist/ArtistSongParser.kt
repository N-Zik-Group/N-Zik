package app.n_zik.innertube.requests.artist

import app.n_zik.innertube.utils.conversions.songAuthors
import app.n_zik.innertube.utils.conversions.songAlbum
import app.n_zik.innertube.utils.conversions.songDuration
import app.n_zik.innertube.utils.conversions.isExplicitSong
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.renderers.MusicResponsiveListItemRenderer
import app.n_zik.innertube.models.endpoints.NavigationEndpoint

internal fun parseArtistSong(renderer: MusicResponsiveListItemRenderer): Innertube.SongItem? {
    return Innertube.SongItem(
        info = Innertube.Info(
            name = renderer.flexColumns.firstOrNull()
                ?.musicResponsiveListItemFlexColumnRenderer?.text?.runs?.firstOrNull()
                ?.text ?: "",
            endpoint = NavigationEndpoint.Endpoint.Watch(
                videoId = renderer.playlistItemData?.videoId
            )
        ),
        authors = renderer.songAuthors().orEmpty(),
        album = renderer.songAlbum(3),
        durationText = renderer.songDuration(),
        thumbnail = renderer.thumbnail?.musicThumbnailRenderer?.thumbnail?.thumbnails?.lastOrNull()
            ?: return null,
        explicit = renderer.isExplicitSong(),
    )
}
