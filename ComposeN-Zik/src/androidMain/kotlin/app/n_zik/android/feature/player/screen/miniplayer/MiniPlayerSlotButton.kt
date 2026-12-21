@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
package app.n_zik.android.feature.player.screen.miniplayer

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import app.n_zik.android.LocalIsShowingLyrics
import app.n_zik.android.LocalIsShowingVisualizer
import app.n_zik.android.R
import app.n_zik.android.design.glass.queue.LocalEmbeddedQueueMini
import app.n_zik.android.feature.player.components.actions.PlayerChangingAction
import app.n_zik.android.feature.player.components.actions.isActivePlayerDownload
import app.n_zik.android.feature.player.components.actions.playerDownloadActionEnabled
import app.n_zik.android.feature.player.components.actions.playerDownloadActionVisible
import app.n_zik.android.feature.player.components.actions.playerDownloadLabelRes
import app.n_zik.android.feature.player.components.controls.rememberPlayerSkipAvailability
import app.n_zik.android.feature.player.components.miniplayer.GlassMiniPlayerIconButton
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.app.navigation.tabs.playback.toggleExplicitRadio
import app.n_zik.android.design.icons.discoverButtonIconRes
import app.n_zik.android.design.icons.radioButtonIcon
import app.n_zik.android.design.icons.shuffleButtonIcon
import app.n_zik.android.app.navigation.policy.LocalMiniPlayerQueueRequest
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.feature.player.options.MiniPlayerButton
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.feature.player.options.PendingMiniPlayerAction
import app.n_zik.android.feature.player.options.QueueLoopType
import app.n_zik.android.feature.listentogether.session.guest.guestLockedAlpha
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.audio.AudioOutputManager
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.utils.playNextIfAvailable
import app.n_zik.android.playback.utils.seekPreviousIfAvailable
import app.n_zik.android.feature.library.playlists.menu.picker.PlaylistsMenu
import app.n_zik.android.feature.player.components.queue.LocalQueueSmartShuffle
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.favoritesIcon
import app.n_zik.android.data.downloads.utils.DOWNLOAD_STATE_ABSENT
import app.n_zik.android.data.settings.autoLoadSongsInQueueKey
import app.n_zik.android.data.settings.discoverKey
import app.n_zik.android.feature.player.components.controls.getDislikedIcon
import app.n_zik.android.data.downloads.utils.getDownloadState
import app.n_zik.android.feature.player.components.controls.getLikedIcon
import app.n_zik.android.feature.player.components.controls.getUnlikedIcon
import app.n_zik.android.app.intents.entry.intent
import app.n_zik.android.core.network.connectivity.isNetworkAvailableComposable
import app.n_zik.android.data.downloads.utils.isStreamingCached
import app.n_zik.android.data.downloads.utils.manageDownload
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.saveLyricsStateKey
import app.n_zik.android.data.settings.saveVisualizerStateKey
import app.n_zik.android.data.settings.showLyricsStateKey
import app.n_zik.android.data.settings.showVisualizerStateKey
import app.n_zik.android.playback.controls.shuffleQueue
import app.n_zik.android.data.settings.visualizerEnabledKey

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalAnimationApi::class, ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalTextApi::class)
@Composable
internal fun MiniPlayerSlotButton(
    button: MiniPlayerButton?,
    likeState: Boolean?,
    controlsColorTextState: State<Color>,
    rotationAngle: Float,
    onLikeClick: () -> Unit,
    onAudioOutputClick: () -> Unit,
    onShowPlayer: () -> Unit,
    mediaItem: MediaItem?,
    context: Context,
    player: Player,
    binder: PlayerServiceModern.Binder?,
    effectRotationEnabled: Boolean,
    isRotated: Boolean,
    onRotatedChange: (Boolean) -> Unit,
    pendingAction: MutableState<PendingMiniPlayerAction?>?,
    navController: NavController?,
    onClosePlayer: () -> Unit
) {
    if (button == null) return
    val controlsColorText = controlsColorTextState.value
    val requestQueue = LocalMiniPlayerQueueRequest.current

    // Listen Together guest lock (spec-listen-together): guests in a room cannot
    // skip tracks or shuffle; play/pause stays available
    val listenTogetherGuestLock by app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
    // Locked controls are also visibly disabled (spec-listen-together-guest-lock-hardening)
    val guestLockAlpha = guestLockedAlpha(listenTogetherGuestLock)
    val skipAvailability by rememberPlayerSkipAvailability(player)


    when (button) {
        MiniPlayerButton.SkipBack -> {
            GlassMiniPlayerIconButton(
                icon = R.drawable.play_skip_back,
                color = controlsColorText,
                contentDescription = stringResource(button.labelRes),
                enabled = !listenTogetherGuestLock && skipAvailability.previous,
                onClick = {
                    if (!listenTogetherGuestLock && player.seekPreviousIfAvailable()) {
                        if (effectRotationEnabled) onRotatedChange(!isRotated)
                    }
                },
                rotationAngle = rotationAngle,
                alpha = if (!listenTogetherGuestLock && skipAvailability.previous) 1f else 0.38f,
            )
        }
        MiniPlayerButton.SkipForward -> {
            GlassMiniPlayerIconButton(
                icon = R.drawable.play_skip_forward,
                color = controlsColorText,
                contentDescription = stringResource(button.labelRes),
                enabled = !listenTogetherGuestLock && skipAvailability.next,
                onClick = {
                    if (!listenTogetherGuestLock && player.playNextIfAvailable()) {
                        if (effectRotationEnabled) onRotatedChange(!isRotated)
                    }
                },
                rotationAngle = rotationAngle,
                alpha = if (!listenTogetherGuestLock && skipAvailability.next) 1f else 0.38f,
            )
        }
        MiniPlayerButton.Shuffle -> {
            val enabled = !listenTogetherGuestLock && skipAvailability.shuffle
            GlassMiniPlayerIconButton(
                contentDescription = stringResource(button.labelRes),
                preserveNativeGeometry = true,
                // Issue #866 (gh-866): app-wide shuffle confirmation flash (shuffle_ok ~1 s).
                icon = shuffleButtonIcon(),
                color = controlsColorText,
                enabled = enabled,
                onClick = {
                    if (enabled && player.shuffleQueue()) {
                        binder?.triggerShuffleOkFlash()
                        if (effectRotationEnabled) onRotatedChange(!isRotated)
                    }
                },
                rotationAngle = rotationAngle,
                alpha = guestLockedAlpha(!enabled)
            )
        }
        MiniPlayerButton.SmartShuffle -> {
            val smartShuffle = LocalQueueSmartShuffle.current.takeIf { LocalThemePreview.current == null }
            GlassMiniPlayerIconButton(
                icon = button.iconRes,
                color = if (smartShuffle?.active == true || smartShuffle?.loading == true) {
                    controlsColorText
                } else colorPalette().textDisabled,
                contentDescription = stringResource(button.labelRes),
                enabled = smartShuffle?.enabled == true && !listenTogetherGuestLock && !smartShuffle.loading,
                onClick = { smartShuffle?.toggle?.invoke() },
                rotationAngle = rotationAngle,
                alpha = guestLockAlpha,
                preserveNativeGeometry = true,
                loading = smartShuffle?.loading == true,
                selected = smartShuffle?.active ?: false,
            )
        }
        MiniPlayerButton.Repeat -> {
            var currentRepeatMode by remember(player) { mutableIntStateOf(player.repeatMode) }
            DisposableEffect(player) {
                val listener = object : Player.Listener {
                    override fun onRepeatModeChanged(repeatMode: Int) { currentRepeatMode = repeatMode }
                }
                player.addListener(listener)
                onDispose { player.removeListener(listener) }
            }
            val queueLoopType = QueueLoopType.from(currentRepeatMode)
            GlassMiniPlayerIconButton(
                contentDescription = stringResource(button.labelRes),
                preserveNativeGeometry = true,
                icon = queueLoopType.iconId,
                color = if (queueLoopType != QueueLoopType.Default) controlsColorText else colorPalette().textDisabled,
                enabled = !listenTogetherGuestLock,
                onClick = {
                    if (!listenTogetherGuestLock) {
                        val next = queueLoopType.next()
                        player.repeatMode = next.type
                        currentRepeatMode = player.repeatMode
                        if (currentRepeatMode == next.type) {
                            if (effectRotationEnabled) onRotatedChange(!isRotated)
                        } else Toaster.e(R.string.common_error_title)
                    }
                },
                rotationAngle = rotationAngle,
                alpha = guestLockAlpha
            )
        }
        MiniPlayerButton.Like -> {
            GlassMiniPlayerIconButton(
                contentDescription = stringResource(button.labelRes),
                preserveNativeGeometry = true,
                icon = when(likeState) {
                    false -> getDislikedIcon()
                    null -> getUnlikedIcon()
                    else -> getLikedIcon()
                },
                color = when(likeState) {
                    false -> colorPalette().red
                    else -> colorPalette().favoritesIcon
                },
                onClick = onLikeClick,
                rotationAngle = rotationAngle
            )
        }
        MiniPlayerButton.AddToPlaylist -> {
            val picker = mediaItem?.let { PlaylistsMenu.forSong(it, navController, onClosePlayer) }
            GlassMiniPlayerIconButton(
                contentDescription = stringResource(button.labelRes),
                preserveNativeGeometry = true,
                icon = button.iconRes,
                color = controlsColorText,
                onClick = {
                    picker?.openMenu()
                    if (effectRotationEnabled) onRotatedChange(!isRotated)
                },
                rotationAngle = rotationAngle
            )
        }
        MiniPlayerButton.Download -> {
            val offlineMode by OfflineMode.rememberEnabled()
            val candidate = mediaItem?.takeUnless { it.isLocal }
            val currentState = candidate?.let { getDownloadState(it.mediaId) } ?: DOWNLOAD_STATE_ABSENT
            val online = candidate != null && !offlineMode && (LocalThemePreview.current != null || isNetworkAvailableComposable())
            val cached = candidate != null && !online && currentState == DOWNLOAD_STATE_ABSENT &&
                isStreamingCached(binder, candidate.mediaId)
            val downloadable = candidate?.takeIf { playerDownloadActionVisible(currentState, offlineMode, cached) }
            val visible = downloadable != null
            val visibility = remember { MutableTransitionState(visible) }.apply { targetState = visible }
            var previousItem by remember { mutableStateOf(downloadable) }
            if (downloadable != null) SideEffect { previousItem = downloadable }
            PlayerChangingAction(visibility) {
                val state = if (downloadable != null) currentState else {
                    previousItem?.let { getDownloadState(it.mediaId) } ?: DOWNLOAD_STATE_ABSENT
                }
                val isDownloaded = state == Download.STATE_COMPLETED
                val enabled = visible && playerDownloadActionEnabled(state, online, canCancelActive = false, cached = cached)
                GlassMiniPlayerIconButton(
                    contentDescription = stringResource(playerDownloadLabelRes(state)),
                    preserveNativeGeometry = true,
                    icon = if (isDownloaded) R.drawable.downloaded else R.drawable.download,
                    color = if (isDownloaded) colorPalette().accent else controlsColorText,
                    enabled = enabled,
                    alpha = if (enabled) 1f else 0.38f,
                    loading = isActivePlayerDownload(state),
                    keepGlyphContrast = true,
                    onClick = {
                        downloadable?.let { manageDownload(context, it, isDownloaded) }
                        if (effectRotationEnabled) onRotatedChange(!isRotated)
                    },
                    rotationAngle = rotationAngle,
                )
            }
        }
        MiniPlayerButton.Share -> {
            val shareItem = mediaItem?.takeUnless { it.isLocal }
            GlassMiniPlayerIconButton(
                contentDescription = stringResource(button.labelRes),
                preserveNativeGeometry = true,
                icon = R.drawable.share_social,
                color = controlsColorText,
                enabled = shareItem != null,
                onClick = {
                    shareItem?.let { item ->
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, "https://music.youtube.com/watch?v=${item.mediaId}")
                        }
                        context.startActivity(Intent.createChooser(intent, null))
                    }
                    if (effectRotationEnabled) onRotatedChange(!isRotated)
                },
                rotationAngle = rotationAngle,
                alpha = if (shareItem != null) 1f else 0.38f,
            )
        }
        MiniPlayerButton.Radio -> {
            val isRadioActive = binder?.isRadioActive == true
            val offlineMode by OfflineMode.rememberEnabled()
            val radioSeed = mediaItem?.takeUnless { offlineMode || it.isLocal }
            val radioAvailable = binder != null && (isRadioActive || radioSeed != null)
            GlassMiniPlayerIconButton(
                contentDescription = stringResource(if (isRadioActive) R.string.radio_action_stop else R.string.radio_action_start),
                preserveNativeGeometry = true,
                // Issue #866 (gh-866): state icon — radio_stop while the radio is active
                // (the state change is the press feedback).
                icon = radioButtonIcon(),
                color = if (isRadioActive) controlsColorText else colorPalette().textDisabled,
                // Guest lock: Radio is a stateful ON/OFF control owned by the host
                // (blocked centrally in NZikRadio.startRadio + grayed here).
                enabled = !listenTogetherGuestLock && radioAvailable,
                onClick = {
                    if (binder?.toggleExplicitRadio { radioSeed } == true && effectRotationEnabled) {
                        onRotatedChange(!isRotated)
                    }
                },
                rotationAngle = rotationAngle,
                alpha = guestLockAlpha
            )
        }
        MiniPlayerButton.AudioOutput -> {
            val context = LocalContext.current
            val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
            val audioOutputManager = remember { AudioOutputManager(context, audioManager) }
            var activeDevice by remember { mutableStateOf(audioOutputManager.getAvailableDevices().firstOrNull { it.isCurrentlyActive }) }

            DisposableEffect(Unit) {
                audioOutputManager.registerDeviceChanges { devices ->
                    activeDevice = devices.firstOrNull { it.isCurrentlyActive }
                }
                onDispose {
                    audioOutputManager.unregisterDeviceChanges()
                }
            }

            val isExternal = (activeDevice != null && activeDevice?.type != AudioDeviceInfo.TYPE_BUILTIN_SPEAKER && activeDevice?.type != AudioDeviceInfo.TYPE_BUILTIN_EARPIECE) || activeDevice?.isCar == true

            val isAudioOutputEnabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
            val finalColor = if (!isAudioOutputEnabled) {
                controlsColorText.copy(alpha = 0.3f)
            } else if (isExternal) {
                colorPalette().accent
            } else {
                controlsColorText
            }

            val outputIcon = when (val icon = activeDevice?.icon.takeIf { isExternal }) {
                is ImageVector -> rememberVectorPainter(icon)
                is Int -> painterResource(icon)
                else -> painterResource(R.drawable.devices)
            }
            GlassMiniPlayerIconButton(
                icon = outputIcon,
                color = finalColor,
                contentDescription = stringResource(button.labelRes),
                onClick = onAudioOutputClick,
                rotationAngle = rotationAngle,
            )
        }
        MiniPlayerButton.SleepTimer -> {
            GlassMiniPlayerIconButton(
                contentDescription = stringResource(button.labelRes),
                preserveNativeGeometry = true,
                icon = R.drawable.sleep,
                color = if (listenTogetherGuestLock) colorPalette().textDisabled else controlsColorText,
                // Guest lock: the sleep timer auto-stops the app — a session-level control,
                // grayed + disabled for a guest (spec-listen-together-guest-lock-hardening).
                enabled = !listenTogetherGuestLock,
                onClick = {
                    if (listenTogetherGuestLock) return@GlassMiniPlayerIconButton
                    pendingAction?.value = PendingMiniPlayerAction.SleepTimer
                    onShowPlayer()
                    if (effectRotationEnabled) onRotatedChange(!isRotated)
                },
                rotationAngle = rotationAngle,
                alpha = guestLockAlpha
            )
        }
        MiniPlayerButton.Lyrics -> {
            var isLyricsActive by LocalIsShowingLyrics.current
            var savedLyricsState by rememberPreference(saveLyricsStateKey, false)
            val shouldRememberLyricsState by rememberPreference(showLyricsStateKey, false)

            GlassMiniPlayerIconButton(
                contentDescription = stringResource(button.labelRes),
                preserveNativeGeometry = true,
                icon = R.drawable.song_lyrics,
                color = if (isLyricsActive) controlsColorText else colorPalette().textDisabled,
                onClick = {
                    if (isLyricsActive) {
                        isLyricsActive = false
                        if (shouldRememberLyricsState) savedLyricsState = false
                    } else {
                        pendingAction?.value = PendingMiniPlayerAction.Lyrics
                        onShowPlayer()
                    }
                    if (effectRotationEnabled) onRotatedChange(!isRotated)
                },
                rotationAngle = rotationAngle
            )
        }
        MiniPlayerButton.Visualizer -> {
            var isVisualizerActive by LocalIsShowingVisualizer.current
            val visualizerEnabled by rememberPreference(visualizerEnabledKey, false)
            var savedVisualizerState by rememberPreference(saveVisualizerStateKey, false)
            val shouldRememberVisualizerState by rememberPreference(showVisualizerStateKey, false)

            GlassMiniPlayerIconButton(
                contentDescription = stringResource(button.labelRes),
                preserveNativeGeometry = true,
                icon = R.drawable.sound_effect,
                enabled = visualizerEnabled,
                color = if (visualizerEnabled && isVisualizerActive) controlsColorText else colorPalette().textDisabled,
                onClick = {
                    if (isVisualizerActive) {
                        isVisualizerActive = false
                        if (shouldRememberVisualizerState) savedVisualizerState = false
                    } else {
                        pendingAction?.value = PendingMiniPlayerAction.Visualizer
                        onShowPlayer()
                    }
                    if (effectRotationEnabled) onRotatedChange(!isRotated)
                },
                rotationAngle = rotationAngle
            )
        }
        MiniPlayerButton.Queue -> {
            GlassMiniPlayerIconButton(
                contentDescription = stringResource(
                    if (LocalEmbeddedQueueMini.current) R.string.common_action_close else button.labelRes
                ),
                preserveNativeGeometry = true,
                icon = R.drawable.reorder,
                color = controlsColorText,
                onClick = {
                    requestQueue?.invoke() ?: navController?.navigate(NavRoutes.queue.name)
                    if (effectRotationEnabled) onRotatedChange(!isRotated)
                },
                rotationAngle = rotationAngle
            )
        }
        MiniPlayerButton.Discover -> {
            val offlineMode by OfflineMode.rememberEnabled()
            if (offlineMode) return
            val discoverIsEnabled by rememberPreference(discoverKey, false)
            val isAutoFillEnabled by rememberPreference(autoLoadSongsInQueueKey, true)
            val isDiscoverClickable = binder != null && (binder.isRadioActive || isAutoFillEnabled)

            GlassMiniPlayerIconButton(
                contentDescription = stringResource(button.labelRes),
                preserveNativeGeometry = true,
                // Issue #866 (gh-866): state icon — discover_stop while discover mode is ON
                // (the state change is the feedback).
                icon = discoverButtonIconRes(discoverIsEnabled),
                color = if (discoverIsEnabled && isDiscoverClickable) controlsColorText else colorPalette().textDisabled,
                // Guest lock: Discover is a stateful ON/OFF control owned by the host
                // (blocked centrally in NZikRadio.toggleDiscover + grayed here).
                enabled = !listenTogetherGuestLock && isDiscoverClickable,
                onClick = {
                    binder?.service?.toggleDiscover()
                    if (effectRotationEnabled) onRotatedChange(!isRotated)
                },
                onLongClick = { Toaster.i(R.string.queue_discover_description) },
                rotationAngle = rotationAngle,
                alpha = (if (isDiscoverClickable) 1f else 0.4f) * guestLockAlpha
            )
        }
        else -> {}
    }
}
