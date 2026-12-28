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
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.feature.player.menu.PlayerMenu
import app.n_zik.android.feature.player.menu.PlayerStatsMenuControl
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.feature.player.components.controls.rememberPlayerSkipAvailability
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.feature.settings.components.ui.ToolbarAction
import app.n_zik.android.app.navigation.tabs.playback.toggleExplicitRadio
import app.n_zik.android.design.icons.discoverButtonIconRes
import app.n_zik.android.design.icons.radioButtonIcon
import app.n_zik.android.design.icons.shuffleButtonIcon
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.feature.player.options.QueueLoopType
import app.n_zik.android.feature.listentogether.session.guest.guestLockedAlpha
import app.n_zik.android.feature.listentogether.session.guest.rememberListenTogetherGuestLock
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.feature.library.playlists.menu.picker.PlaylistsMenu
import app.n_zik.android.feature.player.components.queue.LocalQueueSmartShuffle
import app.n_zik.android.feature.player.components.queue.showPlayerSmartShuffle
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.data.downloads.DOWNLOAD_STATE_ABSENT
import app.n_zik.android.data.settings.autoLoadSongsInQueueKey
import app.n_zik.android.design.layout.modifiers.conditional
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.effectRotationDefault
import app.n_zik.android.data.settings.effectRotationKey
import app.n_zik.android.data.settings.expandedplayertoggleKey
import app.n_zik.android.data.downloads.getDownloadState
import app.n_zik.android.core.configuration.isLandscape
import app.n_zik.android.core.network.connectivity.isNetworkAvailableComposable
import app.n_zik.android.data.downloads.isStreamingCached
import app.n_zik.android.data.downloads.manageDownload
import app.n_zik.android.data.settings.playerActionBarButtonOrderKey
import app.n_zik.android.data.settings.playerTypeKey
import app.n_zik.android.data.settings.playlistindicatorKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showButtonPlayerAddToPlaylistKey
import app.n_zik.android.data.settings.showButtonPlayerArrowKey
import app.n_zik.android.data.settings.showButtonPlayerDiscoverKey
import app.n_zik.android.data.settings.showButtonPlayerDownloadKey
import app.n_zik.android.data.settings.showButtonPlayerLoopKey
import app.n_zik.android.data.settings.showButtonPlayerLyricsKey
import app.n_zik.android.data.settings.showButtonPlayerShuffleKey
import app.n_zik.android.data.settings.showButtonPlayerSleepTimerKey
import app.n_zik.android.data.settings.showButtonPlayerSmartShuffleKey
import app.n_zik.android.data.settings.showButtonPlayerStartRadioKey
import app.n_zik.android.data.settings.showButtonPlayerSystemEqualizerKey
import app.n_zik.android.data.settings.showthumbnailKey
import app.n_zik.android.playback.controls.shuffleQueue
import app.n_zik.android.data.settings.visualizerEnabledKey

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
    val context = LocalContext.current
    val preview = LocalThemePreview.current
    val binder = LocalPlayerServiceBinder.current
    val player = preview?.player ?: binder?.player ?: return emptyList()
    val menuState = LocalMenuState.current
    val ltGuestLocked = preview == null && rememberListenTogetherGuestLock()
    val guestLockAlpha = guestLockedAlpha(ltGuestLocked)
    val offlineMode by OfflineMode.rememberEnabled()
    var isShowingVisualizer by showVisualizerState
    var isShowingLyrics by showLyricsState
    var showQueue by showQueueState
    val buttonOrderSerialized by rememberPreference( playerActionBarButtonOrderKey, "" )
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
            when (buttonId) {
                "discover" -> {
                    val showAction = playerActionVisible(placedAtTop, showButtonPlayerDiscoverKey, defaultVisible = false)
                    val isAutoFillEnabled by rememberPreference(autoLoadSongsInQueueKey, true)
                    if (showAction && !offlineMode) {
                        var discoverIsEnabled by discoverState
                        val isDiscoverClickable = binder != null && (binder.isRadioActive || isAutoFillEnabled)
                        playerActions.add(PlayerActionSlot(buttonId) {
                            PlayerActionIcon(
                                icon = discoverButtonIconRes(discoverIsEnabled),
                                color = if (discoverIsEnabled && isDiscoverClickable) colorPalette().accent else colorPalette().textSecondary,
                                enabled = !ltGuestLocked && isDiscoverClickable,
                                contentDescription = stringResource(R.string.queue_discover_title),
                                onClick = { binder?.service?.toggleDiscover() },
                                onLongClick = { Toaster.i(R.string.queue_discover_description) },
                                modifier = Modifier
                                    .size(24.dp)
                                    .alpha(if (isDiscoverClickable) 1f else 0.4f)
                                    .alpha(guestLockAlpha)
                            )
                        })
                    }
                }
                "download" -> {
                    playerDownloadSlot(buttonId, mediaItem, placedAtTop, offlineMode)?.let { playerActions.add(it) }
                }
                "add_to_playlist" -> {
                    if (showPlaylistButton) {
                        val picker = PlaylistsMenu.forSong(mediaItem, navController, onDismiss)
                        playerActions.add(PlayerActionSlot(buttonId) {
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
                        })
                    }
                }
                "loop" -> {
                    if (playerActionVisible(placedAtTop, showButtonPlayerLoopKey, defaultVisible = false)) {
                        var queueLoopType by queueLoopState
                        val effectRotationEnabled by rememberPreference( effectRotationKey, effectRotationDefault )
                        playerActions.add(PlayerActionSlot(buttonId) {
                            PlayerActionIcon(
                                icon = queueLoopType.iconId,
                                contentDescription = stringResource(R.string.player_action_repeat),
                                color = colorPalette().accent,
                                enabled = !ltGuestLocked,
                                onClick = {
                                    if ( !ltGuestLocked ) {
                                        queueLoopType = queueLoopType.next()
                                        if (effectRotationEnabled)
                                            rotateState.value = !rotateState.value
                                    }
                                },
                                modifier = Modifier
                                    .size( 24.dp )
                                    .alpha(guestLockAlpha)
                            )
                        })
                    }
                }
                "shuffle" -> {
                    if (playerActionVisible(placedAtTop, showButtonPlayerShuffleKey, defaultVisible = true))
                        playerActions.add(PlayerActionSlot(buttonId) {
                            val availability by rememberPlayerSkipAvailability(player)
                            val enabled = !ltGuestLocked && availability.shuffle
                            PlayerActionIcon(
                                icon = shuffleButtonIcon(),
                                contentDescription = stringResource(R.string.player_action_shuffle),
                                color = colorPalette().accent,
                                enabled = enabled,
                                onClick = {
                                    if (enabled && player.shuffleQueue()) binder?.triggerShuffleOkFlash()
                                },
                                modifier = Modifier
                                    .size( 24.dp )
                                    .alpha(guestLockedAlpha(!enabled))
                            )
                        })
                }
                "smart_shuffle" -> {
                    val smartShuffle = LocalQueueSmartShuffle.current.takeIf { preview == null }
                    val showAction = playerActionVisible(placedAtTop, showButtonPlayerSmartShuffleKey, defaultVisible = false)
                    val label = stringResource(R.string.recommendations_action_smart_shuffle)
                    if (showAction && (preview != null || mediaItem.showPlayerSmartShuffle(smartShuffle != null))) {
                        playerActions.add(PlayerActionSlot(buttonId) {
                            PlayerActionIcon(
                                icon = R.drawable.smart_shuffle,
                                color = when {
                                    smartShuffle?.active == true -> colorPalette().accent
                                    smartShuffle?.loading == true -> colorPalette().text
                                    else -> colorPalette().textDisabled
                                },
                                enabled = !ltGuestLocked && smartShuffle?.enabled == true,
                                onClick = { smartShuffle?.toggle?.invoke() },
                                modifier = Modifier.size(24.dp),
                                contentDescription = label,
                                loading = smartShuffle?.loading == true && preview == null,
                                selected = smartShuffle?.active ?: false,
                            )
                        })
                    }
                }
                "lyrics" -> {
                    if (playerActionVisible(placedAtTop, showButtonPlayerLyricsKey, defaultVisible = true))
                        playerActions.add(PlayerActionSlot(buttonId) {
                            PlayerActionIcon(
                                icon = R.drawable.song_lyrics,
                                contentDescription = stringResource(R.string.lyrics_title),
                                color = if ( isShowingLyrics ) colorPalette().accent else colorPalette().textSecondary,
                                enabled = true,
                                onClick = {
                                    if( isShowingVisualizer )
                                        isShowingVisualizer = !isShowingVisualizer
                                    isShowingLyrics = !isShowingLyrics
                                },
                                modifier = Modifier.size( 24.dp )
                            )
                        })
                }
                "expanded_player" -> {
                    val playerType by rememberPreference( playerTypeKey, PlayerType.Essential )
                    val showThumbnail by rememberPreference( showthumbnailKey, true )
                    if (!isLandscape || (playerType == PlayerType.Essential && !showThumbnail)) {
                        val showAction = playerActionVisible(placedAtTop, expandedplayertoggleKey, defaultVisible = false)
                        var expandedPlayer by expandPlayerState
                        // The "show on thumbnail" toggles must not hide the expand button.
                        if (showAction)
                            playerActions.add(PlayerActionSlot(buttonId, nativeHeight = 20.dp) {
                            PlayerActionIcon(
                                    icon = R.drawable.maximize,
                                    contentDescription = stringResource(R.string.settings_player_expanded_label),
                                    // The stored flag is false when expanded.
                                    color = if ( expandedPlayer ) colorPalette().textSecondary else colorPalette().accent,
                                    onClick = {
                                        expandedPlayer = !expandedPlayer
                                    },
                                    modifier = Modifier.size( 20.dp )
                                )
                        })
                    }
                }
                "sleep_timer" -> {
                    if (playerActionVisible(placedAtTop, showButtonPlayerSleepTimerKey, defaultVisible = false)) {
                        val sleepTimerMillisLeft: Long? by
                            (binder?.sleepTimerMillisLeft ?: flowOf(null)).collectAsStateWithLifecycle(initialValue = null, context = NzikDispatchers.DATA)
                        playerActions.add(PlayerActionSlot(buttonId) {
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
                                modifier = Modifier.size( 24.dp ).alpha(guestLockAlpha)
                            )
                        })
                    }
                }
                "visualizer" -> {
                    val visualizerEnabled by rememberPreference( visualizerEnabledKey, false )
                    if (placedAtTop || visualizerEnabled)
                        playerActions.add(PlayerActionSlot(buttonId) {
                            PlayerActionIcon(
                                icon = R.drawable.sound_effect,
                                contentDescription = stringResource(R.string.player_mini_button_visualizer),
                                enabled = visualizerEnabled,
                                selected = visualizerEnabled && isShowingVisualizer,
                                color = if (visualizerEnabled && isShowingVisualizer) colorPalette().accent else colorPalette().textSecondary,
                                onClick = {
                                    if (isShowingLyrics)
                                        isShowingLyrics = !isShowingLyrics
                                    isShowingVisualizer = !isShowingVisualizer
                                },
                                modifier = Modifier.size( 24.dp )
                            )
                        })
                }
                "equalizer" -> {
                    if (playerActionVisible(placedAtTop, showButtonPlayerSystemEqualizerKey, defaultVisible = false)) {
                        val activityResultLauncher =
                            rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }
                        playerActions.add(PlayerActionSlot(buttonId, nativeHeight = 20.dp) {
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
                                        Toaster.e( R.string.audio_equalizer_application_unavailable_message )
                                    }
                                },
                                modifier = Modifier.size( 20.dp )
                            )
                        })
                    }
                }
                ToolbarAction.AUDIO_VIDEO.id -> {
                    if (!placedAtTop && bottomAudioVideo != null) {
                        playerActions.add(PlayerActionSlot(
                            buttonId,
                            nativeHeight = PlayerBottomActionCellHeight,
                            spansTwoCells = true,
                            content = bottomAudioVideo,
                        ))
                    }
                }
                "arrow" -> {
                    if (playerActionVisible(placedAtTop, showButtonPlayerArrowKey, defaultVisible = true))
                        playerActions.add(PlayerActionSlot(buttonId) {
                            PlayerActionIcon(
                                icon = R.drawable.chevron_up,
                                contentDescription = stringResource(R.string.player_mini_button_queue),
                                color = colorPalette().accent,
                                enabled = true,
                                onClick = {
                                    showQueue = true
                                },
                                modifier = Modifier.size(24.dp),
                            )
                        })
                }
                "start_radio" -> {
                    val showAction = playerActionVisible(placedAtTop, showButtonPlayerStartRadioKey, defaultVisible = false)
                    val isRadioActive = binder?.isRadioActive == true
                    val canStartRadio = !offlineMode && !mediaItem.isLocal
                    if (showAction && (isRadioActive || canStartRadio))
                        playerActions.add(PlayerActionSlot(buttonId) {
                            PlayerActionIcon(
                                icon = radioButtonIcon(),
                                contentDescription = stringResource(if (isRadioActive) R.string.radio_action_stop else R.string.radio_action_start),
                                color = if (isRadioActive) colorPalette().accent else colorPalette().textSecondary,
                                enabled = !ltGuestLocked && binder != null,
                                onClick = {
                                    binder?.toggleExplicitRadio { mediaItem.takeIf { canStartRadio } }
                                },
                                modifier = Modifier
                                    .size( 24.dp )
                                    .alpha(guestLockAlpha)
                            )
                        })
                }
                "menu" -> {
                    if (!placedAtTop && showBottomMenu) {
                        val isInLandscape = isLandscape
                        playerActions.add(PlayerActionSlot(buttonId) {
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
                        })
                    }
                }
            }
        }
    }
    return playerActions
}

@Composable
private fun playerActionVisible(placedAtTop: Boolean, preference: String, defaultVisible: Boolean): Boolean {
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
