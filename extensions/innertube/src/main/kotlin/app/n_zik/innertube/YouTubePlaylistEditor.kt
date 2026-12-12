package app.n_zik.innertube

import java.util.concurrent.atomic.AtomicBoolean

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import io.ktor.client.statement.HttpResponse
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.JsonObject

import app.n_zik.innertube.requests.PlaylistPage

/** A single-use snapshot. A failed submission also requires a fresh read before retrying. */
class YouTubePlaylistEditor internal constructor(
    private val action: YouTubeAction,
    val id: String,
    page: PlaylistPage,
) {
    val title = requireNotNull(page.playlist.title?.takeIf(String::isNotBlank))
    val description = page.description.orEmpty()
    val editable = page.isEditable == true
    val titles = page.songs.map { it.title.orEmpty() }
    private val occurrences = page.songs.map { it.setVideoId }
    private val submission = PlaylistSubmission(action::isCurrent)
    val canMove = editable && occurrences.size > 1 && titles.none(String::isBlank) &&
        validOrder(occurrences, page.declaredSongCount)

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

    /** Moves an occurrence using zero-based indices in the full server order. */
    suspend fun move(from: Int, to: Int) {
        require(canMove)
        val (item, successor) = playlistMove(occurrences, from, to)
        submit { it.movePlaylistSong(YouTubeClient.WEB_REMIX, id, item, successor) }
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
        submit { it.addPlaylistToPlaylist(YouTubeClient.WEB_REMIX, id, source.id) }
    }

    private suspend fun submit(
        requireOwner: Boolean = false,
        cover: Boolean = false,
        send: suspend (InnerTube) -> HttpResponse,
    ) {
        check(editable)
        val owner = if (requireOwner) action.verifiedChannelId() else null
        action.execute { client ->
            submission.run(
                cover = cover,
                verify = {
                    val fresh = YouTubePublicationCommands.readComplete(client, id, action::isCurrent)
                    check(fresh.isEditable == true && fresh.playlist.title == title && fresh.description.orEmpty() == description)
                    check(fresh.songs.map { it.setVideoId } == occurrences && validCount(fresh.declaredSongCount, occurrences.size))
                    if (requireOwner) check(!owner.isNullOrBlank() && owner == fresh.playlist.channel?.endpoint?.browseId)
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

private fun validCount(declared: Int?, size: Int) = declared == null || declared == size

private fun validOrder(ids: List<String?>, count: Int?) =
    validCount(count, ids.size) && ids.none { it.isNullOrBlank() } && ids.toSet().size == ids.size

internal fun playlistMove(ids: List<String?>, from: Int, to: Int): Pair<String, String?> {
    require(validOrder(ids, null) && from in ids.indices && to in ids.indices && from != to)
    val successor = if (to < from) to else to + 1
    return requireNotNull(ids[from]) to ids.getOrNull(successor)
}
