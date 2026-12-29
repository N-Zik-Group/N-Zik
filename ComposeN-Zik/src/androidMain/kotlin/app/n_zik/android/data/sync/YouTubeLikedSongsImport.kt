package app.n_zik.android.data.sync

import android.content.Context
import android.widget.Toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.string
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.settings.autosyncLikesKey
import app.n_zik.android.data.settings.encryptedPreferences
import app.n_zik.android.data.settings.encryptedPreferencesUpdateTrigger
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.syncCooldownKey
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.integration.youtubelogin.readYouTubeSession
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.playlist.PlaylistPage
import app.n_zik.innertube.session.YouTubeSession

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

internal suspend fun importCapturedYouTubeLikedSongs(
    owner: LikedSongsImportOwner,
    force: Boolean,
    showDetails: Boolean,
): Boolean = withContext(NzikDispatchers.DATA) {
    val context = appContext()
    fun canImport() = owner.canImportLikes(context, force)

    if (!canImport()) return@withContext false
    likedSongsImportLock.withLock {
        if (!canImport()) return@withLock false
        val lastSync = lastLikedSongsImport?.takeIf { it.first == owner }?.second ?: 0L
        val cooldown = context.preferences.getInt(syncCooldownKey, 30) * 60_000L
        if (!force && System.currentTimeMillis() - lastSync <= cooldown) return@withLock false
        if (showDetails) Toaster.i(R.string.sync_running_status, Toast.LENGTH_LONG)

        val page = fetchLikedSongs(owner, context, showDetails) ?: return@withLock false
        if (!canImport() || !storeLikes(owner, context, page, ::canImport) || !owner.isCurrent(context)) {
            return@withLock false
        }
        coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.Count(R.plurals.sync_detail_songs_liked, page.songs.size)
        lastLikedSongsImport = owner to System.currentTimeMillis()
        setLastSyncTimeFor("likedSongs")
        if (showDetails) Toaster.done()
        true
    }
}

private suspend fun CoroutineScope.fetchLikedSongs(
    owner: LikedSongsImportOwner,
    context: Context,
    showDetails: Boolean,
): PlaylistPage? = try {
    YtMusic.withPlaylistPublisher(owner.session) { readComplete("LM") }
} catch (error: CancellationException) {
    throw error
} catch (error: Exception) {
    Timber.tag("SyncYTMusicUtils").w("Could not import YouTube liked songs (%s)", error.javaClass.simpleName)
    coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.Text(R.string.sync_fetch_liked_songs_failed)
    if (showDetails && owner.isCurrent(context)) Toaster.e(R.string.sync_failed)
    null
}

private fun LikedSongsImportOwner.canImportLikes(context: Context, force: Boolean): Boolean =
    isCurrent(context) && !Database.isClosed && isYouTubeSyncEnabled() &&
    canImportFromYTM() && NetworkQualityHelper.isNetworkConnected(context) &&
    (force || (context.preferences.getBoolean(autosyncLikesKey, false) && !isBackgroundGuardActive()))

private suspend fun storeLikes(
    owner: LikedSongsImportOwner,
    context: Context,
    page: PlaylistPage,
    canImport: () -> Boolean,
): Boolean {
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
        return false
    }
    return true
}

/** Runs a user-requested action for the account that owned the toolbar gesture. */
internal suspend fun applyLikedSongsToolbarAction(owner: LikedSongsImportOwner?, removeLocalLikes: Boolean) {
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
            removeImportedLikes(owner, context)
        } else importCapturedYouTubeLikedSongs(owner, force = true, showDetails = false)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: LikedSongsImportStale) {
        false
    } catch (error: Exception) {
        Timber.tag("SyncYTMusicUtils").w("Could not apply liked songs toolbar action (%s)", error.javaClass.simpleName)
        false
    }
    if (owner.isCurrent(context)) {
        if (succeeded) Toaster.done() else Toaster.e(R.string.sync_failed)
    }
}

private suspend fun removeImportedLikes(owner: LikedSongsImportOwner, context: Context): Boolean {
    return likedSongsImportLock.withLock {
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
}
