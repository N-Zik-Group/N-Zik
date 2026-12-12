package app.n_zik.innertube

import java.io.InputStream

import com.metrolist.innertubex.models.YouTubeClient
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** The remote rating is independent of the local favorite state. */
enum class YouTubeRating { Like, Neutral, Dislike }

/** Only a server-side deletion endpoint grants a deletion capability. */
class PrivateTrack internal constructor(
    internal val owner: YouTubeAction,
    val title: String,
    internal val videoId: String?,
    internal val entityId: String?,
) {
    val canDelete get() = entityId != null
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

internal fun privateTrack(owner: YouTubeAction, row: JsonObject): PrivateTrack? {
    val title = row["flexColumns"]?.nodes("text")?.mapNotNull { it.textValue() }?.firstOrNull() ?: return null
    val video = (row["playlistItemData"] as? JsonObject)?.get("videoId")?.textValue()
    val entity = row["menu"]?.nodes("deletePrivatelyOwnedEntityEndpoint")
        ?.mapNotNull { (it as? JsonObject)?.get("entityId")?.textValue() }
        ?.distinct()?.singleOrNull()?.takeIf { it != video && it.none(Char::isWhitespace) }
    return PrivateTrack(owner, title, video, entity)
}

/** Reads the selected account's uploads without importing anything into Room. */
suspend fun YouTubeAction.privateTracks(): List<PrivateTrack> = execute { source ->
    val tracks = mutableListOf<PrivateTrack>()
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
        val key = if (token == null) "musicShelfRenderer" else "musicShelfContinuation"
        val shelf = page.nodes(key).filterIsInstance<JsonObject>().singleOrNull()
        if (shelf == null && token == null && page.nodes("musicEmptyStateRenderer").any()) break
        val rows = checkNotNull(checkNotNull(shelf)["contents"] as? JsonArray)
        tracks += rows.mapNotNull { (it as? JsonObject)?.get("musicResponsiveListItemRenderer") as? JsonObject }
            .mapNotNull { privateTrack(this, it) }
        val continuations = shelf.nodes("nextContinuationData").map { "continuation" to it } +
            shelf.nodes("continuationCommand").map { "token" to it }
        val tokens = continuations.map { (name, value) ->
            checkNotNull((value as? JsonObject)?.get(name)?.textValue())
        }.distinct().toList()
        check(tokens.size <= 1)
        token = tokens.firstOrNull()
        check(token == null || seen.add(token))
    } while (token != null)
    tracks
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
