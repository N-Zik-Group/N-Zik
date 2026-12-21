package app.n_zik.android.data.backup.restore

import android.content.Context
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.feature.library.playlists.dialog.playlistBrowseIdOriginKey
import app.n_zik.android.app.navigation.graph.RETIRED_PLAYLIST_BROWSE_KEY_PREFIX
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.profiles.storage.profileStorageGeneration
import app.n_zik.android.data.profiles.preferences.isProfileIdSafe
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

internal data class PlaylistRestoreIdentity(
    val title: String,
    val browseId: String?,
    val tracks: List<String>,
    val mirror: Pair<String, String>?,
) {
    fun matches(previous: PlaylistRestoreIdentity): Boolean =
        if (mirror != null || previous.mirror != null) mirror != null && mirror == previous.mirror
        else cleanPrefix(title) == cleanPrefix(previous.title) &&
            browseId.orEmpty() == previous.browseId.orEmpty() && tracks == previous.tracks
}

internal fun displacedPlaylistIds(
    previous: Map<Long, PlaylistRestoreIdentity>,
    incoming: Map<Long, PlaylistRestoreIdentity>,
): Set<Long> = buildSet {
    addAll(previous.keys - incoming.keys)
    incoming.forEach { (id, identity) ->
        val existing = previous[id]
        if (existing == null || !identity.matches(existing)) add(id)
    }
}

private fun profileDirectory(root: File, profile: String): File {
    require(profile.isNotBlank() && isProfileIdSafe(profile))
    return root.resolve("profiles").resolve(profile)
}

/** Keeps displaced playlist IDs out of older encrypted publication records. */
internal object PlaylistRestoreState {
    private const val SCOPES = "playlist-restore.scopes"
    private const val PENDING = "playlist-restore.pending"

    fun isJournalTarget(root: File, path: File): Boolean {
        val parent = path.parentFile ?: return false
        return parent.parentFile == root.resolve("profiles") &&
            (path.name == SCOPES || path.name == PENDING) &&
            parent.name.isNotBlank() && isProfileIdSafe(parent.name)
    }

    fun publicationScope(context: Context, profile: String, generation: String, playlistId: Long): String =
        readScopes(context, profile, generation)[playlistId]?.let { "$generation~$it" } ?: generation

    fun stage(
        context: Context,
        profile: String,
        generation: String,
        displacedIds: Set<Long>,
        staging: File,
    ): Map<File, File> {
        if (displacedIds.isEmpty()) return emptyMap()
        val revision = UUID.randomUUID().toString()
        val scopes = readScopes(context, profile, generation) + displacedIds.associateWith { revision }
        val scopeData = staging.resolve("playlist-scopes")
        write(scopeData, listOf(generation) + scopes.map { (id, scope) -> "$id:$scope" })
        val pendingData = staging.resolve("playlist-reset")
        write(pendingData, listOf(generation) + displacedIds.map(Long::toString))
        return mapOf(
            file(context, profile, SCOPES) to scopeData,
            file(context, profile, PENDING) to pendingData,
        )
    }

    fun finishPending(context: Context) {
        val root = context.filesDir.canonicalFile
        root.resolve("profiles").listFiles().orEmpty().forEach { directory ->
            val pending = directory.resolve(PENDING)
            if (pending.isFile && pending == pending.canonicalFile && isJournalTarget(root, pending)) {
                finishPending(context, directory.name)
            }
        }
    }

    fun finishPending(context: Context, profile: String) {
        val pending = file(context, profile, PENDING)
        if (!pending.isFile) return
        val lines = pending.readLines()
        if (lines.first() == profileStorageGeneration(context, profile)) {
            val preferences = profileDataPrefs(context, profile)
            val editor = preferences.edit()
            val displaced = lines.drop(1).mapTo(mutableSetOf(), String::toLong)
            for (id in displaced) {
                editor.remove("PlaylistSongsSortBy_$id")
                    .remove("PlaylistSongsSortOrder_$id")
                    .remove("playlist_insertion_position_$id")
                    .remove("playlist_refresh_on_open_$id")
                    .remove(playlistBrowseIdOriginKey(id))
            }
            preferences.all.forEach { (key, value) ->
                if (key.startsWith(RETIRED_PLAYLIST_BROWSE_KEY_PREFIX) && value is Long && value in displaced) {
                    editor.remove(key)
                }
            }
            check(editor.commit()) { "Could not detach restored playlist preferences" }
        }
        check(pending.delete()) { "Could not complete playlist preference restoration" }
    }

    private fun readScopes(context: Context, profile: String, generation: String): Map<Long, String> {
        val file = file(context, profile, SCOPES)
        if (!file.isFile) return emptyMap()
        val lines = file.readLines()
        if (lines.first() != generation) return emptyMap()
        return lines.drop(1).associate { line ->
            line.substringBefore(':').toLong() to UUID.fromString(line.substringAfter(':')).toString()
        }
    }

    private fun file(context: Context, profile: String, name: String): File {
        val target = profileDirectory(context.filesDir.canonicalFile, profile).resolve(name)
        require(target == target.canonicalFile) { "Invalid playlist restore state path" }
        return target
    }

    private fun write(file: File, lines: List<String>) {
        FileOutputStream(file).use { output ->
            output.write(lines.joinToString("\n").toByteArray(Charsets.UTF_8))
            output.fd.sync()
        }
    }
}
