package app.n_zik.android.data.database.writes

import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.Continuation
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED

import androidx.room.withTransaction
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.data.database.Database
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.data.database.tables.AlbumTable
import app.n_zik.android.data.database.tables.ArtistTable
import app.n_zik.android.data.database.tables.EventTable
import app.n_zik.android.data.database.tables.FormatTable
import app.n_zik.android.data.database.tables.PlaylistTable
import app.n_zik.android.data.database.tables.SongAlbumMapTable
import app.n_zik.android.data.database.tables.SongArtistMapTable
import app.n_zik.android.data.database.tables.SongPlaylistMapTable
import app.n_zik.android.data.database.tables.SongTable

internal object LibraryWriteTracking {
    /** The changed entity per wrapped library DAO (contract §10.3 `kind`); exposed for tests. */
    internal val libraryTableKinds: Map<Class<*>, List<String>> = mapOf(
        SongTable::class.java to listOf("songs"),
        AlbumTable::class.java to listOf("albums"),
        ArtistTable::class.java to listOf("artists"),
        // "songs" too: a playlist delete cascades its SongPlaylistMap rows (`Track.inPlaylist`, since 1.12.0)
        PlaylistTable::class.java to listOf("playlists", "songs"),
        FormatTable::class.java to listOf("songs"),
        // "songs" too: the open playlist's track list is a songs-family detail list
        SongPlaylistMapTable::class.java to listOf("playlists", "songs"),
        SongAlbumMapTable::class.java to listOf("albums"),
        SongArtistMapTable::class.java to listOf("artists"),
        EventTable::class.java to listOf("songs", "artists", "albums"),
    )

    /** Names that trigger Bridge notifications; Flow-returning overloads are reads and never notify. */
    internal val libraryTableWrites: Map<Class<*>, Set<String>> = mapOf(
        SongTable::class.java to setOf(
            "insertIgnore", "updateReplace", "updateId", "upsert", "delete",
            "rotateLikeState", "clearAllDisliked", "toggleDislike", "toggleLike", "likeState",
            "updateTitle", "updateCover", "updateCoverForAlbum", "updatePosition",
            "updateArtists",
            "updateTotalPlayTime",
            "setPodcastSourceIfMissing",
            "repairPodcastSources",
            "deleteByIds",
            "deleteAll",
            "unlikeByIds", "unlikeAll", "resetPlayTimeByIds", "clearHiddenSongs",
        ),
        AlbumTable::class.java to setOf(
            "insertIgnore", "updateReplace", "upsert", "updateMetadata", "insertMetadata",
            "toggleBookmark", "bookmarkState", "likeState", "rotateLikeState", "resetFetchTtl",
            "toggleDislike", "clearAllDisliked", "updateCover", "fillMissingCover", "updateAuthors", "updateTitle",
            "updatePosition", "deleteOrphaned", "deleteById",
        ),
        ArtistTable::class.java to setOf(
            "insertIgnore", "upsert", "updateMetadata", "insertMetadata", "update", "fillMissingCover",
            "toggleFollow", "followState", "rotateLikeState", "resetFetchTtl", "toggleBookmark",
            "toggleDislike", "clearAllDisliked", "updatePosition", "deleteOrphaned", "deleteById",
            "clearYouTubeArtistProvenance", "markYouTubeArtistImported",
        ),
        PlaylistTable::class.java to setOf(
            "insert", "insertIgnore", "upsert", "update", "delete",
            "togglePin", "pinState", "toggleAutoSync", "updatePosition", "updateBrowseId",
        ),
        FormatTable::class.java to setOf(
            "deleteBySongId",
            "deleteBySongIds",
            "insertIgnore",
            "upsert",
            "updateContentLengthOf",
            "updateDownloadQuality",
        ),
        SongPlaylistMapTable::class.java to setOf(
            "deleteBySongId",
            "deleteBySongIds",
            "removeMemberships",
            "clear",
            "clearGhostMaps",
            "updateReplace",
            "shufflePositions",
            "move", "updatePosition", "map", "mapAtPosition", "updateSongId",
        ),
        SongAlbumMapTable::class.java to setOf(
            "upsert", "clear", "clearGhostMaps", "map",
            "clearConflictingPairs",
            "updateSongId",
            "updateAlbumId",
            "deleteBySongId",
            "deleteBySongIds",
            "deletePairDirect",
        ),
        SongArtistMapTable::class.java to setOf(
            "insertIgnore", "clearGhostMaps", "clearConflictingPairs", "updateSongId",
            "updateArtistId",
            "dropLinksAlreadyOn",
            "deleteBySongId",
            "deleteBySongIds",
            "deletePairDirect",
        ),
        EventTable::class.java to setOf(
            "insertIgnore", "deleteAll", "updateSongId", "deleteBySongIds", "deleteBySongId",
        ),
    )

    private class LibraryTransactionWrites : AbstractCoroutineContextElement(Key) {
        companion object Key : CoroutineContext.Key<LibraryTransactionWrites>

        private val kinds = linkedSetOf<String>()

        fun append(values: List<String>) = synchronized(kinds) { kinds.addAll(values) }
        fun snapshot(): List<String> = synchronized(kinds) { kinds.toList() }
    }

    private fun notifyLibraryWrites(kinds: List<String>, context: CoroutineContext? = null) {
        if (kinds.isEmpty()) return
        val pending = context?.get(LibraryTransactionWrites)
        if (pending != null) {
            pending.append(kinds)
        } else {
            runCatching { Database.libraryWriteNotifier?.invoke(kinds) }.onFailure {
                Timber.tag("Database").w("Unable to publish library write (%s)", it.javaClass.simpleName)
            }
        }
    }

    /** Publishes successful writes after the outer [transaction] commits, or immediately for autocommitted calls. */
    internal fun <T : Any> libraryWrites(
        dao: T,
        daoClass: Class<T>,
        kinds: List<String>,
        writes: Set<String>,
    ): T {
        @Suppress("UNCHECKED_CAST")
        return Proxy.newProxyInstance(daoClass.classLoader, arrayOf(daoClass)) { _, method, args ->
            val isWrite = method.name in writes && method.returnType != Flow::class.java
            val continuation = if (isWrite) args?.lastOrNull() as? Continuation<Any?> else null
            try {
                if (continuation != null) {
                    val suspendArgs = checkNotNull(args)
                    val observingContinuation = object : Continuation<Any?> {
                        override val context: CoroutineContext get() = continuation.context

                        override fun resumeWith(result: Result<Any?>) {
                            if (result.isSuccess) notifyLibraryWrites(kinds, context)
                            continuation.resumeWith(result)
                        }
                    }
                    val result = method.invoke(dao, *suspendArgs.copyOf(suspendArgs.size - 1), observingContinuation)
                    if (result !== COROUTINE_SUSPENDED) notifyLibraryWrites(kinds, continuation.context)
                    result
                } else {
                    val result = if (args == null) method.invoke(dao) else method.invoke(dao, *args)
                    if (isWrite) notifyLibraryWrites(kinds)
                    result
                }
            } catch (error: InvocationTargetException) {
                throw error.targetException
            }
        } as T
    }

    /** Runs an atomic Room transaction and publishes any library changes after its outer commit. */
    suspend fun transaction(database: DatabaseInitializer, block: suspend Database.() -> Unit) {
        if (coroutineContext[LibraryTransactionWrites] != null) {
            database.withTransaction { Database.block() }
        } else {
            val caller = coroutineContext
            caller.ensureActive()
            val pending = LibraryTransactionWrites()
            // A committed write must still notify Bridge if the caller cancels during
            // the dispatch back from Room. Keep the SQL body cancellable by the caller.
            withContext(NonCancellable + pending) {
                database.withTransaction {
                    withContext(caller[Job] ?: NonCancellable) { Database.block() }
                    caller.ensureActive()
                }
                notifyLibraryWrites(pending.snapshot())
            }
            caller.ensureActive()
        }
    }
}
