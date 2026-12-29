package app.n_zik.android.feature.library.playlists.components

import android.content.Context
import androidx.annotation.OptIn as AndroidOptIn
import androidx.annotation.StringRes
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.app.navigation.graph.onlinePlaylistBrowseIdFromLink
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.sync.playlistYouTubeAccount
import app.n_zik.android.data.sync.seedImportedPlaylistSource
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.library.playlists.actions.importSongsToPlaylist
import app.n_zik.android.feature.library.playlists.actions.mergeCsvImportSongs
import app.n_zik.android.feature.library.playlists.actions.saveImportedPlaylistSort
import app.n_zik.android.feature.library.playlists.menu.actions.withSourcePlaylistOwner
import app.n_zik.android.feature.library.playlists.menu.online.OnlinePlaylistContent
import app.n_zik.android.feature.library.playlists.menu.online.loadOnlinePlaylistContent
import app.n_zik.android.feature.rewind.data.RewindPlaylists.portablePlaylistName
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song

/** Saves a copy of a complete collection already loaded by the detail screen. */
internal fun launchLoadedPlaylistImport(
    context: Context,
    playlist: Playlist,
    songs: List<Song>?,
    requestAllowed: () -> Boolean = { true },
): Job? {
    val app = context.applicationContext
    val owner = ProfileWorkOwner.capture(app) ?: return null
    fun ownsRequest() = requestAllowed() && ProfileWorkOwner.isBound(app, owner)
    if (!ownsRequest()) return null
    if (songs == null) {
        Toaster.e(R.string.playlist_import_failed)
        return null
    }
    if (songs.isEmpty()) {
        Toaster.w(R.string.player_no_song_found)
        return null
    }

    return NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
        try {
            val importedId = saveLoadedPlaylist(playlist, songs, ::ownsRequest) ?: return@launch
            if (playlist.id == 0L && ProfileWorkOwner.isBound(app, owner)) {
                profileDataPrefs(app, owner.id).saveImportedPlaylistSort(listOf(importedId))
            }
            if (ownsRequest()) Toaster.done()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("PlaylistLinkImport").e(error, "Could not save the loaded collection")
            if (ownsRequest()) Toaster.e(R.string.playlist_import_failed)
        }
    }
}

private suspend fun saveLoadedPlaylist(
    playlist: Playlist,
    songs: List<Song>,
    ownsRequest: () -> Boolean,
): Long? = Database.awaitWriteBatch {
    var insertedInto: Long? = null
    transaction {
        if (!ownsRequest()) return@transaction
        val destination = if (playlist.id == 0L) {
            playlist.copy(id = playlistTable.insert(playlist))
        } else playlist
        if (mapMissingPlaylistSongs(destination, songs) > 0) {
            if (playlist.id == 0L) seedImportedPlaylistSource(destination, songs)
            insertedInto = destination.id
        }
    }
    insertedInto
}

internal enum class PlaylistLinkImportResult(@StringRes val error: Int?) {
    Imported(null),
    Offline(R.string.common_load_failed_no_connection),
    Unavailable(R.string.common_load_failed),
    Incomplete(R.string.playlist_import_youtube_incomplete),
    Empty(R.string.player_no_song_found),
    Failed(R.string.playlist_import_failed),
}

/** Imports a complete source into the profile that submitted the link. */
@AndroidOptIn(UnstableApi::class)
internal suspend fun importPlaylistLink(
    context: Context,
    playlistId: String,
    targetPlaylistId: Long? = null,
    likeImportedSongs: Boolean = false,
): PlaylistLinkImportResult {
    val app = context.applicationContext
    val owner = ProfileWorkOwner.capture(app) ?: return PlaylistLinkImportResult.Failed
    val browseId = onlinePlaylistBrowseIdFromLink(playlistId)
    val account = playlistYouTubeAccount()
    fun ownsSource() = ProfileWorkOwner.isBound(app, owner) && playlistYouTubeAccount() == account

    return withContext(NzikDispatchers.DATA) {
        try {
            val target = findImportTarget(targetPlaylistId)
            if (OfflineMode.enabled(app)) return@withContext PlaylistLinkImportResult.Offline
            val source = loadOnlinePlaylistContent(browseId, fetchAllowed = ::ownsSource)
            if (!ownsSource()) return@withContext PlaylistLinkImportResult.Failed
            source.importCompleteSongs(likeImportedSongs) { collection, songs ->
                ensureActive()
                if (target != null) {
                    importSongsToPlaylist(target, songs, owner, requestAllowed = ::ownsSource)
                } else createLinkedPlaylist(app, owner, songs, likeImportedSongs, ::ownsSource) {
                    Playlist(
                        name = app.portablePlaylistName(collection.title ?: app.getString(R.string.playlist_youtube_title)),
                        browseId = browseId,
                    ).withSourcePlaylistOwner(collection.channel)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("PlaylistLinkImport").e(error, "Could not import the complete collection")
            PlaylistLinkImportResult.Failed
        }
    }
}

/** Only complete, rated collections may reach the destination write. */
internal inline fun OnlinePlaylistContent?.importCompleteSongs(
    likeImportedSongs: Boolean,
    save: (OnlinePlaylistContent, List<Song>) -> Boolean,
): PlaylistLinkImportResult {
    if (this == null) return PlaylistLinkImportResult.Unavailable
    val completeSongs = songs?.takeIf { songsRatingUnknownIds.isEmpty() } ?: return PlaylistLinkImportResult.Incomplete
    if (completeSongs.isEmpty()) return PlaylistLinkImportResult.Empty
    val likedAt = System.currentTimeMillis().takeIf { likeImportedSongs }
    val imported = completeSongs.map { it.copy(totalPlayTimeMs = 1L, likedAt = likedAt ?: it.likedAt) }
    return if (save(this, imported)) PlaylistLinkImportResult.Imported else PlaylistLinkImportResult.Failed
}

private suspend fun findImportTarget(targetPlaylistId: Long?): Playlist? =
    targetPlaylistId?.let {
        checkNotNull(Database.playlistTable.findById(it).first()) { "Import target playlist no longer exists" }
    }

private suspend fun createLinkedPlaylist(
    app: Context,
    owner: ProfileStorageIdentity,
    songs: List<Song>,
    likeImportedSongs: Boolean,
    ownsSource: () -> Boolean,
    draft: () -> Playlist,
): Boolean = withContext(NonCancellable) {
    val created = Database.awaitWriteBatch {
        var committed: Playlist? = null
        transaction {
            if (!ownsSource()) return@transaction
            val playlist = draft()
            val target = playlist.copy(id = playlistTable.insert(playlist))
            mergeCsvImportSongs(songs, replaceDislikesWithFavorites = likeImportedSongs)
            mapIgnore(target, *songs.toTypedArray())
            seedImportedPlaylistSource(target, songs)
            committed = target
        }
        committed
    }
    if (created != null && ProfileWorkOwner.isBound(app, owner)) {
        app.preferences.saveImportedPlaylistSort(listOf(created.id))
    }
    created != null
}
