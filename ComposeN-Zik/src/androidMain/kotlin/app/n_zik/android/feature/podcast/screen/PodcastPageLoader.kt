package app.n_zik.android.feature.podcast.screen

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.feature.library.playlists.components.PodcastContinuationFailure
import app.n_zik.android.feature.library.playlists.components.PodcastPageCheckpoint
import app.n_zik.android.feature.library.playlists.components.loadCompletePodcastPage
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.innertube.Innertube

internal enum class PodcastPageStatus { Loading, Error, Empty, Content }

internal data class PodcastPageLoadState(
    val status: PodcastPageStatus = PodcastPageStatus.Loading,
    val page: Innertube.Podcast? = null,
    val loadedEpisodeCount: Int = 0,
    val partialEpisodes: List<Innertube.Podcast.EpisodeItem> = emptyList(),
    val partialPage: Innertube.Podcast? = null,
)

/** Keeps failed requests retryable without turning coroutine cancellation into a UI error. */
internal class PodcastPageLoader(
    initialPage: Innertube.Podcast? = null,
    private val fetchPage: (suspend (String) -> Innertube.Podcast)? = null,
) {
    private val mutableState = MutableStateFlow(initialPage?.loadedState() ?: PodcastPageLoadState())
    val state = mutableState.asStateFlow()
    private val requestLock = Any()
    private var currentRequest: Any? = null
    private var checkpoint: PodcastPageCheckpoint? = null

    suspend fun load(browseId: String, requestAllowed: () -> Boolean = { true }) {
        currentCoroutineContext().ensureActive()
        val request = Any()
        val resume = synchronized(requestLock) {
            currentRequest = request
            val saved = checkpoint?.takeIf { it.browseId == browseId }
            checkpoint = saved
            mutableState.value = PodcastPageLoadState(loadedEpisodeCount = saved?.page?.listEpisode?.size ?: 0)
            saved
        }
        val ownsRequest = { synchronized(requestLock) { currentRequest === request } && requestAllowed() }
        try {
            val page = if (fetchPage != null) {
                fetchPage(browseId)
            } else {
                withContext(NzikDispatchers.DATA) {
                    loadCompletePodcastPage(
                        browseId,
                        onEpisodeCount = { count -> publish(request) { it.copy(loadedEpisodeCount = count) } },
                        requestAllowed = ownsRequest,
                        checkpoint = resume,
                    )
                }
            }
            currentCoroutineContext().ensureActive()
            if (!ownsRequest()) throw CancellationException("Podcast browse scope changed")
            publish(request) {
                checkpoint = null
                page.loadedState()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            currentCoroutineContext().ensureActive()
            Timber.tag("PodcastPage").e(error, "Unable to load complete podcast page")
            publish(request) {
                val partial = error as? PodcastContinuationFailure
                checkpoint = partial?.checkpoint
                PodcastPageLoadState(
                    status = PodcastPageStatus.Error,
                    partialEpisodes = partial?.availableEpisodes.orEmpty(),
                    partialPage = partial?.partialPage,
                )
            }
        }
    }

    private fun publish(request: Any, next: (PodcastPageLoadState) -> PodcastPageLoadState) {
        synchronized(requestLock) {
            if (currentRequest === request) mutableState.value = next(mutableState.value)
        }
    }

    private fun Innertube.Podcast.loadedState() = PodcastPageLoadState(
        status = if (listEpisode.isEmpty()) PodcastPageStatus.Empty else PodcastPageStatus.Content,
        page = this,
    )
}
