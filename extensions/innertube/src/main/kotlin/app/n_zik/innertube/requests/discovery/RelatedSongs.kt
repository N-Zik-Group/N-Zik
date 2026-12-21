package app.n_zik.innertube.requests.discovery

import com.metrolist.innertubex.models.YouTubeClient

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.transport.innertubeBody
import app.n_zik.innertube.commands.requireSuccess
import app.n_zik.innertube.models.responses.BrowseResponse
import app.n_zik.innertube.models.renderers.MusicCarouselShelfRenderer
import app.n_zik.innertube.models.responses.NextResponse
import app.n_zik.innertube.utils.findSectionByTitle
import app.n_zik.innertube.utils.from
import app.n_zik.innertube.utils.runCatchingNonCancellable

/** Loads recommendations within the current Browse session. */
suspend fun Innertube.relatedSongs(videoId: String) = runCatchingNonCancellable {
    val scope = browseExecution.homeBrowseScope(setLogin = true)
    scope.read { source ->
        source.locale = scope.session.locale
        val nextResponse = source.next(YouTubeClient.WEB_REMIX, videoId = videoId)
            .requireSuccess("Next").innertubeBody<NextResponse>()

        val tabs = nextResponse
            .contents
            ?.singleColumnMusicWatchNextResultsRenderer
            ?.tabbedRenderer
            ?.watchNextTabbedResultsRenderer
            ?.tabs

        val browseId = tabs?.let(::findSimilarTabBrowseId)
            ?: return@read null

        check(scope.current())
        // The shelf is matched by its English title.
        source.locale = scope.session.locale.copy(hl = "en")
        val response = source.browse(YouTubeClient.WEB_REMIX, browseId = browseId, setLogin = scope.setLogin)
            .requireSuccess("Related").innertubeBody<BrowseResponse>()

        val sectionListRenderer = response
            .contents
            ?.sectionListRenderer

        Innertube.RelatedSongs(
            songs = sectionListRenderer
                ?.findSectionByTitle("You might also like")
                ?.musicCarouselShelfRenderer
                ?.contents
                ?.mapNotNull(MusicCarouselShelfRenderer.Content::musicResponsiveListItemRenderer)
                ?.mapNotNull(Innertube.SongItem::from)
        )
    }
}

/** The MPTR prefix is stable across changes to tab order. */
internal fun findSimilarTabBrowseId(
    tabs: List<NextResponse.Contents.SingleColumnMusicWatchNextResultsRenderer
        .TabbedRenderer.WatchNextTabbedResultsRenderer.Tab>
): String? = tabs
    .mapNotNull { it.tabRenderer?.endpoint?.browseEndpoint?.browseId }
    .firstOrNull { it.startsWith("MPTR") }
