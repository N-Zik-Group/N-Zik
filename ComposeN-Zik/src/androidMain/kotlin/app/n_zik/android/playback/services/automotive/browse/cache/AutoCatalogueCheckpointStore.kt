package app.n_zik.android.playback.services.automotive.browse.cache

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class AutoCatalogueScope(val profile: String, val browseGeneration: Long)

/** Retains only interrupted provider pages. The browse tree owns the published rows. */
internal class AutoCatalogueCheckpointStore<T : Any> {
    private val lock = Any()
    private val requests = List(8) { Mutex() }
    private val checkpoints = LinkedHashMap<String, T>(8, 0.75f, true)
    private var scope: AutoCatalogueScope? = null
    private var epoch = 0L

    suspend fun <R : Any> load(
        scope: AutoCatalogueScope,
        parentId: String,
        canLoad: () -> Boolean,
        checkpoint: (R) -> T?,
        request: suspend (T?) -> R?,
    ): R? {
        val generation = synchronized(lock) {
            if (!canLoad()) return null
            if (this.scope != scope) {
                clearLocked()
                this.scope = scope
            }
            epoch
        }
        return requests[(parentId.hashCode() and Int.MAX_VALUE) % requests.size].withLock {
            val saved = synchronized(lock) {
                if (epoch != generation || !canLoad()) return@withLock null
                checkpoints[parentId]
            }
            val page = request(saved)
            synchronized(lock) {
                if (epoch != generation || !canLoad()) return@synchronized null
                if (page != null) {
                    val next = checkpoint(page)
                    if (next != null) {
                        checkpoints[parentId] = next
                        if (checkpoints.size > 8) checkpoints.remove(checkpoints.keys.first())
                    } else {
                        checkpoints.remove(parentId)
                    }
                }
                page
            }
        }
    }

    fun clear() = synchronized(lock) { clearLocked() }

    private fun clearLocked() {
        epoch++
        scope = null
        checkpoints.clear()
    }
}
