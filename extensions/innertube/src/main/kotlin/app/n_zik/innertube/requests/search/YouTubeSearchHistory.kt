package app.n_zik.innertube.requests.search

import java.util.concurrent.atomic.AtomicBoolean

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.JsonObject

internal suspend fun loadSearchHistory(
    current: () -> Boolean,
    read: suspend () -> JsonObject,
    remove: suspend (String) -> Unit,
): YouTubeSearchHistory {
    suspend fun refresh(): Map<String, String?> {
        currentCoroutineContext().ensureActive()
        check(current())
        val result = parseSearchHistory(read())
        currentCoroutineContext().ensureActive()
        check(current())
        return result
    }
    return YouTubeSearchHistory(refresh(), current, ::refresh, remove)
}

/** A confirmed delete consumes the displayed snapshot, including on an uncertain POST. */
class YouTubeSearchHistory internal constructor(
    private val rows: Map<String, String?>,
    private val current: () -> Boolean,
    private val refresh: suspend () -> Map<String, String?>,
    private val remove: suspend (String) -> Unit,
) {
    private val used = AtomicBoolean()
    val queries = rows.keys.toList()

    /** Opaque or ambiguous entries stay readable. */
    fun canRemove(query: String): Boolean {
        val token = rows[query] ?: return false
        return rows.values.count { it == token } == 1
    }

    private suspend fun send(token: String) {
        currentCoroutineContext().ensureActive()
        check(current())
        remove(token)
        currentCoroutineContext().ensureActive()
        check(current())
    }

    private fun snapshot(page: Map<String, String?>) = YouTubeSearchHistory(page, current, refresh, remove)

    /** Returns the verified history after removing a confirmed entry. */
    suspend fun removeQuery(query: String): YouTubeSearchHistory {
        require(canRemove(query))
        check(used.compareAndSet(false, true))
        send(requireNotNull(rows[query]))
        val page = refresh()
        check(page.keys.none { it.equals(query, ignoreCase = true) }) { "Search removal not confirmed" }
        return snapshot(page)
    }

    /** Clears only YouTube searches. Guard against cached pages and repeated tokens. */
    suspend fun clear(): YouTubeSearchHistory {
        check(used.compareAndSet(false, true))
        val sent = mutableSetOf<String>()
        var page = rows
        var stale = 0
        repeat(100) {
            if (page.isEmpty()) return snapshot(page)
            val tokens = page.values.filterNotNull()
            check(tokens.size == tokens.toSet().size) { "Ambiguous search history tokens" }
            val pending = tokens.filterNot(sent::contains)
            if (pending.isEmpty()) {
                check(page.values.any { it != null } && ++stale < 5)
            } else {
                stale = 0
                for (token in pending) {
                    send(token)
                    sent += token
                }
            }
            delay(200)
            page = refresh()
        }
        check(page.isEmpty())
        return snapshot(page)
    }
}
