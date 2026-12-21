package app.n_zik.android.data.sync

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.appRunningInBackground
import app.n_zik.android.feature.library.playlists.menu.actions.withSourcePlaylistOwner
import app.n_zik.android.feature.settings.components.accounts.isYouTubeSyncEnabled
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.data.metadata.PINNED_PREFIX
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.feature.rewind.data.RewindPlaylists.portablePlaylistName
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.settings.autosyncAlbumsKey
import app.n_zik.android.data.settings.autosyncArtistsKey
import app.n_zik.android.data.settings.autosyncKey
import app.n_zik.android.data.settings.autosyncPlaylistsKey
import app.n_zik.android.data.settings.encryptedPreferences
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.syncBackgroundGuardKey
import app.n_zik.android.data.settings.syncCooldownKey
import app.n_zik.android.data.settings.syncDirectionKey
import app.n_zik.android.data.metadata.PropUtils
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.youtube.provenance.YouTubeArtistProvenance
import app.n_zik.android.data.youtube.provenance.completeYouTubeArtistLibrary
import app.n_zik.android.data.settings.options.SyncDirection
import app.n_zik.android.models.Album
import app.n_zik.android.models.Playlist
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.feature.library.playlists.actions.PlaylistMirrorSyncResult
import app.n_zik.android.feature.library.playlists.actions.pendingYouTubePlaylistRemoteId
import app.n_zik.android.feature.library.playlists.actions.playlistYouTubeAccount
import app.n_zik.android.feature.library.playlists.actions.refreshYouTubePlaylistMirror
import app.n_zik.android.feature.library.playlists.actions.syncYouTubePlaylistMirror
import app.n_zik.android.feature.library.playlists.actions.verifiedPlaylistMirrorAccountKey
import app.n_zik.android.core.media.string
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.session.YouTubeSession
import app.n_zik.innertube.requests.library.LibraryContinuationPage
import app.n_zik.innertube.requests.library.LibraryPage
import app.n_zik.android.core.media.completed

private val youtubeSyncVideoId = Regex("[A-Za-z0-9_-]{11}")

internal fun isYouTubeSyncVideoId(videoId: String): Boolean = youtubeSyncVideoId.matches(videoId)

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

/** Spaces out remote edits to the same playlist. */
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

        val page = Innertube.library("FEmusic_liked_albums", requireLibraryRenderer = true).completed().getOrThrowRetriable()
        if (page == null) {
            coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.Text(R.string.sync_fetch_liked_albums_failed)
            if (showDetails) Toaster.e(R.string.sync_failed)
            return@withContext false
        }

        val ytmAlbums = page.items.filterIsInstance<Innertube.AlbumItem>()
        val remoteKeys = ytmAlbums.map { it.key }.toSet()

        Timber.tag("SyncYTMusicUtils").d("YTM albums: ${ytmAlbums.size}")

        ytmAlbums.forEach { remoteAlbum ->
            var localAlbum = Database.albumTable.findById( remoteAlbum.key ).first()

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

suspend fun importYTMLikedSongs(force: Boolean = false, showDetails: Boolean = true): Boolean {
    val owner = LikedSongsImportOwner.capture(appContext()) ?: return false
    return importYTMLikedSongs(owner, force, showDetails)
}

internal suspend fun importYTMLikedSongs(
    owner: LikedSongsImportOwner,
    force: Boolean = false,
    showDetails: Boolean = true,
): Boolean = importCapturedYouTubeLikedSongs(owner, force, showDetails)

internal suspend fun runLikedSongsToolbarAction(owner: LikedSongsImportOwner?, removeLocalLikes: Boolean = false) =
    applyLikedSongsToolbarAction(owner, removeLocalLikes)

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
            Timber.tag("SyncYTMusicUtils").w("Could not sync playlist contents (%s)", error.javaClass.simpleName)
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

suspend fun importYTMLibrarySongs(force: Boolean = false, showDetails: Boolean = true): Boolean =
    importYTMLibrarySongsWork(force, showDetails)

suspend fun importYTMUploadedSongs(force: Boolean = false, showDetails: Boolean = true): Boolean =
    importYTMUploadedSongsWork(force, showDetails)

suspend fun importYTMUploadedAlbums(force: Boolean = false, showDetails: Boolean = true): Boolean =
    importYTMUploadedAlbumsWork(force, showDetails)

suspend fun importYTMEpisodesForLater(force: Boolean = false, showDetails: Boolean = true): Boolean =
    importYTMEpisodesForLaterWork(force, showDetails)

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

/** Propagates retriable failures to the sync queue and returns null for other errors. */
internal fun <T> Result<T>.getOrThrowRetriable(): T? {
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

suspend fun savePodcast(podcastId: String): Boolean = saveYouTubePodcast(podcastId)

suspend fun unsavePodcast(podcastId: String): Boolean = unsaveYouTubePodcast(podcastId)

suspend fun addEpisodeToSavedEpisodes(videoId: String): Boolean = addYouTubeSavedEpisode(videoId)

suspend fun removeEpisodeFromSavedEpisodes(videoId: String, setVideoId: String? = null): Boolean =
    removeYouTubeSavedEpisode(videoId, setVideoId)

internal suspend fun pushYTMLikedSongs(
    force: Boolean,
    owner: ProfileStorageIdentity,
    session: YouTubeSession,
    isAccountCurrent: () -> Boolean,
): Boolean =
    pushYTMLikedSongsWork(force, owner, session, isAccountCurrent)

suspend fun pushYTMAlbumBookmarks(
    force: Boolean = false,
    requestAllowed: () -> Boolean = { true },
): Boolean = pushYTMAlbumBookmarksWork(force, requestAllowed)

suspend fun pushYTMArtistFollows(
    force: Boolean = false,
    requestAllowed: () -> Boolean = { true },
): Boolean = pushYTMArtistFollowsWork(force, requestAllowed)

suspend fun pushYTMSavedEpisodes(
    force: Boolean = false,
    requestAllowed: () -> Boolean = { true },
): Boolean =
    pushYTMSavedEpisodesWork(force, requestAllowed)
