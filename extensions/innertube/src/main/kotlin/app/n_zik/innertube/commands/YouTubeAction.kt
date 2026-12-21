package app.n_zik.innertube.commands

import app.n_zik.innertube.clients.bindAccount
import app.n_zik.innertube.clients.route

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.session.YouTubeAccountDetails
import app.n_zik.innertube.session.YouTubeSession
import app.n_zik.innertube.session.hasYouTubeAuthCookie
import app.n_zik.innertube.session.isSignedOutResponse
import app.n_zik.innertube.session.normalizeYouTubeAuthUser
import app.n_zik.innertube.session.parseYouTubeAccountDetails
import app.n_zik.innertube.transport.innerTubeX
import app.n_zik.innertube.transport.innertubeBody

/** A user-initiated operation bound to the identity that opened the control. */
class YouTubeAction internal constructor(
    val channel: String,
    private val session: YouTubeSession,
    private val current: () -> Boolean,
) {
    /** Rejects a stale control even after switching away and back. */
    fun isCurrent() = current() && Innertube.offlineGate?.invoke() != false

    internal fun restricted(allowed: () -> Boolean) = YouTubeAction(channel, session) { current() && allowed() }

    internal suspend fun verifiedChannelId(): String = withAccount { _, account -> requireNotNull(account.channelId) }

    private suspend fun verifiedAccount(source: InnerTube): YouTubeAccountDetails {
        val response = source.accountMenu(YouTubeClient.WEB_REMIX).requireSuccess("accountMenu")
        val account = checkNotNull(parseYouTubeAccountDetails(response.bodyAsText()))
        val handle = account.info.channelHandle
        if (account.dataSyncId != null) check(account.dataSyncId == session.dataSyncId)
        if (channel.startsWith("@")) check(channel.equals(handle, ignoreCase = true))
        else check(account.dataSyncId != null && account.info.name == channel)
        return account
    }

    internal suspend fun <T> execute(block: suspend (InnerTube) -> T): T =
        withAccount { source, _ -> block(source) }

    private suspend fun <T> withAccount(block: suspend (InnerTube, YouTubeAccountDetails) -> T): T {
        val context = currentCoroutineContext()
        context.ensureActive()
        check(isCurrent())
        val client = Innertube.transport.guardedClient({ context.isActive && isCurrent() }, mutation = true, route = session.route())
        val source = InnerTube(client)
        try {
            source.locale = Innertube.innerTubeX.locale
            source.bindAccount(session)
            check(source.hasSapCookieAuth(source.sessionSnapshot()))
            val account = verifiedAccount(source)
            context.ensureActive()
            check(isCurrent())
            return block(source, account).also {
                context.ensureActive()
                check(isCurrent())
            }
        } finally {
            source.close()
            client.close()
        }
    }
}

/** Captures a verified profile without enabling login for public browsing. */
fun Innertube.manualYouTubeAction(channel: String, allowed: () -> Boolean): YouTubeAction? = synchronized(this) {
    val generation = browseSessionGeneration.value
    val session = youtubeSessionSnapshot()
    if (channel.isBlank() || !hasYouTubeAuthCookie(session.cookie) || session.dataSyncId.isNullOrBlank() ||
        session.delegated && !session.dataSyncId.matches(Regex("[A-Za-z0-9_-]+")) ||
        normalizeYouTubeAuthUser(session.authUser) == null
    ) return null
    YouTubeAction(channel, session) {
        generation == browseSessionGeneration.value && allowed()
    }.takeIf { it.isCurrent() }
}

/** Reject transport and provider errors before checking the operation-specific acknowledgement. */
internal suspend fun HttpResponse.checkedYouTubeResult(operation: String): JsonObject {
    val result = requireSuccess(operation).innertubeBody<JsonObject>()
    val status = (result["status"] as? JsonPrimitive)?.contentOrNull
    val alerts = (result["alerts"] as? JsonArray).orEmpty()
    check(result.isNotEmpty() && "error" !in result && "errors" !in result &&
        (status == null || status in setOf("STATUS_SUCCEEDED", "SUCCESS", "OK")) &&
        !result.isSignedOutResponse() &&
        alerts.none { it.toString().contains("\"ERROR\"") }
    ) { "YouTube declined $operation" }
    return result
}

/** A single confirmed event, never a request to clear a whole history. */
internal suspend fun YouTubeAction.submitHistoryFeedback(token: String, allowed: () -> Boolean) {
    require(token.isNotBlank())
    restricted(allowed).execute { source ->
        val result = source.feedback(YouTubeClient.WEB_REMIX, listOf(token)).checkedYouTubeResult("feedback")
        val response = (result["feedbackResponses"] as? JsonArray)?.singleOrNull() as? JsonObject
        check((response?.get("isProcessed") as? JsonPrimitive)?.contentOrNull == "true") {
            "YouTube did not confirm feedback"
        }
    }
}
