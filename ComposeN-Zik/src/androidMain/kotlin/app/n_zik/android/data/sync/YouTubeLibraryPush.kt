package app.n_zik.android.data.sync

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.accounts.isYouTubeSyncEnabled
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.PlaylistLinkKind
import app.n_zik.android.data.database.mappings.findMusicBookmarkRows
import app.n_zik.android.data.database.mappings.playlistLinkKind
import app.n_zik.android.data.ondevice.isDeviceAlbumId
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.syncPushAlbumBookmarkKey
import app.n_zik.android.data.settings.syncPushArtistFollowKey
import app.n_zik.android.data.settings.syncPushEpisodeKey
import app.n_zik.android.data.settings.syncPushSongLikeKey
import app.n_zik.android.data.youtube.provenance.YouTubeArtistProvenance
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.core.media.completed
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.feature.library.playlists.actions.playlistYouTubeAccount
import app.n_zik.android.feature.library.playlists.actions.verifiedPlaylistMirrorAccountKey
import app.n_zik.android.core.media.string
import app.n_zik.innertube.session.YouTubeSession
import app.n_zik.innertube.YtMusic

internal suspend fun pushYTMLikedSongsWork(
    force: Boolean,
    owner: ProfileStorageIdentity,
    session: YouTubeSession,
    isAccountCurrent: () -> Boolean,
): Boolean = withContext(NzikDispatchers.DATA) {
    Timber.tag("SyncYTMusicUtils").d("pushYTMLikedSongs isYouTubeSyncEnabled() = ${isYouTubeSyncEnabled()}")
    fun canSend() = !Database.isClosed && ProfileWorkOwner.isBound(appContext(), owner) &&
        isAccountCurrent() && isYouTubeSyncEnabled() && canPushToYTM()
    if (!canSend()) return@withContext false
    val pushSongLike = appContext().preferences.getBoolean(syncPushSongLikeKey, false)
    if (!pushSongLike && !force) return@withContext false
    if (!isNetworkConnected(appContext())) return@withContext false

    val likedSongs = Database.songTable.all().first().filter { isYouTubeSyncLike(it.id, it.likedAt) }
    Timber.tag("SyncYTMusicUtils").d("pushYTMLikedSongs: ${likedSongs.size} liked songs to push")

    var success = 0
    var failed = 0
    val finished = YtMusic.withFavoriteSession(session) {
        for (song in likedSongs) {
            if (!canSend()) return@withFavoriteSession false
            if (!Database.songTable.isLikedDirect(song.id) || !canSend()) continue
            changeSong(song.id, true).onSuccess {
                success++
            }.onFailure { error ->
                if (error is CancellationException) throw error
                failed++
                Timber.tag("SyncYTMusicUtils").e("Could not push a song favorite (%s)", error.javaClass.simpleName)
            }
            delay(50L)
        }
        true
    }
    coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.PushResult(success, failed)

    Timber.tag("SyncYTMusicUtils").d("pushYTMLikedSongs completed: $success success, $failed failed")
    finished && failed == 0
}

internal fun albumBookmarkPlaylistId(shareUrl: String?): String? {
    val url = shareUrl?.toHttpUrlOrNull() ?: return null
    if (!url.isHttps || url.host !in setOf("music.youtube.com", "www.youtube.com", "youtube.com")) return null
    val id = url.queryParameterValues("list").singleOrNull()?.removePrefix("VL") ?: return null
    return id.takeIf { it.startsWith("OLAK5uy_") && playlistLinkKind(it) == PlaylistLinkKind.YouTubePlaylist }
}

internal fun Album.matchesQueuedBookmark(target: String) =
    bookmarkedAt != null && !isDeviceAlbumId(id) && albumBookmarkPlaylistId(shareUrl) == target

internal fun Artist.matchesQueuedFollow(target: String) =
    id == target && bookmarkedAt != null && isYoutubeArtist

internal suspend fun <T> pushLibraryEntries(
    entries: List<T>,
    allowed: () -> Boolean,
    target: (T) -> String?,
    current: suspend (T, String) -> Boolean,
    send: suspend (String) -> Unit,
): Boolean {
    var success = 0
    var failed = 0
    for (entry in entries) {
        val id = target(entry)
        if (id.isNullOrBlank()) {
            failed++
            continue
        }
        if (!allowed()) return false
        try {
            if (!current(entry, id)) continue
            if (!allowed()) return false
            send(id)
            success++
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            failed++
            Timber.tag("SyncYTMusicUtils").e("Library push failed (%s)", error.javaClass.simpleName)
        }
        delay(50L)
    }
    currentCoroutineContext()[SyncDetailCapture]?.detail = SyncStatusDetail.PushResult(success, failed)
    return failed == 0
}

internal suspend fun pushYTMAlbumBookmarksWork(
    force: Boolean,
    requestAllowed: () -> Boolean,
): Boolean = withContext(NzikDispatchers.DATA) {
    val context = appContext()
    val owner = ProfileWorkOwner.capture(context) ?: return@withContext false
    val session = playlistYouTubeAccount()
    fun canSend() = requestAllowed() && ProfileWorkOwner.isBound(context, owner) && playlistYouTubeAccount() == session &&
        isYouTubeSyncEnabled() && canPushToYTM() && (force || context.preferences.getBoolean(syncPushAlbumBookmarkKey, false))
    if (!canSend() || !isNetworkConnected(context)) return@withContext false

    val albums = Database.albumTable.all().first()
        .filter { it.bookmarkedAt != null && !isDeviceAlbumId(it.id) }
    if (!canSend()) return@withContext false
    YtMusic.withFavoriteSession(session) {
        pushLibraryEntries(
            albums, ::canSend, { albumBookmarkPlaylistId(it.shareUrl) },
            { album, target -> Database.albumTable.findByIdDirect(album.id)?.matchesQueuedBookmark(target) == true },
        ) { changePlaylist(it, true).getOrThrow() }
    }
}

internal suspend fun pushYTMArtistFollowsWork(
    force: Boolean,
    requestAllowed: () -> Boolean,
): Boolean = withContext(NzikDispatchers.DATA) {
    val context = appContext()
    val owner = ProfileWorkOwner.capture(context) ?: return@withContext false
    val session = playlistYouTubeAccount()
    fun canSend() = requestAllowed() && ProfileWorkOwner.isBound(context, owner) && playlistYouTubeAccount() == session &&
        isYouTubeSyncEnabled() && canPushToYTM() && YouTubeArtistProvenance.canShowOrigin() &&
        (force || context.preferences.getBoolean(syncPushArtistFollowKey, false))
    if (!canSend() || !isNetworkConnected(context)) return@withContext false

    val artists = Database.artistTable.allFollowing().first().filter { it.isYoutubeArtist }
    pushLibraryEntries(
        artists, ::canSend, Artist::id,
        { artist, target -> Database.artistTable.findByIdDirect(artist.id)?.matchesQueuedFollow(target) == true },
    ) { YtMusic.subscribeChannel(it).getOrThrow() }
}

internal suspend fun pushYTMSavedEpisodesWork(
    force: Boolean,
    requestAllowed: () -> Boolean,
): Boolean = withContext(NzikDispatchers.DATA) {
    val context = appContext()
    val owner = ProfileWorkOwner.capture(context) ?: return@withContext false
    val session = playlistYouTubeAccount()
    fun canPush() = !Database.isClosed && requestAllowed() && ProfileWorkOwner.isBound(context, owner) && playlistYouTubeAccount() == session &&
        isYouTubeSyncEnabled() && canPushToYTM() && (force || context.preferences.getBoolean(syncPushEpisodeKey, false))
    if (!canPush() || !isNetworkConnected(context)) return@withContext false

    Timber.tag("SyncYTMusicUtils").d("pushYTMSavedEpisodes started")
    var success = 0
    var failed = 0

    val accountKey = verifiedPlaylistMirrorAccountKey(session)
    val sePlaylist = Database.playlistTable.findMusicBookmarkRows("SE", accountKey).first().firstOrNull()?.playlist
    if (sePlaylist == null) {
        Timber.tag("SyncYTMusicUtils").d("pushYTMSavedEpisodes: no SE playlist found locally")
        coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.Text(R.string.sync_saved_episodes_playlist_missing)
        return@withContext false
    }

    val episodes = Database.songPlaylistMapTable.allSongsOf(sePlaylist.id).first()
    val completed = YtMusic.withPlaylistPublisher(session) {
        publishSavedEpisodes(
            episodes.map { it.id }.filter(::isYouTubeSyncVideoId),
            sePlaylist.id,
            ::canPush,
            throttle = { PlaylistEditThrottle.throttle("SE") },
            playlistId = {
                Database.playlistTable.findMusicBookmarkRows("SE", accountKey).first().firstOrNull()?.playlist?.id
            },
            contains = { id, playlistId -> Database.songPlaylistMapTable.findById(id, playlistId).first() != null },
        ) { id ->
            append("SE", id).onSuccess {
                success++
            }.onFailure { e ->
                if (e is CancellationException) throw e
                failed++
                Timber.tag("SyncYTMusicUtils").e("Could not push a saved episode (%s)", e.javaClass.simpleName)
            }
        }
    }
    coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.PushResult(success, failed)

    Timber.tag("SyncYTMusicUtils").d("pushYTMSavedEpisodes completed: $success success, $failed failed")
    completed && failed == 0
}

internal suspend fun publishSavedEpisodes(
    ids: List<String>,
    originalPlaylist: Long,
    allowed: () -> Boolean,
    throttle: suspend () -> Unit,
    playlistId: suspend () -> Long?,
    contains: suspend (String, Long) -> Boolean,
    send: suspend (String) -> Unit,
): Boolean {
    for (id in ids) {
        if (!allowed()) return false
        throttle()
        if (!allowed() || playlistId() != originalPlaylist) return false
        val saved = contains(id, originalPlaylist)
        if (!allowed()) return false
        if (saved) send(id)
    }
    return true
}
