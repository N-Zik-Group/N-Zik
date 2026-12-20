package app.n_zik.android.themed.n_zik.screen.player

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
import app.n_zik.android.components.menu.player.PlayerMenu
import app.n_zik.android.components.menu.player.PlayerStatsMenuControl
import app.n_zik.android.components.menu.state.LocalMenuState
import app.n_zik.android.components.player.actions.PlayerActionIcon
import app.n_zik.android.components.player.actions.PlayerActionSlot
import app.n_zik.android.components.player.actions.PlayerBottomActionCellHeight
import app.n_zik.android.components.player.actions.PlayerDownloadAction
import app.n_zik.android.components.player.actions.playerDownloadActionEnabled
import app.n_zik.android.components.player.actions.playerDownloadActionVisible
import app.n_zik.android.components.player.controls.rememberPlayerSkipAvailability
import app.n_zik.android.components.settings.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.components.settings.ui.ToolbarAction
import app.n_zik.android.components.tab.playback.toggleExplicitRadio
import app.n_zik.android.components.ui.icons.discoverButtonIconRes
import app.n_zik.android.components.ui.icons.radioButtonIcon
import app.n_zik.android.components.ui.icons.shuffleButtonIcon
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.network.OfflineMode
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.enums.PlayerType
import app.n_zik.android.enums.QueueLoopType
import app.n_zik.android.listentogether.guestLockedAlpha
import app.n_zik.android.listentogether.rememberListenTogetherGuestLock
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.ui.components.themed.PlaylistsMenu
import app.n_zik.android.ui.screens.player.queue.LocalQueueSmartShuffle
import app.n_zik.android.ui.screens.player.queue.showPlayerSmartShuffle
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.utils.DOWNLOAD_STATE_ABSENT
import app.n_zik.android.utils.autoLoadSongsInQueueKey
import app.n_zik.android.utils.conditional
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.disableScrollingTextKey
import app.n_zik.android.utils.effectRotationDefault
import app.n_zik.android.utils.effectRotationKey
import app.n_zik.android.utils.expandedplayertoggleKey
import app.n_zik.android.utils.getDownloadState
import app.n_zik.android.utils.isLandscape
import app.n_zik.android.utils.isNetworkAvailableComposable
import app.n_zik.android.utils.isStreamingCached
import app.n_zik.android.utils.manageDownload
import app.n_zik.android.utils.playerActionBarButtonOrderKey
import app.n_zik.android.utils.playerTypeKey
import app.n_zik.android.utils.playlistindicatorKey
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.showButtonPlayerAddToPlaylistKey
import app.n_zik.android.utils.showButtonPlayerArrowKey
import app.n_zik.android.utils.showButtonPlayerDiscoverKey
import app.n_zik.android.utils.showButtonPlayerDownloadKey
import app.n_zik.android.utils.showButtonPlayerLoopKey
import app.n_zik.android.utils.showButtonPlayerLyricsKey
import app.n_zik.android.utils.showButtonPlayerShuffleKey
import app.n_zik.android.utils.showButtonPlayerSleepTimerKey
import app.n_zik.android.utils.showButtonPlayerSmartShuffleKey
import app.n_zik.android.utils.showButtonPlayerStartRadioKey
import app.n_zik.android.utils.showButtonPlayerSystemEqualizerKey
import app.n_zik.android.utils.showthumbnailKey
import app.n_zik.android.utils.shuffleQueue
import app.n_zik.android.utils.visualizerEnabledKey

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
    val disableScrollingText by rememberPreference(disableScrollingTextKey, false)
    val ltGuestLocked = preview == null && rememberListenTogetherGuestLock()
    val guestLockAlpha = guestLockedAlpha(ltGuestLocked)
    val offlineMode by OfflineMode.rememberEnabled()
    var isShowingVisualizer by showVisualizerState
    var isShowingLyrics by showLyricsState
    var showQueue by showQueueState
    val buttonOrderSerialized by rememberPreference( playerActionBarButtonOrderKey, "" )
    val buttonOrder = remember(buttonOrderSerialized) { resolvePlayerActionBarOrder(buttonOrderSerialized) }
    val playerActions = mutableListOf<PlayerActionSlot>()
    buttonOrder.forEach { buttonId ->
        key(buttonId) {
            val placedAtTop = buttonId in topActionIds
            when (buttonId) {
                "discover" -> {
                    val showButtonPlayerDiscover by rememberPreference( showButtonPlayerDiscoverKey, false )
                    val isAutoFillEnabled by rememberPreference(autoLoadSongsInQueueKey, true)
                    if ((placedAtTop || showButtonPlayerDiscover) && !offlineMode) {
                        var discoverIsEnabled by discoverState
                        val isDiscoverClickable = binder != null && (binder.isRadioActive || isAutoFillEnabled)
                        playerActions.add(PlayerActionSlot(buttonId) {
                            PlayerActionIcon(
                                // Issue #866 (gh-866): state icon — discover_stop while
                                // discover mode is ON (the state change is the feedback).
                                icon = discoverButtonIconRes(discoverIsEnabled),
                                color = if (discoverIsEnabled && isDiscoverClickable) colorPalette().accent else colorPalette().textSecondary,
                                // Guest lock: Discover is a stateful ON/OFF control owned by the
                                // host — blocked in NZikRadio.toggleDiscover + grayed here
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
                    val showButtonPlayerDownload by rememberPreference( showButtonPlayerDownloadKey, true )
                    if ((placedAtTop || showButtonPlayerDownload) && !mediaItem.isLocal) {
                        val state = getDownloadState(mediaItem.mediaId)
                        val online = !offlineMode && (preview != null || isNetworkAvailableComposable())
                        val cached = !online && state == DOWNLOAD_STATE_ABSENT && isStreamingCached(binder, mediaItem.mediaId)
                        if (playerDownloadActionVisible(state, offlineMode, cached)) {
                            playerActions.add(PlayerActionSlot(buttonId) {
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
                            })
                        }
                    }
                }
                "add_to_playlist" -> {
                    val showButtonPlayerAddToPlaylist by rememberPreference( showButtonPlayerAddToPlaylistKey, true )
                    if (placedAtTop || showButtonPlayerAddToPlaylist) {
                        val showPlaylistIndicator by rememberPreference( playlistindicatorKey, false )
                        val isSongMappedToPlaylist by remember( mediaItem.mediaId ) {
                            if (preview != null) flowOf(false) else Database.songPlaylistMapTable.isMapped( mediaItem.mediaId )
                        }.collectAsStateWithLifecycle(false, context = NzikDispatchers.DATA)
                        val picker = PlaylistsMenu.forSong(mediaItem, navController, onDismiss)
                        playerActions.add(PlayerActionSlot(buttonId) {
                            val color = colorPalette()
                            val highlighted = isSongMappedToPlaylist && showPlaylistIndicator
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
                    val showButtonPlayerLoop by rememberPreference( showButtonPlayerLoopKey, false )
                    if (placedAtTop || showButtonPlayerLoop) {
                        var queueLoopType by queueLoopState
                        val effectRotationEnabled by rememberPreference( effectRotationKey, effectRotationDefault )
                        playerActions.add(PlayerActionSlot(buttonId) {
                            PlayerActionIcon(
                                icon = queueLoopType.iconId,
                                contentDescription = stringResource(R.string.player_action_repeat),
                                color = colorPalette().accent,
                                // Guest lock: repeat "loop" is a stateful control owned by the
                                // host — the preference write is blocked (the service applies

                                // it to the raw player) + the button is grayed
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
                    val showButtonPlayerShuffle by rememberPreference( showButtonPlayerShuffleKey, true )
                    if (placedAtTop || showButtonPlayerShuffle)
                        playerActions.add(PlayerActionSlot(buttonId) {
                            val availability by rememberPlayerSkipAvailability(player)
                            val enabled = !ltGuestLocked && availability.shuffle
                            PlayerActionIcon(
                                // Issue #866 (gh-866): app-wide shuffle confirmation flash (shuffle_ok ~1 s).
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
                    val showSmartShuffle by rememberPreference(showButtonPlayerSmartShuffleKey, false)
                    val label = stringResource(R.string.recommendations_action_smart_shuffle)
                    if ((placedAtTop || showSmartShuffle) && (preview != null || mediaItem.showPlayerSmartShuffle(smartShuffle != null))) {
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
                    val showButtonPlayerLyrics by rememberPreference( showButtonPlayerLyricsKey, true )
                    if (placedAtTop || showButtonPlayerLyrics)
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
                    if (!isLandscape || ((playerType == PlayerType.Essential) && !showThumbnail)) {
                        val expandedPlayerToggle by rememberPreference( expandedplayertoggleKey, false )
                        var expandedPlayer by expandPlayerState
                        // The "show on thumbnail" toggles must not hide the expand button.
                        if (placedAtTop || expandedPlayerToggle)
                            playerActions.add(PlayerActionSlot(buttonId, nativeHeight = 20.dp) {
                            PlayerActionIcon(
                                    icon = R.drawable.maximize,
                                    contentDescription = stringResource(R.string.settings_player_expanded_label),
                                    // Inverted: the player reads as expanded while the persisted
                                    // state is false, so the button lights up when it is NOT set.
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
                    val showButtonPlayerSleepTimer by rememberPreference( showButtonPlayerSleepTimerKey, false )
                    if (placedAtTop || showButtonPlayerSleepTimer) {
                        val sleepTimerMillisLeft: Long? by
                            (binder?.sleepTimerMillisLeft ?: flowOf(null)).collectAsStateWithLifecycle(initialValue = null, context = NzikDispatchers.DATA)
                        playerActions.add(PlayerActionSlot(buttonId) {
                            PlayerActionIcon(
                                icon = R.drawable.sleep,
                                contentDescription = stringResource(R.string.player_mini_button_sleep_timer),
                                color = if (ltGuestLocked) colorPalette().textDisabled
                                    else if (sleepTimerMillisLeft != null) colorPalette().accent
                                    else colorPalette().textSecondary,
                                // Guest lock: the sleep timer auto-stops the app — a session-level
                                // control, grayed + disabled for a guest

                                // (spec-listen-together-guest-lock-hardening).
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
                    val showButtonPlayerSystemEqualizer by rememberPreference( showButtonPlayerSystemEqualizerKey, false )
                    if (placedAtTop || showButtonPlayerSystemEqualizer) {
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
                    val showButtonPlayerArrow by rememberPreference( showButtonPlayerArrowKey, true )
                    if (placedAtTop || showButtonPlayerArrow)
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
                    val showButtonPlayerStartRadio by rememberPreference( showButtonPlayerStartRadioKey, false )
                    val isRadioActive = binder?.isRadioActive == true
                    val canStartRadio = !offlineMode && !mediaItem.isLocal
                    if ((placedAtTop || showButtonPlayerStartRadio) && (isRadioActive || canStartRadio))
                        playerActions.add(PlayerActionSlot(buttonId) {
                            PlayerActionIcon(
                                // Issue #866 (gh-866): state icon — radio_stop while the radio is
                                // active (the state change is the press feedback).
                                icon = radioButtonIcon(),
                                contentDescription = stringResource(if (isRadioActive) R.string.radio_action_stop else R.string.radio_action_start),
                                color = if (isRadioActive) colorPalette().accent else colorPalette().textSecondary,
                                // Guest lock: Radio is a stateful ON/OFF control owned by the
                                // host — blocked in NZikRadio.startRadio + grayed here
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
                                            disableScrollingText = disableScrollingText,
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
