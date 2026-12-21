package app.n_zik.android.ui.screens.player.miniplayer

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import app.n_zik.android.R
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.player.controls.playButtonNativeColor
import app.n_zik.android.components.player.miniplayer.GlassMiniPlayerPlayPauseButton
import app.n_zik.android.components.player.miniplayer.miniPlayerPlayPauseGlyphColor
import app.n_zik.android.components.theme.LocalNativeSurfaceMix
import app.n_zik.android.components.ui.toolbar.ToolbarGlyph
import app.n_zik.android.enums.appearance.ColorPaletteMode
import app.n_zik.android.enums.appearance.ColorPaletteName
import app.n_zik.android.enums.player.MiniPlayerButton
import app.n_zik.android.enums.player.PendingMiniPlayerAction
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.ui.styling.colorPalette

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MiniPlayerActionRail(
    activeButtons: List<MiniPlayerButton>,
    controlsSpacing: Arrangement.Horizontal,
    modifier: Modifier,
    shouldBePlaying: Boolean,
    isBuffering: Boolean,
    colorPaletteName: ColorPaletteName,
    colorPaletteMode: ColorPaletteMode,
    glass: GlassSettings,
    rotationAngle: Float,
    likeState: Boolean?,
    controlsColorTextState: State<Color>,
    onTogglePlayback: () -> Unit,
    onLikeClick: () -> Unit,
    onAudioOutputClick: () -> Unit,
    showPlayer: () -> Unit,
    mediaItem: MediaItem?,
    context: Context,
    player: Player,
    binder: PlayerServiceModern.Binder?,
    effectRotationEnabled: Boolean,
    isRotated: Boolean,
    onRotatedChange: (Boolean) -> Unit,
    pendingAction: MutableState<PendingMiniPlayerAction?>?,
    navController: NavController?,
    hidePlayer: () -> Unit,
) {
    MiniPlayerActionRow(horizontalArrangement = controlsSpacing, modifier = modifier) {
        for (button in activeButtons) key(button) {
            if (button == MiniPlayerButton.PlayPause) {
                GlassMiniPlayerPlayPauseButton(
                    onClick = onTogglePlayback,
                    backgroundColor = playButtonNativeColor(
                        colorPaletteName, colorPalette().background2, colorPaletteMode,
                        blackCoverage = LocalNativeSurfaceMix.current?.transportBlack,
                    ),
                    contentDescription = stringResource(
                        if (shouldBePlaying) R.string.player_notification_pause else R.string.player_action_play,
                    ),
                    settings = glass,
                ) {
                    if (isBuffering && shouldBePlaying) {
                        CircularWavyProgressIndicator(
                            color = colorPalette().accent,
                            trackColor = colorPalette().text,
                            modifier = Modifier
                                .rotate(rotationAngle)
                                .align(Alignment.Center)
                                .size(24.dp),
                            stroke = Stroke(width = with(LocalDensity.current) { 2.dp.toPx() }),
                            trackStroke = Stroke(width = with(LocalDensity.current) { 2.dp.toPx() })
                        )
                    } else {
                        ToolbarGlyph(
                            painter = painterResource(if (shouldBePlaying) R.drawable.pause else R.drawable.play),
                            contentDescription = null,
                            tint = miniPlayerPlayPauseGlyphColor(glass, controlsColorTextState.value),
                            modifier = Modifier
                                .rotate(rotationAngle)
                                .align(Alignment.Center)
                                .size(24.dp)
                        )
                    }
                }
            } else {
                MiniPlayerSlotButton(
                    button = button,
                    likeState = likeState,
                    controlsColorTextState = controlsColorTextState,
                    rotationAngle = rotationAngle,
                    onLikeClick = onLikeClick,
                    onAudioOutputClick = onAudioOutputClick,
                    onShowPlayer = showPlayer,
                    mediaItem = mediaItem,
                    context = context,
                    player = player,
                    binder = binder,
                    effectRotationEnabled = effectRotationEnabled,
                    isRotated = isRotated,
                    onRotatedChange = onRotatedChange,
                    pendingAction = pendingAction,
                    navController = navController,
                    onClosePlayer = hidePlayer
                )
            }
        }
    }
}
