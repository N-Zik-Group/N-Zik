package app.n_zik.android.feature.search.components.paging

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import app.n_zik.android.feature.settings.components.accounts.youtube.useLoginForSearchKey
import app.n_zik.android.design.state.persist.persist
import app.n_zik.android.data.profiles.preferences.activeProfileKey
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.profilePreferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.utils.plus

private const val PAGE_TIMEOUT_MS = 30_000L

internal data class ItemsPageScope(
    val profile: String,
    val sessionGeneration: Long,
    val searchWithAccount: Boolean?,
    val searchGeneration: Long? = searchWithAccount?.let { Innertube.searchSessionGeneration.value },
) {
    fun cacheTag(tag: String) = "$tag/items/$profile/$sessionGeneration/$searchWithAccount/$searchGeneration"

    fun isCurrent(context: Context): Boolean =
        profile == getActiveProfile(context) && sessionGeneration == Innertube.browseSessionGeneration.value &&
            (searchWithAccount == null || searchWithAccount == Innertube.useLoginForSearch &&
                searchGeneration == Innertube.searchSessionGeneration.value)
}

@Composable
internal fun rememberItemsPageScope(isSearch: Boolean): ItemsPageScope {
    val context = LocalContext.current.applicationContext
    var profile by remember(context) { mutableStateOf(getActiveProfile(context)) }
    DisposableEffect(context) {
        val preferences = context.profilePreferences
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, changedKey ->
            if (changedKey == activeProfileKey || changedKey == null) profile = getActiveProfile(context)
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        profile = getActiveProfile(context)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val session by Innertube.browseSessionGeneration.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)
    val searchWithAccount = if (isSearch) {
        val preference by rememberPreference(useLoginForSearchKey, true)
        preference && Innertube.useLoginForSearch
    } else null
    val searchGeneration = if (isSearch) {
        val generation by Innertube.searchSessionGeneration.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)
        generation
    } else null
    return ItemsPageScope(profile, session, searchWithAccount, searchGeneration)
}

internal class ItemsPageContinuationState {
    var failedToken by mutableStateOf<String?>(null)
    val completedTokens = mutableSetOf<String>()
}

internal class ItemsPageLoadState(
    initialPending: Boolean,
    private val pageState: MutableState<out Innertube.ItemsPage<*>?>,
    val continuationState: ItemsPageContinuationState,
) {
    var initialPending by mutableStateOf(initialPending)
    var loadingMore by mutableStateOf(false)
    var initialRetry by mutableIntStateOf(0)
    var continuationRetry by mutableIntStateOf(0)
    private var consumedRetry = 0

    fun consumeContinuationRetry(): Boolean {
        if (continuationRetry == consumedRetry) return false
        consumedRetry = continuationRetry
        return true
    }

    var continuationFailed: Boolean
        get() = continuationState.failedToken?.let { it == pageState.value?.continuation } == true
        set(failed) { continuationState.failedToken = pageState.value?.continuation?.takeIf { failed } }
}

private suspend fun <T : Innertube.Item> requestItemsPage(
    provider: suspend (String?) -> Result<Innertube.ItemsPage<T>?>?,
    continuation: String?,
): Result<Innertube.ItemsPage<T>?>? = try {
    withTimeoutOrNull(PAGE_TIMEOUT_MS) {
        withContext(NzikDispatchers.DATA) { provider(continuation) }
    }?.onFailure {
        currentCoroutineContext().ensureActive()
        Timber.tag("ItemsPage").w("Failed to load items (%s)", it.javaClass.simpleName)
    }
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Exception) {
    Timber.tag("ItemsPage").w("Failed to load items (%s)", error.javaClass.simpleName)
    Result.failure(error)
}

@Composable
internal fun <T : Innertube.Item> rememberItemsPageLoad(
    tag: String,
    searchQuery: String?,
    pageState: MutableState<Innertube.ItemsPage<T>?>,
    requestScope: ItemsPageScope,
    provider: (suspend (String?) -> Result<Innertube.ItemsPage<T>?>?)?,
    isOnline: Boolean,
    forceShimmer: Boolean,
    continuationBlocked: Boolean,
    isNearEnd: () -> Boolean,
): ItemsPageLoadState {
    val context = LocalContext.current.applicationContext
    val updatedProvider by rememberUpdatedState(provider)
    val updatedIsNearEnd by rememberUpdatedState(isNearEnd)
    val updatedContinuationBlocked by rememberUpdatedState(continuationBlocked)
    val continuationState by key(tag, searchQuery, requestScope) {
        persist("${requestScope.cacheTag(tag)}/continuation", ItemsPageContinuationState())
    }
    val state = remember(pageState, continuationState) {
        ItemsPageLoadState(pageState.value == null && provider != null, pageState, continuationState)
    }
    val hasProvider = provider != null
    LaunchedEffect(state, hasProvider, isOnline, state.initialRetry) {
        val load = updatedProvider
        if (pageState.value != null || load == null || !requestScope.isCurrent(context)) {
            state.initialPending = false
            return@LaunchedEffect
        }
        state.initialPending = true
        try {
            val page = requestItemsPage(load, null)?.getOrNull()
            if (page != null && requestScope.isCurrent(context)) pageState.value = page
        } finally {
            state.initialPending = false
        }
    }
    LaunchedEffect(state, hasProvider, isOnline, forceShimmer, state.continuationRetry) {
        val load = updatedProvider ?: return@LaunchedEffect
        if (!isOnline || forceShimmer || state.continuationFailed) return@LaunchedEffect
        collectContinuations(state, pageState, load, { requestScope.isCurrent(context) }) { retry, page ->
            !updatedContinuationBlocked && (retry || page.items.isNullOrEmpty() || updatedIsNearEnd())
        }
    }
    return state
}

private suspend fun <T : Innertube.Item> collectContinuations(
    state: ItemsPageLoadState,
    pageState: MutableState<Innertube.ItemsPage<T>?>,
    load: suspend (String?) -> Result<Innertube.ItemsPage<T>?>?,
    isCurrent: () -> Boolean,
    shouldLoad: (Boolean, Innertube.ItemsPage<T>) -> Boolean,
) {
    var retry = state.consumeContinuationRetry()
    while (true) {
        val page = snapshotFlow {
            pageState.value?.takeIf { it.continuation != null && shouldLoad(retry, it) }
        }.first { it != null } ?: return
        val token = page.continuation ?: return
        if (!isCurrent()) return
        retry = false
        state.loadingMore = true
        try {
            val next = requestItemsPage(load, token)?.getOrNull()
            if (!isCurrent()) return
            if (next == null) {
                state.continuationFailed = true
                return
            }
            val merged = withContext(NzikDispatchers.DATA) { page + next }
            if (!isCurrent()) return
            val completed = state.continuationState.completedTokens
            if (next.continuation?.let { it == token || it in completed } == true) {
                pageState.value = merged.copy(continuation = token)
                state.continuationFailed = true
                return
            }
            completed.add(token)
            pageState.value = merged
            delay(250) // Let the loaded rows reach the viewport before checking its end again.
        } finally {
            state.loadingMore = false
        }
    }
}
