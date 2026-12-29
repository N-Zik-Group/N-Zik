package app.n_zik.android.feature.player.screen.miniplayer

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import app.n_zik.android.LocalIsShowingLyrics
import app.n_zik.android.LocalIsShowingVisualizer
import app.n_zik.android.R
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.app.navigation.policy.LocalMiniPlayerQueueRequest
import app.n_zik.android.core.network.connectivity.isNetworkAvailableComposable
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.downloads.DOWNLOAD_STATE_ABSENT
import app.n_zik.android.data.downloads.getDownloadState
import app.n_zik.android.data.downloads.isStreamingCached
import app.n_zik.android.data.downloads.manageDownload
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.saveLyricsStateKey
import app.n_zik.android.data.settings.saveVisualizerStateKey
import app.n_zik.android.data.settings.showLyricsStateKey
import app.n_zik.android.data.settings.showVisualizerStateKey
import app.n_zik.android.data.settings.visualizerEnabledKey
import app.n_zik.android.design.glass.queue.LocalEmbeddedQueueMini
import app.n_zik.android.design.icons.getDislikedIcon
import app.n_zik.android.design.icons.getLikedIcon
import app.n_zik.android.design.icons.getUnlikedIcon
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.favoritesIcon
import app.n_zik.android.feature.library.playlists.menu.picker.PlaylistsMenu
import app.n_zik.android.feature.listentogether.session.guest.guestLockedAlpha
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock as guestLockState
import app.n_zik.android.feature.player.components.actions.PlayerChangingAction
import app.n_zik.android.feature.player.components.actions.isActivePlayerDownload
import app.n_zik.android.feature.player.components.actions.playerDownloadActionEnabled
import app.n_zik.android.feature.player.components.actions.playerDownloadActionVisible
import app.n_zik.android.feature.player.components.actions.playerDownloadLabelRes
import app.n_zik.android.feature.player.components.miniplayer.GlassMiniPlayerIconButton
import app.n_zik.android.feature.player.options.MiniPlayerButton
import app.n_zik.android.feature.player.options.PendingMiniPlayerAction
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.audio.AudioOutputManager
import app.n_zik.android.playback.services.audio.AudioOutputManager.AudioDevice
import app.n_zik.android.playback.services.isLocal

@androidx.annotation.OptIn(UnstableApi::class)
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
    val rotateIfEnabled: () -> Unit = {
        if (effectRotationEnabled) onRotatedChange(!isRotated)
    }

    when (button) {
        MiniPlayerButton.SkipBack, MiniPlayerButton.SkipForward -> MiniPlayerSkipButton(
            button, controlsColorText, rotationAngle, player, rotateIfEnabled,
        )
        MiniPlayerButton.Shuffle -> MiniPlayerShuffleButton(
            controlsColorText, rotationAngle, player, binder, rotateIfEnabled,
        )
        MiniPlayerButton.SmartShuffle -> MiniPlayerSmartShuffleButton(
            controlsColorText, rotationAngle,
        )
        MiniPlayerButton.Repeat -> MiniPlayerRepeatButton(
            controlsColorText, rotationAngle, player, rotateIfEnabled,
        )
        MiniPlayerButton.Like -> MiniPlayerLikeButton(
            likeState, rotationAngle, onLikeClick,
        )
        MiniPlayerButton.AddToPlaylist -> MiniPlayerAddToPlaylistButton(
            controlsColorText, rotationAngle, mediaItem, navController, onClosePlayer, rotateIfEnabled,
        )
        MiniPlayerButton.Download -> MiniPlayerDownloadButton(
            controlsColorText, rotationAngle, mediaItem, context, binder, rotateIfEnabled,
        )
        MiniPlayerButton.Share -> MiniPlayerShareButton(
            controlsColorText, rotationAngle, mediaItem, context, rotateIfEnabled,
        )
        MiniPlayerButton.Radio -> MiniPlayerRadioButton(
            controlsColorText, rotationAngle, mediaItem, binder, rotateIfEnabled,
        )
        MiniPlayerButton.Discover -> MiniPlayerDiscoverButton(
            controlsColorText, rotationAngle, binder, rotateIfEnabled,
        )
        else -> MiniPlayerPanelButton(
            button, controlsColorText, rotationAngle, pendingAction, navController, onAudioOutputClick, onShowPlayer, rotateIfEnabled,
        )
    }
}

@Composable
private fun MiniPlayerPanelButton(
    button: MiniPlayerButton,
    controlsColorText: Color,
    rotationAngle: Float,
    pendingAction: MutableState<PendingMiniPlayerAction?>?,
    navController: NavController?,
    onAudioOutputClick: () -> Unit,
    onShowPlayer: () -> Unit,
    rotateIfEnabled: () -> Unit,
) {
    when (button) {
        MiniPlayerButton.AudioOutput -> MiniPlayerAudioOutput(controlsColorText, rotationAngle, onAudioOutputClick)
        MiniPlayerButton.SleepTimer -> MiniPlayerSleepTimerButton(
            controlsColorText, rotationAngle, pendingAction, onShowPlayer, rotateIfEnabled,
        )
        MiniPlayerButton.Lyrics -> MiniPlayerLyricsButton(
            controlsColorText, rotationAngle, pendingAction, onShowPlayer, rotateIfEnabled,
        )
        MiniPlayerButton.Visualizer -> MiniPlayerVisualizerButton(
            controlsColorText, rotationAngle, pendingAction, onShowPlayer, rotateIfEnabled,
        )
        MiniPlayerButton.Queue -> MiniPlayerQueueButton(
            controlsColorText, rotationAngle, navController, rotateIfEnabled,
        )
        else -> Unit
    }
}

@Composable
private fun MiniPlayerLikeButton(
    likeState: Boolean?,
    rotationAngle: Float,
    onLikeClick: () -> Unit,
) {
    GlassMiniPlayerIconButton(
        contentDescription = stringResource(MiniPlayerButton.Like.labelRes),
        preserveNativeGeometry = true,
        icon = when (likeState) {
            false -> getDislikedIcon()
            null -> getUnlikedIcon()
            else -> getLikedIcon()
        },
        color = when (likeState) {
            false -> colorPalette().red
            else -> colorPalette().favoritesIcon
        },
        onClick = onLikeClick,
        rotationAngle = rotationAngle
    )
}

@Composable
private fun MiniPlayerAddToPlaylistButton(
    controlsColorText: Color,
    rotationAngle: Float,
    mediaItem: MediaItem?,
    navController: NavController?,
    onClosePlayer: () -> Unit,
    rotateIfEnabled: () -> Unit,
) {
    val picker = mediaItem?.let { PlaylistsMenu.forSong(it, navController, onClosePlayer) }
    GlassMiniPlayerIconButton(
        contentDescription = stringResource(MiniPlayerButton.AddToPlaylist.labelRes),
        preserveNativeGeometry = true,
        icon = MiniPlayerButton.AddToPlaylist.iconRes,
        color = controlsColorText,
        onClick = {
            picker?.openMenu()
            rotateIfEnabled()
        },
        rotationAngle = rotationAngle
    )
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun MiniPlayerDownloadButton(
    controlsColorText: Color,
    rotationAngle: Float,
    mediaItem: MediaItem?,
    context: Context,
    binder: PlayerServiceModern.Binder?,
    rotateIfEnabled: () -> Unit,
) {
    val offlineMode by OfflineMode.rememberEnabled()
    val candidate = mediaItem?.takeUnless { it.isLocal }
    val currentState = candidate?.let { getDownloadState(it.mediaId) } ?: DOWNLOAD_STATE_ABSENT
    val online = candidate != null && !offlineMode &&
        (LocalThemePreview.current != null || isNetworkAvailableComposable())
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
        MiniPlayerDownloadIcon(
            controlsColorText, rotationAngle, state, visible, online, cached,
            onClick = { isDownloaded ->
                downloadable?.let { manageDownload(context, it, isDownloaded) }
                rotateIfEnabled()
            },
        )
    }
}

@Composable
private fun MiniPlayerDownloadIcon(
    controlsColorText: Color,
    rotationAngle: Float,
    state: Int,
    visible: Boolean,
    online: Boolean,
    cached: Boolean,
    onClick: (Boolean) -> Unit,
) {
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
        onClick = { onClick(isDownloaded) },
        rotationAngle = rotationAngle,
    )
}

@Composable
private fun MiniPlayerShareButton(
    controlsColorText: Color,
    rotationAngle: Float,
    mediaItem: MediaItem?,
    context: Context,
    rotateIfEnabled: () -> Unit,
) {
    val shareItem = mediaItem?.takeUnless { it.isLocal }
    GlassMiniPlayerIconButton(
        contentDescription = stringResource(MiniPlayerButton.Share.labelRes),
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
            rotateIfEnabled()
        },
        rotationAngle = rotationAngle,
        alpha = if (shareItem != null) 1f else 0.38f,
    )
}

@Composable
private fun MiniPlayerSleepTimerButton(
    controlsColorText: Color,
    rotationAngle: Float,
    pendingAction: MutableState<PendingMiniPlayerAction?>?,
    onShowPlayer: () -> Unit,
    rotateIfEnabled: () -> Unit,
) {
    val listenTogetherGuestLock by guestLockState
    val guestLockAlpha = guestLockedAlpha(listenTogetherGuestLock)
    GlassMiniPlayerIconButton(
        contentDescription = stringResource(MiniPlayerButton.SleepTimer.labelRes),
        preserveNativeGeometry = true,
        icon = R.drawable.sleep,
        color = if (listenTogetherGuestLock) colorPalette().textDisabled else controlsColorText,
        // A sleep timer stops playback for the whole room.
        enabled = !listenTogetherGuestLock,
        onClick = {
            if (listenTogetherGuestLock) return@GlassMiniPlayerIconButton
            pendingAction?.value = PendingMiniPlayerAction.SleepTimer
            onShowPlayer()
            rotateIfEnabled()
        },
        rotationAngle = rotationAngle,
        alpha = guestLockAlpha
    )
}

@Composable
private fun MiniPlayerLyricsButton(
    controlsColorText: Color,
    rotationAngle: Float,
    pendingAction: MutableState<PendingMiniPlayerAction?>?,
    onShowPlayer: () -> Unit,
    rotateIfEnabled: () -> Unit,
) {
    var isLyricsActive by LocalIsShowingLyrics.current
    var savedLyricsState by rememberPreference(saveLyricsStateKey, false)
    val shouldRememberLyricsState by rememberPreference(showLyricsStateKey, false)

    GlassMiniPlayerIconButton(
        contentDescription = stringResource(MiniPlayerButton.Lyrics.labelRes),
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
            rotateIfEnabled()
        },
        rotationAngle = rotationAngle
    )
}

@Composable
private fun MiniPlayerVisualizerButton(
    controlsColorText: Color,
    rotationAngle: Float,
    pendingAction: MutableState<PendingMiniPlayerAction?>?,
    onShowPlayer: () -> Unit,
    rotateIfEnabled: () -> Unit,
) {
    var isVisualizerActive by LocalIsShowingVisualizer.current
    val visualizerEnabled by rememberPreference(visualizerEnabledKey, false)
    var savedVisualizerState by rememberPreference(saveVisualizerStateKey, false)
    val shouldRememberVisualizerState by rememberPreference(showVisualizerStateKey, false)

    GlassMiniPlayerIconButton(
        contentDescription = stringResource(MiniPlayerButton.Visualizer.labelRes),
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
            rotateIfEnabled()
        },
        rotationAngle = rotationAngle
    )
}

@Composable
private fun MiniPlayerQueueButton(
    controlsColorText: Color,
    rotationAngle: Float,
    navController: NavController?,
    rotateIfEnabled: () -> Unit,
) {
    val requestQueue = LocalMiniPlayerQueueRequest.current
    GlassMiniPlayerIconButton(
        contentDescription = stringResource(
            if (LocalEmbeddedQueueMini.current) R.string.common_action_close else MiniPlayerButton.Queue.labelRes
        ),
        preserveNativeGeometry = true,
        icon = R.drawable.reorder,
        color = controlsColorText,
        onClick = {
            requestQueue?.invoke() ?: navController?.navigate(NavRoutes.queue.name)
            rotateIfEnabled()
        },
        rotationAngle = rotationAngle
    )
}

/** A car can use a built-in endpoint. Only the first active route drives the button. */
internal fun List<AudioDevice>.miniPlayerExternalOutput(): AudioDevice? {
    val active = firstOrNull { it.isCurrentlyActive } ?: return null
    return active.takeIf {
        it.isCar || it.type != AudioDeviceInfo.TYPE_BUILTIN_SPEAKER && it.type != AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
    }
}

@Composable
private fun MiniPlayerAudioOutput(
    controlsColor: Color,
    rotationAngle: Float,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val manager = remember(context) {
        AudioOutputManager(context, context.getSystemService(Context.AUDIO_SERVICE) as AudioManager)
    }
    var external by remember(manager) { mutableStateOf(manager.getAvailableDevices().miniPlayerExternalOutput()) }
    DisposableEffect(manager) {
        manager.registerDeviceChanges { external = it.miniPlayerExternalOutput() }
        onDispose { manager.unregisterDeviceChanges() }
    }

    val device = external
    val color = when {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q -> controlsColor.copy(alpha = 0.3f)
        device != null -> colorPalette().accent
        else -> controlsColor
    }
    val painter = when (val icon = device?.icon) {
        is ImageVector -> rememberVectorPainter(icon)
        is Int -> painterResource(icon)
        else -> painterResource(R.drawable.devices)
    }
    GlassMiniPlayerIconButton(
        icon = painter,
        color = color,
        contentDescription = stringResource(MiniPlayerButton.AudioOutput.labelRes),
        onClick = onClick,
        rotationAngle = rotationAngle,
    )
}
