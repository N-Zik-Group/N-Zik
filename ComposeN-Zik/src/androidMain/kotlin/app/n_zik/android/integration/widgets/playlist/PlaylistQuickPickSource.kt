package app.n_zik.android.integration.widgets.playlist

import android.content.Context
import android.content.res.Resources
import androidx.core.content.ContextCompat
import android.os.SystemClock
import app.n_zik.android.models.Song
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.R
import app.n_zik.android.awaitLibraryReady
import app.n_zik.android.data.backup.startup.LibraryStartupException
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.coroutines.NzikDispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Shared widget and automotive selection, including the always-present Favorites fallback. */
internal class PlaylistQuickPickSource(private val now: () -> Long = { SystemClock.elapsedRealtime() }) {
    sealed interface Target {
        data object Favorites : Target
        data class Playlist(val id: Long) : Target
        data class Artist(val id: String) : Target
        data class Album(val id: String) : Target
        data class Track(val song: Song) : Target
    }

    data class Entry(val target: Target, val title: String, val artworkSource: String?)

    private data class Snapshot(val profile: String, val language: String, val createdAt: Long, val entries: List<Entry>)
    private val mutex = Mutex()
    private var cached: Snapshot? = null

    suspend fun load(context: Context, database: Database = Database): List<Entry> =
        select(context, database) { it }

    private val Entry.identity: Any
        get() = (target as? Target.Track)?.song?.id ?: target

    suspend fun <T : Any> select(
        context: Context,
        database: Database,
        resolve: suspend (Entry) -> T?,
    ): List<T> = withContext(NzikDispatchers.DATA) {
        try {
            context.awaitLibraryReady()
        } catch (_: LibraryStartupException) {
            return@withContext emptyList()
        }
        mutex.withLock {
            val profile = getActiveProfile(context)
            val resources = ContextCompat.getContextForLanguage(context).resources
            val language = resources.configuration.locales.toLanguageTags()
            val timestamp = now()
            val previous = cached?.takeIf {
                it.profile == profile && it.language == language && timestamp - it.createdAt in 0L until 60_000L
            }
            val entries = mutableListOf<Entry>()
            val results = mutableListOf<T>()
            val tried = mutableSetOf<Any>()
            suspend fun consider(entry: Entry, refresh: Boolean) {
                if (!tried.add(entry.identity)) return
                val current = if (refresh) entry.resolveCached(resources, database) ?: return else entry
                val resolved = resolve(current) ?: return
                entries.add(current)
                results.add(resolved)
            }
            previous?.entries?.forEach { consider(it, refresh = true) }
            if (previous == null || entries.size < previous.entries.size) {
                for (candidate in build(resources, database, tried)) {
                    consider(candidate, refresh = previous != null)
                    if (entries.size == LIMIT) break
                }
            }
            if (profile != getActiveProfile(context)) return@withLock emptyList()
            if (previous == null || previous.entries != entries) {
                cached = Snapshot(profile, language, previous?.createdAt ?: timestamp, entries)
            }
            results
        }
    }

    private suspend fun Entry.resolveCached(resources: Resources, database: Database): Entry? =
        when (val item = target) {
            is Target.Artist -> database.artistTable.findByIdDirect(item.id)?.let {
                copy(title = it.name ?: resources.getString(R.string.common_unknown), artworkSource = it.thumbnailUrl)
            }
            is Target.Album -> database.albumTable.findByIdDirect(item.id)?.let {
                copy(title = it.title ?: resources.getString(R.string.common_unknown), artworkSource = it.thumbnailUrl)
            }
            is Target.Track -> database.songTable.findByIdDirect(item.song.id)?.let {
                Entry(Target.Track(it), it.title, it.thumbnailUrl)
            }
            Target.Favorites, is Target.Playlist -> this
        }

    private suspend fun build(resources: Resources, database: Database, tried: Set<Any>): Sequence<Entry> {
        val favorites = Entry(Target.Favorites, resources.getString(R.string.library_favorites_title), null)
        val items = mutableListOf<Entry>()
        database.playlistTable.sortPreviewsByPlayCount(8).firstOrNull().orEmpty().forEach { preview ->
            val playlist = preview.playlist
            items += Entry(Target.Playlist(playlist.id), playlist.name, null)
        }
        val artists = database.artistTable.sortFollowingByPlayCount(8).firstOrNull().orEmpty() +
            database.artistTable.sortInLibraryByPlayCount(8).firstOrNull().orEmpty()
        artists.distinctBy { it.id }.forEach {
            items += Entry(Target.Artist(it.id), it.name ?: resources.getString(R.string.common_unknown), it.thumbnailUrl)
        }
        val albums = database.albumTable.sortBookmarkedByPlayCount(8).firstOrNull().orEmpty() +
            database.albumTable.sortInLibraryByPlayCount(8).firstOrNull().orEmpty()
        albums.distinctBy { it.id }.forEach {
            items += Entry(Target.Album(it.id), it.title ?: resources.getString(R.string.common_unknown), it.thumbnailUrl)
        }
        val tracks = database.songTable.all().firstOrNull().orEmpty().shuffled().asSequence()
            .filterNot { it.id in tried }
            .distinctBy { it.id }
            .map { Entry(Target.Track(it), it.title, it.thumbnailUrl) }
            .iterator()
        // Keep the initial mix of containers and tracks independent of library size.
        repeat(LIMIT) { if (tracks.hasNext()) items += tracks.next() }
        return sequence {
            yield(favorites)
            yieldAll(items.shuffled())
            yieldAll(tracks)
        }
    }

    companion object {
        private const val LIMIT = 8
        val shared = PlaylistQuickPickSource()
    }
}
