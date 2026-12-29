package app.n_zik.android.feature.player.components.actions

import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.audiofx.AudioEffect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import kotlinx.coroutines.flow.flowOf
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.core.configuration.isLandscape
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.connectivity.isNetworkAvailableComposable
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.downloads.DOWNLOAD_STATE_ABSENT
import app.n_zik.android.data.downloads.getDownloadState
import app.n_zik.android.data.downloads.isStreamingCached
import app.n_zik.android.data.downloads.manageDownload
import app.n_zik.android.data.settings.expandedplayertoggleKey
import app.n_zik.android.data.settings.playerActionBarButtonOrderKey
import app.n_zik.android.data.settings.playerTypeKey
import app.n_zik.android.data.settings.playlistindicatorKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showButtonPlayerAddToPlaylistKey
import app.n_zik.android.data.settings.showButtonPlayerArrowKey
import app.n_zik.android.data.settings.showButtonPlayerDownloadKey
import app.n_zik.android.data.settings.showButtonPlayerLyricsKey
import app.n_zik.android.data.settings.showButtonPlayerSleepTimerKey
import app.n_zik.android.data.settings.showButtonPlayerSystemEqualizerKey
import app.n_zik.android.data.settings.showthumbnailKey
import app.n_zik.android.data.settings.visualizerEnabledKey
import app.n_zik.android.design.layout.modifiers.conditional
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.library.playlists.menu.picker.PlaylistsMenu
import app.n_zik.android.feature.listentogether.session.guest.guestLockedAlpha
import app.n_zik.android.feature.listentogether.session.guest.rememberListenTogetherGuestLock
import app.n_zik.android.feature.player.menu.PlayerMenu
import app.n_zik.android.feature.player.menu.PlayerStatsMenuControl
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.feature.player.options.QueueLoopType
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.feature.settings.components.ui.ToolbarAction
import app.n_zik.android.playback.services.isLocal

@OptIn(ExperimentalTextApi::class, ExperimentalAnimationApi::class)
@UnstableApi
@Composable
internal fun playerActionBarActions(
    navController: NavController,
    mediaItem: MediaItem,
    showQueueState: MutableState<Boolean>,
    rotateState: MutableState<Boolean>,
    showVisualizerState: MutableState<Boolean>,
    showSleepTimerState: MutableState<Boolean>,
    showLyricsState: MutableState<Boolean>,
    discoverState: MutableState<Boolean>,
    queueLoopState: MutableState<QueueLoopType>,
    expandPlayerState: MutableState<Boolean>,
    onDismiss: () -> Unit,
    statsMenuControl: State<PlayerStatsMenuControl?>?,
    topActionIds: Set<String>,
    showBottomMenu: Boolean,
    bottomAudioVideo: (@Composable () -> Unit)?,
): List<PlayerActionSlot> {
    val preview = LocalThemePreview.current
    val binder = LocalPlayerServiceBinder.current
    val player = preview?.player ?: binder?.player ?: return emptyList()
    val ltGuestLocked = preview == null && rememberListenTogetherGuestLock()
    val offlineMode by OfflineMode.rememberEnabled()
    val buttonOrderSerialized by rememberPreference(playerActionBarButtonOrderKey, "")
    val buttonOrder = remember(buttonOrderSerialized) { resolvePlayerActionBarOrder(buttonOrderSerialized) }
    val showPlaylistButton = playerActionVisible(
        "add_to_playlist" in topActionIds, showButtonPlayerAddToPlaylistKey, defaultVisible = true,
    )
    val highlighted = playlistButtonHighlighted(
        mediaItem.mediaId,
        eligible = preview == null && showPlaylistButton && "add_to_playlist" in buttonOrder,
    )
    val playerActions = mutableListOf<PlayerActionSlot>()
    buttonOrder.forEach { buttonId ->
        key(buttonId) {
            val placedAtTop = buttonId in topActionIds
            val slot = when (buttonId) {
                "download" -> playerDownloadSlot(buttonId, mediaItem, placedAtTop, offlineMode)
                "add_to_playlist" -> playlistSlot(
                    buttonId, mediaItem, navController, onDismiss, highlighted, showPlaylistButton,
                )
                "menu" -> menuSlot(
                    buttonId, navController, mediaItem, onDismiss, showSleepTimerState, statsMenuControl,
                    placedAtTop, showBottomMenu,
                )
                ToolbarAction.AUDIO_VIDEO.id -> audioVideoSlot(buttonId, placedAtTop, bottomAudioVideo)
                else -> playerTransportSlot(
                    buttonId, placedAtTop, offlineMode, ltGuestLocked, mediaItem, player,
                    discoverState, queueLoopState, rotateState,
                ) {
                    playerPanelSlot(
                        buttonId, placedAtTop, ltGuestLocked, player, showLyricsState, showVisualizerState,
                        expandPlayerState, showSleepTimerState, showQueueState,
                    )
                }
            }
            if (slot != null) playerActions.add(slot)
        }
    }
    return playerActions
}

private fun audioVideoSlot(
    buttonId: String,
    placedAtTop: Boolean,
    content: (@Composable () -> Unit)?,
): PlayerActionSlot? {
    if (placedAtTop || content == null) return null
    return PlayerActionSlot(
        buttonId,
        nativeHeight = PlayerBottomActionCellHeight,
        spansTwoCells = true,
        content = content,
    )
}

@OptIn(ExperimentalTextApi::class, ExperimentalAnimationApi::class)
@UnstableApi
@Composable
private fun playerTransportSlot(
    buttonId: String,
    placedAtTop: Boolean,
    offlineMode: Boolean,
    ltGuestLocked: Boolean,
    mediaItem: MediaItem,
    player: Player,
    discoverState: MutableState<Boolean>,
    queueLoopState: MutableState<QueueLoopType>,
    rotateState: MutableState<Boolean>,
    panel: @Composable () -> PlayerActionSlot?,
): PlayerActionSlot? = when (buttonId) {
    "discover" -> playerDiscoverSlot(buttonId, placedAtTop, offlineMode, ltGuestLocked, discoverState)
    "loop" -> playerLoopSlot(buttonId, placedAtTop, ltGuestLocked, queueLoopState, rotateState)
    "shuffle" -> playerShuffleSlot(buttonId, placedAtTop, ltGuestLocked, player)
    "smart_shuffle" -> playerSmartShuffleSlot(buttonId, placedAtTop, ltGuestLocked, mediaItem)
    "start_radio" -> playerRadioSlot(buttonId, placedAtTop, offlineMode, ltGuestLocked, mediaItem)
    else -> panel()
}

@OptIn(ExperimentalTextApi::class, ExperimentalAnimationApi::class)
@UnstableApi
@Composable
private fun playerPanelSlot(
    buttonId: String,
    placedAtTop: Boolean,
    ltGuestLocked: Boolean,
    player: Player,
    showLyricsState: MutableState<Boolean>,
    showVisualizerState: MutableState<Boolean>,
    expandPlayerState: MutableState<Boolean>,
    showSleepTimerState: MutableState<Boolean>,
    showQueueState: MutableState<Boolean>,
): PlayerActionSlot? = when (buttonId) {
    "lyrics" -> lyricsSlot(buttonId, placedAtTop, showLyricsState, showVisualizerState)
    "expanded_player" -> expandedPlayerSlot(buttonId, placedAtTop, expandPlayerState)
    "sleep_timer" -> sleepTimerSlot(buttonId, placedAtTop, ltGuestLocked, showSleepTimerState)
    "visualizer" -> visualizerSlot(buttonId, placedAtTop, showLyricsState, showVisualizerState)
    "equalizer" -> equalizerSlot(buttonId, placedAtTop, player)
    "arrow" -> queueSlot(buttonId, placedAtTop, showQueueState)
    else -> null
}

@UnstableApi
@Composable
private fun playlistSlot(
    buttonId: String,
    mediaItem: MediaItem,
    navController: NavController,
    onDismiss: () -> Unit,
    highlighted: Boolean,
    visible: Boolean,
): PlayerActionSlot? {
    if (!visible) return null
    val picker = PlaylistsMenu.forSong(mediaItem, navController, onDismiss)
    return PlayerActionSlot(buttonId) {
        val color = colorPalette()
        PlayerActionIcon(
            icon = picker.iconId,
            contentDescription = picker.menuIconTitle,
            color = if (highlighted) color.onAccent else color.accent,
            glyphBackground = color.accent.takeIf { highlighted },
            onClick = picker::openMenu,
            modifier = Modifier
                .size(24.dp)
                .conditional(highlighted) {
                    background(color.accent, CircleShape).padding(all = 5.dp)
                }
        )
    }
}

@UnstableApi
@Composable
private fun lyricsSlot(
    buttonId: String,
    placedAtTop: Boolean,
    showLyricsState: MutableState<Boolean>,
    showVisualizerState: MutableState<Boolean>,
): PlayerActionSlot? {
    if (!playerActionVisible(placedAtTop, showButtonPlayerLyricsKey, defaultVisible = true)) return null
    var isShowingVisualizer by showVisualizerState
    var isShowingLyrics by showLyricsState
    return PlayerActionSlot(buttonId) {
        PlayerActionIcon(
            icon = R.drawable.song_lyrics,
            contentDescription = stringResource(R.string.lyrics_title),
            color = if (isShowingLyrics) colorPalette().accent else colorPalette().textSecondary,
            enabled = true,
            onClick = {
                if(isShowingVisualizer)
                    isShowingVisualizer = !isShowingVisualizer
                isShowingLyrics = !isShowingLyrics
            },
            modifier = Modifier.size(24.dp)
        )
    }
}

@UnstableApi
@Composable
private fun expandedPlayerSlot(
    buttonId: String,
    placedAtTop: Boolean,
    expandPlayerState: MutableState<Boolean>,
): PlayerActionSlot? {
    val playerType by rememberPreference(playerTypeKey, PlayerType.Essential)
    val showThumbnail by rememberPreference(showthumbnailKey, true)
    if (isLandscape && (playerType != PlayerType.Essential || showThumbnail)) return null
    // The "show on thumbnail" toggles must not hide the expand button.
    if (!playerActionVisible(placedAtTop, expandedplayertoggleKey, defaultVisible = false)) return null
    var expandedPlayer by expandPlayerState
    return PlayerActionSlot(buttonId, nativeHeight = 20.dp) {
        PlayerActionIcon(
            icon = R.drawable.maximize,
            contentDescription = stringResource(R.string.settings_player_expanded_label),
            // The stored flag is false when expanded.
            color = if (expandedPlayer) colorPalette().textSecondary else colorPalette().accent,
            onClick = { expandedPlayer = !expandedPlayer },
            modifier = Modifier.size(20.dp)
        )
    }
}

@UnstableApi
@Composable
private fun sleepTimerSlot(
    buttonId: String,
    placedAtTop: Boolean,
    ltGuestLocked: Boolean,
    showSleepTimerState: MutableState<Boolean>,
): PlayerActionSlot? {
    if (!playerActionVisible(placedAtTop, showButtonPlayerSleepTimerKey, defaultVisible = false)) return null
    val binder = LocalPlayerServiceBinder.current
    val sleepTimerMillisLeft: Long? by (binder?.sleepTimerMillisLeft ?: flowOf(null))
        .collectAsStateWithLifecycle(initialValue = null, context = NzikDispatchers.DATA)
    return PlayerActionSlot(buttonId) {
        PlayerActionIcon(
            icon = R.drawable.sleep,
            contentDescription = stringResource(R.string.player_mini_button_sleep_timer),
            color = if (ltGuestLocked) colorPalette().textDisabled
                else if (sleepTimerMillisLeft != null) colorPalette().accent
                else colorPalette().textSecondary,
            enabled = !ltGuestLocked,
            onClick = {
                if (ltGuestLocked) return@PlayerActionIcon
                showSleepTimerState.value = true
            },
            modifier = Modifier.size(24.dp).alpha(guestLockedAlpha(ltGuestLocked))
        )
    }
}

@UnstableApi
@Composable
private fun visualizerSlot(
    buttonId: String,
    placedAtTop: Boolean,
    showLyricsState: MutableState<Boolean>,
    showVisualizerState: MutableState<Boolean>,
): PlayerActionSlot? {
    val visualizerEnabled by rememberPreference(visualizerEnabledKey, false)
    if (!placedAtTop && !visualizerEnabled) return null
    var isShowingVisualizer by showVisualizerState
    var isShowingLyrics by showLyricsState
    return PlayerActionSlot(buttonId) {
        PlayerActionIcon(
            icon = R.drawable.sound_effect,
            contentDescription = stringResource(R.string.player_mini_button_visualizer),
            enabled = visualizerEnabled,
            selected = visualizerEnabled && isShowingVisualizer,
            color = if (visualizerEnabled && isShowingVisualizer) colorPalette().accent
                else colorPalette().textSecondary,
            onClick = {
                if (isShowingLyrics)
                    isShowingLyrics = !isShowingLyrics
                isShowingVisualizer = !isShowingVisualizer
            },
            modifier = Modifier.size(24.dp)
        )
    }
}

@UnstableApi
@Composable
private fun equalizerSlot(
    buttonId: String,
    placedAtTop: Boolean,
    player: Player,
): PlayerActionSlot? {
    if (!playerActionVisible(placedAtTop, showButtonPlayerSystemEqualizerKey, defaultVisible = false)) return null
    val context = LocalContext.current
    val activityResultLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }
    return PlayerActionSlot(buttonId, nativeHeight = 20.dp) {
        PlayerActionIcon(
            icon = R.drawable.equalizer,
            contentDescription = stringResource(R.string.settings_audio_equalizer_label),
            color = colorPalette().accent,
            onClick = {
                try {
                    activityResultLauncher.launch(
                        Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
                            putExtra(
                                AudioEffect.EXTRA_AUDIO_SESSION,
                                player.audioSessionId
                            )
                            putExtra(
                                AudioEffect.EXTRA_PACKAGE_NAME,
                                context.packageName
                            )
                            putExtra(
                                AudioEffect.EXTRA_CONTENT_TYPE,
                                AudioEffect.CONTENT_TYPE_MUSIC
                            )
                        }
                    )
                } catch (e: ActivityNotFoundException) {
                    Toaster.e(R.string.audio_equalizer_application_unavailable_message)
                }
            },
            modifier = Modifier.size(20.dp)
        )
    }
}

@UnstableApi
@Composable
private fun queueSlot(
    buttonId: String,
    placedAtTop: Boolean,
    showQueueState: MutableState<Boolean>,
): PlayerActionSlot? {
    if (!playerActionVisible(placedAtTop, showButtonPlayerArrowKey, defaultVisible = true)) return null
    return PlayerActionSlot(buttonId) {
        PlayerActionIcon(
            icon = R.drawable.chevron_up,
            contentDescription = stringResource(R.string.player_mini_button_queue),
            color = colorPalette().accent,
            enabled = true,
            onClick = { showQueueState.value = true },
            modifier = Modifier.size(24.dp),
        )
    }
}

@OptIn(ExperimentalTextApi::class, ExperimentalAnimationApi::class)
@UnstableApi
@Composable
private fun menuSlot(
    buttonId: String,
    navController: NavController,
    mediaItem: MediaItem,
    onDismiss: () -> Unit,
    showSleepTimerState: MutableState<Boolean>,
    statsMenuControl: State<PlayerStatsMenuControl?>?,
    placedAtTop: Boolean,
    showBottomMenu: Boolean,
): PlayerActionSlot? {
    if (placedAtTop || !showBottomMenu) return null
    val binder = LocalPlayerServiceBinder.current
    val menuState = LocalMenuState.current
    val isInLandscape = isLandscape
    return PlayerActionSlot(buttonId) {
        val menuLabel = stringResource(R.string.common_action_show_more)
        PlayerActionIcon(
            icon = R.drawable.ellipsis_vertical,
            contentDescription = menuLabel,
            color = colorPalette().accent,
            onClick = {
                menuState.display {
                    PlayerMenu(
                        navController = navController,
                        onDismiss = menuState::hide,
                        mediaItem = mediaItem,
                        binder = binder ?: return@display,
                        onClosePlayer = onDismiss,
                        onShowSleepTimer = { showSleepTimerState.value = true },
                        statsMenuControl = statsMenuControl,
                    )
                }
            },
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer {
                    rotationZ = if (isInLandscape) 90f else 0f
                }
        )
    }
}

@Composable
internal fun playerActionVisible(placedAtTop: Boolean, preference: String, defaultVisible: Boolean): Boolean {
    val visible by rememberPreference(preference, defaultVisible)
    return placedAtTop || visible
}

@Composable
private fun playlistButtonHighlighted(mediaId: String, eligible: Boolean): Boolean {
    val showIndicator by rememberPreference(playlistindicatorKey, false)
    if (!eligible || !showIndicator) return false
    return remember(mediaId) {
        Database.songPlaylistMapTable.isMapped(mediaId)
    }.collectAsStateWithLifecycle(false, context = NzikDispatchers.DATA).value
}

@UnstableApi
@Composable
private fun playerDownloadSlot(
    buttonId: String,
    mediaItem: MediaItem,
    placedAtTop: Boolean,
    offlineMode: Boolean,
): PlayerActionSlot? {
    if (!playerActionVisible(placedAtTop, showButtonPlayerDownloadKey, defaultVisible = true) || mediaItem.isLocal) {
        return null
    }
    val state = getDownloadState(mediaItem.mediaId)
    val context = LocalContext.current
    val binder = LocalPlayerServiceBinder.current
    val online = !offlineMode && (LocalThemePreview.current != null || isNetworkAvailableComposable())
    val cached = !online && state == DOWNLOAD_STATE_ABSENT && isStreamingCached(binder, mediaItem.mediaId)
    if (!playerDownloadActionVisible(state, offlineMode, cached)) return null

    return PlayerActionSlot(buttonId) {
        val isDownloaded = state == Download.STATE_COMPLETED
        PlayerDownloadAction(
            icon = if (isDownloaded) R.drawable.downloaded else R.drawable.download,
            color = if (isDownloaded) colorPalette().accent else colorPalette().textSecondary,
            downloadState = state,
            mediaId = mediaItem.mediaId,
            enabled = playerDownloadActionEnabled(state, online, canCancelActive = true, cached = cached),
            onClick = { manageDownload(context, mediaItem, isDownloaded) },
            onCancelButtonClicked = { manageDownload(context, mediaItem, true) },
            modifier = Modifier.size(24.dp),
        )
    }
}
