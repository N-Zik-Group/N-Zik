package app.n_zik.android.playback.services.automotive.browse.search

import java.util.UUID

import androidx.media3.common.MediaItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber

/** Bounded provider pages per exact category/query, with single-flight, retryable continuations. */
class AutoSearchWindowStore(private val maxWindows: Int = 16, private val maxTokens: Int = 128) {
    data class Batch(val items: List<MediaItem>, val continuation: String?)
    data class Window(val parentId: String, val items: List<MediaItem>, val nextToken: String?, val pageNumber: Int)
    private class State(val owner: String, val epoch: Long) {
        val mutex = Mutex()
        var first: Page? = null
        var activeToken: String? = null
    }
    private class Page(val window: Window, val continuation: Continuation?)
    private class Continuation(val token: String, val previous: Continuation?) {
        fun contains(cursor: String): Boolean {
            var history: Continuation? = this
            while (history != null) {
                if (history.token == cursor) return true
                history = history.previous
            }
            return false
        }
    }
    private class Route(val previous: Page, var page: Page? = null) {
        val parent: String get() = previous.window.parentId
    }
    private val lock = Any()
    private val windows = LinkedHashMap<String, State>()
    private val tokens = LinkedHashMap<String, Route>()
    private var owner: String? = null
    private var epoch = 0L

    init { require(maxWindows > 0 && maxTokens > 0) }

    /** Resolves opaque routes only inside the owning profile/connectivity generation. */
    fun parentFor(token: String, expectedOwner: String): String? = synchronized(lock) {
        if (owner == expectedOwner) tokens[token]?.parent else null
    }

    suspend fun load(
        parentId: String,
        expectedOwner: String,
        currentOwner: () -> String?,
        token: String? = null,
        fetch: suspend (String?) -> Batch,
    ): Window? {
        val state = searchState(parentId, expectedOwner, currentOwner, token) ?: return null
        return state.mutex.withLock {
            val route = synchronized(lock) {
                if (!owns(parentId, state, currentOwner)) return@withLock null
                val requested = if (token == null) null else tokens[token] ?: return@withLock null
                val cached = if (requested == null) state.first else requested.page
                if (cached != null) return@withLock expose(state, cached)
                requested
            }
            val batch = try {
                fetch(route?.previous?.continuation?.token)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Timber.tag("AutoSearchWindow").w(exception, "Search batch failed; keeping previous page")
                return@withLock synchronized(lock) {
                    if (owns(parentId, state, currentOwner)) route?.previous?.let { expose(state, it) } else null
                }
            }
            publishWindow(parentId, state, currentOwner, token, route, batch)
        }
    }

    private fun searchState(
        parentId: String,
        expectedOwner: String,
        currentOwner: () -> String?,
        token: String?,
    ): State? {
        return synchronized(lock) {
            if (currentOwner() != expectedOwner) return null
            if (owner != expectedOwner) clearLocked(expectedOwner)
            if (token != null && tokens[token]?.parent != parentId) return null
            windows.getOrPut(parentId) { State(expectedOwner, epoch) }.also {
                while (windows.size > maxWindows) {
                    val oldest = windows.keys.first()
                    windows.remove(oldest)
                    tokens.entries.removeAll { entry -> entry.value.parent == oldest }
                }
            }
        }
    }

    private fun publishWindow(
        parentId: String,
        state: State,
        currentOwner: () -> String?,
        token: String?,
        route: Route?,
        batch: Batch,
    ): Window? {
        return synchronized(lock) {
            if (!owns(parentId, state, currentOwner) || (token != null && tokens[token] !== route)) {
                return@synchronized null
            }
            val previous = route?.previous?.continuation
            val cursor = batch.continuation?.takeIf { it.isNotBlank() && previous?.contains(it) != true }
            val next = cursor?.let { UUID.randomUUID().toString() }
            val window = Window(parentId, batch.items.toList(), next, (route?.previous?.window?.pageNumber ?: 0) + 1)
            val page = Page(window, cursor?.let { Continuation(it, previous) })
            if (route == null) state.first = page else route.page = page
            expose(state, page)
        }
    }

    /** A retained page can regenerate its outgoing route after older history expired. Called under lock. */
    private fun expose(state: State, page: Page): Window {
        val next = page.window.nextToken
        state.activeToken = next
        if (next != null) tokens.getOrPut(next) { Route(page) }
        val active = windows.values.mapNotNull { it.activeToken }.toSet()
        while (tokens.size > maxTokens + active.size) {
            val expired = tokens.keys.firstOrNull { it !in active } ?: break
            tokens.remove(expired)
        }
        return page.window
    }

    /** New searches and availability changes reject pending publication without cancelling playback. */
    fun clear() = synchronized(lock) { clearLocked(null) }

    private fun owns(parent: String, state: State, currentOwner: () -> String?): Boolean =
        state.epoch == epoch && state.owner == owner && windows[parent] === state && currentOwner() == state.owner

    private fun clearLocked(nextOwner: String?) {
        epoch++
        owner = nextOwner
        windows.clear()
        tokens.clear()
    }
}
