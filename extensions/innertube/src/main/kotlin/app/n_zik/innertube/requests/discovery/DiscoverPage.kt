package app.n_zik.innertube.requests.discovery

import com.metrolist.innertubex.models.YouTubeClient
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.transport.InnertubeHttpException
import app.n_zik.innertube.transport.innertubeBody
import app.n_zik.innertube.commands.requireSuccess
import app.n_zik.innertube.models.responses.BrowseResponse
import app.n_zik.innertube.models.renderers.MusicTwoRowItemRenderer
import app.n_zik.innertube.models.common.oddElements
import app.n_zik.innertube.models.common.splitBySeparator
import app.n_zik.innertube.browse.readCatalogueSession
import app.n_zik.innertube.requests.catalogue.loadCatalogueSections
import app.n_zik.innertube.requests.clips.items

private val explorePages = ExplorePageCache()

/** Reuse the parsed Explore page briefly across the callers that show its shelves. */
suspend fun Innertube.discoverPage(forceRefresh: Boolean = false): Result<Innertube.DiscoverPage> = try {
    if (offlineGate?.invoke() == false) throw InnertubeHttpException("browse", HttpStatusCode.ServiceUnavailable)
    val extraction = extractionTransport()
    val transport = extraction.innerTube
    val initialSession = transport.sessionSnapshot()
    if (initialSession.visitorData.isNullOrBlank()) transport.fetchFreshVisitorData(initialSession)
    val session = transport.sessionSnapshot()
    val generation = browseSessionGeneration.value
    fun requireCurrentRequest() {
        if (generation != browseSessionGeneration.value ||
            extractionTransport().innerTube !== transport || transport.sessionSnapshot() != session) {
            throw CancellationException("YouTube Explore session changed")
        }
    }

    val key = ExploreCacheKey(extraction.generation, session.generation)
    val page = explorePages.load(key, forceRefresh, ::requireCurrentRequest) {
        requireCurrentRequest()
        readCatalogueSession(permitted = {
            requireCurrentRequest()
            true
        }) { isolated, authenticated ->
            val response = isolated.browse(
                client = YouTubeClient.WEB_REMIX, browseId = "FEmusic_explore", setLogin = authenticated,
            )
            parseExplorePage(response.requireSuccess("Explore").innertubeBody())
        }
    }
    requireCurrentRequest()
    Result.success(page)
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Exception) {
    Result.failure(error)
}

private fun Innertube.parseExplorePage(response: BrowseResponse): Innertube.DiscoverPage {
    val shelves = response.contents?.singleColumnBrowseResultsRenderer?.tabs
        ?.firstOrNull()?.tabRenderer?.content?.sectionListRenderer?.contents
    return Innertube.DiscoverPage(
        newReleaseAlbums = shelves?.find {
            it.musicCarouselShelfRenderer?.header?.musicCarouselShelfBasicHeaderRenderer
                ?.moreContentButton?.buttonRenderer?.navigationEndpoint?.browseEndpoint?.browseId == "FEmusic_new_releases_albums"
        }?.musicCarouselShelfRenderer?.contents?.mapNotNull { it.musicTwoRowItemRenderer?.toNewReleaseAlbumPage() }
            .orEmpty(),
        moods = shelves?.find {
            it.musicCarouselShelfRenderer?.header?.musicCarouselShelfBasicHeaderRenderer
                ?.moreContentButton?.buttonRenderer?.navigationEndpoint?.browseEndpoint?.browseId == "FEmusic_moods_and_genres"
        }?.musicCarouselShelfRenderer?.contents?.mapNotNull { it.musicNavigationButtonRenderer?.toMood() }
            .orEmpty()
    )
}

/** Reads the dedicated catalogue rather than the short Home shelf. */
suspend fun Innertube.newReleaseCatalogue() = dedicatedCatalogue("FEmusic_new_releases_albums")

/** Loads every mood section under the current Browse preference. */
suspend fun Innertube.moodCatalogue() = dedicatedCatalogue("FEmusic_moods_and_genres")

private suspend fun Innertube.dedicatedCatalogue(id: String): Result<Innertube.DiscoverPage> = try {
    val (_, sections) = loadCatalogueSections(id)
    val albums = sections.flatMap { row ->
        row.gridRenderer?.items.orEmpty().mapNotNull { it.musicTwoRowItemRenderer } +
            row.musicCarouselShelfRenderer?.contents.orEmpty().mapNotNull { it.musicTwoRowItemRenderer }
    }.filter { it.isAlbum || it.navigationEndpoint?.browseEndpoint?.browseId?.startsWith("MPRE") == true }
        .map { it.toNewReleaseAlbumPage() }.distinctBy { it.key }
    val moods = sections.flatMap { row ->
        row.gridRenderer?.items.orEmpty().mapNotNull { it.musicNavigationButtonRenderer?.toMood() } +
            row.musicCarouselShelfRenderer?.contents.orEmpty().mapNotNull { it.musicNavigationButtonRenderer?.toMood() }
    }.distinctBy { it.endpoint.params ?: it.title }
    check(if (id == "FEmusic_new_releases_albums") albums.isNotEmpty() else moods.isNotEmpty()) {
        "Empty discovery catalogue"
    }
    Result.success(Innertube.DiscoverPage(albums, moods))
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Exception) {
    Result.failure(failure)
}

suspend fun Innertube.discoverPageNewAlbums() = newReleaseCatalogue().map { page ->
    Innertube.DiscoverPageAlbums(newReleaseAlbums = page.newReleaseAlbums)
}

fun MusicTwoRowItemRenderer.toNewReleaseAlbumPage() = Innertube.AlbumItem(
    info = Innertube.Info(
        name = title?.text,
        endpoint = navigationEndpoint?.browseEndpoint
    ),
    authors = subtitle?.runs?.filter { it.navigationEndpoint?.browseEndpoint?.browseId?.startsWith("UC") == true }
        ?.ifEmpty { subtitle.runs.splitBySeparator()?.getOrNull(1)?.oddElements().orEmpty() }?.map {
        Innertube.Info(
            name = it.text,
            endpoint = it.navigationEndpoint?.browseEndpoint
        )
    },
    year = subtitle?.runs?.lastOrNull()?.text,
    thumbnail = thumbnailRenderer?.musicThumbnailRenderer?.thumbnail?.thumbnails?.firstOrNull()
)
