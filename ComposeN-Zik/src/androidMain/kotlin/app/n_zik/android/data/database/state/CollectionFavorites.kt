package app.n_zik.android.data.database.state

import android.content.Context
import androidx.media3.common.MediaItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.accounts.isYouTubeSyncEnabled
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.sync.canPushToYTM
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.encryptedPreferencesUpdateTrigger
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.feature.library.playlists.actions.playlistYouTubeAccount
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.syncPushSongLikeKey
import app.n_zik.innertube.session.YouTubeSession
import app.n_zik.innertube.YtMusic
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.history.recordFavoriteAddition

internal data class CollectionFavoritesChange(val like: Boolean, val songIds: List<String>)

internal data class CollectionFavoritesSelection(
    val owner: ProfileStorageIdentity,
    val change: CollectionFavoritesChange,
    val session: YouTubeSession,
    val accountGeneration: Int,
) {
    fun matchesAccount(currentSession: YouTubeSession, currentGeneration: Int): Boolean =
        session == currentSession && accountGeneration == currentGeneration
}

/** Matches the identifier used by the library's MediaItem insertion. */
internal fun collectionFavoriteSongId(mediaId: String): String = mediaId.substringAfterLast('/')

/** Freezes the IDs affected by the single action offered for this collection. */
internal fun collectionFavoritesChange(
    songIds: Set<String>,
    isLiked: (String) -> Boolean,
): CollectionFavoritesChange? {
    if (songIds.isEmpty()) return null
    val missingLikes = songIds.filterNot(isLiked)
    return if (missingLikes.isEmpty()) CollectionFavoritesChange(false, songIds.toList())
    else CollectionFavoritesChange(true, missingLikes)
}

/** Applies confirmed favorite changes locally and queues supported YouTube pushes after commit. */
internal object CollectionFavorites {
    private const val ROOM_QUERY_BATCH_SIZE = 500
    private const val YOUTUBE_REQUEST_INTERVAL_MS = 1_000L
    private val youtubeVideoId = Regex("[A-Za-z0-9_-]{11}")
    private val youtubePushes by lazy {
        Channel<suspend () -> Unit>(Channel.UNLIMITED).also { queue ->
            NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
                for (push in queue) {
                    runCatching { push() }.onFailure { error ->
                        if (error is CancellationException) throw error
                        Timber.tag("CollectionFavorites").w(error, "Unable to sync collection favorites")
                        Toaster.e(R.string.library_collection_favorites_sync_failed)
                    }
                }
            }
        }
    }

    /** Reads one snapshot for the count shown at confirmation. */
    suspend fun resolve(context: Context, songIds: Set<String>): CollectionFavoritesSelection? {
        val owner = ProfileWorkOwner.capture(context) ?: return null
        if (!ProfileWorkOwner.isBound(context, owner)) return null
        val session = playlistYouTubeAccount()
        val accountGeneration = encryptedPreferencesUpdateTrigger
        val likedIds = mutableSetOf<String>()
        Database.transaction {
            songIds.chunked(ROOM_QUERY_BATCH_SIZE).forEach { ids ->
                likedIds.addAll(songTable.findLikedIdsDirect(ids))
            }
        }
        return collectionFavoritesChange(songIds) { it in likedIds }
            ?.let { CollectionFavoritesSelection(owner, it, session, accountGeneration) }
    }

    /** Skips confirmed items whose state already matches the requested result. */
    suspend fun apply(
        context: Context,
        itemsBySongId: Map<String, MediaItem>,
        selection: CollectionFavoritesSelection,
    ): Int = Database.awaitWriteBatch {
        val (owner, change) = selection
        if (!ProfileWorkOwner.isBound(context, owner)) return@awaitWriteBatch 0
        val changed = mutableListOf<MediaItem>()
        transaction {
            change.songIds.chunked(ROOM_QUERY_BATCH_SIZE).forEach { ids ->
                val existingSongs = songTable.findByIdsDirect(ids).associateBy { it.id }
                ids.forEach { id ->
                    val item = itemsBySongId.getValue(id)
                    val existingSong = existingSongs[id]
                    val currentlyLiked = (existingSong?.likedAt ?: 0L) > 0L
                    if (currentlyLiked != change.like) {
                        if (existingSong == null) insertIgnore(item, autoFix = false)
                        val newState = true.takeIf { change.like }
                        if (songTable.likeState(id, newState) > 0) {
                            if (change.like) recordFavoriteAddition(context, id)
                            changed.add(item)
                        }
                    }
                }
            }
        }

        if (!ProfileWorkOwner.isBound(context, owner)) return@awaitWriteBatch 0
        if (change.like) {
            changed.forEach { MyDownloadHelper.downloadNewlyLiked(context, it) }
        }
        val remoteIds = changed.map { collectionFavoriteSongId(it.mediaId) }.filter(youtubeVideoId::matches)
        if (remoteIds.isNotEmpty() && canPushLikes(context, selection)) {
            youtubePushes.trySend { pushLikes(context, selection, remoteIds) }.getOrThrow()
        }
        changed.size
    }

    private fun canPushLikes(context: Context, selection: CollectionFavoritesSelection): Boolean =
        !Database.isClosed && ProfileWorkOwner.isBound(context, selection.owner) &&
            selection.matchesAccount(playlistYouTubeAccount(), encryptedPreferencesUpdateTrigger) &&
            isNetworkConnected(context) && isYouTubeSyncEnabled() && canPushToYTM() &&
            context.preferences.getBoolean(syncPushSongLikeKey, false)

    private suspend fun pushLikes(
        context: Context,
        selection: CollectionFavoritesSelection,
        songIds: List<String>,
    ) {
        if (!canPushLikes(context, selection)) return
        val like = selection.change.like
        var failed = false
        YtMusic.withFavoriteSession(selection.session) {
            for (id in songIds) {
                if (!canPushLikes(context, selection)) break
                val current = Database.songTable.findByIdDirect(id) ?: continue
                if (((current.likedAt ?: 0L) > 0L) != like) continue
                if (!canPushLikes(context, selection)) break

                changeSong(id, like).onFailure { error ->
                    if (error is CancellationException) throw error
                    Timber.tag("CollectionFavorites").w(error, "Unable to sync collection favorite")
                    failed = true
                }
                delay(YOUTUBE_REQUEST_INTERVAL_MS)
            }
        }
        if (failed && canPushLikes(context, selection)) {
            Toaster.e(R.string.library_collection_favorites_sync_failed)
        }
    }
}
