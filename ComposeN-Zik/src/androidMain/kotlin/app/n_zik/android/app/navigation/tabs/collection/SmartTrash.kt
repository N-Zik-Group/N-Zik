package app.n_zik.android.app.navigation.tabs.collection

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.feature.settings.components.common.reset.LocalSettingsPlayerRestart
import app.n_zik.android.feature.settings.components.common.reset.SettingsPlayerRestart
import app.n_zik.android.data.profiles.cleanup.CleanupResult
import app.n_zik.android.feature.settings.components.data.cleanup.captureLibraryStreamingCleanup
import app.n_zik.android.feature.settings.components.data.cleanup.cleanConfirmedStreamingFromLibrary
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.profiles.storage.ReadOnlyProfileCache
import app.n_zik.android.data.profiles.preferences.isLegacyStorageShared
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.data.downloads.cleanup.ActiveDownloadCleanup
import app.n_zik.android.feature.library.options.BuiltInPlaylist
import app.n_zik.android.integration.audiobar.waveform.WaveformExtractor
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.cache.ActiveStreamingCleanup
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.cache.StreamingCacheReaders
import app.n_zik.android.app.navigation.tabs.toolbar.ConfirmDialog
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.core.coroutines.NzikDispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

@UnstableApi
class SmartTrash private constructor(
    activeState: MutableState<Boolean>,
    private val binder: PlayerServiceModern.Binder?,
    private val isCurrentBinder: () -> Boolean,
    private val builtInPlaylist: () -> BuiltInPlaylist,
    private val getSongs: () -> List<Song>,
    private val isSelectionActive: () -> Boolean,
    private val restartPlayer: SettingsPlayerRestart?,
    private val scope: CoroutineScope,
    private val pending: MutableState<Target?>,
    runningState: MutableState<Boolean>,
): MenuIcon, Descriptive, ConfirmDialog {

    private sealed interface Target {
        val collection: BuiltInPlaylist

        data class Songs(
            val owner: ProfileStorageIdentity,
            override val collection: BuiltInPlaylist,
            val songs: List<Song>,
            val selectionActive: Boolean,
        ) : Target

        data class EntireStreamingCache(val target: ActiveStreamingCleanup.Target) : Target {
            override val collection = BuiltInPlaylist.Offline
        }
    }

    private var running by runningState

    companion object {
        private const val SONG_ID_BATCH_SIZE = 500

        @Composable
        operator fun invoke(
            builtInPlaylist: () -> BuiltInPlaylist,
            getSongs: () -> List<Song>,
            isSelectionActive: () -> Boolean,
        ): SmartTrash {
            val binder = LocalPlayerServiceBinder.current
            val latestBinder by rememberUpdatedState(binder)
            val latestPlaylist by rememberUpdatedState(builtInPlaylist)
            val latestSelection by rememberUpdatedState(isSelectionActive)
            return SmartTrash(
                remember { mutableStateOf(false) },
                binder,
                { latestBinder === binder },
                { latestPlaylist() },
                getSongs,
                { latestSelection() },
                LocalSettingsPlayerRestart.current,
                rememberCoroutineScope(),
                remember { mutableStateOf(null) },
                remember { mutableStateOf(false) },
            )
        }
    }

    override val iconId: Int = R.drawable.trash
    override val messageId: Int = R.string.library_cleanup_title
    override val menuIconTitle: String
        @Composable
        get() = stringResource( R.string.library_cleanup_title )

    private val collectionAtOpen get() = pending.value?.collection ?: BuiltInPlaylist.All

    override val confirmationTitle: String
        @Composable get() = stringResource(when (collectionAtOpen) {
            BuiltInPlaylist.Favorites, BuiltInPlaylist.Disliked -> R.string.library_favorites_remove_dialog_title
            BuiltInPlaylist.Offline -> if (pending.value is Target.EntireStreamingCache) {
                R.string.storage_cleanup_clear_streaming_cache
            } else R.string.cache_clear_song_dialog_title
            BuiltInPlaylist.Downloaded -> R.string.downloads_delete_dialog_title
            BuiltInPlaylist.Top, BuiltInPlaylist.History -> R.string.library_listening_history_reset_dialog_title
            else -> R.string.song_delete_dialog_title
        })
    override val confirmationAction: String
        @Composable get() = stringResource(when (collectionAtOpen) {
            BuiltInPlaylist.Favorites, BuiltInPlaylist.Disliked -> R.string.common_action_remove
            BuiltInPlaylist.Offline -> R.string.common_action_clear
            BuiltInPlaylist.Top, BuiltInPlaylist.History -> R.string.common_action_reset
            else -> R.string.common_action_delete
        })

    override val dialogTitle: String
        @Composable
        get() {
            val songs = pending.value as? Target.Songs
            val count = songs?.songs?.size ?: 0
            val hasSelection = songs?.selectionActive == true
            return when( collectionAtOpen ) {
                BuiltInPlaylist.All -> {
                    if( hasSelection )
                        stringResource( R.string.library_cleanup_selected_songs_confirmation, count )
                    else
                        stringResource( R.string.library_cleanup_all_songs_confirmation, count )
                }
                BuiltInPlaylist.Favorites -> {
                    if( hasSelection )
                        stringResource( R.string.library_cleanup_selected_favorites_confirmation, count )
                    else
                        stringResource( R.string.library_cleanup_all_favorites_confirmation, count )
                }
                BuiltInPlaylist.Offline -> {
                    if (pending.value is Target.EntireStreamingCache) {
                        val description = stringResource(R.string.storage_cleanup_streaming_action_description)
                        if (restartPlayer == null) description else {
                            val notice = stringResource(R.string.storage_cleanup_streaming_restart_notice)
                            "$description\n\n$notice"
                        }
                    } else stringResource(R.string.library_cleanup_selected_cache_confirmation, count)
                }
                BuiltInPlaylist.Downloaded -> {
                    if( hasSelection )
                        stringResource( R.string.library_cleanup_selected_downloads_confirmation, count )
                    else
                        stringResource( R.string.library_cleanup_all_downloads_confirmation, count )
                }
                BuiltInPlaylist.Top, BuiltInPlaylist.History -> {
                    if( hasSelection )
                        stringResource( R.string.library_cleanup_selected_listening_history_confirmation, count )
                    else
                        stringResource( R.string.library_cleanup_all_listening_history_confirmation, count )
                }
                BuiltInPlaylist.OnDevice -> ""
                BuiltInPlaylist.Disliked -> {
                    if( hasSelection )
                        stringResource( R.string.library_cleanup_selected_songs_confirmation, count )
                    else
                        stringResource( R.string.library_cleanup_all_songs_confirmation, count )
                }
            }
        }

    override var isActive: Boolean by activeState
    override val isEnabled: Boolean get() = !running

    override fun onShortClick() {
        if (isActive || running) return
        val collection = builtInPlaylist()
        val selectionActive = isSelectionActive()
        if (isGlobalStreamingCleanup(collection, selectionActive)) {
            captureEntireStreamingCache()
            return
        }
        val songs = getSongs().distinctBy(Song::id)
        if (!canUseSmartTrash(collection, selectionActive, songs.isNotEmpty(), hasStreamingData = false)) return
        val owner = try {
            checkNotNull(ProfileWorkOwner.capture(appContext())) { "The library profile is unavailable" }
        } catch (error: Exception) {
            Timber.tag("SmartTrash").w(error, "Unable to capture the library profile")
            Toaster.e(R.string.storage_cleanup_failed)
            return
        }
        pending.value = Target.Songs(owner, collection, songs, selectionActive)
        super.onShortClick()
    }

    private fun captureEntireStreamingCache() {
        running = true
        scope.launch {
            try {
                val context = appContext()
                val target = withContext(NzikDispatchers.DATA) {
                    val owner = ProfileWorkOwner.capture(context) ?: return@withContext null
                    captureLibraryStreamingCleanup(context, owner, binder?.streamingCleanupCache)
                }
                if (!isCurrentBinder() || !isGlobalStreamingCleanup(builtInPlaylist(), isSelectionActive())) {
                    return@launch
                }
                when {
                    target == null -> Toaster.e(R.string.storage_cleanup_unverified)
                    target.spans.isEmpty() -> Toaster.e(R.string.storage_cleanup_no_files)
                    else -> {
                        pending.value = Target.EntireStreamingCache(target)
                        isActive = true
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("SmartTrash").w(error, "Could not verify the live streaming cache")
                Toaster.e(R.string.storage_cleanup_unverified)
            } finally {
                running = false
            }
        }
    }

    override fun onConfirm() {
        val target = pending.value ?: return
        if (!isActive || running) return
        onDismiss()
        running = true
        val context = appContext()
        NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
            try {
                when (target) {
                    is Target.Songs -> {
                        withContext(NzikDispatchers.DATA) { executeCleanup(context, target) }
                        Toaster.done()
                    }
                    is Target.EntireStreamingCache -> when (
                        cleanConfirmedStreamingFromLibrary(context, target.target, binder, restartPlayer)
                    ) {
                        CleanupResult.COMPLETED -> Toaster.done()
                        CleanupResult.TARGET_CHANGED -> Toaster.e(R.string.storage_cleanup_target_changed)
                        CleanupResult.SKIPPED -> Toaster.e(R.string.storage_cleanup_unverified)
                        CleanupResult.FAILED, CleanupResult.SCHEDULED -> Toaster.e(R.string.storage_cleanup_failed)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("SmartTrash").w(error, "Library cleanup did not finish")
                Toaster.e(R.string.storage_cleanup_failed)
            } finally {
                running = false
            }
        }
    }

    private suspend fun executeCleanup(context: Context, target: Target.Songs) {
        check(ProfileWorkOwner.isBound(context, target.owner)) { "The library profile changed" }
        val songs = if (target.collection == BuiltInPlaylist.All) {
            val currentId = withContext(NzikDispatchers.UI) { binder?.player?.currentMediaItem?.mediaId }
            target.songs.filterNot { it.id == currentId }
        } else target.songs
        if (target.collection == BuiltInPlaylist.Downloaded || target.collection == BuiltInPlaylist.All) {
            val downloadOwner = checkNotNull(ProfileDownloadCommands.capture(context)?.takeIf {
                it.consumer == target.owner
            }) { "The download profile changed" }
            if (downloadOwner.owner == target.owner || target.collection == BuiltInPlaylist.Downloaded) {
                deleteDownloadsOffMain(songs, context, downloadOwner) {
                    binder?.player?.currentMediaItem?.mediaId
                }
            }
            if (target.collection == BuiltInPlaylist.Downloaded) return
        }
        Database.awaitWriteBatch(retries = 1) {
            check(ProfileWorkOwner.isBound(context, target.owner)) { "The library profile changed" }
            val cache = binder?.cache
            when (target.collection) {
                BuiltInPlaylist.All -> {
                    val clearWaveforms = !isLegacyStorageShared(context, target.owner.id, ProfileDataItem.WAVEFORMS)
                    songs.forEach { song ->
                        if (cache != null && cache !is ReadOnlyProfileCache) {
                            StreamingCacheReaders.ifIdle(cache, setOf(song.id)) { cache.removeResource(song.id) }
                        }
                        if (clearWaveforms) WaveformExtractor.deleteWaveformOrThrow(context, song.id, target.owner.id)
                    }
                    deleteSmartTrashSongRows(songs)
                }
                BuiltInPlaylist.Offline -> removeCachedSongs(cache, target.songs)
                BuiltInPlaylist.Favorites, BuiltInPlaylist.Disliked -> transaction {
                    target.songs.chunked(SONG_ID_BATCH_SIZE).forEach { songTable.unlikeByIds(it.map(Song::id)) }
                }
                BuiltInPlaylist.Top, BuiltInPlaylist.History -> transaction {
                    target.songs.chunked(SONG_ID_BATCH_SIZE).forEach { eventTable.deleteBySongIds(it.map(Song::id)) }
                }
                BuiltInPlaylist.Downloaded -> Unit
                BuiltInPlaylist.OnDevice -> error("Device songs cannot be cleaned from the library toolbar")
            }
        }
    }
}

internal fun isGlobalStreamingCleanup(collection: BuiltInPlaylist, selectionActive: Boolean): Boolean =
    collection == BuiltInPlaylist.Offline && !selectionActive

internal fun canUseSmartTrash(
    collection: BuiltInPlaylist,
    selectionActive: Boolean,
    hasRows: Boolean,
    hasStreamingData: Boolean,
): Boolean = when {
    collection == BuiltInPlaylist.OnDevice -> false
    isGlobalStreamingCleanup(collection, selectionActive) -> hasStreamingData
    else -> hasRows
}

@UnstableApi
internal fun removeCachedSongs(cache: Cache?, songs: List<Song>) {
    val streamingCache = checkNotNull(cache) { "The streaming cache is unavailable" }
    check(streamingCache !is ReadOnlyProfileCache) { "The streaming cache is read-only" }
    val keys = songs.mapTo(mutableSetOf(), Song::id)
    checkNotNull(StreamingCacheReaders.ifIdle(streamingCache, keys) {
        keys.forEach(streamingCache::removeResource)
    }) { "The streaming cache selection is in use" }
}

internal suspend fun Database.deleteSmartTrashSongRows(songs: List<Song>) {
    transaction {
        val batches = songs.mapTo(linkedSetOf(), Song::id).chunked(500)
        for (ids in batches) {
            songPlaylistMapTable.deleteBySongIds(ids)
            songArtistMapTable.deleteBySongIds(ids)
            songAlbumMapTable.deleteBySongIds(ids)
            formatTable.deleteBySongIds(ids)
        }
        for (ids in batches) songTable.deleteByIds(ids)
    }
}

/** Waits for Media3 to remove audio owned by the selected download profile. */
@UnstableApi
internal suspend fun deleteDownloadsOffMain(
    songs: List<Song>,
    context: Context,
    owner: ProfileDownloadCommands,
    currentMediaId: () -> String? = { null },
) {
    val ids = songs.mapTo(mutableSetOf(), Song::id)
    if (ids.isEmpty()) return
    val outcome = ActiveDownloadCleanup.executeSelected(context, owner, ids, currentMediaId)
    check(outcome == ActiveDownloadCleanup.Outcome.COMPLETED) { "Download removal did not finish" }
}
