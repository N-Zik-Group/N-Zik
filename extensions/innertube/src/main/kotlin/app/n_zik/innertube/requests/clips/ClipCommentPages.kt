package app.n_zik.innertube.requests.clips

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** A displayed comment with opaque capabilities scoped to its discussion. */
@ConsistentCopyVisibility
data class ClipComment internal constructor(
    val id: String,
    val author: String,
    val text: String,
    val avatarUrl: String? = null,
    internal val tokens: Map<CommentAction, String> = emptyMap(),
    internal val replyCursor: String? = null,
) {
    val actions get() = tokens.keys

    override fun toString() = "ClipComment"
}

/** A page for either the discussion or one reply thread. */
class ClipComments internal constructor(
    val videoId: String,
    val entries: List<ClipComment>,
    internal val continuation: String?,
    val disabled: Boolean,
    internal val canPost: Boolean = false,
)

internal fun parseClipWatch(videoId: String, watch: JsonObject): ClipComments {
    val section = watch.items("contents", "twoColumnWatchNextResults", "results", "results", "contents")
        .mapNotNull { it.field("itemSectionRenderer") }
        .firstOrNull {
            it.string("sectionIdentifier") == "comment-item-section" || it.string("targetId") == "comments-section"
        }
    val contents = checkNotNull(section.field("contents") as? JsonArray) { "Missing comments section" }
    return commentPage(videoId, contents, emptyList())
}

private fun JsonElement?.token(): String? =
    (this as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.takeIf { it.isNotBlank() && it.length <= 16_384 }

private fun List<JsonElement>.nextToken(): String? = firstNotNullOfOrNull {
    val renderer = it.field("continuationItemRenderer")
    val endpoint = renderer.field("continuationEndpoint") ?: renderer.field("button", "buttonRenderer", "command")
    endpoint.field("continuationCommand", "token").token()
}

private fun JsonElement?.replyParams(): String? {
    val dialog = field("createCommentReplyDialogEndpoint", "dialog", "commentReplyDialogRenderer")
    val service = dialog.field("replyButton", "buttonRenderer", "serviceEndpoint") ?: this
    return service.field("createCommentReplyEndpoint", "createReplyParams").token()
}

private fun JsonElement?.reaction(): String? =
    field("performCommentActionEndpoint", "action").token()

private fun commentTokens(surface: JsonElement?, state: JsonElement?, old: JsonElement?) = buildMap {
    val buttons = old.field("actionButtons", "commentActionButtonsRenderer")
    val reply = surface.field("replyCommand", "innertubeCommand").replyParams()
        ?: buttons.field("replyButton", "buttonRenderer", "navigationEndpoint").replyParams()
        ?: buttons.field("replyButton", "buttonRenderer", "serviceEndpoint").replyParams()
    if (reply != null) put(CommentAction.REPLY, reply)
    for (like in listOf(true, false)) {
        val name = if (like) "like" else "dislike"
        val toggle = buttons.field(name + "Button", "toggleButtonRenderer")
        val active = toggle.string("isToggled") == "true" ||
            state.string("likeState") == (if (like) "TOOLBAR_LIKE_STATE_LIKED" else "TOOLBAR_LIKE_STATE_DISLIKED")
        val command = if (active) "un${name}Command" else "${name}Command"
        val endpoint = if (active) "toggledServiceEndpoint" else "defaultServiceEndpoint"
        val token = surface.field(command, "innertubeCommand").reaction() ?: toggle.field(endpoint).reaction()
        if (token != null) {
            val kind = when {
                like && active -> CommentAction.UNLIKE
                like -> CommentAction.LIKE
                active -> CommentAction.UNDISLIKE
                else -> CommentAction.DISLIKE
            }
            put(kind, token)
        }
    }
}

internal fun parseClipComments(videoId: String, page: JsonObject, parent: String? = null): ClipComments {
    val expected = if (parent == null) "comments-section" else "comment-replies-item-$parent"
    val sections = (page.items("onResponseReceivedEndpoints") + page.items("onResponseReceivedActions"))
        .mapNotNull { action ->
            val update = action.field("reloadContinuationItemsCommand") ?: action.field("appendContinuationItemsAction")
            val target = update.string("targetId")
            if (parent == null && target == "comments-header") {
                return@mapNotNull JsonArray(update.items("continuationItems").filter { it.field("commentsHeaderRenderer") != null })
            }
            if (target != expected && (target != null || parent != null)) return@mapNotNull null
            update.field("continuationItems") as? JsonArray
        }
    check(sections.isNotEmpty()) { "Missing comments continuation" }
    val items = sections.flatten()
    val payloads = page.items("frameworkUpdates", "entityBatchUpdate", "mutations").mapNotNull { it.field("payload") }
    val entities = payloads.mapNotNull { it.field("commentEntityPayload") }
        .associateBy { it.string("properties", "commentId") }
    val surfaces = payloads.mapNotNull {
        it.field("engagementToolbarSurfaceEntityPayload") ?: it.field("commentToolbarSurfaceEntityPayload")
    }.associateBy { it.string("key") }
    val states = payloads.mapNotNull { it.field("engagementToolbarStateEntityPayload") }.associateBy { it.string("key") }
    val entries = items.mapNotNull { item ->
        val thread = if (parent == null) item.field("commentThreadRenderer") ?: return@mapNotNull null else item
        val old = thread.field("comment", "commentRenderer") ?: thread.field("commentRenderer")
        val model = thread.field("commentViewModel", "commentViewModel") ?: thread.field("commentViewModel")
        val id = model.string("commentId") ?: old.string("commentId") ?: return@mapNotNull null
        val entity = entities[id]
        val author = entity.string("author", "displayName") ?: old.field("authorText").label()
        val text = entity.string("properties", "content", "content")
            ?: old.field("contentText").label() ?: return@mapNotNull null
        val avatar = sequenceOf(
            entity.string("author", "avatarThumbnailUrl"),
            entity.items("author", "avatar", "image", "sources").lastOrNull().string("url"),
            old.items("authorThumbnail", "thumbnails").lastOrNull().string("url"),
        ).filterNotNull().firstOrNull { it.startsWith("https://") }
        val surface = model.string("toolbarSurfaceKey")?.let(surfaces::get)
        val state = model.string("toolbarStateKey")?.let(states::get)
        val replies = thread.items("replies", "commentRepliesRenderer", "contents").nextToken()
        ClipComment(id, author.orEmpty().take(256), text.take(16_384), avatar, commentTokens(surface, state, old), replies)
    }.distinctBy(ClipComment::id)
    check(entries.isNotEmpty() || items.none { it.field("commentThreadRenderer") != null })
    return commentPage(videoId, items, entries)
}

private fun commentPage(videoId: String, items: List<JsonElement>, entries: List<ClipComment>): ClipComments {
    val token = items.nextToken()
    val header = items.firstNotNullOfOrNull { it.field("commentsHeaderRenderer") }
    val box = header.field("createRenderer", "commentSimpleboxRenderer")
    val create = box.field("submitButton", "buttonRenderer", "serviceEndpoint", "createCommentEndpoint")
    val canPost = create.field("createCommentParams").token() != null
    if (items.isEmpty() || entries.isNotEmpty() || token != null || (items.size == 1 && header != null)) {
        return ClipComments(videoId, entries, token, false, canPost)
    }
    val message = items.firstNotNullOfOrNull { it.field("messageRenderer", "text").label() }
        ?.trim()?.trimEnd('.')?.lowercase()
    val disabled = when (message) {
        "comments are turned off", "comments have been disabled for this video",
        "les commentaires sont désactivés", "les commentaires ont été désactivés pour cette vidéo" -> true
        "no comments", "no comments yet", "aucun commentaire", "aucun commentaire pour le moment" -> false
        else -> error("Unrecognized comments response")
    }
    return ClipComments(videoId, entries, null, disabled, canPost && !disabled)
}
