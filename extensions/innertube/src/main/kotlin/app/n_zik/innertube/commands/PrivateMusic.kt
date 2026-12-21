package app.n_zik.innertube.commands

import java.io.InputStream

import com.metrolist.innertubex.models.YouTubeClient
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

import app.n_zik.innertube.requests.clips.field
import app.n_zik.innertube.requests.clips.items
import app.n_zik.innertube.requests.clips.label
import app.n_zik.innertube.utils.InnertubeLogger
import app.n_zik.innertube.Innertube

/** The remote rating is independent of the local favorite state. */
enum class YouTubeRating { Like, Neutral, Dislike }

/** Only a server-side deletion endpoint grants a deletion capability. */
class PrivateTrack internal constructor(
    internal val owner: YouTubeAction,
    val title: String,
    val displayLabel: String,
    internal val videoId: String?,
    internal val entityId: String?,
) {
    /** Playback never uses a private entity ID as a video ID. */
    val hasPlaybackId = videoId?.matches(Regex("[A-Za-z0-9_-]{11}")) == true

    /** Rejects a click from a previous session. */
    fun playbackId(): String? = videoId?.takeIf { hasPlaybackId && owner.isCurrent() }

    var canDelete = entityId != null
        private set

    internal fun rejectAmbiguousDeletion() {
        canDelete = false
    }
}

private fun JsonElement.nodes(key: String): Sequence<JsonElement> = when (this) {
    is JsonObject -> listOfNotNull(get(key)).asSequence() + values.asSequence().flatMap { it.nodes(key) }
    is JsonArray -> asSequence().flatMap { it.nodes(key) }
    else -> emptySequence()
}

private fun JsonElement.textValue() = (this as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty)

internal fun JsonObject.requireMusicConfirmation() {
    val status = (this["status"] as? JsonPrimitive)?.contentOrNull
    check(status in setOf("STATUS_SUCCEEDED", "SUCCESS", "OK")) { "YouTube did not confirm the music change" }
}

private fun JsonObject.deletionTargets() = this["menu"]?.nodes("deletePrivatelyOwnedEntityEndpoint")
    ?.map { (it.field("entityId") as? JsonPrimitive)?.takeIf { value -> value.isString }?.content }
    .orEmpty().toSet()

internal fun privateTrack(owner: YouTubeAction, row: JsonObject): PrivateTrack? =
    privateTrack(owner, row, row.deletionTargets())

private fun privateTrack(owner: YouTubeAction, row: JsonObject, targets: Set<String?>): PrivateTrack? {
    fun JsonElement.column(renderer: String): String? =
        (field(renderer, "text") ?: field("text")).label()?.trim()?.takeIf(String::isNotEmpty)

    val columns = row.items("flexColumns").map { it.column("musicResponsiveListItemFlexColumnRenderer") }
    val title = columns.firstOrNull() ?: return null
    val details = columns.drop(1).filterNotNull() +
        row.items("fixedColumns").mapNotNull { it.column("musicResponsiveListItemFixedColumnRenderer") }
    val label = (listOf(title) + details).joinToString(" · ")
    val video = (row.field("playlistItemData", "videoId")
        ?: row.field("navigationEndpoint", "watchEndpoint", "videoId")
        ?: row.field("overlay", "musicItemThumbnailOverlayRenderer", "content", "musicPlayButtonRenderer",
            "playNavigationEndpoint", "watchEndpoint", "videoId"))?.textValue()
    val entity = targets.singleOrNull()?.takeIf { it.isNotBlank() && it != video && it.none(Char::isWhitespace) }
    return PrivateTrack(owner, title, label, video, entity)
}

/** Reads the selected account's uploads without importing anything into Room. */
suspend fun YouTubeAction.privateTracks(): List<PrivateTrack> = execute { source ->
    val tracks = mutableListOf<PrivateTrack>()
    val entities = mutableMapOf<String, Int>()
    val seen = mutableSetOf<String>()
    var token: String? = null
    do {
        check(isCurrent())
        val page = source.browse(
            client = YouTubeClient.WEB_REMIX,
            browseId = "FEmusic_library_privately_owned_tracks".takeIf { token == null },
            continuation = token,
            setLogin = true,
        ).checkedYouTubeResult("privateTracks")
        currentCoroutineContext().ensureActive()
        check(isCurrent())
        val key = if (token == null) "musicShelfRenderer" else "musicShelfContinuation"
        val shelves = page.nodes(key).toList()
        val actions = if (token != null) page.nodes("appendContinuationItemsAction").toList() else emptyList()
        if (shelves.isEmpty() && token == null && page.nodes("musicEmptyStateRenderer").any()) break
        val shelf = checkNotNull((shelves + actions).singleOrNull() as? JsonObject)
        val rows = checkNotNull(shelf[if (actions.isEmpty()) "contents" else "continuationItems"] as? JsonArray)
        for (item in rows) {
            val cursor = item.field("continuationItemRenderer")
            if (cursor != null) {
                check(cursor.nodes("continuationCommand").any())
                continue
            }
            val row = checkNotNull(item.field("musicResponsiveListItemRenderer") as? JsonObject)
            check(row.isNotEmpty()) { "Empty private track renderer" }
            val targets = row.deletionTargets()
            targets.filterNotNull().forEach { entities.merge(it, 1, Int::plus) }
            privateTrack(this, row, targets)?.let(tracks::add)
        }
        val continuations = shelf.nodes("nextContinuationData").map { "continuation" to it } +
            shelf.nodes("continuationCommand").map { "token" to it }
        val tokens = continuations.map { (name, value) ->
            val id = checkNotNull(value.field(name) as? JsonPrimitive)
            check(id.isString && id.content.isNotBlank())
            id.content
        }.distinct().toList()
        check(tokens.size <= 1)
        token = tokens.firstOrNull()
        check(token == null || seen.add(token))
    } while (token != null)
    val labels = tracks.groupingBy { it.displayLabel.lowercase() }.eachCount()
    tracks.forEach { track ->
        if (labels[track.displayLabel.lowercase()] != 1 || track.entityId == null || entities[track.entityId] != 1) {
            track.rejectAmbiguousDeletion()
        }
    }
    tracks
}

/** Polls only reads after finalization. Each complete snapshot replaces its predecessor. */
suspend fun YouTubeAction.refreshedPrivateTracks(
    previous: List<PrivateTrack>,
    confirmed: Int,
): List<PrivateTrack> = awaitPrivateTracks(previous, confirmed, ::isCurrent) { privateTracks() }

internal suspend fun awaitPrivateTracks(
    previous: List<PrivateTrack>,
    confirmed: Int,
    current: () -> Boolean,
    read: suspend () -> List<PrivateTrack>,
): List<PrivateTrack> {
    fun ids(rows: List<PrivateTrack>) = rows.mapNotNullTo(mutableSetOf()) { track ->
        track.entityId?.let { it to null } ?: track.videoId?.let { null to it }
    }
    val known = ids(previous)
    repeat(4) { attempt ->
        if (attempt > 0) delay(500L shl (attempt - 1))
        currentCoroutineContext().ensureActive()
        check(current())
        val rows = read()
        check(current())
        if (confirmed == 0 || attempt == 3 || (ids(rows) - known).size >= confirmed) {
            // Keep the original ambiguity decisions, including targets from unparseable rows.
            val seen = mutableSetOf<Triple<String?, String?, String>>()
            return rows.filter { track ->
                (track.entityId == null && track.videoId == null) ||
                    seen.add(Triple(track.entityId, track.videoId, track.displayLabel))
            }
        }
    }
    error("Missing private music snapshot")
}

/** Deletes a confirmed private occurrence on its original channel. */
suspend fun YouTubeAction.deletePrivateTrack(track: PrivateTrack) {
    require(track.owner === this && track.canDelete)
    execute { Innertube.mutations.deletePrivate(it, track) }
}

/** Reloads the video before a rating, including after an uncertain submission. */
suspend fun YouTubeAction.readRating(videoId: String): YouTubeRating? {
    require(Regex("[A-Za-z0-9_-]{11}").matches(videoId))
    return execute { source ->
        val response = source.next(YouTubeClient.WEB_REMIX, videoId = videoId).checkedYouTubeResult("rating")
        check(response["contents"] is JsonObject)
        val current = response["currentVideoEndpoint"]?.nodes("videoId")?.firstOrNull()?.textValue()
        check(current == null || current == videoId)
        val likes = response.nodes("likeButtonRenderer").filterIsInstance<JsonObject>()
            .filter { it["target"]?.nodes("videoId")?.singleOrNull()?.textValue() == videoId }
        when (likes.mapNotNull { it["likeStatus"]?.textValue() }.distinct().singleOrNull()) {
            "LIKE" -> YouTubeRating.Like
            "DISLIKE" -> YouTubeRating.Dislike
            "INDIFFERENT" -> YouTubeRating.Neutral
            else -> null
        }
    }
}

/** Sends exactly one explicit rating. */
suspend fun YouTubeAction.rateVideo(videoId: String, rating: YouTubeRating) =
    execute { Innertube.mutations.rate(it, videoId, rating) }

/** Streams the selected file once, with bounded buffering and progress in bytes. */
suspend fun YouTubeAction.uploadPrivateTrack(
    name: String,
    size: Long,
    open: () -> InputStream,
    progress: (Long) -> Unit,
) {
    require(size > 0 && name.isNotBlank() && name.none { it.isISOControl() || it in "/\\" })
    execute { source ->
        coroutineScope {
            val channel = ByteChannel(autoFlush = true)
            var producer: Job? = null
            val result = try {
                source.uploadSong(name, size) {
                    check(producer == null && isCurrent())
                    producer = launch {
                        try {
                            open().use { input ->
                                val buffer = ByteArray(64 * 1024)
                                var sent = 0L
                                while (sent < size) {
                                    ensureActive()
                                    val count = input.read(buffer)
                                    check(count > 0 && sent + count <= size)
                                    channel.writeFully(buffer, 0, count)
                                    sent += count
                                    progress(sent)
                                }
                                check(input.read() == -1)
                            }
                        } finally {
                            channel.flushAndClose()
                        }
                    }
                    channel
                }.checkedYouTubeResult("uploadSong")
            } finally {
                producer?.cancel()
            }
            check(producer != null && (result.nodes("uploadState").any { it.textValue() == "FINALIZED" } ||
                result.nodes("state").any { it.textValue() == "FINALIZED" }))
        }
    }
}

/** Each document is attempted once. Failed acknowledgements do not replay earlier files. */
suspend fun YouTubeAction.uploadSelection(
    count: Int,
    upload: suspend (Int) -> Unit,
    completed: (Int, Boolean) -> Unit,
) {
    repeat(count) { index ->
        currentCoroutineContext().ensureActive()
        check(isCurrent())
        var confirmed = false
        try {
            upload(index)
            confirmed = true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            InnertubeLogger.w("PrivateMusic", "Document upload not confirmed")
        } finally {
            completed(index, confirmed)
        }
    }
}
