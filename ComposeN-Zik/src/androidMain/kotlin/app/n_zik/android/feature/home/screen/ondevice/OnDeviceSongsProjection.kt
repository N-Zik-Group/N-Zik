package app.n_zik.android.feature.home.screen.ondevice

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import app.n_zik.android.core.device.PathUtils
import app.n_zik.android.feature.library.options.OnDeviceSongSortBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.streaming.isExplicitPlaybackTitle

internal data class OnDeviceSongsProjectionScope(
    val profile: String,
    val sortBy: OnDeviceSongSortBy,
    val sortOrder: SortOrder,
    val showFolders: Boolean,
    val startFolder: String,
    val parentalControlEnabled: Boolean,
)

internal data class OnDeviceSongsProjection(
    val scope: OnDeviceSongsProjectionScope,
    val revision: Long?,
    val query: String,
    val path: String,
    val hasDeviceSongs: Boolean,
    val folders: List<String>,
    val songs: List<Song>,
) {
    fun leadingKeys(): List<String> {
        if (!scope.showFolders || !hasDeviceSongs || (folders.isEmpty() && songs.isEmpty())) return emptyList()
        return buildList {
            add("folder_paths")
            folders.forEach { add(deviceFolderKey(path, it)) }
        }
    }

    fun canRestore(
        scope: OnDeviceSongsProjectionScope,
        revision: Long,
        query: String,
        permissionGranted: Boolean,
    ): Boolean = permissionGranted && this.scope == scope && this.revision == revision && this.query == query

    fun canRestoreSongs(storedSongs: Map<String, Song>?): Boolean =
        !scope.parentalControlEnabled || storedSongs != null && songs.none { song ->
            (storedSongs[song.id] ?: song).title.isExplicitPlaybackTitle()
        }
}

internal suspend fun projectOnDeviceSongs(
    entries: List<Map.Entry<Song, String>>,
    storedSongs: Map<String, Song>?,
    currentPath: String,
    scope: OnDeviceSongsProjectionScope,
): List<Song>? {
    if (scope.parentalControlEnabled && storedSongs == null) return null
    val coroutine = currentCoroutineContext()
    return entries.asSequence()
        .filter {
            coroutine.ensureActive()
            !scope.showFolders || it.value == currentPath
        }
        .map { storedSongs?.get(it.key.id) ?: it.key }
        .filterNot { scope.parentalControlEnabled && it.title.isExplicitPlaybackTitle() }
        .toList()
}

internal fun deviceFolderKey(path: String, folder: String): String = "folder:${PathUtils.childPath(path, folder)}"

internal fun OnDeviceSongsProjectionScope.matchingFolders(
    paths: Collection<String>,
    currentPath: String,
    query: String,
): List<String> {
    if (!showFolders) return emptyList()
    val term = query.trim()
    val available = PathUtils.getAvailablePaths(paths, currentPath)
    return if (term.isEmpty()) available else available.filter { it.contains(term, ignoreCase = true) }
}
