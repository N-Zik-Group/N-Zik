package app.n_zik.android.utils

import android.content.Context
import app.n_zik.android.MODIFIED_PREFIX
import app.n_zik.android.PINNED_PREFIX
import app.n_zik.android.cleanPrefix
import app.n_zik.android.appTextResources

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.InnertubeHttpException
import app.n_zik.innertube.YouTubeSession
import app.n_zik.innertube.requests.PlaylistPage
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.utils.completed
import app.n_zik.innertube.requests.LibraryContinuationPage
import app.n_zik.innertube.requests.LibraryPage
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.SongTable
import app.n_zik.android.core.network.OfflineMode
import app.n_zik.android.core.database.findMusicBookmarkRows
import app.n_zik.android.core.backup.PlaylistRestoreState
import app.n_zik.android.core.network.utils.NetworkQualityHelper
import app.n_zik.android.core.ondevice.isDeviceAlbumId
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import app.n_zik.android.core.profiles.ProfileWorkOwner
import app.n_zik.android.core.rewind.RewindPlaylists.portablePlaylistName
import app.n_zik.android.extensions.youtubelogin.readYouTubeSession
import app.n_zik.android.appContext
import app.n_zik.android.models.Album
import app.n_zik.android.models.Playlist
import app.n_zik.android.components.menu.playlist.withSourcePlaylistOwner
import app.n_zik.android.components.playlist.PlaylistMirrorSyncResult
import app.n_zik.android.components.playlist.bindCreatedYouTubePlaylistMirror
import app.n_zik.android.components.playlist.playlistSourceLock
import app.n_zik.android.components.playlist.refreshYouTubePlaylistMirror
import app.n_zik.android.components.playlist.syncYouTubePlaylistMirror
import app.n_zik.android.components.playlist.verifiedPlaylistMirrorAccountKey
import app.n_zik.android.components.playlist.youtubePlaylistMirrorLock
import app.n_zik.android.ui.components.tab.toolbar.Descriptive
import app.n_zik.android.ui.components.tab.toolbar.MenuIcon
import app.n_zik.android.components.settings.accounts.isYouTubeSyncEnabled
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.syncImportLibrarySongsKey
import app.n_zik.android.utils.syncImportUploadedSongsKey
import app.n_zik.android.utils.syncImportUploadedAlbumsKey
import app.n_zik.android.utils.syncImportEpisodesKey
import app.n_zik.android.utils.syncPushEpisodeKey
import app.n_zik.android.utils.syncCooldownKey
import app.n_zik.android.utils.syncShowDetailsKey
import app.n_zik.android.utils.syncDirectionKey
import app.n_zik.android.utils.autosyncLikesKey
import app.n_zik.android.utils.autosyncPlaylistsKey
import app.n_zik.android.utils.syncPushSongLikeKey
import app.n_zik.android.utils.syncPushAlbumBookmarkKey
import app.n_zik.android.utils.syncPushArtistFollowKey
import app.n_zik.android.utils.syncPushPlaylistKey
import app.n_zik.android.utils.isNetworkConnected
import app.n_zik.android.utils.syncBackgroundGuardKey
import app.n_zik.android.appRunningInBackground
import app.n_zik.android.enums.SyncDirection
import app.n_zik.android.utils.SyncStatusDetail
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import app.n_zik.android.utils.coroutines.NzikDispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import app.n_zik.android.core.utils.Toaster
import timber.log.Timber
import app.n_zik.android.core.utils.PropUtils

private const val UnlinkedYouTubePlaylistPrefix = "youtubeUnlinkedPlaylist:"
private val youtubeSyncVideoId = Regex("[A-Za-z0-9_-]{11}")

internal fun pendingYouTubePlaylistMarker(generation: String, accountKey: String, playlistId: Long): String =
    "$UnlinkedYouTubePlaylistPrefix$generation:$accountKey:$playlistId"

internal fun pendingYouTubePlaylistRemoteId(
    key: String,
    value: String,
    generation: String,
    accountKey: String?,
): String? {
    if (!key.startsWith(UnlinkedYouTubePlaylistPrefix)) return null
    val record = key.removePrefix(UnlinkedYouTubePlaylistPrefix)
    val scope = record.substringBefore(':')
    if (scope != generation && !scope.startsWith("$generation~")) return null
    val parts = record.substringAfter(':', "").split(':')
    val remote = when {
        parts.size == 1 && scope == generation && parts[0].toLongOrNull() != null -> value
        parts.size == 2 && parts[0] == accountKey && parts[1].toLongOrNull() != null ->
            PendingYouTubePlaylist.decode(value)?.remoteId
        else -> null
    }
    return remote?.removePrefix("VL")?.takeIf(String::isNotBlank)
}

internal fun isDefinitivePlaylistCreationRejection(error: Throwable): Boolean =
    error is InnertubeHttpException && error.operation == "createPlaylist" &&
        error.status.value in setOf(400, 401, 403, 404, 405, 413, 422)

internal data class PendingYouTubePlaylist(val remoteId: String, val confirmedCount: Int) {
    fun encode(): String = "$remoteId:$confirmedCount"

    companion object {
        fun decode(value: String): PendingYouTubePlaylist? {
            val remoteId = value.substringBefore(':')
            val confirmedCount = value.substringAfter(':', "").toIntOrNull() ?: return null
            return PendingYouTubePlaylist(remoteId, confirmedCount)
                .takeIf { remoteId.isNotBlank() && confirmedCount >= 0 }
        }
    }
}

/** A prior upload is safe to extend only if the remote order is the exact published prefix. */
internal fun recoverYouTubePlaylistOccurrences(
    expectedIds: List<String>,
    remoteOccurrences: List<Pair<String, String?>>,
    confirmedCount: Int,
): Map<String, String?>? {
    if (confirmedCount < 0 || remoteOccurrences.size !in confirmedCount..expectedIds.size ||
        remoteOccurrences.indices.any { remoteOccurrences[it].first != expectedIds[it] } ||
        remoteOccurrences.distinctBy { it.first }.size != remoteOccurrences.size
    ) return null
    return remoteOccurrences.toMap()
}

internal fun canResumeYouTubePlaylist(
    remote: PlaylistPage,
    expectedTitle: String?,
    authenticatedChannelId: String?,
): Boolean =
    !authenticatedChannelId.isNullOrBlank() &&
        remote.playlist.channel?.endpoint?.browseId == authenticatedChannelId &&
        remote.isEditable == true && (expectedTitle == null || remote.playlist.title == expectedTitle) &&
        (remote.songs.isNotEmpty() || remote.explicitlyEmpty)

internal fun isYouTubeSyncLike(songId: String, likedAt: Long?): Boolean =
    (likedAt ?: 0) > 0 && youtubeSyncVideoId.matches(songId)

internal fun canPushYouTubePlaylistSongs(songIds: List<String>): Boolean =
    songIds.all(youtubeSyncVideoId::matches)

fun getSyncDirection(): SyncDirection {
    return appContext().preferences.getString(syncDirectionKey, SyncDirection.TWO_WAY.name)?.let {
        runCatching { SyncDirection.valueOf(it) }.getOrNull()
    } ?: SyncDirection.TWO_WAY
}

fun canImportFromYTM(): Boolean = getSyncDirection() != SyncDirection.APP_TO_YT
fun canPushToYTM(): Boolean = getSyncDirection() != SyncDirection.YT_TO_APP

fun isBackgroundGuardActive(): Boolean =
    appContext().preferences.getBoolean(syncBackgroundGuardKey, true) && appRunningInBackground

/**
 * Prevents rapid successive edits to the same playlist on YouTube.
 * Tracks last edit time per playlist and enforces a minimum delay.
 */
object PlaylistEditThrottle {
    private const val THROTTLE_MS = 500L
    private val lastEditTime = java.util.concurrent.ConcurrentHashMap<String, Long>()

    suspend fun throttle(playlistBrowseId: String) {
        val now = System.currentTimeMillis()
        val last = lastEditTime[playlistBrowseId] ?: 0L
        val elapsed = now - last
        if (elapsed < THROTTLE_MS) {
            kotlinx.coroutines.delay(THROTTLE_MS - elapsed)
        }
        lastEditTime[playlistBrowseId] = System.currentTimeMillis()
    }

    fun clear() {
        lastEditTime.clear()
    }
}

internal suspend fun ytmPrivatePlaylistSync(playlist: Playlist, owner: ProfileStorageIdentity): Boolean {
    val browseId = playlist.browseId ?: return false
    val session = playlistYouTubeAccount()
    val accountKey = verifiedPlaylistMirrorAccountKey(session)
    return refreshYouTubePlaylistMirror(appContext(), owner, browseId, accountKey, playlist,
        accountStillCurrent = { playlistYouTubeAccount() == session },
    ) { stored, page ->
        stored.copy(isEditable = page.isEditable ?: stored.isEditable)
    }
}

suspend fun importYTMSubscribedChannels(force: Boolean = false, showDetails: Boolean = true): Boolean = withContext(NzikDispatchers.DATA) {
    Timber.tag("SyncYTMusicUtils").d("importYTMSubscribedChannels isYouTubeSyncEnabled() = ${isYouTubeSyncEnabled()}")
    if (!isYouTubeSyncEnabled()) return@withContext false
    if (!canImportFromYTM()) return@withContext false
    if (!force && !isSyncCooldownElapsedFor("artists")) return@withContext false
    val autosyncArtists = appContext().preferences.getBoolean(autosyncArtistsKey, false)
    if (!autosyncArtists && !force) return@withContext false
    if (!force && isBackgroundGuardActive()) return@withContext false

        if (showDetails) Toaster.i( R.string.sync_running_status, Toast.LENGTH_LONG )

        val imported = YouTubeArtistProvenance.importSnapshot {
            val first = Innertube.library("FEmusic_library_corpus_artists", requireLibraryRenderer = true).getOrThrowRetriable()
                ?: return@importSnapshot null
            completeYouTubeArtistLibrary(first) { continuation ->
                Innertube.libraryContinuation(continuation).getOrThrowRetriable()
            }
        }
        if (!imported) {
            coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.Text(R.string.sync_fetch_subscribed_channels_failed)
            if (showDetails) Toaster.e(R.string.sync_failed)
            return@withContext false
        }

        if (showDetails) Toaster.done()
        setLastSyncTimeFor("artists")
        true
}

suspend fun importYTMLikedAlbums(force: Boolean = false, showDetails: Boolean = true): Boolean = withContext(NzikDispatchers.DATA) {
    Timber.tag("SyncYTMusicUtils").d("importYTMLikedAlbums isYouTubeSyncEnabled() = ${isYouTubeSyncEnabled()}")
    if (!isYouTubeSyncEnabled()) return@withContext false
    if (!canImportFromYTM()) return@withContext false
    if (!force && !isSyncCooldownElapsedFor("albums")) return@withContext false
    val autosyncAlbums = appContext().preferences.getBoolean(autosyncAlbumsKey, false)
    if (!autosyncAlbums && !force) return@withContext false
    if (!force && isBackgroundGuardActive()) return@withContext false

        if (showDetails) Toaster.i( R.string.sync_running_status, Toast.LENGTH_LONG )

        val page = Innertube.library("FEmusic_liked_albums").completed().getOrThrowRetriable()
        if (page == null) {
            coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.Text(R.string.sync_fetch_liked_albums_failed)
            if (showDetails) Toaster.e(R.string.sync_failed)
            return@withContext false
        }

        val ytmAlbums = page.items.filterIsInstance<Innertube.AlbumItem>()
        val remoteKeys = ytmAlbums.map { it.key }.toSet()

        Timber.tag("SyncYTMusicUtils").d("YTM albums: $ytmAlbums")

        ytmAlbums.forEach { remoteAlbum ->
            var localAlbum = Database.albumTable.findById( remoteAlbum.key ).first()
            Timber.tag("SyncYTMusicUtils").d("Local album: $localAlbum")
            Timber.tag("SyncYTMusicUtils").d("Remote album: $remoteAlbum")

            if (localAlbum == null) {
                localAlbum = Album(
                    id = remoteAlbum.key,
                    title = remoteAlbum.title,
                    thumbnailUrl = remoteAlbum.thumbnail?.url,
                    bookmarkedAt = System.currentTimeMillis(),
                    year = remoteAlbum.year,
                    authorsText = remoteAlbum.authors?.joinToString(", ") { it.name.orEmpty() }.takeIf { !it.isNullOrBlank() },
                    isYoutubeAlbum = true
                )
                Database.albumTable.upsert( localAlbum )
            } else {
                localAlbum.copy(
                    isYoutubeAlbum = true,
                    bookmarkedAt = localAlbum.bookmarkedAt ?: System.currentTimeMillis(),
                    thumbnailUrl = PropUtils.retainIfModified(localAlbum.thumbnailUrl, remoteAlbum.thumbnail?.url) ?: localAlbum.thumbnailUrl)
                    .let { Database.albumTable.updateReplace(it) }
            }
        }

        Database.albumTable
                .all()
                .first()
                .filter { album ->
                    album.isYoutubeAlbum && album.id !in remoteKeys
                }
                .map { it.copy( isYoutubeAlbum = false, bookmarkedAt = null ) }
                .also { Database.albumTable.updateReplace(it) }

        if (showDetails) Toaster.done()
        setLastSyncTimeFor("albums")
        true
}

private val likedSongsImportLock = Mutex()
private var lastLikedSongsImport: Pair<LikedSongsImportOwner, Long>? = null
private class LikedSongsImportStale : RuntimeException()

internal data class LikedSongsImportOwner(
    val profile: ProfileStorageIdentity,
    val session: YouTubeSession,
    val accountGeneration: Int,
) {
    fun isCurrent(context: Context): Boolean =
        ProfileWorkOwner.isBound(context, profile) && playlistYouTubeAccount() == session &&
            encryptedPreferencesUpdateTrigger == accountGeneration

    companion object {
        fun capture(context: Context): LikedSongsImportOwner? {
            val profile = ProfileWorkOwner.capture(context) ?: return null
            val generation = encryptedPreferencesUpdateTrigger
            val session = playlistYouTubeAccount()
            val stored = context.encryptedPreferences.readYouTubeSession()
            if (session.cookie != stored.cookie || session.dataSyncId != stored.dataSyncId ||
                (session.authUser ?: "0") != (stored.authUser ?: "0")
            ) return null
            return LikedSongsImportOwner(profile, session, generation).takeIf { it.isCurrent(context) }
        }
    }
}

suspend fun importYTMLikedSongs(force: Boolean = false, showDetails: Boolean = true): Boolean {
    val owner = LikedSongsImportOwner.capture(appContext()) ?: return false
    return importYTMLikedSongs(owner, force, showDetails)
}

internal suspend fun importYTMLikedSongs(
    owner: LikedSongsImportOwner,
    force: Boolean = false,
    showDetails: Boolean = true,
): Boolean = withContext(NzikDispatchers.DATA) {
    val context = appContext()
    fun canImport() = owner.isCurrent(context) && !Database.isClosed && isYouTubeSyncEnabled() &&
        canImportFromYTM() && NetworkQualityHelper.isNetworkConnected(context) &&
        (force || (context.preferences.getBoolean(autosyncLikesKey, false) && !isBackgroundGuardActive()))

    if (!canImport()) return@withContext false
    likedSongsImportLock.withLock {
        if (!canImport()) return@withLock false
        val lastSync = lastLikedSongsImport?.takeIf { it.first == owner }?.second ?: 0L
        val cooldown = context.preferences.getInt(syncCooldownKey, 30) * 60_000L
        if (!force && System.currentTimeMillis() - lastSync <= cooldown) return@withLock false
        if (showDetails) Toaster.i(R.string.sync_running_status, Toast.LENGTH_LONG)

        val page = try {
            YtMusic.withPlaylistPublisher(owner.session) { readComplete("LM") }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Timber.tag("SyncYTMusicUtils").w(error, "Could not import YouTube liked songs")
            coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.Text(R.string.sync_fetch_liked_songs_failed)
            if (showDetails && owner.isCurrent(context)) Toaster.e(R.string.sync_failed)
            return@withLock false
        }
        if (!canImport()) return@withLock false

        val baseTimestamp = System.currentTimeMillis()
        try {
            Database.awaitWriteBatch {
                if (!canImport()) throw LikedSongsImportStale()
                transaction {
                    page.songs.forEachIndexed { index, song ->
                        if (!owner.isCurrent(context)) throw LikedSongsImportStale()
                        insertIgnore(song.asMediaItem, autoFix = false)
                        songTable.likeState(song.key, baseTimestamp - index * 1_000L)
                    }
                    if (!canImport()) throw LikedSongsImportStale()
                }
            }
        } catch (_: LikedSongsImportStale) {
            return@withLock false
        }
        if (!owner.isCurrent(context)) return@withLock false
        coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.Count(R.plurals.sync_detail_songs_liked, page.songs.size)
        lastLikedSongsImport = owner to System.currentTimeMillis()
        setLastSyncTimeFor("likedSongs")
        if (showDetails) Toaster.done()
        true
    }
}

/** Runs a user-requested action for the account that owned the toolbar gesture. */
internal suspend fun runLikedSongsToolbarAction(owner: LikedSongsImportOwner?, removeLocalLikes: Boolean = false) {
    val context = appContext()
    if (owner == null || !owner.isCurrent(context) || !isYouTubeSyncEnabled()) {
        Toaster.e(R.string.sync_failed)
        return
    }
    if (OfflineMode.enabled(context) || !NetworkQualityHelper.isNetworkConnected(context)) {
        Toaster.noInternet()
        return
    }
    if (!removeLocalLikes && !canImportFromYTM()) {
        Toaster.w(R.string.sync_likes_import_disabled)
        return
    }

    Toaster.i(R.string.sync_running_status, Toast.LENGTH_LONG)
    val succeeded = try {
        if (removeLocalLikes) {
            likedSongsImportLock.withLock {
                fun checkOwner() {
                    if (!owner.isCurrent(context) || Database.isClosed || !isYouTubeSyncEnabled() ||
                        OfflineMode.enabled(context)
                    ) throw LikedSongsImportStale()
                }
                checkOwner()
                val songs = YtMusic.withPlaylistPublisher(owner.session) { readComplete("LM") }.songs
                Database.awaitWriteBatch {
                    transaction {
                        checkOwner()
                        songTable.removeMatchingYouTubeLikes(songs.map { it.key })
                        checkOwner()
                    }
                }
                true
            }
        } else importYTMLikedSongs(owner, force = true, showDetails = false)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: LikedSongsImportStale) {
        false
    } catch (error: Exception) {
        Timber.tag("SyncYTMusicUtils").w(error, "Could not apply liked songs toolbar action")
        false
    }
    if (owner.isCurrent(context)) {
        if (succeeded) Toaster.done() else Toaster.e(R.string.sync_failed)
    }
}

/** Clears local favorites in the surrounding transaction, preserving local dislikes. */
internal suspend fun SongTable.removeMatchingYouTubeLikes(songIds: List<String>) {
    songIds.distinct().chunked(500).forEach { ids ->
        val liked = findLikedIdsDirect(ids)
        if (liked.isNotEmpty()) unlikeByIds(liked)
    }
}

internal fun Context.syncedYouTubePlaylistName(remoteTitle: String?, existing: Playlist?): String {
    if (existing?.hasModifiedTitle() == true) return existing.name
    val title = remoteTitle?.let(::cleanPrefix)?.takeIf(String::isNotBlank)?.let { portablePlaylistName(it) }
        ?: return existing?.name ?: getString(R.string.playlist_youtube_title)
    val pin = existing?.name?.take(PINNED_PREFIX.length)?.takeIf { it.equals(PINNED_PREFIX, ignoreCase = true) }
    return pin.orEmpty() + title
}

suspend fun importYTMPlaylists(force: Boolean = false, showDetails: Boolean = true): Boolean = withContext(NzikDispatchers.DATA) {
    Timber.tag("SyncYTMusicUtils").d("importYTMPlaylists isYouTubeSyncEnabled() = ${isYouTubeSyncEnabled()}")
    if (!isYouTubeSyncEnabled()) return@withContext false
    if (!canImportFromYTM()) return@withContext false
    if (!force && !isSyncCooldownElapsedFor("playlists")) return@withContext false
    val autosyncPlaylists = appContext().preferences.getBoolean(autosyncPlaylistsKey, false)
    if (!autosyncPlaylists && !force) return@withContext false
    if (!force && isBackgroundGuardActive()) return@withContext false

    if (showDetails) Toaster.i( R.string.sync_running_status, Toast.LENGTH_LONG )

    val context = appContext()
    val owner = ProfileWorkOwner.capture(context) ?: return@withContext false
    val secure = context.encryptedPreferences
    val session = playlistYouTubeAccount()
    fun ownsSession() = ProfileWorkOwner.isBound(context, owner) && playlistYouTubeAccount() == session
    val accountKey = verifiedPlaylistMirrorAccountKey(session)
    val firstPage = if (accountKey != null && ownsSession()) {
        Innertube.library("FEmusic_liked_playlists", requireLibraryRenderer = true).getOrThrowRetriable()
    } else null
    val playlists = firstPage?.let { first ->
        completeYouTubePlaylistLibrary(first) { token ->
            if (!ownsSession()) return@completeYouTubePlaylistLibrary null
            Innertube.libraryContinuation(token, requireLibraryRenderer = true).getOrThrowRetriable()
        }
    }
    if (playlists == null) {
        coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.Text(R.string.sync_fetch_playlists_failed)
        if (showDetails) Toaster.e(R.string.sync_failed)
        return@withContext false
    }

    if (!ownsSession()) return@withContext false
    val unlinkedRemoteIds = secure.all.mapNotNull { (key, value) ->
        val saved = value as? String ?: return@mapNotNull null
        pendingYouTubePlaylistRemoteId(key, saved, owner.generation, accountKey)
    }.toSet()
    val ytmPlaylists = playlists.filter { playlist ->
        val remoteId = playlist.key.removePrefix("VL")
        remoteId !in unlinkedRemoteIds ||
            (accountKey != null && Database.playlistSourceStateTable.findMirror(accountKey, remoteId) != null)
    }

    var refreshed = 0
    var failed = 0
    for (remotePlaylist in ytmPlaylists) {
        if (!ownsSession()) return@withContext false
        val browseId = "VL${remotePlaylist.key.removePrefix("VL")}"
        try {
            val result = withSyncRetry(shouldRetry = { it is java.io.IOException }) {
                if (!ownsSession()) return@withSyncRetry PlaylistMirrorSyncResult.Failed
                syncYouTubePlaylistMirror(context, owner, browseId, accountKey,
                    accountStillCurrent = ::ownsSession,
                    automatic = !force,
                ) { stored, page ->
                    stored.copy(
                        name = context.syncedYouTubePlaylistName(remotePlaylist.title, stored.takeIf { it.id > 0 }),
                        isEditable = page.isEditable ?: remotePlaylist.isEditable ?: stored.isEditable,
                    ).withSourcePlaylistOwner(remotePlaylist.channel)
                }
            }
            when (result) {
                PlaylistMirrorSyncResult.Refreshed -> refreshed++
                PlaylistMirrorSyncResult.Skipped -> Unit
                PlaylistMirrorSyncResult.Failed -> failed++
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            failed++
            Timber.tag("SyncYTMusicUtils").w(error, "Could not sync playlist contents")
        }
    }

    if (failed > 0) {
        coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.Text(R.string.sync_fetch_playlists_failed)
        if (showDetails) Toaster.e(R.string.sync_failed)
        return@withContext false
    }

    coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.Count(R.plurals.sync_detail_playlists_synced, refreshed)

    Timber.tag("SyncYTMusicUtils").d("importYTMPlaylists completed: $refreshed playlists synced")
    if (showDetails) Toaster.done()
    setLastSyncTimeFor("playlists")
    true
}


@Composable
fun autoSyncToolbutton(messageId: Int, preferenceKey: String = autosyncKey, syncAction: () -> Unit = {}): MenuIcon = object : MenuIcon, Descriptive {

    override val iconId: Int = R.drawable.sync
    override val messageId: Int = messageId
    override val menuIconTitle: String
        @Composable
        get() = stringResource(messageId)

    override fun onShortClick() {
        syncAction()
    }
}

suspend fun importYTMLibrarySongs(force: Boolean = false, showDetails: Boolean = true): Boolean = withContext(NzikDispatchers.DATA) {
    Timber.tag("SyncYTMusicUtils").d("importYTMLibrarySongs isYouTubeSyncEnabled() = ${isYouTubeSyncEnabled()}")
    if (!isYouTubeSyncEnabled()) return@withContext false
    if (!canImportFromYTM()) return@withContext false
    if (!force && !isSyncCooldownElapsedFor("librarySongs")) return@withContext false
    val syncLibrarySongs = appContext().preferences.getBoolean(syncImportLibrarySongsKey, false)
    if (!syncLibrarySongs && !force) return@withContext false
    if (!force && isBackgroundGuardActive()) return@withContext false

    if (showDetails) Toaster.i( R.string.sync_running_status, Toast.LENGTH_LONG )

    val page = Innertube.library("FEmusic_liked_videos").completed().getOrThrowRetriable()
    if (page == null) {
        coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.Text(R.string.sync_fetch_library_songs_failed)
        if (showDetails) Toaster.e(R.string.sync_failed)
        return@withContext false
    }

    val ytmSongs = page.items.filterIsInstance<Innertube.SongItem>()
    Timber.tag("SyncYTMusicUtils").d("YTM library songs: ${ytmSongs.size}")

    ytmSongs.forEach { song ->
        Database.insertIgnore( song.asMediaItem )
        Timber.tag("SyncYTMusicUtils").d("Library song: ${song.title}")
    }

    coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.Count(R.plurals.sync_detail_songs_imported, ytmSongs.size)

    Timber.tag("SyncYTMusicUtils").d("importYTMLibrarySongs completed: ${ytmSongs.size} songs imported")
    if (showDetails) Toaster.done()
    setLastSyncTimeFor("librarySongs")
    true
}

suspend fun importYTMUploadedSongs(force: Boolean = false, showDetails: Boolean = true): Boolean = withContext(NzikDispatchers.DATA) {
    Timber.tag("SyncYTMusicUtils").d("importYTMUploadedSongs isYouTubeSyncEnabled() = ${isYouTubeSyncEnabled()}")
    if (!isYouTubeSyncEnabled()) return@withContext false
    if (!canImportFromYTM()) return@withContext false
    if (!force && !isSyncCooldownElapsedFor("uploadedSongs")) return@withContext false
    val syncUploadedSongs = appContext().preferences.getBoolean(syncImportUploadedSongsKey, false)
    if (!syncUploadedSongs && !force) return@withContext false
    if (!force && isBackgroundGuardActive()) return@withContext false

    if (showDetails) Toaster.i( R.string.sync_running_status, Toast.LENGTH_LONG )

    val page = Innertube.library("FEmusic_library_privately_owned_tracks").completed().getOrThrowRetriable()
    if (page == null) {
        coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.Text(R.string.sync_fetch_uploaded_songs_failed)
        if (showDetails) Toaster.e(R.string.sync_failed)
        return@withContext false
    }

    val ytmSongs = page.items.filterIsInstance<Innertube.SongItem>()
    Timber.tag("SyncYTMusicUtils").d("YTM uploaded songs: ${ytmSongs.size}")

    ytmSongs.forEach { song ->
        Database.insertIgnore( song.asMediaItem )
        Timber.tag("SyncYTMusicUtils").d("Uploaded song: ${song.title}")
    }

    coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.Count(R.plurals.sync_detail_songs_imported, ytmSongs.size)

    Timber.tag("SyncYTMusicUtils").d("importYTMUploadedSongs completed: ${ytmSongs.size} songs imported")
    if (showDetails) Toaster.done()
    setLastSyncTimeFor("uploadedSongs")
    true
}

suspend fun importYTMUploadedAlbums(force: Boolean = false, showDetails: Boolean = true): Boolean = withContext(NzikDispatchers.DATA) {
    Timber.tag("SyncYTMusicUtils").d("importYTMUploadedAlbums isYouTubeSyncEnabled() = ${isYouTubeSyncEnabled()}")
    if (!isYouTubeSyncEnabled()) return@withContext false
    if (!canImportFromYTM()) return@withContext false
    if (!force && !isSyncCooldownElapsedFor("uploadedAlbums")) return@withContext false
    val syncUploadedAlbums = appContext().preferences.getBoolean(syncImportUploadedAlbumsKey, false)
    if (!syncUploadedAlbums && !force) return@withContext false
    if (!force && isBackgroundGuardActive()) return@withContext false

    if (showDetails) Toaster.i( R.string.sync_running_status, Toast.LENGTH_LONG )

    val page = Innertube.library("FEmusic_library_privately_owned_releases").completed().getOrThrowRetriable()
    if (page == null) {
        coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.Text(R.string.sync_fetch_uploaded_albums_failed)
        if (showDetails) Toaster.e(R.string.sync_failed)
        return@withContext false
    }

    val ytmAlbums = page.items.filterIsInstance<Innertube.AlbumItem>()
    val remoteKeys = ytmAlbums.map { it.key }.toSet()
    Timber.tag("SyncYTMusicUtils").d("YTM uploaded albums: ${ytmAlbums.size}")

    ytmAlbums.forEach { remoteAlbum ->
        var localAlbum = Database.albumTable.findById( remoteAlbum.key ).first()

        if (localAlbum == null) {
            localAlbum = Album(
                id = remoteAlbum.key,
                title = remoteAlbum.title,
                thumbnailUrl = remoteAlbum.thumbnail?.url,
                year = remoteAlbum.year,
                authorsText = remoteAlbum.authors?.joinToString(", ") { it.name.orEmpty() }.takeIf { !it.isNullOrBlank() },
                isYoutubeAlbum = true
            )
            Database.albumTable.upsert( localAlbum )
        } else {
            localAlbum.copy(
                isYoutubeAlbum = true,
                thumbnailUrl = PropUtils.retainIfModified(localAlbum.thumbnailUrl, remoteAlbum.thumbnail?.url) ?: localAlbum.thumbnailUrl
            ).let { Database.albumTable.updateReplace(it) }
        }
    }

    Database.albumTable
            .all()
            .first()
            .filter { album ->
                album.isYoutubeAlbum && album.id !in remoteKeys
            }
            .map { it.copy( isYoutubeAlbum = false ) }
            .also { Database.albumTable.updateReplace(it) }

    coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.Count(R.plurals.sync_detail_albums_imported, ytmAlbums.size)

    Timber.tag("SyncYTMusicUtils").d("importYTMUploadedAlbums completed: ${ytmAlbums.size} albums imported")
    if (showDetails) Toaster.done()
    setLastSyncTimeFor("uploadedAlbums")
    true
}

suspend fun importYTMEpisodesForLater(force: Boolean = false, showDetails: Boolean = true): Boolean = withContext(NzikDispatchers.DATA) {
    Timber.tag("SyncYTMusicUtils").d("importYTMEpisodesForLater isYouTubeSyncEnabled() = ${isYouTubeSyncEnabled()}")
    if (!isYouTubeSyncEnabled()) return@withContext false
    if (!canImportFromYTM()) return@withContext false
    if (!force && !isSyncCooldownElapsedFor("episodes")) return@withContext false
    val syncEpisodes = appContext().preferences.getBoolean(syncImportEpisodesKey, false)
    if (!syncEpisodes && !force) return@withContext false
    if (!force && isBackgroundGuardActive()) return@withContext false

    if (showDetails) Toaster.i( R.string.sync_running_status, Toast.LENGTH_LONG )

    val page = YtMusic.getPlaylist(playlistId = "SE").completed().getOrThrowRetriable()
    if (page == null) {
        coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.Text(R.string.sync_fetch_episodes_failed)
        if (showDetails) Toaster.e(R.string.sync_failed)
        return@withContext false
    }

    val episodes = page.songs
    Timber.tag("SyncYTMusicUtils").d("YTM episodes for later: ${episodes.size}")

    episodes.forEach { episode ->
        Database.insertIgnore( episode.asMediaItem )
        Timber.tag("SyncYTMusicUtils").d("Episode: ${episode.title}")
    }

    coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.Count(R.plurals.sync_detail_episodes, episodes.size)

    Timber.tag("SyncYTMusicUtils").d("importYTMEpisodesForLater completed: ${episodes.size} episodes")
    if (showDetails) Toaster.done()
    setLastSyncTimeFor("episodes")
    true
}

private val lastSyncTimePerFeature = java.util.concurrent.ConcurrentHashMap<String, Long>()

internal fun clearArtistSyncCooldown() {
    lastSyncTimePerFeature.remove("artists")
}

fun getLastSyncTime(): Long {
    return appContext().preferences.getLong("lastSyncTime", 0)
}

fun setLastSyncTime() {
    appContext().preferences.edit().putLong("lastSyncTime", System.currentTimeMillis()).apply()
}

fun setLastSyncTimeFor(featureKey: String) {
    lastSyncTimePerFeature[featureKey] = System.currentTimeMillis()
    setLastSyncTime() // also update the global timestamp for UI display
}

fun isSyncCooldownElapsedFor(featureKey: String): Boolean {
    val cooldownMinutes = appContext().preferences.getInt(syncCooldownKey, 30)
    val cooldownMs = cooldownMinutes * 60 * 1000L
    val lastSync = lastSyncTimePerFeature[featureKey] ?: 0L
    return System.currentTimeMillis() - lastSync > cooldownMs
}

fun isSyncCooldownElapsed(): Boolean {
    val cooldownMinutes = appContext().preferences.getInt(syncCooldownKey, 30)
    val lastSync = getLastSyncTime()
    val cooldownMs = cooldownMinutes * 60 * 1000L
    return System.currentTimeMillis() - lastSync > cooldownMs
}

/**
 * Extracts the value from a Result, throwing if the failure is a retriable error
 * (network timeout, DNS failure, connection refused, etc.) for the sync queue to retry.
 * Non-retriable errors return null.
 */
private fun <T> Result<T>.getOrThrowRetriable(): T? {
    return fold(
        onSuccess = { it },
        onFailure = { e ->
            when (e) {
                is CancellationException,
                is java.net.UnknownHostException,
                is java.net.SocketTimeoutException,
                is java.net.ConnectException,
                is java.io.IOException -> throw e
                else -> null
            }
        }
    )
}

internal suspend fun completeYouTubePlaylistLibrary(
    first: LibraryPage,
    loadNext: suspend (String) -> LibraryContinuationPage?,
): List<Innertube.PlaylistItem>? {
    val items = first.items.filterIsInstance<Innertube.PlaylistItem>().toMutableList()
    val visited = mutableSetOf<String>()
    var token = first.continuation
    while (token != null) {
        if (token.isBlank() || visited.size >= 1000 || !visited.add(token)) return null
        val page = loadNext(token) ?: return null
        items += page.items.filterIsInstance<Innertube.PlaylistItem>()
        token = page.continuation
    }
    if (items.any { it.key.removePrefix("VL").isBlank() }) return null
    return items.filterNot { it.key.removePrefix("VL") in listOf("LM", "SE") }
        .distinctBy { it.key.removePrefix("VL") }
}

suspend fun savePodcast(podcastId: String): Boolean = withContext(NzikDispatchers.DATA) {
    if (!isYouTubeSyncEnabled() || !canPushToYTM() || !isNetworkConnected(appContext())) return@withContext false
    val result = YtMusic.likePlaylistOrAlbum(podcastId)
    if (result.exceptionOrNull() is CancellationException) result.getOrThrow()
    if (result.isSuccess) Toaster.s( R.string.library_favorites_added )
    else Toaster.e( R.string.sync_failed )
    result.isSuccess
}

suspend fun unsavePodcast(podcastId: String): Boolean = withContext(NzikDispatchers.DATA) {
    if (!isYouTubeSyncEnabled() || !canPushToYTM() || !isNetworkConnected(appContext())) return@withContext false
    val result = YtMusic.removelikePlaylistOrAlbum(podcastId)
    if (result.exceptionOrNull() is CancellationException) result.getOrThrow()
    if (result.isSuccess) Toaster.s( R.string.library_favorites_removed )
    else Toaster.e( R.string.sync_failed )
    result.isSuccess
}

suspend fun addEpisodeToSavedEpisodes(videoId: String): Boolean = withContext(NzikDispatchers.DATA) {
    if (!isYouTubeSyncEnabled() || !canPushToYTM() || !isNetworkConnected(appContext())) return@withContext false
    if (!youtubeSyncVideoId.matches(videoId)) return@withContext false
    PlaylistEditThrottle.throttle("SE")
    val result = YtMusic.addToPlaylist("SE", videoId)
    if (result.exceptionOrNull() is CancellationException) result.getOrThrow()
    if (result.isSuccess) Toaster.s( R.string.library_favorites_added )
    else Toaster.e( R.string.sync_failed )
    result.isSuccess
}

suspend fun removeEpisodeFromSavedEpisodes(videoId: String, setVideoId: String? = null): Boolean = withContext(NzikDispatchers.DATA) {
    if (!isYouTubeSyncEnabled() || !canPushToYTM() || !isNetworkConnected(appContext())) return@withContext false
    if (!youtubeSyncVideoId.matches(videoId)) return@withContext false
    PlaylistEditThrottle.throttle("SE")
    val result = YtMusic.removeFromPlaylist("SE", videoId, setVideoId)
    if (result.exceptionOrNull() is CancellationException) result.getOrThrow()
    if (result.isSuccess) Toaster.s( R.string.library_favorites_removed )
    else Toaster.e( R.string.sync_failed )
    result.isSuccess
}

internal suspend fun pushYTMLikedSongs(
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
                Timber.tag("SyncYTMusicUtils").e(error, "Could not push a song favorite")
            }
            kotlinx.coroutines.delay(50L)
        }
        true
    }
    coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.PushResult(success, failed)

    Timber.tag("SyncYTMusicUtils").d("pushYTMLikedSongs completed: $success success, $failed failed")
    finished && failed == 0
}

suspend fun pushYTMAlbumBookmarks(force: Boolean = false): Boolean = withContext(NzikDispatchers.DATA) {
    Timber.tag("SyncYTMusicUtils").d("pushYTMAlbumBookmarks isYouTubeSyncEnabled() = ${isYouTubeSyncEnabled()}")
    if (!isYouTubeSyncEnabled()) return@withContext false
    if (!canPushToYTM()) return@withContext false
    val pushAlbumBookmark = appContext().preferences.getBoolean(syncPushAlbumBookmarkKey, false)
    if (!pushAlbumBookmark && !force) return@withContext false
    if (!isNetworkConnected(appContext())) return@withContext false

    val bookmarkedAlbums = Database.albumTable.all().first().filter {
        it.bookmarkedAt != null && !isDeviceAlbumId(it.id)
    }
    Timber.tag("SyncYTMusicUtils").d("pushYTMAlbumBookmarks: ${bookmarkedAlbums.size} bookmarked albums to push")

    var success = 0
    var failed = 0
    bookmarkedAlbums.forEach { album ->
        val playlistId = album.shareUrl
            ?.substringAfter("list=")
            ?.takeIf { it.isNotBlank() }
            ?: album.id
        runCatching {
            YtMusic.likePlaylistOrAlbum(playlistId).getOrThrow()
        }.onSuccess {
            success++
        }.onFailure { e ->
            if (e is CancellationException) throw e
            failed++
            Timber.tag("SyncYTMusicUtils").e(e, "pushYTMAlbumBookmarks failed for album: ${album.id}")
        }
        kotlinx.coroutines.delay(50L)
    }
    coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.PushResult(success, failed)

    Timber.tag("SyncYTMusicUtils").d("pushYTMAlbumBookmarks completed: $success success, $failed failed")
    failed == 0
}

suspend fun pushYTMArtistFollows(force: Boolean = false): Boolean = withContext(NzikDispatchers.DATA) {
    Timber.tag("SyncYTMusicUtils").d("pushYTMArtistFollows isYouTubeSyncEnabled() = ${isYouTubeSyncEnabled()}")
    if (!isYouTubeSyncEnabled()) return@withContext false
    if (!canPushToYTM()) return@withContext false
    val pushArtistFollow = appContext().preferences.getBoolean(syncPushArtistFollowKey, false)
    if (!pushArtistFollow && !force) return@withContext false
    if (!isNetworkConnected(appContext())) return@withContext false

    if (!YouTubeArtistProvenance.canShowOrigin()) return@withContext false
    val followedArtists = Database.artistTable.allFollowing().first().filter { it.isYoutubeArtist }
    Timber.tag("SyncYTMusicUtils").d("pushYTMArtistFollows: ${followedArtists.size} YouTube followed artists to push")

    var success = 0
    var failed = 0
    followedArtists.forEach { artist ->
        if (!YouTubeArtistProvenance.canShowOrigin()) return@withContext false
        runCatching {
            YtMusic.subscribeChannel(artist.id).getOrThrow()
        }.onSuccess {
            success++
        }.onFailure { e ->
            if (e is CancellationException) throw e
            failed++
            Timber.tag("SyncYTMusicUtils").e(e, "pushYTMArtistFollows failed for artist: ${artist.id}")
        }
        kotlinx.coroutines.delay(50L)
    }
    coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.PushResult(success, failed)

    Timber.tag("SyncYTMusicUtils").d("pushYTMArtistFollows completed: $success success, $failed failed")
    failed == 0
}

suspend fun pushYTMPlaylists(force: Boolean = false): Boolean = publishLocalYouTubePlaylists(force)

internal suspend fun pushQueuedYouTubePlaylists(
    force: Boolean,
    owner: ProfileStorageIdentity,
    session: YouTubeSession,
): Boolean = publishLocalYouTubePlaylists(force, expectedOwner = owner, expectedSession = session)

internal suspend fun pushNewYouTubePlaylist(
    playlistId: Long,
    owner: ProfileStorageIdentity,
    session: YouTubeSession,
): Boolean = publishLocalYouTubePlaylists(false, playlistId, owner, session)

private fun Playlist.isLocalPublicationCandidate() = !isYoutubePlaylist && browseId.isNullOrBlank()

/** Rechecks the queued ID while holding the same lock used to attach its remote result. */
internal suspend fun publishIfPlaylistStillLocal(playlistId: Long, publish: suspend (Playlist) -> Unit): Boolean =
    youtubePlaylistMirrorLock.withLock {
        val current = Database.playlistTable.findById(playlistId).first()
        if (current == null || !current.isLocalPublicationCandidate()) return@withLock false
        publish(current)
        true
    }

private suspend fun publishLocalYouTubePlaylists(
    force: Boolean,
    targetPlaylistId: Long? = null,
    expectedOwner: ProfileStorageIdentity? = null,
    expectedSession: YouTubeSession? = null,
): Boolean = withContext(NzikDispatchers.DATA) {
    Timber.tag("SyncYTMusicUtils").d("pushYTMPlaylists isYouTubeSyncEnabled() = ${isYouTubeSyncEnabled()}")
    if (!isYouTubeSyncEnabled()) return@withContext false
    if (!canPushToYTM()) return@withContext false
    val pushPlaylist = appContext().preferences.getBoolean(syncPushPlaylistKey, false)
    if (!pushPlaylist && !force) return@withContext false
    if (!isNetworkConnected(appContext())) return@withContext false

    val context = appContext()
    val owner = ProfileWorkOwner.capture(context) ?: return@withContext false
    if (expectedOwner != null && expectedOwner != owner) return@withContext false
    val secure = context.encryptedPreferences
    val session = secure.readYouTubeSession()
    val activeSession = playlistYouTubeAccount()
    if (expectedSession != null && expectedSession != activeSession) return@withContext false
    if (activeSession.cookie != session.cookie || activeSession.dataSyncId != session.dataSyncId ||
        (activeSession.authUser ?: "0") != (session.authUser ?: "0")
    ) return@withContext false
    val accountKey = verifiedPlaylistMirrorAccountKey(session) ?: return@withContext false
    fun ownsSession(): Boolean = !Database.isClosed && ProfileWorkOwner.isBound(context, owner) &&
        isYouTubeSyncEnabled() && secure.readYouTubeSession() == session && playlistYouTubeAccount() == activeSession
    fun canPublishNow(): Boolean = ownsSession() && canPushToYTM() &&
        (force || context.preferences.getBoolean(syncPushPlaylistKey, false))

    val candidates = if (targetPlaylistId == null) Database.playlistTable.getAll()
        else listOfNotNull(Database.playlistTable.findById(targetPlaylistId).first())
    val localPlaylists = candidates.filter(Playlist::isLocalPublicationCandidate)
    Timber.tag("SyncYTMusicUtils").d("pushYTMPlaylists: ${localPlaylists.size} local playlists to push")

    var success = 0
    var failed = 0
    for (candidate in localPlaylists) {
        if (!canPublishNow()) return@withContext false
        runCatching {
            publishIfPlaylistStillLocal(candidate.id) { playlist ->
                YtMusic.withPlaylistPublisher(session) {
                    val scope = PlaylistRestoreState.publicationScope(context, owner.id, owner.generation, playlist.id)
                    val marker = pendingYouTubePlaylistMarker(scope, accountKey, playlist.id)
                    val markerPrefix = "$UnlinkedYouTubePlaylistPrefix$scope:"
                    val legacyMarker = "$markerPrefix${playlist.id}"
                    check(secure.all.keys.none { key ->
                        key != marker && key != legacyMarker && key.startsWith(markerPrefix) && key.endsWith(":${playlist.id}")
                    }) {
                        "A pending playlist publication belongs to another account"
                    }
                    val publicationTitle = context.portablePlaylistName(cleanPrefix(playlist.name))
                    val songIds = Database.songPlaylistMapTable.sortSongsByPosition(playlist.id).first().map { it.id }
                    check(canPushYouTubePlaylistSongs(songIds)) { "Playlist contains tracks that YouTube cannot store" }
                    check(songIds.size <= YtMusic.PLAYLIST_SIZE_LIMIT) { "Playlist exceeds the YouTube size limit" }
                    val saved = secure.getString(marker, null)
                    val legacyRemoteId = secure.getString(legacyMarker, null)?.removePrefix("VL")
                    check(saved == null || legacyRemoteId == null) { "Conflicting pending playlist records" }
                    val resuming = saved != null || legacyRemoteId != null
                    val pending = when {
                        saved != null -> checkNotNull(PendingYouTubePlaylist.decode(saved)) {
                            "YouTube has not confirmed the playlist identity"
                        }
                        legacyRemoteId != null -> {
                            check(legacyRemoteId.isNotBlank()) { "Missing legacy playlist identity" }
                            PendingYouTubePlaylist(legacyRemoteId, 0)
                        }
                        else -> withContext(NonCancellable) {
                            check(canPublishNow()) { "YouTube playlist upload is no longer enabled" }
                            // A lost response must not cause a second creation on the next attempt.
                            check(secure.edit().putString(marker, "").commit()) { "Could not record playlist creation" }
                            val remoteId = create(publicationTitle).getOrElse { error ->
                                if (isDefinitivePlaylistCreationRejection(error)) {
                                    check(secure.edit().remove(marker).commit()) { "Could not clear rejected playlist creation" }
                                }
                                throw error
                            }.removePrefix("VL")
                            check(remoteId.isNotBlank()) { "YouTube did not return the created playlist ID" }
                            PendingYouTubePlaylist(remoteId, 0).also { record ->
                                check(secure.edit().putString(marker, record.encode()).commit()) {
                                    "Could not persist the newly created remote playlist ID"
                                }
                            }
                        }
                    }
                    val remoteId = pending.remoteId
                    var remoteTitle: String? = publicationTitle
                    val occurrences = if (!resuming) {
                        linkedMapOf<String, String?>()
                    } else {
                        check(canPublishNow()) { "YouTube playlist upload is no longer enabled" }
                        val channelId = Innertube.verifyYouTubeSession(session)?.channelId
                        check(!channelId.isNullOrBlank() && canPublishNow()) {
                            "Could not verify the YouTube playlist account"
                        }
                        val remote = readComplete(remoteId)
                        check(canPublishNow()) { "YouTube playlist upload is no longer enabled" }
                        // Only a legacy marker lacks the account-scoped creation record.
                        val expectedTitle = if (legacyRemoteId != null) {
                            playlist.name.takeIf { it == remote.playlist.title } ?: publicationTitle
                        } else null
                        check(canResumeYouTubePlaylist(remote, expectedTitle, channelId)) {
                            "Could not confirm the pending YouTube playlist"
                        }
                        remoteTitle = remote.playlist.title
                        val recovered = checkNotNull(recoverYouTubePlaylistOccurrences(
                            songIds, remote.songs.map { it.key to it.setVideoId }, pending.confirmedCount,
                        )) { "The pending playlist differs from the local order" }.toMutableMap()
                        if (legacyRemoteId != null) {
                            check(canPublishNow()) { "YouTube playlist upload is no longer enabled" }
                            check(secure.edit().remove(legacyMarker).putString(
                                marker, pending.copy(confirmedCount = recovered.size).encode(),
                            ).commit()) { "Could not record the resumed playlist publication" }
                        }
                        recovered
                    }
                    for (songId in songIds.drop(occurrences.size)) {
                        PlaylistEditThrottle.throttle(remoteId)
                        check(canPublishNow()) { "YouTube playlist upload is no longer enabled" }
                        occurrences[songId] = append(remoteId, songId).getOrThrow()
                        withContext(NonCancellable) {
                            check(secure.edit().putString(marker, pending.copy(confirmedCount = occurrences.size).encode()).commit()) {
                                "Could not record upload progress"
                            }
                        }
                    }
                    withContext(NonCancellable) {
                        check(canPublishNow()) { "YouTube playlist upload is no longer enabled" }
                        playlistSourceLock(owner, playlist.id).withLock {
                            Database.transaction {
                                check(ownsSession()) { "YouTube account changed before playlist publication" }
                                val latest = playlistTable.findById(playlist.id).first()
                                check(latest != null && !latest.isYoutubePlaylist &&
                                    latest.browseId.isNullOrBlank() &&
                                    songPlaylistMapTable.sortSongsByPosition(playlist.id).first().map { it.id } == songIds
                                ) { "Local playlist changed before the remote link could be saved" }
                                val localTitle = cleanPrefix(latest.name)
                                val keepLocalTitle = context.portablePlaylistName(localTitle) != remoteTitle &&
                                    !latest.hasModifiedTitle()
                                val linkedPlaylist = latest.copy(
                                    name = if (keepLocalTitle) {
                                        latest.name.dropLast(localTitle.length) + MODIFIED_PREFIX + localTitle
                                    } else latest.name,
                                    browseId = "VL${remoteId.removePrefix("VL")}",
                                    isYoutubePlaylist = true,
                                )
                                playlistTable.update(linkedPlaylist)
                                bindCreatedYouTubePlaylistMirror(linkedPlaylist, accountKey, occurrences)
                                val mappings = songPlaylistMapTable.mappingsByPosition(playlist.id)
                                val confirmed = mappings.mapNotNull { mapping ->
                                    occurrences[mapping.songId]?.let { mapping.copy(setVideoId = it) }
                                }
                                if (confirmed.isNotEmpty()) songPlaylistMapTable.updateReplace(confirmed)
                            }
                        }
                        secure.edit().remove(marker).apply()
                    }
                }
            }
        }.onSuccess { published ->
            if (published) success++
        }.onFailure { e ->
            if (e is CancellationException) throw e
            failed++
            Timber.tag("SyncYTMusicUtils").e(e, "pushYTMPlaylists failed for playlist: ${candidate.name}")
        }
    }
    coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.PushResult(success, failed)

    Timber.tag("SyncYTMusicUtils").d("pushYTMPlaylists completed: $success success, $failed failed")
    failed == 0
}

suspend fun pushYTMSavedEpisodes(
    force: Boolean = false,
    requestAllowed: () -> Boolean = { true },
): Boolean = withContext(NzikDispatchers.DATA) {
    val context = appContext()
    val owner = ProfileWorkOwner.capture(context) ?: return@withContext false
    val session = playlistYouTubeAccount()
    fun canPush() = requestAllowed() && ProfileWorkOwner.isBound(context, owner) && playlistYouTubeAccount() == session &&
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
        for (episode in episodes.filter { youtubeSyncVideoId.matches(it.id) }) {
            PlaylistEditThrottle.throttle("SE")
            if (!canPush()) return@withPlaylistPublisher false
            append("SE", episode.id).onSuccess {
                success++
            }.onFailure { e ->
                if (e is CancellationException) throw e
                failed++
                Timber.tag("SyncYTMusicUtils").e(e, "pushYTMSavedEpisodes failed for episode: ${episode.title}")
            }
        }
        true
    }
    coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.PushResult(success, failed)

    Timber.tag("SyncYTMusicUtils").d("pushYTMSavedEpisodes completed: $success success, $failed failed")
    completed && failed == 0
}
