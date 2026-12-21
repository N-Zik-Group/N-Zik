package app.n_zik.android.playback.services.automotive.session.library

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

import app.n_zik.android.feature.home.screen.ondevice.LocalSongRefreshRequests
import app.n_zik.android.feature.home.screen.ondevice.localSongRefreshRequests
import app.n_zik.android.data.database.Database
import app.n_zik.android.playback.services.automotive.browse.playlist.isAutoSavedPlaylistParent
import app.n_zik.android.playback.services.automotive.browse.playlist.savedPlaylistDetailId
import app.n_zik.android.playback.services.automotive.browse.playlist.savedPlaylistMetadataChanges
import app.n_zik.android.core.coroutines.NzikDispatchers

internal class AutoSavedPlaylistObserver(
    private val scope: CoroutineScope,
    private val database: Database,
    private val activeProfile: () -> String,
    private val refreshRequests: LocalSongRefreshRequests = localSongRefreshRequests,
    private val metadataDispatcher: CoroutineDispatcher = NzikDispatchers.DATA,
) {
    private data class PlaylistBrowseScope(val profile: String, val detailIds: Set<Long>)

    private val playlistBrowseScope = MutableStateFlow<PlaylistBrowseScope?>(null)
    private var observationJob: Job? = null

    /** Starts observing after the caller has stopped any prior subscription. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun start(onChange: (String) -> Unit) {
        observationJob = scope.launch {
            playlistBrowseScope.map { it?.profile }.distinctUntilChanged().collectLatest { profile ->
                if (profile == null) return@collectLatest
                val metadataChanges = playlistBrowseScope.map { browse ->
                    browse?.takeIf { it.profile == profile }?.detailIds.orEmpty()
                }.distinctUntilChanged().flatMapLatest { ids ->
                    if (ids.isEmpty()) emptyFlow() else database.songPlaylistMapTable.observeSavedPlaylistSongMetadata(ids)
                }.savedPlaylistMetadataChanges().flowOn(metadataDispatcher)
                merge(
                    database.observeSavedPlaylistChanges().map { Unit },
                    refreshRequests.forProfile(profile).drop(1).map { Unit },
                    metadataChanges,
                ).collect {
                    onChange(profile)
                }
            }
        }
    }

    /** Records a saved-playlist browse only while its profile owns the session. */
    fun recordBrowse(profile: String, actualParentId: String) {
        if (!isAutoSavedPlaylistParent(actualParentId) || activeProfile() != profile) return
        val detailId = savedPlaylistDetailId(actualParentId)
        playlistBrowseScope.update { browse ->
            val detailIds = browse?.takeIf { it.profile == profile }?.detailIds.orEmpty()
            val updatedIds = if (detailId == null || detailId in detailIds) detailIds
                else (detailIds + detailId).toList().takeLast(32).toSet()
            PlaylistBrowseScope(profile, updatedIds)
        }
    }

    /** Cancels observation while keeping the recorded browse for a later restart. */
    fun stop() {
        observationJob?.cancel()
    }
}
