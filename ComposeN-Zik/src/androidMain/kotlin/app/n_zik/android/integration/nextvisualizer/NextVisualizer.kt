package app.n_zik.android.integration.nextvisualizer

import android.Manifest
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.data.settings.MediaVisibilitySnapshot
import app.n_zik.android.nextvisualizer.options.VisualizerWhiteColorOption
import app.n_zik.android.nextvisualizer.painters.Painter
import app.n_zik.android.nextvisualizer.painters.fft.FftBar
import app.n_zik.android.nextvisualizer.painters.fft.FftCBar
import app.n_zik.android.nextvisualizer.painters.fft.FftCLine
import app.n_zik.android.nextvisualizer.painters.fft.FftCWave
import app.n_zik.android.nextvisualizer.painters.fft.FftLine
import app.n_zik.android.nextvisualizer.painters.fft.FftWave
import app.n_zik.android.nextvisualizer.painters.fft.FlatWave
import app.n_zik.android.nextvisualizer.painters.layers.Icon
import app.n_zik.android.nextvisualizer.painters.modifier.Compose
import app.n_zik.android.nextvisualizer.painters.modifier.Move
import app.n_zik.android.nextvisualizer.painters.modifier.Rotate
import app.n_zik.android.nextvisualizer.painters.modifier.Scale
import app.n_zik.android.nextvisualizer.painters.modifier.Shake
import app.n_zik.android.nextvisualizer.painters.waveform.WfmAnalog
import app.n_zik.android.nextvisualizer.audio.VisualizerHelper
import app.n_zik.android.nextvisualizer.views.VisualizerView
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.design.glass.artwork.rememberGlassArtwork
import app.n_zik.android.design.glass.feedback.glassGlobalIndication
import app.n_zik.android.design.glass.overlay.GlassOverlayControls
import app.n_zik.android.design.glass.overlay.GlassOverlayScene
import app.n_zik.android.design.glass.overlay.glassOverlayCanvasViewport
import app.n_zik.android.design.glass.overlay.overlayViewportShape
import app.n_zik.android.design.glass.policy.GlassScope
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.feature.player.menu.VisualizerSettingsMenu
import app.n_zik.android.feature.player.components.artwork.LocalPlayerArtworkPaint
import app.n_zik.android.feature.player.components.artwork.LocalPlayerCoverOverlay
import app.n_zik.android.feature.player.components.artwork.rememberArtworkDisplayColors
import app.n_zik.android.feature.player.components.background.rememberPlayerColorFade
import app.n_zik.android.design.theme.LocalAmbientArtworkPaint
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coil.artwork.rememberDisplayArtworkSource
import app.n_zik.android.core.coil.artwork.resize
import app.n_zik.android.design.icons.APP_ICON_BITMAP
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.core.privacy.JournalPermission
import app.n_zik.android.core.privacy.PermissionEventKind
import app.n_zik.android.core.privacy.PermissionFeature
import app.n_zik.android.core.privacy.PermissionUsageJournal
import app.n_zik.android.design.buttons.text.SecondaryTextButton
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.typography
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.currentVisualizerKey
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.core.permissions.hasPermission
import app.n_zik.android.design.state.effects.isCompositionLaunched
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.data.settings.showVisualizerButtonsKey
import app.n_zik.android.data.settings.showvisthumbnailKey
import app.n_zik.android.data.settings.visualizerCustomColorKey
import app.n_zik.android.data.settings.visualizerEnabledKey
import app.n_zik.android.data.settings.visualizerLineThicknessKey
import app.n_zik.android.data.settings.visualizerWhiteColorOptionKey
import app.n_zik.android.design.glass.overlay.GlassOverlayIconButton as IconButton

@OptIn(UnstableApi::class)
@Composable
fun NextVisualizer(sceneBackground: Color = Color.Transparent, onCover: Boolean? = null) {

    val context = LocalContext.current
    val visualizerEnabled by rememberPreference(visualizerEnabledKey, false)
    val savedThumbnail by rememberPreference(showvisthumbnailKey, true)
    val showThumbnail = onCover ?: (LocalPlayerCoverOverlay.current || savedThumbnail)

    if (visualizerEnabled) {

        if (visualizerMicrophoneGranted { Modifier.fillMaxSize() }) {

            val binder = LocalPlayerServiceBinder.current
            val visualizerView = remember { VisualizerView(context) }
            // Capture seam (issue #606) is wired once in MainApplication.onCreate() - guaranteed
            // to run before this or any other visualizer composable (e.g. SeekBarVisualizer).
            val helper = remember(binder?.player?.audioSessionId) {
                VisualizerHelper(binder?.player?.audioSessionId ?: 0)
            }

            val visualizerLineThickness by rememberPreference(visualizerLineThicknessKey, 6f)
            val basePainters = remember(visualizerLineThickness) {
                createBaseVisualizers(AndroidColor.WHITE, visualizerLineThickness)
            }
            val iconPreset = basePainters.size
            var currentVisualizer by rememberPreference(currentVisualizerKey, 0)
            if (currentVisualizer !in 0..iconPreset) currentVisualizer = 0
            val visibility = MediaVisibility.current
            val usesArtworkIcon = currentVisualizer == iconPreset
            val colors = rememberVisualizerColors(visibility, usesArtworkIcon) {
                rememberGlassArtwork(binder?.player)?.uri
            }
            val selectedPainter = if (usesArtworkIcon) {
                rememberCoverVisualizer(context, colors.artworkUri, visibility, visualizerLineThickness)
            } else basePainters[currentVisualizer]
            val tintPaints = remember(selectedPainter) { selectedPainter.tintPaints() }
            val visualizerCount = iconPreset + 1

            val showVisualizerButtons by rememberPreference(showVisualizerButtonsKey, true)

            var showControls by remember { mutableStateOf(true) }
            var controlsTimerKey by remember { mutableStateOf(0) }

            LaunchedEffect(controlsTimerKey) {
                showControls = true
                delay(3000)
                showControls = false
            }

            val menuState = LocalMenuState.current

            GlassOverlayScene(
                scope = GlassScope.Visualizer,
                background = sceneBackground,
                modifier = Modifier
                    .fillMaxSize()
                    .glassOverlayCanvasViewport(rememberGlassSettings(), showThumbnail = showThumbnail)
                    .clip(overlayViewportShape(showThumbnail, thumbnailShape())).clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = glassGlobalIndication(null)
                    ) { controlsTimerKey++ },
                scene = {
                    LaunchedEffect(visualizerView, helper, selectedPainter) {
                        visualizerView.setup(helper, selectedPainter)
                        visualizerView.invalidate()
                    }
                    AndroidView(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(),
                        factory = { visualizerView },
                        update = { view ->
                            val tint = colors.tint()
                            tintPaints.forEach { it.setColor(tint) }
                            view.invalidate()
                        }
                    )

                }
            ) {

                AnimatedVisibility(
                    visible = !showVisualizerButtons || showControls,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    GlassOverlayControls(
                        showThumbnail = showThumbnail,
                        circularThumbnail = thumbnailShape() == CircleShape,
                        cornerSeatSize = 32.dp,
                        centerContent = {
                            IconButton(
                                onClick = {
                                    controlsTimerKey++
                                    if (currentVisualizer > 0) currentVisualizer--
                                    else currentVisualizer = iconPreset
                                },
                                icon = R.drawable.arrow_left,
                                color = colorPalette().text,
                                modifier = Modifier.size(32.dp)
                            )

                            BasicText(
                                text = stringResource(R.string.visualizer_position_format, currentVisualizer + 1, visualizerCount),
                                style = typography().xs.semiBold.copy(color = colorPalette().text),
                            )

                            IconButton(
                                onClick = {
                                    controlsTimerKey++
                                    if (currentVisualizer < iconPreset) currentVisualizer++
                                    else currentVisualizer = 0
                                },
                                icon = R.drawable.arrow_right,
                                color = colorPalette().text,
                                modifier = Modifier.size(32.dp)
                            )

                        },
                    ) {
                        IconButton(
                            onClick = {
                                controlsTimerKey++
                                menuState.display {
                                    VisualizerSettingsMenu().MenuComponent()
                                }
                            },
                            icon = R.drawable.settings,
                            color = colorPalette().text,
                            contentDescription = stringResource(R.string.settings_title),
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
            }
        }
    }
}

private class VisualizerColors(val artworkUri: String?, val tint: () -> Int)

@Composable
private fun rememberVisualizerColors(
    visibility: MediaVisibilitySnapshot,
    usesArtworkIcon: Boolean,
    artworkUri: @Composable () -> String?,
): VisualizerColors {
    val visualizerWhiteColorOption by rememberPreference(visualizerWhiteColorOptionKey, VisualizerWhiteColorOption.White)
    val visualizerCustomColor by rememberPreference(visualizerCustomColorKey, AndroidColor.WHITE)
    val requestedDark = requestedDarkPalette()
    val scopedArtworkPaint = LocalPlayerArtworkPaint.current
    val ambientArtwork = LocalAmbientArtworkPaint.current
    val needsCoverTint = visualizerWhiteColorOption == VisualizerWhiteColorOption.Cover &&
        scopedArtworkPaint == null && ambientArtwork == null
    val currentArtworkUri = if (!visibility.hidden && (usesArtworkIcon || needsCoverTint)) {
        artworkUri()
    } else null
    val coverTint = if (needsCoverTint) {
        val coverDisplay = rememberArtworkDisplayColors(
            currentArtworkUri, requestedDark, awaitArtworkMetadata = true,
        )
        val target = coverDisplay?.takeIf { it.colors != null || it.forceDark }?.foreground ?: Color.White
        rememberPlayerColorFade(target, active = true, interpolate = ::lerp)
    } else null
    val themeTint = colorPalette().accent
    return VisualizerColors(currentArtworkUri) {
        selectVisualizerTint(visualizerWhiteColorOption, themeTint, visualizerCustomColor) {
            scopedArtworkPaint?.value?.visualizerForeground ?:
                ambientArtwork?.value?.visualizerForeground?.takeIf { scopedArtworkPaint == null } ?:
                coverTint?.value ?: Color.White
        }
    }
}

@Composable
private fun requestedDarkPalette(): Boolean {
    val paletteMode by rememberPreference(colorPaletteModeKey, ColorPaletteMode.Dark)
    return paletteMode == ColorPaletteMode.Dark || paletteMode == ColorPaletteMode.PitchBlack || paletteMode == ColorPaletteMode.PureBlack ||
        (paletteMode == ColorPaletteMode.System && isSystemInDarkTheme())
}

@Composable
private fun rememberCoverVisualizer(
    context: Context,
    currentArtworkUri: String?,
    visibility: MediaVisibilitySnapshot,
    visualizerLineThickness: Float,
): Painter {
    val profile = ImageCacheFactory.rememberArtworkProfile()
    val displayedSource = rememberDisplayArtworkSource(currentArtworkUri, profile)
    val revision = ImageCacheFactory.rememberArtworkRevision(displayedSource, profile)
    val sourceIdentity = remember(displayedSource, profile) {
        ImageCacheFactory.artworkColorIdentity(displayedSource, profile)
    }
    var circleBitmap by remember(profile, sourceIdentity, visibility) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(displayedSource, profile, revision, visibility) {
        if (visibility.hidden) return@LaunchedEffect
        try {
            val bitmap = withContext(NzikDispatchers.DATA) {
                displayedSource?.resize(1000, 1000)
                    ?.let { ImageCacheFactory.loadBitmap(it, allowHardware = false, profile = profile) }
                    ?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
            }
            val circled = withContext(NzikDispatchers.MEDIA) {
                Icon.getCircledBitmap(bitmap ?: APP_ICON_BITMAP)
            }
            if (visibility.permitsMedia() && getActiveProfile(context) == profile) circleBitmap = circled
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("NextVisualizer").w(error, "Could not load visualizer artwork")
            if (getActiveProfile(context) == profile) circleBitmap = null
        }
    }
    val fallback by remember { lazy { Icon.getCircledBitmap(APP_ICON_BITMAP) } }
    return remember(circleBitmap, visualizerLineThickness) {
        createArtworkVisualizer(circleBitmap ?: fallback, AndroidColor.WHITE, visualizerLineThickness)
    }
}

private inline fun selectVisualizerTint(
    option: VisualizerWhiteColorOption,
    themeTint: Color,
    customColor: Int,
    cover: () -> Color,
): Int = when (option) {
    VisualizerWhiteColorOption.White -> AndroidColor.WHITE
    VisualizerWhiteColorOption.Theme -> themeTint.toArgb()
    VisualizerWhiteColorOption.Cover -> cover().toArgb()
    VisualizerWhiteColorOption.Custom -> customColor
}

private class VisualizerTintPaint(private val paint: Paint) {
    // Some layers specify their own opacity independently from the selected tint.
    private val fixedAlpha = paint.alpha.takeIf { it != 255 }

    fun setColor(color: Int) {
        paint.color = color
        fixedAlpha?.let { paint.alpha = it }
    }
}

private fun Painter.tintPaints(): List<VisualizerTintPaint> = when (this) {
    is Compose -> painters.flatMap { it.tintPaints() }
    is Move -> painters.flatMap { it.tintPaints() }
    is Rotate -> painters.flatMap { it.tintPaints() }
    is Scale -> painters.flatMap { it.tintPaints() }
    is Shake -> painters.flatMap { it.tintPaints() }
    is Icon -> emptyList()
    else -> listOf(VisualizerTintPaint(paint))
}

private fun createBaseVisualizers(color: Int, visualizerLineThickness: Float): List<Painter> {
    val ampR = 6f
    val ampRfm = 3.3f
    val smoothWfm = 0.4f
    val smooth = 0.6f
    val ampRMin = 2f
    return listOf(
        // Basic components
        Move(WfmAnalog(colorPaint = color, ampR = ampRfm, smooth = smoothWfm).apply { paint.strokeWidth = visualizerLineThickness }),
        Move(FlatWave(colorPaint = color, ampR = 3f).apply { paint.strokeWidth = visualizerLineThickness }),
        Move(FftBar(colorPaint = color, ampR = ampR), yR = 0.5f),
        Move(FftBar(colorPaint = color, side = "b", ampR = ampR), yR = -0.5f),
        Compose(
            Move(FftBar(colorPaint = color, ampR = 4f), yR = 0.5f),
            Scale(Move(FftBar(colorPaint = color, side = "b", ampR = 4f), yR = -0.5f), scaleX = -1f)
        ),
        Move(FftLine(colorPaint = color, ampR = ampR), yR = 0.5f),
        Move(FftLine(colorPaint = color, side = "b", ampR = ampR), yR = -0.5f),
        Compose(
            Move(FftLine(colorPaint = color, ampR = 4f), yR = 0.5f),
            Scale(Move(FftLine(colorPaint = color, side = "b", ampR = 4f), yR = -0.5f), scaleX = -1f)
        ),

        Move(FftWave(colorPaint = color, ampR = ampR), yR = 0.5f),
        Move(FftWave(colorPaint = color, side = "b", ampR = ampR), yR = -0.5f),
        Compose(
            Move(FftWave(colorPaint = color, ampR = 4f), yR = 0.5f),
            Scale(Move(FftWave(colorPaint = color, side = "b", ampR = 4f), yR = -0.5f), scaleX = -1f)
        ),

        Move(FftBar(colorPaint = color, side = "ab", ampR = 4f), yR = 0f),
        Move(FftLine(colorPaint = color, side = "ab", ampR = 4f), yR = 0f),
        Move(FftWave(colorPaint = color, side = "ab", ampR = 4f), yR = 0f),
        Compose(
            Move(FftBar(colorPaint = color, side = "ab"), yR = -.3f),
            Move(FftLine(colorPaint = color, side = "ab"), yR = 0f),
            Move(FftWave(colorPaint = color, side = "ab"), yR = .3f)
        ),
        // Basic components (Circle)
        Move(FftCLine(colorPaint = color, ampR = ampRMin)),
        FftCWave(colorPaint = color, ampR = ampRMin),
        FftCWave(side = "b", colorPaint = color, ampR = ampRMin),
        Compose(
            Move(FftCLine(colorPaint = color, side = "b", ampR = ampRMin)),
            FftCWave(side = "b", colorPaint = color, ampR = ampRMin)
        ),
        Compose(
            Move(FftCLine(colorPaint = color, side = "ab", ampR = ampRMin)),
            FftCWave(side = "ab", colorPaint = color, ampR = ampRMin)
        ),
        Move(
            FftCBar(colorPaint = color, side = "ab", gapX = 8f, ampR = ampRMin).apply {
                paint.style = Paint.Style.FILL
            }
        ),
    )
}

private fun createArtworkVisualizer(circleBitmap: Bitmap, color: Int, lineThickness: Float): Painter =
    Compose(
        WfmAnalog(colorPaint = color, ampR = 3.3f, smooth = 0.4f).apply {
            paint.alpha = 150
            paint.strokeWidth = lineThickness
        },
        Shake(
            Compose(
                Rotate(FftCWave(colorPaint = color, ampR = 2f)),
                Icon(circleBitmap),
            ),
        ).apply {
            animX.duration = 1000
            animY.duration = 2000
        },
    )

@Composable
internal fun visualizerMicrophoneGranted(deniedModifier: @Composable () -> Modifier): Boolean {
    val context = LocalContext.current
    val permission = Manifest.permission.RECORD_AUDIO

    var hasPermission by remember(isCompositionLaunched()) {
        mutableStateOf(context.applicationContext.hasPermission(permission))
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = {
            hasPermission = it
            PermissionUsageJournal.record(context, PermissionFeature.VISUALIZER, JournalPermission.MICROPHONE,
                if (it) PermissionEventKind.GRANTED else PermissionEventKind.DENIED)
        }
    )

    if (!hasPermission) {

        LaunchedEffect(Unit) {
            PermissionUsageJournal.record(
                context, PermissionFeature.VISUALIZER, JournalPermission.MICROPHONE, PermissionEventKind.REQUESTED
            )
            launcher.launch(permission)
        }

        Column(
            modifier = deniedModifier(),
            verticalArrangement = Arrangement.spacedBy(
                2.dp,
                Alignment.CenterVertically
            ),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            BasicText(
                text = stringResource(R.string.visualizer_microphone_permission_message),
                modifier = Modifier.fillMaxWidth(0.75f),
                style = typography().xs.semiBold
            )
            Spacer(modifier = Modifier.height(20.dp))
            SecondaryTextButton(
                text = stringResource(R.string.visualizer_action_open_permission_settings),
                onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            setData(Uri.fromParts("package", context.packageName, null))
                        }
                    )
                }
            )
        }
    }
    return hasPermission
}
