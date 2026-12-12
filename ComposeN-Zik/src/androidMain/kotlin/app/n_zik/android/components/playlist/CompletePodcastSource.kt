package app.n_zik.android.components.playlist

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.PlaylistBrowseRequest
import app.n_zik.innertube.capturePodcastBrowseRequest
import app.n_zik.innertube.podcastBrowseBody
import app.n_zik.innertube.models.BrowseResponse.ContinuationItemRenderer
import app.n_zik.innertube.models.Thumbnail
import app.n_zik.innertube.models.v0624.podcasts.BrowsePodcastsResponse0624
import app.n_zik.innertube.models.v0624.podcasts.Continuation
import app.n_zik.innertube.models.v0624.podcasts.MusicShelfRendererContent
import app.n_zik.innertube.requests.parsePodcastData
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.Json

// Podcast menu decorations evolve independently of the shelf data used below.
private val podcastResponseJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
}

/** Decodes optional upstream enum additions without weakening complete-page validation. */
internal fun decodePodcastBrowseResponse(body: String): BrowsePodcastsResponse0624 =
    podcastResponseJson.decodeFromString<BrowsePodcastsResponse0624>(body)

private fun continuationToken(
    entries: List<Continuation>,
    inline: List<ContinuationItemRenderer>,
): String? {
    val tokens = (
        entries.map { it.nextContinuationData?.continuation } +
            inline.map { it.continuationEndpoint?.continuationCommand?.token }
    ).distinct()
    require(tokens.none { it.isNullOrBlank() }) { "Missing podcast continuation token" }
    require(tokens.size <= 1) { "Ambiguous podcast continuation" }
    return tokens.singleOrNull()
}

private fun List<MusicShelfRendererContent>.episodes(author: String?): List<Innertube.Podcast.EpisodeItem> {
    require(all { it.musicMultiRowListItemRenderer != null || it.continuationItemRenderer != null }) {
        "Unknown podcast episode row"
    }
    return parsePodcastData(filter { it.musicMultiRowListItemRenderer != null }, author).validatedEpisodes()
}

private data class PodcastEpisodePage(
    val rows: List<MusicShelfRendererContent>,
    val continuations: List<Continuation> = emptyList(),
) {
    fun nextToken(): String? = continuationToken(continuations, rows.mapNotNull { it.continuationItemRenderer })
}

private fun BrowsePodcastsResponse0624.episodeContinuationPage(): PodcastEpisodePage {
    val continuation = continuationContents
    val shelf = continuation?.musicShelfContinuation ?: continuation?.musicPlaylistShelfContinuation
    if (shelf != null) {
        return PodcastEpisodePage(
            requireNotNull(shelf.contents).map {
                MusicShelfRendererContent(it.musicMultiRowListItemRenderer, it.continuationItemRenderer)
            },
            shelf.continuations.orEmpty(),
        )
    }

    val section = continuation?.sectionListContinuation
    if (section != null) {
        val contents = requireNotNull(section.contents)
        val shelves = contents.mapNotNull { it.musicShelfRenderer }
        require(shelves.size == 1 || contents.isEmpty()) {
            "Missing podcast continuation shelf"
        }
        return PodcastEpisodePage(
            shelves.flatMap { requireNotNull(it.contents) },
            section.continuations.orEmpty() + shelves.flatMap { it.continuations.orEmpty() },
        )
    }

    val actions = (onResponseReceivedActions.orEmpty() + onResponseReceivedCommands.orEmpty())
        .mapNotNull { it.appendContinuationItemsAction }
        .distinct()
    require(actions.isNotEmpty()) { "Missing podcast continuation shelf" }
    return PodcastEpisodePage(actions.flatMap { requireNotNull(it.continuationItems) })
}

internal data class PodcastPageCheckpoint(
    val browseId: String,
    val page: Innertube.Podcast,
    val nextToken: String?,
    val completedTokens: Set<String> = emptySet(),
    val browseGeneration: Long? = null,
    val browseRequest: PlaylistBrowseRequest? = null,
)

internal class PodcastContinuationFailure(
    val availableEpisodes: List<Innertube.Podcast.EpisodeItem>,
    cause: Exception,
    val partialPage: Innertube.Podcast? = null,
    val checkpoint: PodcastPageCheckpoint? = null,
) : IllegalStateException("Could not complete podcast pagination", cause)

private fun List<Innertube.Podcast.EpisodeItem>.validatedEpisodes(): List<Innertube.Podcast.EpisodeItem> {
    require(all { it.videoId.isNotBlank() && it.title.isNotBlank() }) { "Malformed podcast episode" }
    return this
}

/** Loads every podcast shelf page or fails before the caller can replace saved membership. */
internal suspend fun loadCompletePodcastEpisodes(
    browseId: String,
    browse: (suspend (String?, String?) -> BrowsePodcastsResponse0624)? = null,
): List<Innertube.Podcast.EpisodeItem> = loadCompletePodcastPage(browseId, browse = browse).listEpisode

/** Shares complete-snapshot validation between online browsing, imports and saved feeds. */
internal suspend fun loadCompletePodcastPage(
    browseId: String,
    onEpisodeCount: ((Int) -> Unit)? = null,
    requestAllowed: () -> Boolean = { true },
    checkpoint: PodcastPageCheckpoint? = null,
    browse: (suspend (String?, String?) -> BrowsePodcastsResponse0624)? = null,
): Innertube.Podcast {
    require(browseId.startsWith("MPSP")) { "Not a podcast browse endpoint" }
    val generation = Innertube.browseSessionGeneration.value
    suspend fun checkScope() {
        currentCoroutineContext().ensureActive()
        if (!requestAllowed() || Innertube.browseSessionGeneration.value != generation) {
            throw CancellationException("Podcast browse scope changed")
        }
    }
    val retained = checkpoint?.takeIf {
        it.browseId == browseId && it.browseGeneration == generation
    }
    checkScope()
    val browseRequest = if (browse == null) retained?.browseRequest ?: Innertube.capturePodcastBrowseRequest() else null
    suspend fun request(id: String?, token: String?): BrowsePodcastsResponse0624 {
        checkScope()
        val response = browse?.invoke(id, token)
            ?: decodePodcastBrowseResponse(Innertube.podcastBrowseBody(checkNotNull(browseRequest), id, token))
        return response.also { checkScope() }
    }
    val start = retained ?: request(browseId, null).initialPodcastCheckpoint(browseId)
    val episodes = start.page.listEpisode.toMutableList()
    val seen = start.completedTokens.toMutableSet()
    var next = start.nextToken
    try {
        onEpisodeCount?.invoke(episodes.size)
        while (next != null) {
            val token = next
            require(token !in seen) { "Repeated podcast continuation" }
            val continuation = try {
                request(null, token)
            } catch (_: IOException) {
                delay(1_000)
                request(null, token)
            }.episodeContinuationPage()
            val pageEpisodes = continuation.rows.episodes(start.page.author)
            val continuationToken = continuation.nextToken()
            episodes += pageEpisodes
            seen += token
            next = continuationToken
            onEpisodeCount?.invoke(episodes.size)
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        checkScope()
        val partialPage = start.page.copy(listEpisode = episodes.toList())
        val resume = next?.takeUnless { it in seen }?.let { token ->
            PodcastPageCheckpoint(browseId, partialPage, token, seen.toSet(), generation, browseRequest)
        }
        throw PodcastContinuationFailure(partialPage.listEpisode, error, partialPage, resume)
    }
    checkScope()
    return start.page.copy(listEpisode = episodes)
}

private fun BrowsePodcastsResponse0624.initialPodcastCheckpoint(browseId: String): PodcastPageCheckpoint {
    val renderer = requireNotNull(contents?.twoColumnBrowseResultsRenderer)
    val header = requireNotNull(renderer.tabs?.firstOrNull()?.tabRenderer?.content?.sectionListRenderer
        ?.contents?.firstOrNull()?.musicResponsiveHeaderRenderer) { "Missing podcast header" }
    val title = requireNotNull(header.title?.runs?.firstOrNull()?.text)
    require(title.isNotBlank()) { "Missing podcast title" }
    val creator = header.straplineTextOne?.runs.orEmpty().firstOrNull { !it.text.isNullOrBlank() }
    val author = creator?.text
    val authorBrowseId = creator?.navigationEndpoint?.browseEndpoint?.browseID
        ?.takeIf { it.startsWith("UC") && it.length > 2 }
    val section = requireNotNull(renderer.secondaryContents?.sectionListRenderer)
    val shelf = requireNotNull(section.contents.orEmpty().firstNotNullOfOrNull { it.musicShelfRenderer }) {
        "Missing podcast shelf"
    }
    val initial = PodcastEpisodePage(requireNotNull(shelf.contents), shelf.continuations.orEmpty())
    val page = Innertube.Podcast(
        title = title,
        author = author,
        authorBrowseId = authorBrowseId,
        authorThumbnail = header.straplineThumbnail?.musicThumbnailRenderer?.thumbnail?.thumbnails
            ?.maxByOrNull { (it.width ?: 0) * (it.height ?: 0) }?.url,
        thumbnail = background?.musicThumbnailRenderer?.thumbnail?.thumbnails.orEmpty().map {
            Thumbnail(url = it.url.orEmpty(), width = it.width?.toInt(), height = it.height?.toInt())
        },
        description = header.description?.musicDescriptionShelfRenderer?.description?.runs
            ?.joinToString("") { it.text.orEmpty() }.orEmpty(),
        listEpisode = initial.rows.episodes(author),
    )
    val next = try {
        initial.nextToken() ?: continuationToken(section.continuations.orEmpty(), emptyList())
    } catch (error: IllegalArgumentException) {
        throw PodcastContinuationFailure(page.listEpisode, error, partialPage = page)
    }
    return PodcastPageCheckpoint(browseId, page, next)
}
