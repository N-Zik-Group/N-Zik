package app.n_zik.android.feature.library.playlists.screen.tracks

import android.content.Context
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.snapshotFlow
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.app.navigation.tabs.playback.shuffleMenuQueueApplied
import app.n_zik.android.app.navigation.tabs.playback.toggleCollectionRadio
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.design.collection.CollectionSmartShuffle
import app.n_zik.android.design.menu.actions.isCurrentMenu
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.library.options.MaxSongs
import app.n_zik.android.feature.library.playlists.screen.loading.PlaylistTrackLoad
import app.n_zik.android.models.Song
import app.n_zik.android.playback.controls.queueMediaItemsOffMain
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.utils.Shuffler
import app.n_zik.innertube.Innertube

@UnstableApi
internal class OnlinePlaylistPlayback(
    private val context: Context,
    private val ownsBrowse: () -> Boolean,
    private val binder: PlayerServiceModern.Binder?,
    private val currentBinder: () -> PlayerServiceModern.Binder?,
    private val menuState: MenuState,
    private val rowActionScope: CoroutineScope,
    private val itemSelector: ItemSelector<Song>,
    private val smartShuffle: CollectionSmartShuffle,
    private val playlistTrack: (Innertube.SongItem) -> MediaItem,
    private val playableSelection: () -> List<Innertube.SongItem>,
    private val dislikedSongs: List<String>,
    private val job: MutableState<Job?>,
    private val trackLoad: PlaylistTrackLoad,
    private val currentParentalControl: () -> Boolean,
    private val currentDislikes: () -> Set<String>,
    private val canFinishPlayback: () -> Boolean,
) {
    fun queueRow(song: Innertube.SongItem, playNext: Boolean) {
        if (!ownsBrowse() || song.key in dislikedSongs) return
        rowActionScope.launch {
            queueMediaItemsOffMain(listOf(playlistTrack(song)), context, playNext) {
                currentBinder()?.player?.takeIf { ownsBrowse() && song.key !in dislikedSongs }
            }
        }
    }

    fun shuffleSelection() {
        if (!ownsBrowse()) return
        val songs = playableSelection()
        if (songs.isEmpty()) {
            if (!itemSelector.isActive) Toaster.e(R.string.playlist_error_action_on_all_disliked_songs)
            return
        }
        binder?.let {
            val tracks = songs.map(playlistTrack)
            Shuffler.play(
                it,
                if (itemSelector.isActive) tracks else smartShuffle.mix(tracks),
                onQueueApplied = menuState.shuffleMenuQueueApplied(it::triggerShuffleOkFlash),
            )
        }
    }

    fun queueSelection(playNext: Boolean) {
        if (!ownsBrowse()) return
        val nextPlayer = if (playNext) binder?.player ?: return else null
        val items = playableSelection().map(playlistTrack)
        if (playNext && items.isEmpty()) return
        val completeSelection = itemSelector.captureSelectionCompletion()
        val menuKey = menuState.transitionKey
        NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
            if (!ownsBrowse()) return@launch
            val applied = queueMediaItemsOffMain(items, context, playNext) { nextPlayer ?: binder?.player }
            if (applied) {
                completeSelection()
                if (menuState.isCurrentMenu(menuKey)) menuState.hide()
            }
        }
    }

    fun toggleRadio() {
        val applied = ownsBrowse() &&
            currentBinder().toggleCollectionRadio { playableSelection().map(playlistTrack) }
        if (applied && menuState.isDisplayed) menuState.hide()
    }

    fun clickTrack(
        song: Song,
        ytSong: Innertube.SongItem,
        occurrence: Int,
        showSongPlaceholders: Boolean,
        ltGuestLocked: Boolean,
        filteredPageSongs: List<Innertube.SongItem>?,
        filter: String,
        maxQueueSize: MaxSongs,
        search: Search,
    ) {
        if (showSongPlaceholders || !ownsBrowse()) return
        if (itemSelector.isActive) {
            itemSelector.toggle(song, Song::id)
        } else if (ytSong.key in dislikedSongs) {
            Toaster.e(R.string.playlist_error_action_on_disliked_song)
        } else {
            startTrack(ytSong, occurrence, ltGuestLocked, filteredPageSongs, filter, maxQueueSize, search)
        }
    }

    private fun startTrack(
        ytSong: Innertube.SongItem,
        occurrence: Int,
        ltGuestLocked: Boolean,
        filteredPageSongs: List<Innertube.SongItem>?,
        query: String,
        maxQueueSize: MaxSongs,
        search: Search,
    ) {
        val owner = binder ?: return
        val player = owner.player
        if (ltGuestLocked || filteredPageSongs.orEmpty().none { it.key == ytSong.key }) return
        val limit = maxQueueSize.takeUnless { it == MaxSongs.Unlimited }?.toInt()
        val choice = smartShuffle
        search.clearAndClose()
        owner.stopRadio()
        job.value?.cancel()
        job.value = rowActionScope.launch {
            player.playPlaylistRow(
                selected = ytSong,
                playbackItem = playlistTrack,
                occurrence = occurrence,
                remainder = {
                    snapshotFlow { trackLoad.continuationLoading.value }.first { !it }
                    trackLoad.latestPage().playlistQueueRows(query, currentParentalControl(), currentDislikes()) to choice
                },
                maxQueueSize = limit,
                canApply = { ownsBrowse() && canFinishPlayback() && currentBinder()?.player === player },
            )
        }
    }
}
