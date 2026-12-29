@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.n_zik.android.feature.player.screen.components.controls

import androidx.annotation.OptIn as AndroidOptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

import app.n_zik.android.R
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.data.settings.colorPaletteNameKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.buttons.text.CustomElevatedButton
import app.n_zik.android.design.glass.material.surfaces.TextContrast
import app.n_zik.android.design.glass.material.surfaces.playerControlGlyphColor
import app.n_zik.android.design.glass.material.surfaces.surfaceGlyphColor
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassScope
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.inScope
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.icons.nativeControlIndication
import app.n_zik.android.design.layout.modifiers.doubleShadowDrop
import app.n_zik.android.design.state.saveable.TolerantBoolStateSaver
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.theme.LocalNativeSurfaceMix
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.design.toolbar.toolbarInformation
import app.n_zik.android.feature.player.components.artwork.playerTransportGlyph
import app.n_zik.android.feature.player.components.artwork.playerTransportPlate
import app.n_zik.android.feature.player.components.background.LocalPlayerArtworkUnderControls
import app.n_zik.android.feature.player.components.background.rememberPlayerControlBackdrop
import app.n_zik.android.feature.player.components.controls.PlayerTransportControlMotion
import app.n_zik.android.feature.player.components.controls.playButtonNativeColor
import app.n_zik.android.feature.player.components.controls.playerTransportAction
import app.n_zik.android.feature.player.components.controls.playerTransportFeedback
import app.n_zik.android.feature.player.components.controls.playerTransportIndication
import app.n_zik.android.feature.player.components.controls.playerTransportNativeFill
import app.n_zik.android.feature.player.components.controls.playerTransportOuterShadow
import app.n_zik.android.feature.player.components.controls.playerTransportPlayShape
import app.n_zik.android.feature.player.components.controls.playerTransportSurface
import app.n_zik.android.feature.player.options.PlayerPlayButtonType
import app.n_zik.android.playback.services.PlayerServiceModern

/** Renders Modern transport controls with the selected play-button style. */
@AndroidOptIn(UnstableApi::class)
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ControlsModern(
    player: Player,
    binder: PlayerServiceModern.Binder?,
    playbackSpeed: Float,
    shouldBePlaying: Boolean,
    isBuffering: Boolean,
    playerPlayButtonType: PlayerPlayButtonType,
    onShowSpeedPlayerDialog: () -> Unit,
    dynamicColorPalette: ColorPalette
) {
    val previousInteraction = remember { MutableInteractionSource() }
    val playInteraction = remember { MutableInteractionSource() }
    val nextInteraction = remember { MutableInteractionSource() }
    val transportSettings = rememberGlassSettings(GlassScope.PlayerTransport).inScope(GlassScope.PlayerTransport)
    val transportGlass = transportSettings.usesGlassMaterial(GlassArea.ActionButtons)
    val transportFilm = colorPalette().background2.copy(0.95f)
    val colorPaletteName by rememberPreference(colorPaletteNameKey, ColorPaletteName.Dynamic)
    val colorPaletteMode by rememberPreference(colorPaletteModeKey, ColorPaletteMode.Dark)
    val playFilm = playButtonNativeColor(colorPaletteName, transportFilm, colorPaletteMode,
        blackCoverage = LocalNativeSurfaceMix.current?.transportBlack)
    val transportPlate = playerTransportPlate(transportSettings, playFilm)
    val playDecisionFilm = if (playerPlayButtonType == PlayerPlayButtonType.Disabled) Color.Transparent else transportPlate
    val (measurePlayGlyph, playBackdrop) = rememberPlayerControlBackdrop(
        transportSettings.enabled || LocalPlayerArtworkUnderControls.current, playDecisionFilm,
    )
    val controlsColorText = transportControlColor(dynamicColorPalette)
    val isRotated = rememberSaveable(saver = TolerantBoolStateSaver("modern.controls.isRotated")) { mutableStateOf(false) }
    val rotationAngle by animateFloatAsState(
        targetValue = if (isRotated.value) 360F else 0f,
        animationSpec = tween(durationMillis = 200), label = ""
    )
    val actions = transportControlActions(player, binder, shouldBePlaying, isRotated, onShowSpeedPlayerDialog)
    val previousEnabled = actions.previousEnabled
    val nextEnabled = actions.nextEnabled
    val previousLabel = stringResource(R.string.player_action_previous)
    val playPauseLabel = stringResource(
        if (shouldBePlaying) R.string.player_notification_pause else R.string.player_action_play,
    )
    val nextLabel = stringResource(R.string.player_action_next)

    if (playerPlayButtonType != PlayerPlayButtonType.Disabled) {
        ModernSkipButton(
            previousEnabled, previousLabel, R.drawable.play_skip_back, rotationAngle,
            transportFilm, transportSettings, transportGlass, controlsColorText,
        ) { actions.skip(false) }

        if (playerPlayButtonType == PlayerPlayButtonType.CircularRibbed) {
            val playShape = playerTransportPlayShape(playerPlayButtonType, rotationAngle)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .playerTransportAction(playPauseLabel)
                    .playerTransportFeedback(playInteraction, playShape)
                    .clip(playShape)
                    .combinedClickable(
                        indication = playerTransportIndication(nativeControlIndication()),
                        interactionSource = playInteraction,
                        onClick = actions.togglePlayback,
                        onLongClick = actions.showSpeedDialog
                    )
            ) {
                ModernRibbedPlayContent(
                    transportGlass = transportGlass,
                    playFilm = playFilm,
                    transportSettings = transportSettings,
                    playerPlayButtonType = playerPlayButtonType,
                    rotationAngle = { rotationAngle },
                    isBuffering = isBuffering,
                    shouldBePlaying = shouldBePlaying,
                    transportPlate = transportPlate,
                    playBackdrop = playBackdrop,
                    controlsColorText = controlsColorText,
                    measurePlayGlyph = measurePlayGlyph,
                )
            }
        } else {
            CustomElevatedButton(
                glassTransport = true,
                backgroundColor = playerTransportNativeFill(playFilm, transportSettings),
                onClick = actions.togglePlayback,
                onLongClick = actions.showSpeedDialog,
                modifier = Modifier
                    .modernTransportShadow(transportGlass)
                    .clip(uiRoundnessShape())
                    .playerTransportAction(playPauseLabel)
                    .width(playerPlayButtonType.width.dp)
                    .height(playerPlayButtonType.height.dp)
                    .playerTransportSurface(playFilm, settings = transportSettings, drawShadow = false)
            ) {
                TransportPlayGlyph(
                    isBuffering, shouldBePlaying, transportPlate, playBackdrop, measurePlayGlyph,
                    size = 30.dp,
                    rotationAngle = { rotationAngle },
                ) {
                    playerControlGlyphColor(controlsColorText, transportPlate, measuredBackdrop = playBackdrop)
                }

                TransportSpeedLabel(playbackSpeed, transportPlate, playerPlayButtonType)
            }
        }

        ModernSkipButton(
            nextEnabled, nextLabel, R.drawable.play_skip_forward, rotationAngle,
            transportFilm, transportSettings, transportGlass, controlsColorText,
        ) { actions.skip(true) }
    } else {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier
                .fillMaxWidth()
        ) {
            ModernBareSkip(
                previousInteraction, previousEnabled, previousLabel, R.drawable.play_skip_back,
                controlsColorText, rotationAngle,
            ) { actions.skip(false) }

            PlayerTransportControlMotion(playInteraction, modifier = Modifier) {
                val playIcon = if (shouldBePlaying) R.drawable.pause else R.drawable.play
                Icon(
                    painter = painterResource(playIcon),
                    contentDescription = null,
                    modifier = Modifier
                        .offset(x = 0.dp, y = 0.dp)
                        .blur(7.dp)
                        .size(54.dp)
                        .rotate(rotationAngle),
                    tint = Color.Black
                )
                Image(
                    painter = painterResource(playIcon),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(playerControlGlyphColor(controlsColorText, measuredBackdrop = playBackdrop)),
                    modifier = Modifier
                        .rotate(rotationAngle)
                        .size(44.dp)
                        .align(Alignment.Center)
                        .then(measurePlayGlyph)
                        .playerTransportAction(playPauseLabel)
                        .playerTransportFeedback(playInteraction, enabled = true)
                        .clip(uiRoundnessShape()).combinedClickable(
                            interactionSource = playInteraction,
                            indication = null,
                            onClick = actions.togglePlayback,
                            onLongClick = actions.showSpeedDialog
                        )
                )
            }

            ModernBareSkip(
                nextInteraction, nextEnabled, nextLabel, R.drawable.play_skip_forward,
                controlsColorText, rotationAngle,
            ) { actions.skip(true) }
        }
    }
}

@Composable
private fun Modifier.modernTransportShadow(transportGlass: Boolean): Modifier = then(
    if (transportGlass) Modifier.playerTransportOuterShadow()
    else Modifier.doubleShadowDrop(uiRoundnessShape(), 4.dp, 8.dp),
)

@Composable
private fun ModernSkipButton(
    enabled: Boolean,
    label: String,
    icon: Int,
    rotationAngle: Float,
    transportFilm: Color,
    transportSettings: GlassSettings,
    transportGlass: Boolean,
    controlsColorText: Color,
    onClick: () -> Unit,
) {
  CustomElevatedButton(
      glassTransport = true,
      enabled = enabled,
      onLongClick = toolbarInformation(label),
      backgroundColor = playerTransportNativeFill(transportFilm, transportSettings),
      onClick = onClick,
      modifier = Modifier
          .size(55.dp)
          .modernTransportShadow(transportGlass)
          .clip(uiRoundnessShape())
          .playerTransportAction(label)
          .alpha(if (enabled) 1f else 0.38f)
          .playerTransportSurface(transportFilm, settings = transportSettings, drawShadow = false)
  ) {
      Image(
          painter = painterResource(icon),
          contentDescription = null,
          colorFilter = ColorFilter.tint(playerTransportGlyph(controlsColorText, transportSettings, transportFilm, enabled = enabled)),
          modifier = Modifier
              .padding(10.dp)
              .size(26.dp)
              .rotate(rotationAngle)
      )
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ModernBareSkip(
    interaction: MutableInteractionSource,
    enabled: Boolean,
    label: String,
    icon: Int,
    controlsColorText: Color,
    rotationAngle: Float,
    onClick: () -> Unit,
) {
  PlayerTransportControlMotion(interaction, modifier = Modifier.alpha(if (enabled) 1f else 0.38f), enabled = enabled)
  {
      Icon(
          painter = painterResource(icon),
          contentDescription = null,
          modifier = Modifier
              .offset(x = 8.dp, y = 8.dp)
              .blur(4.dp)
              .size(38.dp)
              .rotate(rotationAngle),
          tint = Color.Black
      )
      Image(
          painter = painterResource(icon),
          contentDescription = null,
          colorFilter = ColorFilter.tint(playerControlGlyphColor(controlsColorText, enabled = enabled)),
          modifier = Modifier
              .padding(10.dp)
              .size(34.dp)
              .rotate(rotationAngle)
              .playerTransportAction(label)
              .playerTransportFeedback(interaction, enabled = enabled)
              .clip(uiRoundnessShape()).combinedClickable(
                  interactionSource = interaction,
                  indication = null,
                  enabled = enabled,
                  onClick = onClick,
                  onLongClick = toolbarInformation(label),
                  onLongClickLabel = label,
              )
      )
  }
}
@Composable
internal fun BoxScope.TransportSpeedLabel(
    playbackSpeed: Float,
    transportPlate: Color,
    playerPlayButtonType: PlayerPlayButtonType,
) {
    if (playbackSpeed != 1f) Box(Modifier.align(Alignment.BottomCenter)) {
        BasicText(
            text = stringResource(R.string.player_playback_speed_value, playbackSpeed),
            style = TextStyle(
                color = surfaceGlyphColor(colorPalette().text, transportPlate, TextContrast),
                fontStyle = typography().xxxs.semiBold.fontStyle,
                fontSize = typography().xxxs.semiBold.fontSize
            ),
            maxLines = 1,
            modifier = Modifier
                .padding(bottom = if (playerPlayButtonType != PlayerPlayButtonType.CircularRibbed) 5.dp else 15.dp)
        )
    }
}
