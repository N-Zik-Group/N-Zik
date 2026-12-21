package app.n_zik.android.feature.library.playlists.actions

import java.io.FileNotFoundException
import android.content.Context
import android.system.Os
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import timber.log.Timber
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.core.database.PlaylistSourceState
import app.n_zik.android.data.database.mappings.canRefreshPlaylist
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal

@Serializable
@SerialName("app.n_zik.android.components.playlist.PlaylistSourceSnapshot")
internal data class PlaylistSourceSnapshot(
    val songIds: Set<String> = emptySet(),
    val localAdditions: Set<String> = emptySet(),
    val localRemovals: Set<String> = emptySet(),
    val confirmedRemovals: Map<String, String> = emptyMap(),
    val confirmedAdditions: Map<String, String?> = emptyMap(),
    val tracked: Boolean = false,
) {
    fun hasMembershipHistory(): Boolean = tracked || songIds.isNotEmpty() || localAdditions.isNotEmpty() ||
        localRemovals.isNotEmpty() || confirmedRemovals.isNotEmpty() || confirmedAdditions.isNotEmpty()

    fun withAdditions(ids: Set<String>, remote: Boolean, occurrence: String?): PlaylistSourceSnapshot = copy(
        localAdditions = if (remote) localAdditions - ids else localAdditions + ids,
        localRemovals = localRemovals - ids,
        confirmedRemovals = confirmedRemovals - ids,
        confirmedAdditions = if (remote) confirmedAdditions + ids.associateWith { occurrence } else confirmedAdditions,
    )

    fun withRemovals(ids: Set<String>, occurrence: String?): PlaylistSourceSnapshot = copy(
        localAdditions = localAdditions - ids,
        localRemovals = if (occurrence == null) localRemovals + ids else localRemovals,
        confirmedRemovals = if (occurrence != null) confirmedRemovals + ids.associateWith { occurrence }
            else confirmedRemovals,
        confirmedAdditions = confirmedAdditions - ids,
    )

    fun replaceLocalAddition(originalId: String, matchedId: String): PlaylistSourceSnapshot =
        if (originalId == matchedId || originalId !in localAdditions) this
        else copy(localAdditions = localAdditions - originalId)
            .withAdditions(setOf(matchedId), remote = false, occurrence = null)

    fun observed(occurrences: Map<String, List<String?>>): PlaylistSourceSnapshot = copy(
        songIds = occurrences.keys,
        localRemovals = localRemovals intersect occurrences.keys,
        confirmedRemovals = confirmedRemovals.filter { (id, removed) ->
            occurrences[id].orEmpty().any { it == removed || it == null }
        },
        confirmedAdditions = confirmedAdditions.filterNot { (id, added) ->
            id in occurrences && (added == null || added in occurrences.getValue(id))
        },
        tracked = true,
    )
}

private val legacySnapshotJson = Json { ignoreUnknownKeys = true }

/** Resolves provenance from Room or a matching pre-upgrade sidecar until the first state write. */
internal suspend fun Database.readPlaylistSourceState(
    context: Context,
    owner: ProfileStorageIdentity,
    playlist: Playlist,
): PlaylistSourceState {
    val stored = playlistSourceStateTable.find(playlist.id)
    if (stored != null) return if (stored.sourceBrowseId == playlist.browseId) stored
        else stored.copy(sourceBrowseId = playlist.browseId, provenance = null)
    val snapshot = readLegacyPlaylistSource(context, owner, playlist)
    return PlaylistSourceState(playlist.id, playlist.browseId, snapshot?.let { Json.encodeToString(it) })
}

internal fun PlaylistSourceState.snapshot(): PlaylistSourceSnapshot =
    provenance?.let { Json.decodeFromString<PlaylistSourceSnapshot>(it) } ?: PlaylistSourceSnapshot()

internal suspend fun Database.writePlaylistSourceState(state: PlaylistSourceState, snapshot: PlaylistSourceSnapshot) {
    playlistSourceStateTable.upsert(state.copy(provenance = Json.encodeToString(snapshot)))
}

internal suspend fun Database.replacePlaylistLocalAddition(playlistId: Long, originalId: String, matchedId: String) {
    val state = playlistSourceStateTable.find(playlistId) ?: return
    val previous = state.snapshot()
    val next = previous.replaceLocalAddition(originalId, matchedId)
    if (next !== previous) writePlaylistSourceState(state, next)
}

/** Seeds the source in the import transaction that creates the playlist and its mappings. */
internal suspend fun Database.seedImportedPlaylistSource(playlist: Playlist, songs: List<Song>) {
    if (!playlist.isEditable || !canRefreshPlaylist(playlist) || songs.isEmpty() ||
        songs.any { it.id.isBlank() || it.isLocal }) return
    if (playlistSourceStateTable.find(playlist.id) != null) return
    val state = PlaylistSourceState(playlist.id, playlist.browseId, provenance = null)
    writePlaylistSourceState(state, PlaylistSourceSnapshot().observed(songs.associate { it.id to emptyList() }))
}

/** The sidecar cannot establish mirror ownership, even when playlist provenance is valid. */
private fun readLegacyPlaylistSource(
    context: Context,
    owner: ProfileStorageIdentity,
    playlist: Playlist,
): PlaylistSourceSnapshot? {
    val browseId = playlist.browseId ?: return null
    val path = context.filesDir.resolve("profiles/${owner.id}/playlist-source-snapshots/${playlist.id}.json")
    val legacyBackup = path.resolveSibling("${path.name}.bak")
    val snapshotFile = if (legacyBackup.exists()) legacyBackup else path
    if (!snapshotFile.exists()) return null
    return try {
        val databaseName = DatabaseInitializer.Instance.openHelper.databaseName
        val databaseIdentity = if (databaseName == null) "memory" else {
            val stat = Os.stat(context.getDatabasePath(databaseName).path)
            "${stat.st_dev}:${stat.st_ino}"
        }
        val identity = "${owner.generation}:$databaseIdentity"
        val json = Json.parseToJsonElement(snapshotFile.readText()).jsonObject
        if (json["identity"]?.jsonPrimitive?.contentOrNull != identity ||
            json["browseId"]?.jsonPrimitive?.contentOrNull != browseId) return null
        legacySnapshotJson.decodeFromJsonElement(PlaylistSourceSnapshot.serializer(), json)
    } catch (_: FileNotFoundException) {
        null
    } catch (error: Exception) {
        Timber.tag("PlaylistRefresh").w(error, "Unable to read legacy playlist provenance")
        null
    }
}
