package app.n_zik.innertube.commands

import java.util.concurrent.atomic.AtomicBoolean

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import io.ktor.client.statement.HttpResponse
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.JsonObject

import app.n_zik.innertube.requests.playlist.PlaylistPage
import app.n_zik.innertube.YtMusic

/** Keep the playlist binding live during pagination and every step of a batch. */
fun YouTubeAction.forPlaylistEditor(ownsSource: () -> Boolean): YouTubeAction = restricted(ownsSource)

/** A single-use snapshot. A failed submission also requires a fresh read before retrying. */
class YouTubePlaylistEditor internal constructor(
    private val action: YouTubeAction,
    val id: String,
    page: PlaylistPage,
) {
    private val channelId = page.playlist.channel?.endpoint?.browseId
    val title = requireNotNull(page.playlist.title?.takeIf(String::isNotBlank))
    val description = page.description.orEmpty()
    val editable = page.isEditable == true
    val titles = page.songs.map { it.title.orEmpty() }
    private val occurrences = page.songs.map { it.setVideoId }
    private val videos = page.songs.map { it.key }
    private val submission = PlaylistSubmission(action::isCurrent)
    val canSelect = titles.isNotEmpty() && titles.none(String::isBlank) && videos.none(String::isBlank) &&
        validOrder(occurrences, page.declaredSongCount)
    val canMove = editable && canSelect && occurrences.size > 1

    /** Checks a complete snapshot before either kind of copy. */
    fun fitsCopy(count: Int): Boolean = fitsPlaylistCopy(videos.size, count)

    /** Changes the remote title only. */
    suspend fun rename(value: String) {
        val name = value.trim()
        require(name.length in 1..100 && name != title)
        submit { it.renamePlaylist(YouTubeClient.WEB_REMIX, id, name) }
    }

    /** Updates or clears the remote description. */
    suspend fun describe(value: String) {
        val text = value.trim()
        require(text.length <= 5000 && text != description)
        submit(requireOwner = text.isEmpty()) { it.setPlaylistDescription(YouTubeClient.WEB_REMIX, id, text) }
    }

    /** Uses zero-based positions in the complete playlist. */
    suspend fun move(from: Int, to: Int) = move(setOf(from), to)

    /** Moves selected occurrences as a contiguous block in original playlist order. */
    suspend fun move(indices: Set<Int>, to: Int) {
        require(canMove)
        val steps = playlistMoves(occurrences, indices, to)
        require(steps.isNotEmpty())
        var expected = occurrences.zip(videos)
        steps.forEachIndexed { index, (item, successor) ->
            val command = if (index == 0) submission else PlaylistSubmission(action::isCurrent)
            submit(command = command, expected = expected) {
                it.movePlaylistSong(YouTubeClient.WEB_REMIX, id, item, successor)
            }
            expected = expected.toMutableList().apply {
                val moved = removeAt(indexOfFirst { it.first == item })
                add(if (successor == null) size else indexOfFirst { it.first == successor }, moved)
            }
        }
        action.execute { verify(it, expected) }
    }

    /** Removes exact occurrences in one request. */
    suspend fun remove(indices: Set<Int>) {
        val selected = selectedRows(indices)
        submit { it.removePlaylistSongs(YouTubeClient.WEB_REMIX, id, selected) }
        val removed = selected.map { it.first }.toSet()
        action.execute { verify(it, occurrences.zip(videos).filterNot { row -> row.first in removed }) }
    }

    private fun selectedRows(indices: Set<Int>): List<Pair<String, String>> {
        require(canSelect && indices.isNotEmpty() && indices.all { it in occurrences.indices })
        return indices.sorted().map { requireNotNull(occurrences[it]) to videos[it] }
    }

    /** Appends in source order. A lost response or unexpected destination stops the batch. */
    suspend fun copyFrom(source: YouTubePlaylistEditor, indices: Set<Int>) {
        require(source.action === action && source.id != id)
        val selected = source.selectedRows(indices)
        require(fitsCopy(selected.size) && validOrder(occurrences, null))
        var expected = occurrences.zip(videos)
        selected.forEachIndexed { index, (_, video) ->
            val command = if (index == 0) submission else PlaylistSubmission(action::isCurrent)
            submit(command = command, expected = expected, source = source) {
                it.addToPlaylist(YouTubeClient.WEB_REMIX, id, video)
            }
            val updated = action.execute { readRows(it) }
            check(updated.size == expected.size + 1 && updated.last().second == video &&
                updated.dropLast(1) == expected && validOrder(updated.map { it.first }, null))
            expected = updated
        }
    }

    /** Uploads a selected cover without changing local artwork. */
    suspend fun setCover(bytes: ByteArray) {
        require(bytes.size in 1..MAX_COVER_BYTES)
        submit(cover = true) { it.setPlaylistThumbnail(YouTubeClient.WEB_REMIX, id, bytes) }
    }

    /** Removes a cover only after matching the owner to the selected channel. */
    suspend fun removeCover() {
        submit(requireOwner = true, cover = true) { it.removePlaylistThumbnail(YouTubeClient.WEB_REMIX, id) }
    }

    /** Copies a distinct source into this editable destination. */
    suspend fun addFrom(source: YouTubePlaylistEditor) {
        require(source.action === action && source.id != id)
        require(fitsCopy(source.videos.size))
        submit(source = source) { it.addPlaylistToPlaylist(YouTubeClient.WEB_REMIX, id, source.id) }
    }

    private suspend fun readRows(client: InnerTube, requireEditable: Boolean = true): List<Pair<String?, String>> {
        val fresh = YouTubePublicationCommands.readComplete(client, id, action::isCurrent)
        check(!requireEditable || fresh.isEditable == true)
        check(fresh.playlist.channel?.endpoint?.browseId == channelId)
        check(fresh.playlist.title == title && fresh.description.orEmpty() == description)
        check(validCount(fresh.declaredSongCount, fresh.songs.size))
        return fresh.songs.map { it.setVideoId to it.key }
    }

    private suspend fun verify(client: InnerTube, expected: List<Pair<String?, String>>) {
        check(readRows(client) == expected)
    }

    private suspend fun submit(
        command: PlaylistSubmission = submission,
        expected: List<Pair<String?, String>> = occurrences.zip(videos),
        source: YouTubePlaylistEditor? = null,
        requireOwner: Boolean = false,
        cover: Boolean = false,
        send: suspend (InnerTube) -> HttpResponse,
    ) {
        check(editable)
        val owner = if (requireOwner) action.verifiedChannelId() else null
        action.execute { client ->
            command.run(
                cover = cover,
                verify = {
                    if (source != null) {
                        check(source.readRows(client, requireEditable = false) == source.occurrences.zip(source.videos))
                    }
                    verify(client, expected)
                    if (requireOwner) check(!owner.isNullOrBlank() && owner == channelId)
                },
                post = { send(client).checkedYouTubeResult("playlistEdit") },
            )
        }
    }

    companion object {
        const val MAX_COVER_BYTES = 5 * 1024 * 1024
    }
}

internal class PlaylistSubmission(private val current: () -> Boolean) {
    private val submitted = AtomicBoolean()

    suspend fun run(verify: suspend () -> Unit, cover: Boolean = false, post: suspend () -> JsonObject) {
        check(current() && submitted.compareAndSet(false, true))
        verify()
        currentCoroutineContext().ensureActive()
        check(current())
        YouTubePublicationCommands.validatePlaylistEdit(post(), cover)
        check(current())
    }
}

internal fun fitsPlaylistCopy(size: Int, count: Int) =
    size in 0..YtMusic.PLAYLIST_SIZE_LIMIT && count in 1..(YtMusic.PLAYLIST_SIZE_LIMIT - size)

private fun validCount(declared: Int?, size: Int) = declared == null || declared == size

private fun validOrder(ids: List<String?>, count: Int?) =
    validCount(count, ids.size) && ids.none { it.isNullOrBlank() } && ids.toSet().size == ids.size

internal fun playlistMove(ids: List<String?>, from: Int, to: Int): Pair<String, String?> {
    require(validOrder(ids, null) && from in ids.indices && to in ids.indices && from != to)
    val successor = if (to < from) to else to + 1
    return requireNotNull(ids[from]) to ids.getOrNull(successor)
}

internal fun playlistMoves(ids: List<String?>, indices: Set<Int>, to: Int): List<Pair<String, String?>> {
    require(validOrder(ids, null) && indices.isNotEmpty() && indices.all { it in ids.indices })
    require(to in 0..(ids.size - indices.size))
    if (indices.size == 1) {
        val from = indices.single()
        return if (from == to) emptyList() else listOf(playlistMove(ids, from, to))
    }
    val selected = BooleanArray(ids.size)
    indices.forEach { selected[it] = true }
    var remaining = to
    var successor = ids.indices.firstOrNull { !selected[it] && remaining-- == 0 } ?: ids.size
    // Build the block backwards. Inserting before its head preserves the predecessor.
    // Consuming an already adjacent item exposes its original left neighbour.
    var predecessor = successor - 1
    return buildList {
        for (index in ids.indices.reversed()) {
            if (!selected[index]) continue
            if (index == predecessor) {
                predecessor--
            } else {
                add(requireNotNull(ids[index]) to ids.getOrNull(successor))
            }
            successor = index
        }
    }
}
