package app.n_zik.android.feature.library.playlists.actions

import androidx.media3.common.MediaItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.accounts.isYouTubeSyncEnabled
import app.n_zik.android.data.backup.restore.PlaylistRestoreState
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.PlaylistAddResult
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.feature.rewind.data.RewindPlaylists.portablePlaylistName
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.integration.youtubelogin.readYouTubeSession
import app.n_zik.android.models.Playlist
import app.n_zik.android.data.sync.PlaylistEditThrottle
import app.n_zik.android.data.sync.SyncDetailCapture
import app.n_zik.android.data.sync.SyncStatusDetail
import app.n_zik.android.data.sync.canPushToYTM
import app.n_zik.android.data.sync.canPushYouTubePlaylistSongs
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.encryptedPreferences
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.syncPushPlaylistKey
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.session.YouTubeSession
import app.n_zik.innertube.YtMusic

internal fun playlistYouTubeAccount() = Innertube.youtubeSessionSnapshot().copy(visitorData = null)

suspend fun addToYtPlaylist(localPlaylistId: Long, position: Int, ytplaylistId: String, mediaItems: List<MediaItem>) {
    val confirmed = Database.playlistTable.findById(localPlaylistId).first()
        ?.takeIf { it.browseId?.let(::cleanPrefix) == cleanPrefix(ytplaylistId) }
    val result = if (confirmed != null) addPlaylistItemsFromMenu(confirmed, mediaItems)
        else PlaylistAddResult.Unavailable
    when (result) {
        PlaylistAddResult.Added -> Toaster.done()
        PlaylistAddResult.AlreadyPresent -> Toaster.i(R.string.playlist_contains_song)
        PlaylistAddResult.Empty -> Toaster.w(R.string.player_no_song_found)
        PlaylistAddResult.Unavailable -> Toaster.w(R.string.playlist_add_destination_unavailable)
        null -> Unit
    }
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
                    val markerPrefix = "$UNLINKED_YOUTUBE_PLAYLIST_PREFIX$scope:"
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
            Timber.tag("SyncYTMusicUtils").e(e, "pushYTMPlaylists failed for playlist")
        }
    }
    coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.PushResult(success, failed)

    Timber.tag("SyncYTMusicUtils").d("pushYTMPlaylists completed: $success success, $failed failed")
    failed == 0
}
