package app.n_zik.android.ui.screens.searchresult

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.utils.plus

private const val PAGE_TIMEOUT_MS = 30_000L
private const val MAX_NO_PROGRESS_PAGES = 3

internal class ItemsPageLoadState(initialPending: Boolean) {
    var initialPending by mutableStateOf(initialPending)
    var loadingMore by mutableStateOf(false)
    var continuationFailed by mutableStateOf(false)
    var initialRetry by mutableIntStateOf(0)
    var continuationRetry by mutableIntStateOf(0)
}

private suspend fun <T : Innertube.Item> requestItemsPage(
    provider: suspend (String?) -> Result<Innertube.ItemsPage<T>?>?,
    continuation: String?,
): Result<Innertube.ItemsPage<T>?>? = try {
    withTimeoutOrNull(PAGE_TIMEOUT_MS) {
        withContext(NzikDispatchers.DATA) { provider(continuation) }
    }?.onFailure {
        currentCoroutineContext().ensureActive()
        Timber.tag("ItemsPage").w(it, "Failed to load items")
    }
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Exception) {
    Timber.tag("ItemsPage").w(error, "Failed to load items")
    Result.failure(error)
}

@Composable
internal fun <T : Innertube.Item> rememberItemsPageLoad(
    tag: String,
    searchQuery: String?,
    pageState: MutableState<Innertube.ItemsPage<T>?>,
    provider: (suspend (String?) -> Result<Innertube.ItemsPage<T>?>?)?,
    isOnline: Boolean,
    forceShimmer: Boolean,
    continuationBlocked: Boolean,
    isNearEnd: () -> Boolean,
): ItemsPageLoadState {
    val updatedProvider by rememberUpdatedState(provider)
    val updatedIsNearEnd by rememberUpdatedState(isNearEnd)
    val updatedContinuationBlocked by rememberUpdatedState(continuationBlocked)
    val state = remember(tag, searchQuery, pageState) {
        ItemsPageLoadState(pageState.value == null && provider != null)
    }
    val hasProvider = provider != null
    LaunchedEffect(state, hasProvider, isOnline, state.initialRetry) {
        val load = updatedProvider
        if (pageState.value != null || load == null) {
            state.initialPending = false
            return@LaunchedEffect
        }
        state.initialPending = true
        try {
            requestItemsPage(load, null)?.onSuccess { page ->
                pageState.value = page ?: Innertube.ItemsPage(null, null)
            }
        } finally {
            state.initialPending = false
        }
    }
    LaunchedEffect(state, hasProvider, isOnline, forceShimmer, state.continuationRetry) {
        val load = updatedProvider ?: return@LaunchedEffect
        if (!isOnline || forceShimmer || state.continuationFailed) return@LaunchedEffect
        var retry = state.continuationRetry > 0
        val requestedTokens = mutableSetOf<String>()
        var noProgressPages = 0
        while (true) {
            val page = snapshotFlow {
                pageState.value?.takeIf {
                    it.continuation != null && !updatedContinuationBlocked && (retry || updatedIsNearEnd())
                }
            }.first { it != null } ?: return@LaunchedEffect
            val token = page.continuation ?: return@LaunchedEffect
            retry = false
            state.loadingMore = true
            try {
                requestedTokens.add(token)
                val result = requestItemsPage(load, token)
                if (result == null || result.isFailure) {
                    state.continuationFailed = true
                    return@LaunchedEffect
                }
                val next = result.getOrNull()
                if (next == null) {
                    pageState.value = page.copy(continuation = null)
                    return@LaunchedEffect
                }

                val merged = withContext(NzikDispatchers.DATA) { page + next }
                noProgressPages = if (merged.items.orEmpty().size > page.items.orEmpty().size) {
                    0
                } else {
                    noProgressPages + 1
                }
                val stalled = next.continuation != null &&
                    (next.continuation in requestedTokens || noProgressPages >= MAX_NO_PROGRESS_PAGES)
                pageState.value = if (stalled) merged.copy(continuation = token) else merged
                if (stalled) {
                    state.continuationFailed = true
                    return@LaunchedEffect
                }
                delay(250) // Let the loaded rows reach the viewport before checking its end again.
            } finally {
                state.loadingMore = false
            }
        }
    }
    return state
}
