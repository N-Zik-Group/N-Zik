package app.n_zik.android.feature.library.playlists.components

import java.io.IOException

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.Json

import app.n_zik.innertube.browse.capturePodcastBrowseRequest
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.podcasts.BrowsePodcastsResponse
import app.n_zik.innertube.models.podcasts.Continuation
import app.n_zik.innertube.models.podcasts.MusicShelfRendererContent
import app.n_zik.innertube.models.podcasts.SecondaryContentsSectionListRenderer
import app.n_zik.innertube.models.renderers.Thumbnail
import app.n_zik.innertube.browse.PlaylistBrowseRequest
import app.n_zik.innertube.browse.podcastBrowseBody
import app.n_zik.innertube.requests.catalogue.parsePodcastData

// Podcast menu decorations evolve independently of the shelf data used below.
private val podcastResponseJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
}

/** Decodes optional upstream enum additions without weakening complete-page validation. */
internal fun decodePodcastBrowseResponse(body: String): BrowsePodcastsResponse =
    podcastResponseJson.decodeFromString<BrowsePodcastsResponse>(body)

private fun List<MusicShelfRendererContent>.episodes(author: String?): List<Innertube.Podcast.EpisodeItem> {
    require(all { it.musicMultiRowListItemRenderer != null || it.continuationItemRenderer != null }) {
        "Unknown podcast episode row"
    }
    return parsePodcastData(filter { it.musicMultiRowListItemRenderer != null }, author).validatedEpisodes()
}

internal data class PodcastBranch(
    val episodes: List<Innertube.Podcast.EpisodeItem>,
    val tokens: List<String>,
    val malformed: Boolean = false,
)

private fun podcastBranch(
    author: String?,
    rows: List<MusicShelfRendererContent>,
    continuations: List<Continuation> = emptyList(),
): PodcastBranch {
    val inline = rows.mapNotNull { it.continuationItemRenderer }
    val candidates = inline.mapNotNull { it.continuationEndpoint?.continuationCommand?.token } +
        continuations.mapNotNull { it.nextContinuationData?.continuation }
    val tokens = candidates.filter(String::isNotBlank).distinct()
    val malformed = tokens.isEmpty() && (inline.isNotEmpty() || continuations.isNotEmpty())
    return PodcastBranch(rows.episodes(author), tokens, malformed)
}

private fun List<PodcastBranch>.distinctTokens(): List<PodcastBranch> {
    val unique = mutableSetOf<String>()
    return map { it.copy(tokens = it.tokens.filter(unique::add)) }
}

private fun SecondaryContentsSectionListRenderer.branches(author: String?): List<PodcastBranch> {
    return requireNotNull(contents).map { row ->
        val shelf = row.musicShelfRenderer
        val rows = shelf?.contents
        if (shelf == null || rows == null) PodcastBranch(emptyList(), emptyList(), malformed = true)
        else podcastBranch(author, rows, shelf.continuations.orEmpty())
    } + podcastBranch(author, emptyList(), continuations.orEmpty())
}

private fun BrowsePodcastsResponse.episodeBranches(author: String?): List<PodcastBranch> {
    val continuation = continuationContents
    val shelves = listOfNotNull(continuation?.musicShelfContinuation, continuation?.musicPlaylistShelfContinuation)
    val section = continuation?.sectionListContinuation
    if (shelves.isNotEmpty() || section != null) {
        return shelves.distinct().map { shelf ->
            podcastBranch(
                author,
                requireNotNull(shelf.contents).map {
                    MusicShelfRendererContent(it.musicMultiRowListItemRenderer, it.continuationItemRenderer)
                },
                shelf.continuations.orEmpty(),
            )
        } + section?.branches(author).orEmpty()
    }
    val actions = (onResponseReceivedActions.orEmpty() + onResponseReceivedCommands.orEmpty())
        .mapNotNull { it.appendContinuationItemsAction }.distinct()
    require(actions.isNotEmpty()) { "Missing podcast continuation shelf" }
    return actions.map { podcastBranch(author, requireNotNull(it.continuationItems)) }
}

// Drain only the validated prefix. A later shelf belongs after every child of the preceding shelf.
private fun ArrayDeque<PodcastBranch>.drainPrefix(episodes: MutableList<Innertube.Podcast.EpisodeItem>) {
    while (isNotEmpty()) {
        val branch = first()
        episodes += branch.episodes
        require(!branch.malformed) { "Invalid podcast shelf or continuation" }
        removeFirst()
        if (branch.tokens.isNotEmpty()) {
            addFirst(branch.copy(episodes = emptyList()))
            break
        }
    }
}

internal data class PodcastPageCheckpoint(
    val browseId: String,
    val page: Innertube.Podcast,
    val pending: List<PodcastBranch>,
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
    browse: (suspend (String?, String?) -> BrowsePodcastsResponse)? = null,
): List<Innertube.Podcast.EpisodeItem> = loadCompletePodcastPage(browseId, browse = browse).listEpisode

/** Shares complete-snapshot validation between online browsing, imports and saved feeds. */
internal suspend fun loadCompletePodcastPage(
    browseId: String,
    onEpisodeCount: ((Int) -> Unit)? = null,
    requestAllowed: () -> Boolean = { true },
    checkpoint: PodcastPageCheckpoint? = null,
    browse: (suspend (String?, String?) -> BrowsePodcastsResponse)? = null,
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
    suspend fun request(id: String?, token: String?): BrowsePodcastsResponse {
        checkScope()
        val response = browse?.invoke(id, token)
            ?: decodePodcastBrowseResponse(Innertube.podcastBrowseBody(checkNotNull(browseRequest), id, token))
        return response.also { checkScope() }
    }
    val start = retained ?: request(browseId, null).initialPodcastCheckpoint(browseId)
    val episodes = start.page.listEpisode.toMutableList()
    val seen = start.completedTokens.toMutableSet()
    val pending = ArrayDeque(start.pending)
    try {
        pending.drainPrefix(episodes)
        onEpisodeCount?.invoke(episodes.size)
        while (pending.isNotEmpty()) {
            val token = pending.first().tokens.first()
            require(token !in seen) { "Repeated podcast continuation" }
            val continuation = try {
                request(null, token)
            } catch (_: IOException) {
                delay(1_000)
                request(null, token)
            }.episodeBranches(start.page.author).distinctTokens()
            val siblings = pending.removeFirst().tokens.drop(1)
            if (siblings.isNotEmpty()) pending.addFirst(PodcastBranch(emptyList(), siblings))
            continuation.asReversed().forEach { pending.addFirst(it) }
            seen += token
            pending.drainPrefix(episodes)
            onEpisodeCount?.invoke(episodes.size)
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        checkScope()
        val partialPage = start.page.copy(listEpisode = episodes.toList())
        val resume = pending.takeIf { it.firstOrNull()?.tokens?.firstOrNull()?.let { token -> token !in seen } == true }?.let {
            PodcastPageCheckpoint(browseId, partialPage, it.toList(), seen.toSet(), generation, browseRequest)
        }
        throw PodcastContinuationFailure(partialPage.listEpisode, error, partialPage, resume)
    }
    checkScope()
    return start.page.copy(listEpisode = episodes)
}

private fun BrowsePodcastsResponse.initialPodcastCheckpoint(browseId: String): PodcastPageCheckpoint {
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
    require(!section.contents.isNullOrEmpty()) { "Missing podcast shelf" }
    val pending = ArrayDeque(section.branches(author).distinctTokens())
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
        listEpisode = emptyList(),
    )
    return PodcastPageCheckpoint(browseId, page, pending.toList())
}
