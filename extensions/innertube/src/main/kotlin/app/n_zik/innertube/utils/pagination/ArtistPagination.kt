package app.n_zik.innertube.utils.pagination

import io.ktor.utils.io.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

import app.n_zik.innertube.requests.artist.ArtistItemsContinuationPage
import app.n_zik.innertube.requests.artist.ArtistItemsPage

internal suspend fun ArtistItemsPage.collectArtistItems(
    canContinue: () -> Boolean,
    request: suspend (String) -> Result<ArtistItemsContinuationPage?>,
): ArtistItemsPage {
    val loaded = items.toMutableList()
    var token = continuation
    val seen = continuationHistory()
    suspend fun next(continuation: String): ArtistItemsContinuationPage? {
        currentCoroutineContext().ensureActive()
        if (!canContinue()) throw CancellationException("Artist browse access changed")
        return request(continuation).getOrElse {
            if (it is CancellationException) throw it
            null
        }
    }

    while (token != null && token.isNotBlank() && token !in seen) {
        var page = next(token)
        for (attempt in 1..2) {
            if (page != null) break
            delay(1_000L * attempt)
            page = next(token)
        }
        if (page == null) break
        currentCoroutineContext().ensureActive()
        if (!canContinue()) throw CancellationException("Artist browse access changed")
        loaded += page.items
        seen += token
        token = page.continuation
    }
    return copy(items = loaded, continuation = token, completedContinuations = seen)
}
