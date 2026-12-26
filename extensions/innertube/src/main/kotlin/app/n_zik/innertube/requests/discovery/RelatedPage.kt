package app.n_zik.innertube.requests.discovery

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.transport.innertubeBody
import app.n_zik.innertube.commands.requireSuccess
import app.n_zik.innertube.models.responses.BrowseResponse
import app.n_zik.innertube.models.renderers.MusicCarouselShelfRenderer
import app.n_zik.innertube.models.responses.NextResponse
import app.n_zik.innertube.utils.findSectionByStrapline
import app.n_zik.innertube.utils.findSectionByTitle
import app.n_zik.innertube.utils.from
import app.n_zik.innertube.utils.runCatchingNonCancellable
import app.n_zik.innertube.requests.playback.findLyricsTabBrowseId

/** Loads the related shelves for the selected video. */
suspend fun Innertube.relatedPage(videoId: String, setLogin: Boolean = false) = runCatchingNonCancellable {
    val scope = browseExecution.homeBrowseScope(setLogin)
    scope.read { source ->
        val tabs = source.relatedTabs(videoId)

        val browseId = tabs?.let(::findRelatedPageBrowseId)
            ?: return@read null

        check(scope.current())
        val response = source.browse(YouTubeClient.WEB_REMIX, browseId = browseId, setLogin = scope.setLogin)
            .requireSuccess("Related").innertubeBody<BrowseResponse>()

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
}

internal fun findRelatedPageBrowseId(
    tabs: List<NextResponse.Contents.SingleColumnMusicWatchNextResultsRenderer
        .TabbedRenderer.WatchNextTabbedResultsRenderer.Tab>,
): String? {
    findSimilarTabBrowseId(tabs)?.let { return it }
    val renderers = tabs.map { it.tabRenderer }
    return renderers.firstNotNullOfOrNull { renderer ->
        renderer?.takeIf { it.title?.contains("Related", ignoreCase = true) == true }
            ?.endpoint?.browseEndpoint?.browseId?.takeIf(String::isNotBlank)
    } ?: renderers.getOrNull(2)?.endpoint?.browseEndpoint?.browseId
        ?.takeIf { it.isNotBlank() && it != findLyricsTabBrowseId(tabs) }
}

internal suspend fun InnerTube.relatedTabs(videoId: String) =
    next(YouTubeClient.WEB_REMIX, videoId = videoId)
        .requireSuccess("Next").innertubeBody<NextResponse>()
        .contents
        ?.singleColumnMusicWatchNextResultsRenderer
        ?.tabbedRenderer
        ?.watchNextTabbedResultsRenderer
        ?.tabs
