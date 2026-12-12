package app.n_zik.innertube.requests


import app.n_zik.innertube.Innertube
import app.n_zik.innertube.innertubeBody
import app.n_zik.innertube.models.BrowseResponse
import app.n_zik.innertube.models.MusicCarouselShelfRenderer
import app.n_zik.innertube.models.NextResponse
import app.n_zik.innertube.utils.findSectionByStrapline
import app.n_zik.innertube.utils.findSectionByTitle
import app.n_zik.innertube.utils.from
import app.n_zik.innertube.utils.runCatchingNonCancellable


suspend fun Innertube.relatedPage(videoId: String, setLogin: Boolean = false) = runCatchingNonCancellable {
    val hl = "en"
    val nextResponse = next(videoId = videoId, hl = hl, setLogin = setLogin).innertubeBody<NextResponse>()

    val tabs = nextResponse
        .contents
        ?.singleColumnMusicWatchNextResultsRenderer
        ?.tabbedRenderer
        ?.watchNextTabbedResultsRenderer
        ?.tabs

    val tab = tabs?.find { it.tabRenderer?.title?.contains("Related", ignoreCase = true) == true } ?: tabs?.getOrNull(2)

    val browseId = tab
        ?.tabRenderer
        ?.endpoint
        ?.browseEndpoint
        ?.browseId
        ?: return@runCatchingNonCancellable null

    val response = browse(browseId = browseId, hl = hl, setLogin = setLogin).innertubeBody<BrowseResponse>()

    val sectionListRenderer = response
        .contents
        ?.sectionListRenderer

    Innertube.RelatedPage(
        songs = sectionListRenderer
            ?.findSectionByTitle("You might also like")
            ?.musicCarouselShelfRenderer
            ?.contents
            ?.mapNotNull(MusicCarouselShelfRenderer.Content::musicResponsiveListItemRenderer)
            ?.mapNotNull(Innertube.SongItem::from),
        playlists = sectionListRenderer
            ?.findSectionByTitle("Recommended playlists")
            ?.musicCarouselShelfRenderer
            ?.contents
            ?.mapNotNull(MusicCarouselShelfRenderer.Content::musicTwoRowItemRenderer)
            ?.mapNotNull(Innertube.PlaylistItem::from)
            ?.sortedByDescending { it.channel?.name == "YouTube Music" },
        albums = sectionListRenderer
            ?.findSectionByStrapline("MORE FROM")
            ?.musicCarouselShelfRenderer
            ?.contents
            ?.mapNotNull(MusicCarouselShelfRenderer.Content::musicTwoRowItemRenderer)
            ?.mapNotNull(Innertube.AlbumItem::from),
        artists = sectionListRenderer
            ?.findSectionByTitle("Similar artists")
            ?.musicCarouselShelfRenderer
            ?.contents
            ?.mapNotNull(MusicCarouselShelfRenderer.Content::musicTwoRowItemRenderer)
            ?.mapNotNull(Innertube.ArtistItem::from),
    )
}
