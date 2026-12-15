package app.n_zik.android.components.ui.screens.home.quickpicks

import java.security.MessageDigest

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import app.n_zik.innertube.utils.parseCookieString

/** Session identity stays in memory and never appears in diagnostics. */
internal data class HomeAccountIdentity(
    private val session: String?,
    val useLoginForBrowse: Boolean,
    private val channel: String?,
    private val authUser: String?,
) {
    // Only the channel identifier is hashed. Session credentials never enter shortcut storage.
    fun shortcutOwner(): String? {
        if (session.isNullOrBlank()) return if (channel.isNullOrBlank()) "guest" else null
        if (channel.isNullOrBlank()) return null
        return MessageDigest.getInstance("SHA-256").digest(channel.toByteArray()).toHexString()
    }

    override fun toString(): String = "HomeAccountIdentity(redacted)"
}

internal fun quickPicksAccountIdentity(
    cookie: String,
    useLoginForBrowse: Boolean,
    channel: String? = null,
    authUser: String? = null,
): HomeAccountIdentity {
    val cookies = parseCookieString(cookie)
    val session = cookies["SAPISID"] ?: cookies["__Secure-3PAPISID"] ?: cookies["__Secure-1PAPISID"]
    return HomeAccountIdentity(session, useLoginForBrowse, channel, authUser)
}

/** Reentry shares work; refresh and changed request parameters queue the latest load. */
internal class HomeLoadCoordinator(private val scope: CoroutineScope) {
    private data class Request(
        val identity: Any,
        val manualRefresh: Boolean,
        val onStart: (force: Boolean, manualRefresh: Boolean) -> Unit,
        val load: suspend (force: Boolean) -> Unit,
    )

    private var job: Job? = null
    private var activeIdentity: Any? = null
    private var pending: Request? = null

    @Synchronized
    fun request(
        identity: Any = Unit,
        refresh: Boolean = false,
        invalidate: Boolean = false,
        manualRefresh: Boolean = false,
        onStart: (force: Boolean, manualRefresh: Boolean) -> Unit = { _, _ -> },
        load: suspend (force: Boolean) -> Unit,
    ) {
        val request = Request(identity, manualRefresh, onStart, load)
        if (job?.isActive == true) {
            val queued = pending
            if (refresh || invalidate || identity != activeIdentity || queued != null) {
                // Reentry must use the new observer owner and keep an explicit pull for the same identity.
                pending = request.copy(
                    manualRefresh = manualRefresh || (queued?.takeIf { it.identity == identity }?.manualRefresh == true),
                )
            }
            return
        }
        val force = refresh || invalidate || (activeIdentity != null && activeIdentity != identity)
        activeIdentity = identity
        onStart(force, manualRefresh)
        val nextJob = scope.launch(start = CoroutineStart.LAZY) {
            load(force)
            while (true) {
                val next = synchronized(this@HomeLoadCoordinator) {
                    pending.also {
                        pending = null
                        if (it == null) job = null else activeIdentity = it.identity
                    }
                } ?: break
                next.onStart(true, next.manualRefresh)
                next.load(true)
            }
        }
        job = nextJob
        nextJob.invokeOnCompletion {
            synchronized(this) {
                if (job === nextJob) {
                    job = null
                    pending = null
                }
            }
        }
        nextJob.start()
    }
}

/** Observer replacement fences old publications and preserves the complete cleanup chain. */
internal class HomeObservationOwner(private val scope: CoroutineScope) {
    private var owner: Any? = null
    private var publication: Any? = null
    private var job: Job? = null

    @Synchronized
    fun claim(token: Any = Any()): Any = token.also {
        owner = it
        publication = null
        job?.cancel()
    }

    @Synchronized
    fun fence(token: Any) {
        if (owner === token) publication = null
    }

    @Synchronized
    @OptIn(ExperimentalCoroutinesApi::class)
    fun start(token: Any, restart: Boolean = false, observe: suspend (publication: Any) -> Unit) {
        if (owner !== token || (!restart && job?.isActive == true)) return
        val predecessor = job
        val lease = Any()
        publication = lease
        job = scope.launch(start = CoroutineStart.ATOMIC) {
            // A cancelled intermediate owner must still wait for all predecessor cleanup.
            withContext(NonCancellable) { predecessor?.cancelAndJoin() }
            ensureActive()
            if (isOwner(token)) observe(lease)
        }
    }

    @Synchronized
    private fun isOwner(token: Any): Boolean = owner === token

    @Synchronized
    fun publish(lease: Any, update: () -> Unit) {
        if (publication === lease) update()
    }
}

internal const val QUICK_PICKS_HOME_SECTION_TARGET = 15

/** Only failed or incomplete pagination warrants another pass. */
internal suspend fun loadHomeFeedAttempts(attempt: suspend () -> Boolean) {
    for (index in 0 until 3) {
        if (attempt()) break
    }
}
