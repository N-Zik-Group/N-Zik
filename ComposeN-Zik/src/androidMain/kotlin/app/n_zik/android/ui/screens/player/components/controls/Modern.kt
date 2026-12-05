@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.n_zik.android.ui.screens.player.components.controls

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

import app.n_zik.android.colorPalette
import app.n_zik.android.components.glass.GlassArea
import app.n_zik.android.components.glass.GlassScope
import app.n_zik.android.components.glass.inScope
import app.n_zik.android.components.glass.playerControlGlyphColor
import app.n_zik.android.components.glass.rememberGlassSettings
import app.n_zik.android.components.glass.surfaceGlyphColor
import app.n_zik.android.components.glass.surfaceProgressTrackColor
import app.n_zik.android.components.glass.surfaceSourcePalette
import app.n_zik.android.components.glass.TextContrast
import app.n_zik.android.components.glass.usesGlassMaterial
import app.n_zik.android.components.player.LocalCarouselButtonNavigation
import app.n_zik.android.components.player.LocalPlayerArtworkUnderControls
import app.n_zik.android.components.player.monochromeControlsColor
import app.n_zik.android.components.player.playButtonNativeColor
import app.n_zik.android.components.player.playerTransportAction
import app.n_zik.android.components.player.PlayerTransportControlMotion
import app.n_zik.android.components.player.playerTransportFeedback
import app.n_zik.android.components.player.playerTransportGlyph
import app.n_zik.android.components.player.playerTransportIndication
import app.n_zik.android.components.player.playerTransportNativeFill
import app.n_zik.android.components.player.playerTransportOuterShadow
import app.n_zik.android.components.player.playerTransportPlate
import app.n_zik.android.components.player.playerTransportPlayShape
import app.n_zik.android.components.player.PlayerTransportRibbedSurface
import app.n_zik.android.components.player.playerTransportSurface
import app.n_zik.android.components.player.rememberPlayerControlBackdrop
import app.n_zik.android.components.player.rememberPlayerSkipAvailability
import app.n_zik.android.components.theme.LocalNativeSurfaceMix
import app.n_zik.android.components.ui.nativeControlIndication
import app.n_zik.android.components.ui.toolbarInformation
import app.n_zik.android.enums.ColorPaletteMode
import app.n_zik.android.enums.ColorPaletteName
import app.n_zik.android.enums.PlayerControlsColors
import app.n_zik.android.enums.PlayerPlayButtonType
import app.n_zik.android.listentogether.guestLockedAlpha
import app.n_zik.android.listentogether.ListenTogetherGuestGuardPlayer
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.utils.handleTransportPrevious
import app.n_zik.android.playback.utils.playNextIfAvailable
import app.n_zik.android.R
import app.n_zik.android.typography
import app.n_zik.android.ui.components.themed.CustomElevatedButton
import app.n_zik.android.ui.saveable.TolerantBoolStateSaver
import app.n_zik.android.ui.styling.ColorPalette
import app.n_zik.android.uiRoundnessShape
import app.n_zik.android.utils.colorPaletteModeKey
import app.n_zik.android.utils.colorPaletteNameKey
import app.n_zik.android.utils.doubleShadowDrop
import app.n_zik.android.utils.dropShadow
import app.n_zik.android.utils.effectRotationKey
import app.n_zik.android.utils.jumpPreviousKey
import app.n_zik.android.utils.playerControlsColorsKey
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.semiBold

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ControlsModern(
    player: Player,
    binder: PlayerServiceModern.Binder?,
    position: () -> Long,
    playbackSpeed: Float,
    shouldBePlaying: Boolean,
    isBuffering: Boolean,
    playerPlayButtonType: PlayerPlayButtonType,
    isGradientBackgroundEnabled: Boolean,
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
    val playerControlsColors by rememberPreference(playerControlsColorsKey, PlayerControlsColors.Monochrome)
    val controlsColorText = when (playerControlsColors) {
        PlayerControlsColors.Cover -> dynamicColorPalette.accent
        // Monochrome follows the effective palette tone, not a hardcoded white
        // (spec-achromatic-ramp-luminance-cap)
        PlayerControlsColors.Monochrome -> monochromeControlsColor(surfaceSourcePalette())
        else -> colorPalette().accent
    }
    val controlsColorAccent = when (playerControlsColors) {
        PlayerControlsColors.Cover -> dynamicColorPalette.accent
        // Monochrome follows the effective palette tone, not a hardcoded white
        // (spec-achromatic-ramp-luminance-cap)
        PlayerControlsColors.Monochrome -> monochromeControlsColor(surfaceSourcePalette())
        else -> colorPalette().accent
    }
    var effectRotationEnabled by rememberPreference(effectRotationKey, false)
    // Issue #881 (gh-881): tolerant saver (spec M5).
    var isRotated by rememberSaveable(saver = TolerantBoolStateSaver("modern.controls.isRotated")) { mutableStateOf(false) }
    val rotationAngle by animateFloatAsState(
        targetValue = if (isRotated) 360F else 0f,
        animationSpec = tween(durationMillis = 200), label = ""
    )
    val jumpPrevious by rememberPreference(jumpPreviousKey, "3")
    // Listen Together guest lock (spec-listen-together): guests in a room cannot
    // skip tracks; play/pause stays available.

    // Locked controls are also visibly disabled (spec-listen-together-guest-lock-hardening).
    val listenTogetherGuestLock by app.n_zik.android.listentogether.listenTogetherGuestLock
    val context = LocalContext.current
    val guestLockAlpha = guestLockedAlpha(listenTogetherGuestLock)
    val skipAvailability by rememberPlayerSkipAvailability(player)
    val previousEnabled = !listenTogetherGuestLock && skipAvailability.previous
    val nextEnabled = !listenTogetherGuestLock && skipAvailability.next
    val carouselNavigation = LocalCarouselButtonNavigation.current
    val previousLabel = stringResource(R.string.player_action_previous)
    val playPauseLabel = stringResource(
        if (shouldBePlaying) R.string.player_notification_pause else R.string.player_action_play,
    )
    val nextLabel = stringResource(R.string.player_action_next)

  if (playerPlayButtonType != PlayerPlayButtonType.Disabled) {
      CustomElevatedButton(
          glassTransport = true,
          enabled = previousEnabled,
          onLongClick = toolbarInformation(previousLabel),
          backgroundColor = playerTransportNativeFill(transportFilm, transportSettings),
          onClick = {
              if (previousEnabled && player.handleTransportPrevious(jumpPrevious, carouselNavigation)) {
                  if (effectRotationEnabled) isRotated = !isRotated
              }
          },
          modifier = Modifier
              .size(55.dp)
              .then(if (transportGlass) Modifier.playerTransportOuterShadow() else Modifier.doubleShadowDrop(uiRoundnessShape(), 4.dp, 8.dp))
              .clip(uiRoundnessShape())
              .playerTransportAction(previousLabel)
              .alpha(if (previousEnabled) 1f else 0.38f)
              .playerTransportSurface(transportFilm, settings = transportSettings, drawShadow = false)
      ) {
          Image(
              painter = painterResource(R.drawable.play_skip_back),
              contentDescription = null,
              colorFilter = ColorFilter.tint(playerTransportGlyph(controlsColorText, transportSettings, transportFilm, enabled = previousEnabled)),
              modifier = Modifier
                  .padding(10.dp)
                  .size(26.dp)
                  .rotate(rotationAngle)
          )
      }

      if (playerPlayButtonType == PlayerPlayButtonType.CircularRibbed){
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
                     onClick = {
                         if (shouldBePlaying) {
                             if (binder == null) player.pause() else binder.gracefulPause()
                         } else {
                             if (binder == null) player.play() else binder.gracefulPlay()
                         }
                         if (effectRotationEnabled) isRotated = !isRotated
                     },
                     // Speed dialog is a playback control: a locked guest gets the shared
                     // blocked toast instead of a silent no-op (the play button stays)
                     onLongClick = {
                         if (listenTogetherGuestLock) ListenTogetherGuestGuardPlayer.reportUiBlockedOp(context)
                         else onShowSpeedPlayerDialog()
                     }
                 )


          ) {
              if (transportGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                  Spacer(Modifier.size(115.dp))
              }
              if (!transportGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S){
                  Icon(
                      painter = painterResource(R.drawable.a13shape),
                      contentDescription = null,
                      modifier = Modifier
                          .offset(x = (0).dp, y = (0).dp)
                          .blur(7.dp)
                          .size(115.dp)
                          .rotate(rotationAngle),
                      tint = Color.Black.copy(0.75f)
                  )
              }
              if (!PlayerTransportRibbedSurface(playFilm,
                      Modifier.rotate(rotationAngle), transportSettings)) Image(
                  painter = painterResource(R.drawable.a13shape),
                  colorFilter = ColorFilter.tint(playFilm),
                  modifier = Modifier
                      .rotate(rotationAngle)
                      .dropShadow(
                          playerTransportPlayShape(playerPlayButtonType),
                          if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) Color.Black.copy(0.75f) else Color.Transparent,
                          6.dp,
                          0.dp,
                          0.dp,
                          0.dp
                      )
                      .size(100.dp),
                  contentDescription = null,
                  contentScale = ContentScale.Fit
              )

              if (isBuffering && shouldBePlaying) {
                  val arc = if (playBackdrop == null) surfaceGlyphColor(colorPalette().accent, transportPlate)
                      else playerControlGlyphColor(colorPalette().accent, transportPlate, measuredBackdrop = playBackdrop)
                  val track = if (playBackdrop == null) surfaceGlyphColor(colorPalette().text, transportPlate)
                      else playerControlGlyphColor(colorPalette().text, transportPlate, measuredBackdrop = playBackdrop)
                  CircularWavyProgressIndicator(
                      color = arc,
                      trackColor = surfaceProgressTrackColor(arc, track, transportPlate),
                      modifier = Modifier
                          .align(Alignment.Center)
                          .size(30.dp)
                          .then(measurePlayGlyph),
                      stroke = Stroke(width = with(LocalDensity.current) { 4.dp.toPx() }),
                      trackStroke = Stroke(width = with(LocalDensity.current) { 4.dp.toPx() })
                  )
              } else {
                  Image(
                      painter = painterResource(if (shouldBePlaying) R.drawable.pause else R.drawable.play),
                      contentDescription = null,
                      colorFilter = ColorFilter.tint(playerControlGlyphColor(controlsColorText, transportPlate, measuredBackdrop = playBackdrop)),
                      modifier = Modifier
                          .rotate(rotationAngle)
                          .align(Alignment.Center)
                          .size(30.dp)
                          .then(measurePlayGlyph)
                  )
              }
          }
      }
      else {
          CustomElevatedButton(
          glassTransport = true,
              backgroundColor = playerTransportNativeFill(playFilm, transportSettings),
              onClick = {
                  if (shouldBePlaying) {
                      if (binder == null) player.pause() else binder.gracefulPause()
                  } else {
                      if (binder == null) player.play() else binder.gracefulPlay()
                  }
                  if (effectRotationEnabled) isRotated = !isRotated
              },
              // Speed dialog is a playback control: a locked guest gets the shared blocked
              // toast instead of a silent no-op (play/pause stays)
              onLongClick = {
                  if (listenTogetherGuestLock) ListenTogetherGuestGuardPlayer.reportUiBlockedOp(context)
                  else onShowSpeedPlayerDialog()
              },
              modifier = Modifier
                  .then(if (transportGlass) Modifier.playerTransportOuterShadow() else Modifier.doubleShadowDrop(uiRoundnessShape(), 4.dp, 8.dp))
                  .clip(uiRoundnessShape())

                  .playerTransportAction(playPauseLabel)
                  .width(playerPlayButtonType.width.dp)
                  .height(playerPlayButtonType.height.dp)
                  .playerTransportSurface(playFilm, settings = transportSettings, drawShadow = false)

          ) {
if (isBuffering && shouldBePlaying) {
                  val arc = if (playBackdrop == null) surfaceGlyphColor(colorPalette().accent, transportPlate)
                      else playerControlGlyphColor(colorPalette().accent, transportPlate, measuredBackdrop = playBackdrop)
                  val track = if (playBackdrop == null) surfaceGlyphColor(colorPalette().text, transportPlate)
                      else playerControlGlyphColor(colorPalette().text, transportPlate, measuredBackdrop = playBackdrop)
                  CircularWavyProgressIndicator(
                      color = arc,
                      trackColor = surfaceProgressTrackColor(arc, track, transportPlate),
                      modifier = Modifier
                          .align(Alignment.Center)
                          .size(30.dp)
                          .then(measurePlayGlyph),
                      stroke = Stroke(width = with(LocalDensity.current) { 4.dp.toPx() }),
                      trackStroke = Stroke(width = with(LocalDensity.current) { 4.dp.toPx() })
                  )
              } else {
                  Image(
                      painter = painterResource(if (shouldBePlaying) R.drawable.pause else R.drawable.play),
                      contentDescription = null,
                      colorFilter = ColorFilter.tint(playerControlGlyphColor(controlsColorText, transportPlate, measuredBackdrop = playBackdrop)),
                      modifier = Modifier
                          .rotate(rotationAngle)
                          .align(Alignment.Center)
                          .size(30.dp)
                          .then(measurePlayGlyph)

                  )
              }

              if (playbackSpeed != 1f)
                  Box(
                      modifier = Modifier
                          .align(Alignment.BottomCenter)

                  ) {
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
      }

    CustomElevatedButton(
          glassTransport = true,
        enabled = nextEnabled,
        onLongClick = toolbarInformation(nextLabel),
        backgroundColor = playerTransportNativeFill(transportFilm, transportSettings),
        onClick = {
            if (nextEnabled && (carouselNavigation?.invoke(true) == true || player.playNextIfAvailable())) {
                if (effectRotationEnabled) isRotated = !isRotated
            }
        },
        modifier = Modifier
            .size(55.dp)
            .then(if (transportGlass) Modifier.playerTransportOuterShadow() else Modifier.doubleShadowDrop(uiRoundnessShape(), 4.dp, 8.dp))
            .clip(uiRoundnessShape())
            .playerTransportAction(nextLabel)
            .alpha(if (nextEnabled) 1f else 0.38f)
            .playerTransportSurface(transportFilm, settings = transportSettings, drawShadow = false)

      ) {
          Image(
              painter = painterResource(R.drawable.play_skip_forward),
              contentDescription = null,
              colorFilter = ColorFilter.tint(playerTransportGlyph(controlsColorText, transportSettings, transportFilm, enabled = nextEnabled)),  //ColorFilter.tint(colorPalette().collapsedPlayerProgressBar),
              modifier = Modifier
                  .padding(10.dp)
                  .size(26.dp)
                  .rotate(rotationAngle)
          )
      }
  }

  if (playerPlayButtonType == PlayerPlayButtonType.Disabled) {

      Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceEvenly,
          modifier = Modifier
              .fillMaxWidth()
      ) {
          PlayerTransportControlMotion(previousInteraction, modifier = Modifier.alpha(if (previousEnabled) 1f else 0.38f), enabled = previousEnabled)
          {
              Icon(
                  painter = painterResource(R.drawable.play_skip_back),
                  contentDescription = null,
                  modifier = Modifier
                      .offset(x = (8).dp, y = (8).dp)
                      .blur(4.dp)
                      .size(38.dp)
                      .rotate(rotationAngle),
                  tint = Color.Black
              )
              Image(
                  painter = painterResource(R.drawable.play_skip_back),
                  contentDescription = null,
                  colorFilter = ColorFilter.tint(playerControlGlyphColor(controlsColorAccent, enabled = previousEnabled)),
                  modifier = Modifier
                      .padding(10.dp)
                      .size(34.dp)
                      .rotate(rotationAngle)
                      .playerTransportAction(previousLabel)
                      .playerTransportFeedback(previousInteraction, enabled = previousEnabled)
                      .clip(uiRoundnessShape()).combinedClickable(
                          interactionSource = previousInteraction,
                          indication = null,
                          enabled = previousEnabled,
                          onClick = {
                              if (previousEnabled && player.handleTransportPrevious(jumpPrevious, carouselNavigation)) {
                                  if (effectRotationEnabled) isRotated = !isRotated
                              }
                          },
                          onLongClick = toolbarInformation(previousLabel),
                          onLongClickLabel = previousLabel,
                      )
              )
          }

          PlayerTransportControlMotion(playInteraction,
              modifier = Modifier) {
              Icon(
                  painter = painterResource(if (shouldBePlaying) R.drawable.pause else R.drawable.play),
                  contentDescription = null,
                  modifier = Modifier
                      .offset(x = (0).dp, y = (0).dp)
                      .blur(7.dp)
                      .size(54.dp)
                      .rotate(rotationAngle),
                  tint = Color.Black
              )
              Image(
                  painter = painterResource(if (shouldBePlaying) R.drawable.pause else R.drawable.play),
                  contentDescription = null,
                  colorFilter = ColorFilter.tint(playerControlGlyphColor(controlsColorAccent, measuredBackdrop = playBackdrop)),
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
                          onClick = {
                              if (shouldBePlaying) {
                                  if (binder == null) player.pause() else binder.gracefulPause()
                              } else {
                                  if (binder == null) player.play() else binder.gracefulPlay()
                              }
                              if (effectRotationEnabled) isRotated = !isRotated
                          },
                          // Speed dialog is a playback control: a locked guest gets the shared
                          // blocked toast instead of a silent no-op (the play button stays)
                          onLongClick = {
                              if (listenTogetherGuestLock) ListenTogetherGuestGuardPlayer.reportUiBlockedOp(context)
                              else onShowSpeedPlayerDialog()
                          }
                      )
              )

          }

          PlayerTransportControlMotion(nextInteraction, modifier = Modifier.alpha(if (nextEnabled) 1f else 0.38f), enabled = nextEnabled) {
              Icon(
                  painter = painterResource(R.drawable.play_skip_forward),
                  contentDescription = null,
                  modifier = Modifier
                      .offset(x = (8).dp, y = (8).dp)
                      .blur(4.dp)
                      .size(38.dp)
                      .rotate(rotationAngle),
                  tint = Color.Black
              )
              Image(
                  painter = painterResource(R.drawable.play_skip_forward),
                  contentDescription = null,
                  colorFilter = ColorFilter.tint(playerControlGlyphColor(controlsColorAccent, enabled = nextEnabled)),
                  modifier = Modifier
                      .padding(10.dp)
                      .size(34.dp)
                      .rotate(rotationAngle)
                      .playerTransportAction(nextLabel)
                      .playerTransportFeedback(nextInteraction, enabled = nextEnabled)
                      .clip(uiRoundnessShape()).combinedClickable(
                          interactionSource = nextInteraction,
                          indication = null,
                          enabled = nextEnabled,
                          onClick = {
                              if (nextEnabled && (carouselNavigation?.invoke(true) == true || player.playNextIfAvailable())) {
                                  if (effectRotationEnabled) isRotated = !isRotated
                              }
                          },
                          onLongClick = toolbarInformation(nextLabel),
                          onLongClickLabel = nextLabel,
                      )
              )
          }
      }
  }



}
