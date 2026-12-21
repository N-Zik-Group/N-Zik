package app.n_zik.android.data.database.mappings

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.MusicPlaylistBookmarkRow
import app.n_zik.android.data.database.tables.PlaylistBookmarkState
import app.n_zik.android.data.database.tables.PlaylistTable

enum class PlaylistLinkKind { Local, YouTubePlaylist, YouTubePodcast }

internal const val HOME_SONGS_CSV_SUFFIX = "HOMESONGS"
internal const val UNLINKED_PLAYLIST_ID_PREFIX = "LOCAL_Playlist_"
private val youtubePlaylistId = Regex("(?:PL|RD|OLAK5uy_)[A-Za-z0-9_-]+")
private val youtubeBrowseToken = Regex("[A-Za-z0-9_-]+")
private val csvYouTubePlaylistId = Regex("(?:PL|RD|OLAK5uy_|UU|FL)[A-Za-z0-9_-]+")

/** Recognizes supported YouTube identifiers, leaving provider markers and arbitrary local IDs local. */
fun playlistLinkKind(browseId: String?): PlaylistLinkKind {
    val id = browseId?.removePrefix(MODIFIED_PREFIX) ?: return PlaylistLinkKind.Local
    if (id.endsWith("_$HOME_SONGS_CSV_SUFFIX", ignoreCase = true)) return PlaylistLinkKind.Local
    return when {
        isPodcastBrowseId(id) -> PlaylistLinkKind.YouTubePodcast
        id.startsWith("VL") && youtubeBrowseToken.matches(id.substring(2)) -> PlaylistLinkKind.YouTubePlaylist
        id in listOf("LM", "SE") || youtubePlaylistId.matches(id) -> PlaylistLinkKind.YouTubePlaylist
        else -> PlaylistLinkKind.Local
    }
}

/** Imported text must describe a supported remote source before enabling network actions. */
internal fun csvYouTubePlaylistSource(browseId: String): String? {
    val source = browseId.trim()
    if (playlistLinkKind(source) == PlaylistLinkKind.Local) return null
    val id = source.removePrefix(MODIFIED_PREFIX).removePrefix("VL")
    return source.takeIf {
        csvYouTubePlaylistId.matches(id) || (isPodcastBrowseId(id) && youtubeBrowseToken.matches(id)) ||
            id in setOf("LM", "SE", "LL", "WL")
    }
}

internal fun playlistBookmarkAliases(browseId: String): List<String> {
    if (playlistLinkKind(browseId) != PlaylistLinkKind.YouTubePlaylist || browseId.startsWith(MODIFIED_PREFIX)) {
        return listOf(browseId)
    }
    val playlistId = browseId.removePrefix("VL")
    return listOf("VL$playlistId", playlistId)
}

internal fun PlaylistTable.findMusicBookmarkRows(
    browseId: String,
    accountKey: String?,
): Flow<List<MusicPlaylistBookmarkRow>> =
    observeMusicBookmarkRows(playlistBookmarkAliases(browseId), accountKey, browseId.removePrefix("VL"))

internal fun PlaylistTable.findMusicBookmarkByBrowseId(browseId: String, accountKey: String? = null): Flow<Playlist?> =
    if (isPodcastBrowseId(browseId)) findByBrowseId(browseId) else {
        findMusicBookmarkRows(browseId, accountKey).map { rows ->
            val preferred = rows.firstOrNull()
            preferred?.playlist?.takeIf { it.isYoutubePlaylist || it.isEditable }
        }
    }

/** Bookmark controls represent linked sources, excluding modified copies and special account lists. */
fun canBookmarkPlaylist(playlist: Playlist?): Boolean {
    val id = playlist?.browseId ?: return false
    return playlistLinkKind(id) != PlaylistLinkKind.Local && !id.startsWith(MODIFIED_PREFIX) &&
        id.removePrefix("VL") !in listOf("LM", "SE")
}

/** Linked editable playlists retain manual sync; editable podcast imports retain their local edits. */
fun canRefreshPlaylist(playlist: Playlist?): Boolean = when (playlistLinkKind(playlist?.browseId)) {
    PlaylistLinkKind.Local -> false
    PlaylistLinkKind.YouTubePlaylist -> true
    PlaylistLinkKind.YouTubePodcast -> playlist?.isEditable == false &&
        playlist.browseId?.startsWith(MODIFIED_PREFIX) == false
}

/** Identifies podcast browse endpoints without converting them into playlist IDs. */
fun isPodcastBrowseId(browseId: String?): Boolean = browseId?.startsWith("MPSP") == true

/** Resolves the provider ID from an unmodified or locally decorated playlist source. */
internal fun podcastSourceBrowseId(browseId: String?): String? =
    browseId?.removePrefix(MODIFIED_PREFIX)?.takeIf(::isPodcastBrowseId)

/** A saved, read-only podcast can identify legacy episodes that lack their own source. */
internal fun Playlist?.podcastEpisodeFallback(): String? =
    this?.takeUnless(Playlist::isEditable)?.browseId?.takeIf(::isPodcastBrowseId)

/** Source identity is independent of the mutable remote-library bookmark flag. */
fun isYouTubePlaylistSource(browseId: String?, remoteSource: Boolean = false): Boolean =
    browseId?.startsWith(UNLINKED_PLAYLIST_ID_PREFIX) != true &&
        (remoteSource || playlistLinkKind(browseId) != PlaylistLinkKind.Local)

/** Podcast snapshots are bookmarked by presence; other playlists keep their remote-library contract. */
fun isPlaylistBookmarked(
    playlist: Playlist?,
    remoteBookmark: Boolean = playlist?.isYoutubePlaylist == true,
): Boolean = playlist != null && canBookmarkPlaylist(playlist) &&
    (isPodcastBrowseId(playlist.browseId) || remoteBookmark)

internal fun PlaylistBookmarkState.isBookmarked(): Boolean =
    canBookmarkPlaylist(Playlist(name = "", browseId = browseId)) &&
        (isPodcastBrowseId(browseId) || isYoutubePlaylist)

/** Read-only podcast snapshots share the remote playlist lock without enabling account sync. */
fun isReadOnlyPlaylistSource(playlist: Playlist): Boolean =
    !playlist.isEditable && playlistLinkKind(playlist.browseId) != PlaylistLinkKind.Local

/** User membership edits are separate from playback order and trusted source refresh. */
fun canEditPlaylistMembership(playlist: Playlist): Boolean =
    !isReadOnlyPlaylistSource(playlist) && !RewindPlaylists.isRewind(playlist.cleanName())

internal fun canAddTracksToPlaylist(playlist: Playlist, localDestinationsOnly: Boolean): Boolean =
    canEditPlaylistMembership(playlist) &&
        (!localDestinationsOnly || !isYouTubePlaylistSource(playlist.browseId, playlist.isYoutubePlaylist))

/** Rechecks an existing target inside the caller's database transaction. */
suspend fun canEditStoredPlaylistMembership(playlistId: Long): Boolean =
    Database.playlistTable.getAll().firstOrNull { it.id == playlistId }
        ?.let(::canEditPlaylistMembership) == true

internal enum class PlaylistAddResult { Added, AlreadyPresent, Empty, Unavailable }

/** Adds to the current stored destination and reports what the transaction changed. */
internal suspend fun Database.addTracksToStoredPlaylist(
    playlistId: Long,
    songs: List<Song>,
    localDestinationsOnly: Boolean = false,
    recordAddition: Boolean = true,
): PlaylistAddResult {
    if (songs.isEmpty()) return PlaylistAddResult.Empty
    var result = PlaylistAddResult.Unavailable
    transaction {
        val playlist = playlistTable.findById(playlistId).first() ?: return@transaction
        if (!canAddTracksToPlaylist(playlist, localDestinationsOnly || songs.any(Song::isLocal))) return@transaction

        result = if (mapMissingPlaylistSongs(playlist, songs, recordAddition) > 0) {
            PlaylistAddResult.Added
        } else {
            PlaylistAddResult.AlreadyPresent
        }
    }
    return result
}

/** Applies user additions/removals atomically against the current target's membership policy. */
suspend fun editStoredPlaylistMembership(playlistId: Long, edit: suspend Database.() -> Unit): Boolean {
    var edited = false
    Database.transaction {
        if (canEditStoredPlaylistMembership(playlistId)) {
            edit()
            edited = true
        }
    }
    return edited
}
