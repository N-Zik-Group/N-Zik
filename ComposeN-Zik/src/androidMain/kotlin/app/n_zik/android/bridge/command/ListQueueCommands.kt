package app.n_zik.android.bridge.command

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import timber.log.Timber

import app.n_zik.android.bridge.BridgeContract
import app.n_zik.android.bridge.BridgeJson
import app.n_zik.android.bridge.library.LibraryLists
import app.n_zik.android.bridge.library.ListKind
import app.n_zik.android.bridge.library.ListRef
import app.n_zik.android.bridge.library.ListResolution
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.core.media.withHistorySource
import app.n_zik.android.data.database.Database
import app.n_zik.android.integration.bridge.library.LibraryProvider
import app.n_zik.android.integration.bridge.library.LibraryQueries
import app.n_zik.android.integration.bridge.library.SongFilter
import app.n_zik.android.integration.bridge.state.BridgeStateHub
import app.n_zik.android.models.Song
import app.n_zik.android.playback.controls.addNextOffMain
import app.n_zik.android.playback.controls.enqueueOffMain
import app.n_zik.android.playback.controls.forcePlayAtIndex
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.utils.Shuffler

private const val TAG = "BridgeListCommands"
private const val SONG_LOOKUP_CHUNK_SIZE = 900

/** What `/queue/list` does with the whole list (contract §9, since 1.10.0, `queue.fullList`). */
@Serializable
internal enum class ListAction {
    /** The phone's click on a list item: radio stopped, the whole list played from the item. */
    @SerialName("play") PLAY,

    /** The phone's shuffle button: `Shuffler.play` (its dislike filters, `maxSongsInQueue`, toasts). */
    @SerialName("shuffle") SHUFFLE,

    /** The phone's "play next": `addNextOffMain` (its dislike / duration filters). */
    @SerialName("next") NEXT,

    /** The phone's "enqueue": `enqueueOffMain` (same filters). */
    @SerialName("end") END,
}

/** Body of `POST /api/v1/queue/list` (contract §9, since 1.10.0). */
@Serializable
internal data class QueueListCommandBody(
    val list: ListRef,
    val action: ListAction,
    /** `play` only: index of the clicked item in the client's list (the resolved full list). */
    val startIndex: Int = 0,
    /** `play` only: id of the clicked item takes precedence over a stale [startIndex]. */
    val startTrackId: String? = null,
    val commandId: String? = null,
)

/** Outcome of a `/queue/list` command (contract §9). */
internal sealed interface ListCommandResult {
    /** `200`: handed to the phone's own queue entries; their changes arrive as deltas and toasts. */
    data class Applied(val revision: Long) : ListCommandResult

    data object BadRequest : ListCommandResult
    data object NotFound : ListCommandResult
    data object Rejected : ListCommandResult
    data object Unavailable : ListCommandResult
}

/** Applies `/queue/list` (contract §9, since 1.10.0). */
internal fun interface ListCommandExecutor {
    suspend fun execute(body: String): ListCommandResult

    companion object {
        val UNAVAILABLE = ListCommandExecutor { ListCommandResult.Unavailable }
    }
}

/** A missing player returns false. The phone owns filtering and feedback. */
internal interface PhoneQueue {
    /** `stopRadio` then `forcePlayAtIndex`, the phone's click on a list item. */
    suspend fun play(items: List<MediaItem>, index: Int): Boolean

    /** `Shuffler.play`, the phone's shuffle button. */
    suspend fun shuffle(items: List<MediaItem>): Boolean

    /** `addNextOffMain`, the phone's "play next". */
    suspend fun addNext(items: List<MediaItem>): Boolean

    /** `enqueueOffMain`, the phone's "enqueue". */
    suspend fun enqueue(items: List<MediaItem>): Boolean
}

/** Production [PhoneQueue]: the bound player service's binder, whose `player` is the guarded facade (AD-10). */
@OptIn(UnstableApi::class)
internal class BinderPhoneQueue(
    context: Context,
    private val binder: () -> PlayerServiceModern.Binder?,
) : PhoneQueue {
    private val appContext = context.applicationContext

    override suspend fun play(items: List<MediaItem>, index: Int): Boolean = withContext(NzikDispatchers.UI) {
        val current = binder() ?: return@withContext false
        current.stopRadio()
        current.player.forcePlayAtIndex(items, index)
        true
    }

    override suspend fun shuffle(items: List<MediaItem>): Boolean = withContext(NzikDispatchers.UI) {
        val current = binder() ?: return@withContext false
        Shuffler.play(current, items)
        true
    }

    override suspend fun addNext(items: List<MediaItem>): Boolean = withContext(NzikDispatchers.UI) {
        val current = binder() ?: return@withContext false
        current.player.addNextOffMain(items, appContext, feedback = false)
        true
    }

    override suspend fun enqueue(items: List<MediaItem>): Boolean = withContext(NzikDispatchers.UI) {
        val current = binder() ?: return@withContext false
        current.player.enqueueOffMain(items, appContext, feedback = false)
        true
    }
}

/** Media items of the tracks of a resolved list, in order; tracks gone from the database are skipped. */
internal interface ListItemResolver {
    suspend fun resolve(trackIds: List<String>, list: ListRef? = null): List<Pair<String, MediaItem>>
}

/** Reads each distinct ID once, in batches under SQLite's bound-parameter limit. */
internal suspend fun loadQueueSongsById(trackIds: List<String>): Map<String, Song> = buildMap {
    for (ids in trackIds.distinct().chunked(SONG_LOOKUP_CHUNK_SIZE)) {
        for (song in Database.songTable.findByIdsDirect(ids)) {
            put(song.id, song)
        }
    }
}

/** Resolves the list against the phone's `Song` table off the main thread, in list order. */
@OptIn(UnstableApi::class)
internal object DatabaseListItemResolver : ListItemResolver {
    override suspend fun resolve(trackIds: List<String>, list: ListRef?): List<Pair<String, MediaItem>> =
        withContext(NzikDispatchers.DATA) {
            val songs = loadQueueSongsById(trackIds)
            if (songs.isEmpty()) return@withContext emptyList()
            val origin = list?.playbackSource()
            orderResolved(trackIds) { id ->
                songs[id]?.asMediaItem?.let { item -> origin?.invoke(item) ?: item }
            }
        }
}

private fun collectionOrigin(
    type: String,
    id: String?,
    title: String?,
    thumbnail: String? = null,
): (MediaItem) -> MediaItem = { item -> item.withHistorySource(type, id, title, thumbnail) }

internal suspend fun ListRef.playbackSource(): (MediaItem) -> MediaItem = when (kind) {
    ListKind.ALBUM -> {
        val album = id?.let { Database.albumTable.findByIdDirect(it) }
        collectionOrigin("album", id, album?.cleanTitle(), album?.thumbnailUrl)
    }
    ListKind.ARTIST -> {
        val artist = id?.let { Database.artistTable.findByIdDirect(it) }
        collectionOrigin("artist", id, artist?.cleanName(), artist?.thumbnailUrl)
    }
    ListKind.PLAYLIST -> {
        val playlistId = LibraryQueries.parsePlaylistId(id)
        val playlist = playlistId?.let { Database.playlistTable.findById(it).first() }
        collectionOrigin("playlist", playlistId?.toString(), playlist?.cleanName())
    }
    ListKind.SONGS -> when (LibraryQueries.parseSongFilter(filter)) {
        SongFilter.LIKED -> collectionOrigin("favorites", null, null)
        SongFilter.LOCAL -> { item -> item.fromSurface(PlaybackSurface.Device) }
        SongFilter.DOWNLOADED -> { item -> item.fromSurface(PlaybackSurface.Downloads) }
        SongFilter.DISLIKED -> { item -> item.fromSurface(PlaybackSurface.Disliked) }
        SongFilter.OFFLINE -> { item -> item.fromSurface(PlaybackSurface.Cached) }
        SongFilter.TOP -> { item -> item.fromSurface(PlaybackSurface.Top) }
        SongFilter.ALL, null -> { item -> item.fromSurface(PlaybackSurface.Songs) }
    }
}

/** Resolve each ID at most once per command, retaining repeats and skipping missing tracks. */
internal fun <T> orderResolved(trackIds: List<String>, lookup: (String) -> T?): List<Pair<String, T>> {
    val byId = HashMap<String, Pair<String, T>?>()
    return trackIds.mapNotNull { id ->
        if (id in byId) byId[id] else lookup(id)?.let { id to it }.also { byId[id] = it }
    }
}

/** Resolve the complete list, then delegate filters, queue limits and notifications to the phone. */
internal class ListQueueExecutor(
    private val library: LibraryProvider,
    private val queue: PhoneQueue,
    private val hub: BridgeStateHub,
    private val guestLocked: suspend () -> Boolean,
    private val items: ListItemResolver = DatabaseListItemResolver,
) : ListCommandExecutor {
    private val mutex = Mutex()

    override suspend fun execute(body: String): ListCommandResult = mutex.withLock {
        val command = parse(body) ?: return@withLock ListCommandResult.BadRequest
        if (guestLocked()) return@withLock ListCommandResult.Rejected
        val tracks = when (val resolved = LibraryLists.resolve(library, command.list)) {
            is ListResolution.Found -> resolved.tracks
            ListResolution.Invalid -> return@withLock ListCommandResult.BadRequest
            ListResolution.Unknown -> return@withLock ListCommandResult.NotFound
        }
        val resolved = items.resolve(tracks.map { it.id }, command.list)
        val start = if (command.action == ListAction.PLAY) {
            startIndexOf(command, resolved) { it.first } ?: return@withLock ListCommandResult.NotFound
        } else 0
        val mediaItems = resolved.map { it.second }
        val applied = when (command.action) {
            ListAction.PLAY -> queue.play(mediaItems, start)
            // An empty list is the phone's own case: Shuffler answers with its no_song_to_shuffle toast
            ListAction.SHUFFLE -> queue.shuffle(mediaItems)
            ListAction.NEXT -> mediaItems.isEmpty() || queue.addNext(mediaItems)
            ListAction.END -> mediaItems.isEmpty() || queue.enqueue(mediaItems)
        }
        Timber.tag(TAG).d("${command.action} on ${command.list.kind} (${mediaItems.size} tracks) -> $applied")
        if (applied) ListCommandResult.Applied(hub.currentRevision) else ListCommandResult.Unavailable
    }

    companion object {
        /** Decodes and validates a body; `null` → `400`. */
        fun parse(body: String): QueueListCommandBody? {
            val json = runCatching { BridgeJson.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return null
            val command = runCatching { BridgeJson.decodeFromJsonElement(QueueListCommandBody.serializer(), json) }.getOrNull()
                ?: return null
            if (command.commandId != null && command.commandId.length > BridgeContract.COMMAND_ID_MAX_LENGTH) return null
            if (command.startIndex < 0) return null
            return command
        }

        /** [QueueListCommandBody.startTrackId] when it is in the list, else a valid [QueueListCommandBody.startIndex]. */
        inline fun <T> startIndexOf(command: QueueListCommandBody, tracks: List<T>, id: (T) -> String): Int? {
            val target = command.startTrackId ?: return command.startIndex.takeIf { it in tracks.indices }
            return tracks.indexOfFirst { id(it) == target }.takeIf { it >= 0 }
        }
    }
}

/** Answer of `GET /api/v1/library/locate` (contract §10.4, since 1.10.0): `-1` when absent. */
@Serializable
internal data class LocateResponse(val index: Int, val total: Int)
