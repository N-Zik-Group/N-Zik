package app.n_zik.android.feature.podcast.screen

import android.content.Context
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.app.navigation.tabs.playback.shuffleMenuQueueApplied
import app.n_zik.android.app.navigation.tabs.playback.toggleCollectionRadio
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.asPodcastMediaItem
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.media.withHistorySource
import app.n_zik.android.data.metadata.hasExplicitPrefix
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.collection.collectionToolbarAction
import app.n_zik.android.design.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.design.dialog.common.downloads.DeleteAllDownloadedSongsDialog
import app.n_zik.android.design.dialog.common.downloads.DownloadAllSongsDialog
import app.n_zik.android.design.dialog.common.presence.AboveMenuDialogPresence
import app.n_zik.android.design.dialog.common.presence.RenderAboveMenu
import app.n_zik.android.design.icons.radioButtonIcon
import app.n_zik.android.design.icons.shuffleButtonIcon
import app.n_zik.android.design.menu.actions.PlayNext
import app.n_zik.android.design.menu.actions.isCurrentMenu
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.feature.library.playlists.menu.actions.CollectionImportStatus
import app.n_zik.android.feature.library.playlists.menu.picker.PlaylistsMenu
import app.n_zik.android.feature.listentogether.session.guest.rememberListenTogetherGuestLock
import app.n_zik.android.feature.settings.components.ui.ToolbarAction as ToolbarControl
import app.n_zik.android.feature.settings.components.ui.ToolbarSurface
import app.n_zik.android.feature.settings.components.ui.visibleActions
import app.n_zik.android.models.Song
import app.n_zik.android.playback.controls.addNextOffMain
import app.n_zik.android.playback.controls.queueMediaItemsOffMain
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.utils.Shuffler
import app.n_zik.innertube.Innertube

internal class PodcastShuffle(val pending: Boolean, val play: (Boolean) -> Unit)

@OptIn(ExperimentalFoundationApi::class, ExperimentalAnimationApi::class, ExperimentalTextApi::class, ExperimentalComposeUiApi::class)
@UnstableApi
@Composable
internal fun rememberPodcastShuffle(browseId: String, targetMediaItems: () -> List<MediaItem>): PodcastShuffle {
    val currentBinder by rememberUpdatedState(LocalPlayerServiceBinder.current)
    val menuState = LocalMenuState.current
    var shufflePending by remember(browseId) { mutableStateOf(false) }
    fun shuffleSelection(dismissOverflow: Boolean) {
        if (shufflePending || !Shuffler.canStart()) return
        val activeBinder = currentBinder ?: return
        val mediaItems = targetMediaItems()
        if (mediaItems.isEmpty()) return
        val flash = activeBinder::triggerShuffleOkFlash
        val onQueueApplied = if (dismissOverflow) menuState.shuffleMenuQueueApplied(flash) else flash
        shufflePending = true
        Shuffler.play(activeBinder, mediaItems, onQueueApplied = onQueueApplied, onComplete = { shufflePending = false })
    }
    return PodcastShuffle(shufflePending, ::shuffleSelection)
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalAnimationApi::class, ExperimentalTextApi::class, ExperimentalComposeUiApi::class)
@UnstableApi
@Composable
internal fun podcastPlaylistPicker(
    navController: NavController,
    itemSelector: ItemSelector<Song>,
    browseId: String,
    title: String?,
    podcastLoader: PodcastPageLoader,
    failedLoad: PodcastPageLoadState?,
    hasEpisodeTargets: Boolean,
    targetEpisodes: () -> List<Innertube.Podcast.EpisodeItem>,
    targetMediaItems: () -> List<MediaItem>,
): PlaylistsMenu {
    val context = LocalContext.current
    val detailScope = rememberCoroutineScope()
    val currentLoader by rememberUpdatedState(podcastLoader)
    val hasPartialEpisodeTargets = failedLoad != null && hasEpisodeTargets
    return PlaylistsMenu.deferred(
        navController = navController,
        captureMediaItems = {
            if (hasPartialEpisodeTargets) {
                val selected = targetEpisodes()
                suspend {
                    if (!detailScope.isActive || currentLoader !== podcastLoader ||
                        podcastLoader.state.value !== failedLoad
                    ) {
                        null
                    } else {
                        val filterExplicit = context.preferences.getBoolean(parentalControlEnabledKey, false)
                        selected.filterNot { filterExplicit && it.title.hasExplicitPrefix() }
                            .map { it.asPodcastMediaItem(browseId).withHistorySource("podcast", browseId, title) }
                    }
                }
            } else {
                val items = targetMediaItems()
                if (items.isEmpty()) null else suspend { items }
            }
        },
        onFailure = { error, _ -> Timber.tag("Podcast").e(error, "Could not add items to playlist") },
        itemSelector = itemSelector,
        partialSource = hasPartialEpisodeTargets,
    )
}

internal fun podcastImportStatus(
    browseId: String,
    forceShimmer: Boolean,
    status: PodcastPageStatus,
    offlineMode: Boolean,
    initialLoading: Boolean,
): CollectionImportStatus {
    val canImportCollection = browseId.isNotBlank() && !forceShimmer
    return when {
        !canImportCollection -> CollectionImportStatus.Unavailable
        status == PodcastPageStatus.Content -> CollectionImportStatus.Ready
        status == PodcastPageStatus.Empty -> CollectionImportStatus.Empty
        !offlineMode && initialLoading -> CollectionImportStatus.Loading
        else -> CollectionImportStatus.Unavailable
    }
}

@UnstableApi
private class PodcastQueueActions(
    private val itemSelector: ItemSelector<Song>,
    private val menuState: MenuState,
    private val binder: PlayerServiceModern.Binder?,
    private val targetMediaItems: () -> List<MediaItem>,
) {
    fun enqueue(context: Context, playNext: Boolean) {
        val player = binder?.player
        if (playNext && player == null) return
        val items = targetMediaItems()
        if (playNext && items.isEmpty()) return
        val completeSelection = itemSelector.captureSelectionCompletion()
        val menuKey = menuState.transitionKey
        NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
            val applied = if (playNext) {
                player?.addNextOffMain(items, context) == true
            } else {
                queueMediaItemsOffMain(items, context, playNext = false) { binder?.player }
            }
            if (applied) {
                completeSelection()
                if (menuState.isCurrentMenu(menuKey)) menuState.hide()
            }
        }
    }
}

private class PodcastActionAvailability(
    connected: Boolean,
    guest: Boolean,
    hasSongs: Boolean,
    activeRadio: Boolean,
    loading: Boolean,
    offline: Boolean,
) {
    private val controls = connected && !guest
    val canQueue = controls && hasSongs
    val canEnqueue = !loading && canQueue
    val canDownload = !loading && !offline
    val canRadio = controls && (activeRadio || (hasSongs && canDownload))
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalAnimationApi::class, ExperimentalTextApi::class, ExperimentalComposeUiApi::class)
@UnstableApi
@Composable
internal fun podcastToolbarButtons(
    browseId: String,
    itemSelector: ItemSelector<Song>,
    search: Search,
    targetItems: List<MediaItem>,
    targetMediaItems: () -> List<MediaItem>,
    favorites: Button,
    addAction: Button,
    shuffle: PodcastShuffle,
    hasVisibleEpisodes: Boolean,
    showShimmer: Boolean,
    offlineMode: Boolean,
): List<Button> {
    val binder = LocalPlayerServiceBinder.current
    val currentBinder by rememberUpdatedState(binder)
    val context = LocalContext.current
    val menuState = LocalMenuState.current
    val hasEpisodeTargets = targetItems.isNotEmpty()
    val radioActive = binder?.isRadioActive == true
    val ltGuestLocked = rememberListenTogetherGuestLock()
    val available = PodcastActionAvailability(
        binder != null, ltGuestLocked, hasEpisodeTargets, radioActive, showShimmer, offlineMode,
    )
    val downloadTargets = remember(targetItems) { targetItems.map { it.asSong } }
    val downloadDialog = key(browseId) { DownloadAllSongsDialog { downloadTargets } }
    val removeDownloadsDialog = key(browseId) { DeleteAllDownloadedSongsDialog { downloadTargets } }
    val queue = PodcastQueueActions(itemSelector, menuState, binder, targetMediaItems)
    val playNext = PlayNext(enabled = available.canQueue, dismissOnClick = false) {
        queue.enqueue(context, playNext = true)
    }
    val toolbarSurface = ToolbarSurface.PODCAST
    val toolbarOrder = toolbarSurface.visibleActions()
    val toolbarLoading = showShimmer
    val overflowActions = mapOf(
        ToolbarControl.PLAY_NEXT to playNext,
        ToolbarControl.FAVORITES to favorites,
        ToolbarControl.SELECT to itemSelector.selectionButton { hasVisibleEpisodes },
    ).mapValues { (action, button) ->
        if (toolbarLoading) collectionToolbarAction(action, enabled = false) else button
    }
    val directToolbarActions = mapOf(
        ToolbarControl.SEARCH to if (toolbarLoading) collectionToolbarAction(ToolbarControl.SEARCH, enabled = false)
            else search,
        ToolbarControl.DOWNLOAD to collectionToolbarAction(
            ToolbarControl.DOWNLOAD,
            enabled = available.canDownload && downloadDialog.isEnabled,
            dismissMenu = false,
            helpFrom = downloadDialog,
            onClick = downloadDialog::onShortClick,
        ),
        ToolbarControl.DELETE_DOWNLOADS to collectionToolbarAction(
            ToolbarControl.DELETE_DOWNLOADS,
            enabled = !toolbarLoading && removeDownloadsDialog.isEnabled,
            dismissMenu = false,
            onClick = removeDownloadsDialog::onShortClick,
        ),
        ToolbarControl.ENQUEUE to collectionToolbarAction(
            ToolbarControl.ENQUEUE,
            enabled = available.canEnqueue,
            label = R.string.player_action_enqueue_songs,
            dismissMenu = false,
        ) {
            queue.enqueue(context, playNext = false)
        },
        ToolbarControl.SHUFFLE to collectionToolbarAction(
            ToolbarControl.SHUFFLE,
            enabled = available.canEnqueue && !shuffle.pending,
            icon = shuffleButtonIcon(),
            dismissMenu = false,
            onClick = { shuffle.play(true) },
        ),
        ToolbarControl.RADIO to collectionToolbarAction(
            ToolbarControl.RADIO,
            enabled = available.canRadio,
            icon = radioButtonIcon(),
            label = binder?.radioActionTextRes ?: R.string.radio_action_start,
            selected = radioActive,
            dismissMenu = false,
        ) {
            val applied = currentBinder.toggleCollectionRadio(targetMediaItems)
            if (applied && menuState.isDisplayed) menuState.hide()
        },
        ToolbarControl.ADD_TO_PLAYLIST to addAction,
    )
    val toolbarButtons = toolbarOrder.mapNotNull { directToolbarActions[it] ?: overflowActions[it] }

    AboveMenuDialogPresence(menuState, visible = downloadDialog.isActive) {
        ConfirmationDialog(
            title = downloadDialog.confirmationTitle,
            confirmText = downloadDialog.confirmationAction,
            text = downloadDialog.dialogTitle,
            onDismiss = downloadDialog::onDismiss,
            onConfirm = downloadDialog::onConfirm,
            dismissOnConfirm = false,
        )
    }
    removeDownloadsDialog.RenderAboveMenu(menuState)
    return toolbarButtons
}
