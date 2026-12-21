package app.n_zik.innertube.requests.clips

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import kotlinx.serialization.json.JsonObject

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.commands.YouTubeAction
import app.n_zik.innertube.commands.checkedYouTubeResult

/** Keeps guest visitor data separate from the selected account. */
suspend fun <T> Innertube.readDiscussion(
    videoId: String,
    account: YouTubeAction? = null,
    block: suspend ClipDiscussion.() -> T,
): T {
    require(videoId.matches(Regex("[A-Za-z0-9_-]{11}")))
    val guest = if (account == null) extractionTransport().innerTube.createIsolatedSession(includeAccount = false) else null
    try {
        var visitor: String? = null
        suspend fun read(client: InnerTube, token: String?): JsonObject {
            visitor?.let { client.visitorData = it }
            val page = client.next(
                YouTubeClient.WEB,
                videoId = if (token == null) videoId else null,
                continuation = token,
            ).clipJson()
            check(page["error"] == null)
            page.string("responseContext", "visitorData")?.let { visitor = it }
            return page
        }
        return ClipDiscussion(
            videoId,
            next = { token ->
                if (account != null) account.execute { read(it, token) }
                else read(checkNotNull(guest), token)
            },
            submit = if (account == null) null else { kind, target, text ->
                account.execute { client ->
                    visitor?.let { client.visitorData = it }
                    val response = when (kind) {
                        CommentAction.POST -> client.createComment(YouTubeClient.WEB, target, text)
                        CommentAction.REPLY -> client.createCommentReply(YouTubeClient.WEB, target, text)
                        else -> client.performCommentAction(YouTubeClient.WEB, target)
                    }
                    response.checkedYouTubeResult("Comment")
                }
            },
        ).block()
    } finally {
        guest?.close()
    }
}

/** Only server-advertised operations are available on a given comment. */
enum class CommentAction { POST, REPLY, LIKE, DISLIKE, UNLIKE, UNDISLIKE }

/** A single reader owns both continuation cursors and action tokens until the first write. */
class ClipDiscussion internal constructor(
    private val videoId: String,
    private val next: suspend (String?) -> JsonObject,
    private val submit: (suspend (CommentAction, String, String) -> JsonObject)?,
) {
    private val cursors = mutableMapOf<String?, String>()
    private val seen = mutableSetOf<String>()
    private val comments = mutableMapOf<String, ClipComment>()
    private var started = false
    private var spent = false
    var canPost = false
        private set

    /** Loads the first page, the next page, or replies under one known parent. */
    suspend fun load(parent: String? = null): ClipComments {
        check(!spent)
        val page = if (!started) {
            require(parent == null)
            val watch = next(null)
            check(watch.string("currentVideoEndpoint", "watchEndpoint", "videoId")?.let { it == videoId } != false)
            val first = parseClipWatch(videoId, watch)
            val token = first.continuation
            if (token == null) first else parseClipComments(videoId, next(token)).also { seen += token }
        } else {
            val token = checkNotNull(cursors[parent])
            check(token !in seen)
            parseClipComments(videoId, next(token), parent).also { seen += token }
        }
        if (!started) canPost = submit != null && page.canPost && !page.disabled
        started = true
        cursors.remove(parent)
        page.continuation?.takeUnless(seen::contains)?.let { cursors[parent] = it }
        page.entries.forEach { entry ->
            if (comments.putIfAbsent(entry.id, entry) == null && parent == null) {
                entry.replyCursor?.takeUnless(seen::contains)?.let { cursors[entry.id] = it }
            }
        }
        return page
    }

    /** Whether another page is available for this thread. */
    fun hasMore(parent: String? = null): Boolean = cursors[parent]?.let { it !in seen } == true

    /** A write consumes the session even when the response is lost. */
    suspend fun send(kind: CommentAction, entry: ClipComment? = null, text: String = "") {
        val post = checkNotNull(submit)
        check(!spent)
        val target = if (kind == CommentAction.POST) {
            require(canPost && entry == null)
            videoId
        } else {
            require(entry != null && comments[entry.id] === entry)
            requireNotNull(entry.tokens[kind])
        }
        val body = text.trim()
        if (kind == CommentAction.POST || kind == CommentAction.REPLY) require(body.length in 1..10_000)
        spent = true
        val result = post(kind, target, body)
        val actions = result.items("actions")
        val status = result.string("status")
        check(result["error"] == null && (status == null || status == "STATUS_SUCCEEDED"))
        val confirmed = when (kind) {
            CommentAction.POST -> actions.any { it.field("createCommentAction") is JsonObject }
            CommentAction.REPLY -> actions.any { it.field("createCommentReplyAction") is JsonObject }
            else -> result.items("actionResults").singleOrNull().string("status") == "STATUS_SUCCEEDED"
        }
        check(confirmed) { "Unconfirmed comment action" }
    }
}
