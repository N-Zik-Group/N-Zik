package app.n_zik.android.playback.utils

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.n_zik.android.R
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.settings.excludeDislikedAlbumsKey
import app.n_zik.android.data.settings.excludeDislikedArtistsKey
import app.n_zik.android.data.settings.excludeDislikedSongsKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.maxSongsInQueueKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.settings.options.DislikeMode
import app.n_zik.android.feature.library.options.MaxSongs
import app.n_zik.android.feature.listentogether.session.guest.ListenTogetherGuestGuardPlayer
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.metadata.beginImmediateQueueSelection
import app.n_zik.android.design.helpers.toast.ToastRelay
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.playback.controls.launchForcePlayAtIndex
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.playback.controls.mediaItems

@OptIn(UnstableApi::class)
object Shuffler {

    internal var backgroundDispatcher: CoroutineDispatcher = NzikDispatchers.DATA
    internal val scope = NzikDispatchers.fireAndForget(NzikDispatchers.DATA)

    internal fun canStart(): Boolean {
        if (!listenTogetherGuestLock.value) return true
        ListenTogetherGuestGuardPlayer.reportUiBlockedOp(appContext())
        return false
    }

    /** Completion runs immediately for rejected requests and on UI after asynchronous work. */
    fun play(
        binder: PlayerServiceModern.Binder,
        mediaItems: List<MediaItem>,
        onQueueApplied: () -> Unit = {},
        onComplete: () -> Unit = {},
    ) = playOwned(binder, mediaItems, null, { true }, onQueueApplied, onComplete)

    internal fun playOwned(
        binder: PlayerServiceModern.Binder,
        mediaItems: List<MediaItem>,
        pendingSelection: (() -> Boolean)?,
        sameOwner: () -> Boolean,
        onQueueApplied: () -> Unit = {},
        onComplete: () -> Unit = {},
    ) {
        if (!canStart()) {
            onComplete()
            return
        }
        if (mediaItems.isEmpty()) {
            ToastRelay.i(R.string.player_shuffle_empty_message)
            onComplete()
            return
        }

        val player = binder.player
        val ownsSelection = pendingSelection ?: beginImmediateQueueSelection(player, awaitingTracks = true)
        fun current() = ownsSelection() && binder.player === player && sameOwner()
        scope.launch(backgroundDispatcher) {
            try {
                var filteredMediaItems = mediaItems

                val preferences = appContext().preferences
                val excludeDislikedSongs = preferences.getString(excludeDislikedSongsKey, DislikeMode.Enabled.name)?.let { runCatching { DislikeMode.valueOf(it) }.getOrNull() } ?: DislikeMode.Enabled
                if (excludeDislikedSongs.isEnabled) {
                    val dislikedSongIds = Database.songTable.getAllDislikedIds()
                    if (dislikedSongIds.isNotEmpty()) {
                        filteredMediaItems = filteredMediaItems.filter {
                            !dislikedSongIds.contains(it.mediaId)
                        }
                    }
                }

                val excludeDislikedArtists = preferences.getString(excludeDislikedArtistsKey, DislikeMode.Enabled.name)?.let { runCatching { DislikeMode.valueOf(it) }.getOrNull() } ?: DislikeMode.Enabled
                if (excludeDislikedArtists.isEnabled) {
                    val dislikedArtistSongIds = Database.songTable.getSongsByDislikedArtists()
                    if (dislikedArtistSongIds.isNotEmpty()) {
                        filteredMediaItems = filteredMediaItems.filter {
                            !dislikedArtistSongIds.contains(it.mediaId)
                        }
                    }
                }

                val excludeDislikedAlbums = preferences.getString(excludeDislikedAlbumsKey, DislikeMode.Enabled.name)?.let { runCatching { DislikeMode.valueOf(it) }.getOrNull() } ?: DislikeMode.Enabled
                if (excludeDislikedAlbums.isEnabled) {
                    val dislikedAlbumSongIds = Database.songTable.getSongsByDislikedAlbums()
                    if (dislikedAlbumSongIds.isNotEmpty()) {
                        filteredMediaItems = filteredMediaItems.filter {
                            !dislikedAlbumSongIds.contains(it.mediaId)
                        }
                    }
                }

                if (filteredMediaItems.isEmpty()) {
                    withContext(NzikDispatchers.UI) {
                        if (current()) ToastRelay.i(R.string.player_shuffle_empty_message)
                        onComplete()
                    }
                    return@launch
                }

                val max = preferences
                    .getEnum(maxSongsInQueueKey, MaxSongs.Unlimited)
                    .toInt()
                val toPlay = spreadSmartShuffleRecommendations(filteredMediaItems.shuffled().take(max))
                withContext(NzikDispatchers.UI) {
                    try {
                        // The stored-duration selection takes over this claim when it launches.
                        if (!current()) return@withContext
                        val ready = CompletableDeferred<Unit>()
                        val selection = player.launchForcePlayAtIndex(
                            toPlay,
                            0,
                            canApplyQueue = {
                                if (binder.player === player && sameOwner() && canStart()) {
                                    binder.stopRadio()
                                    true
                                } else false
                            },
                            onQueueApplied = {
                                ToastRelay.s(R.string.player_shuffled_song_count_format, player.mediaItemCount)
                                onQueueApplied()
                                ready.complete(Unit)
                            },
                        )
                        selection?.invokeOnCompletion { error ->
                            if (error == null || error is CancellationException) ready.complete(Unit)
                            else ready.completeExceptionally(error)
                        } ?: ready.complete(Unit)
                        ready.await()
                    } catch (e: Exception) {
                        ToastRelay.e(R.string.player_no_song_found)
                    } finally {
                        onComplete()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                withContext(NzikDispatchers.UI) {
                    if (current()) ToastRelay.e(R.string.player_no_song_found)
                    onComplete()
                }
            }
        }
    }

    @JvmName("playSongs")
    fun play(
        binder: PlayerServiceModern.Binder,
        songs: List<Song>,
        onQueueApplied: () -> Unit = {},
        onComplete: () -> Unit = {},
    ) {
        play(binder, songs.map(Song::asMediaItem), onQueueApplied, onComplete)
    }

    fun queue(player: Player): Boolean {
        return try {
            val current = player.currentMediaItemIndex
            val total = player.mediaItemCount
            if (total <= 1) return false

            val items = player.mediaItems.toMutableList().apply {
                removeAt(current)
            }
            val count = items.size
            if (current > 0) player.removeMediaItems(0, current)
            if (total - current > 1) player.removeMediaItems(1, total - current)
            player.addMediaItems(spreadSmartShuffleRecommendations(items.shuffled()))
            Toaster.s(R.string.player_queue_shuffled_count_format, formatArgs = *arrayOf(count))
            true
        } catch (e: Exception) {
            Toaster.e(R.string.player_no_song_found)
            false
        }
    }

    fun <T> shuffle(list: List<T>): List<T> = list.shuffled()

    internal suspend fun positions(playlistId: Long, owner: ProfileStorageIdentity): Int =
        Database.awaitWriteBatch {
            var count = 0
            transaction {
                check(ProfileWorkOwner.isBound(appContext(), owner)) { "The playlist profile changed" }
                val mappings = songPlaylistMapTable.mappingsByPosition(playlistId)
                if (mappings.size < 2) return@transaction
                mappings.shuffled().forEachIndexed { position, mapping ->
                    songPlaylistMapTable.updatePosition(playlistId, mapping.songId, position)
                }
                count = mappings.size
            }
            count
        }
}
