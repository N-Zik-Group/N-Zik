package app.n_zik.android.feature.player.screen.miniplayer

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset

import app.n_zik.android.app.navigation.dock.FloatingDockDimensions
import app.n_zik.android.app.navigation.dock.LocalCompactMiniPlayerProgress
import app.n_zik.android.app.navigation.dock.LocalCompactMiniPlayerProgressProvider
import app.n_zik.android.app.navigation.options.NavigationBarPosition
import app.n_zik.android.design.feedback.shapedPressIndication
import app.n_zik.android.design.glass.backdrop.Backdrop
import app.n_zik.android.design.glass.backdrop.backdrops.LayerBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.layerBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.design.glass.material.LocalGlassBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassMaterialSource
import app.n_zik.android.design.glass.material.surfaces.glassMiniPlayerBackground
import app.n_zik.android.design.glass.material.surfaces.glassMiniPlayerBodyVisibility
import app.n_zik.android.design.glass.material.surfaces.rememberMiniPlayerControlBackdrop
import app.n_zik.android.design.glass.overlay.LocalGlassMenuHost
import app.n_zik.android.design.glass.overlay.LocalGlassOverlayBackdrop
import app.n_zik.android.design.glass.overlay.glassSceneOverlayBackdrop
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.queue.LocalEmbeddedQueueMini
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.favoritesOverlay
import app.n_zik.android.design.styling.surfaceColor
import app.n_zik.android.design.theme.LocalNativeSurfaceMix
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.feature.player.components.miniplayer.MiniPlayerRestingButtonSpacing
import app.n_zik.android.feature.player.components.sheet.PlayerSheetState

@Stable
internal class MiniFold(
    val progress: () -> Float,
    val folding: () -> Boolean,
    val contentHeight: () -> Dp,
    val bodySpacing: Arrangement.Horizontal,
    val controlsSpacing: Arrangement.Horizontal,
    val bodyPadding: PaddingValues,
    val artworkPadding: PaddingValues,
)

@Composable
internal fun rememberMiniFold(): MiniFold {
    val progressProvider = LocalCompactMiniPlayerProgressProvider.current
    val dockPresentation = progressProvider != null
    val defaultProgress = LocalCompactMiniPlayerProgress.current
    val foldProgress = remember(progressProvider, defaultProgress) {
        { (progressProvider?.invoke() ?: defaultProgress).coerceIn(0f, 1f) }
    }
    val folding = remember(foldProgress) { { foldProgress().let { it > 0f && it < 1f } } }
    val expandedMiniHeight = if (dockPresentation) FloatingDockDimensions.expandedMiniHeight.dp else Dimensions.miniPlayerHeight
    // Keep the composition stable while the dock remeasures the miniplayer each frame.
    val contentHeight = remember(foldProgress, expandedMiniHeight) {
        {
            val progress = foldProgress()
            expandedMiniHeight * (1f - progress) +
                FloatingDockDimensions.compactHeight.dp * progress
        }
    }
    val bodySpacing = remember(foldProgress) { miniFoldSpacing(12.dp, foldProgress) }
    val controlsSpacing = remember(foldProgress) {
        miniFoldSpacing(MiniPlayerRestingButtonSpacing, foldProgress)
    }
    val bodyPadding = remember(dockPresentation, foldProgress) {
        if (!dockPresentation) PaddingValues(0.dp) else miniFoldPadding { PaddingValues(horizontal = 10.dp * foldProgress()) }
    }
    val artworkPadding = remember(dockPresentation, foldProgress) {
        if (!dockPresentation) PaddingValues(0.dp) else miniFoldPadding { PaddingValues(end = 8.dp * foldProgress()) }
    }
    return MiniFold(foldProgress, folding, contentHeight, bodySpacing, controlsSpacing, bodyPadding, artworkPadding)
}

@Stable
internal class MiniLayers(
    val glassBackdrop: Backdrop?,
    val controlsBackdrop: LayerBackdrop,
    val miniBodyProgress: () -> Float,
    val controlMaterial: Backdrop,
    val controlSource: Backdrop?,
    val visibleMiniPlayerBackdrop: LayerBackdrop,
    val miniOverlayBackdrop: Backdrop,
)

@Composable
internal fun rememberMiniLayers(useGlass: Boolean, playerSheetState: PlayerSheetState): MiniLayers {
    val inQueue = LocalEmbeddedQueueMini.current
    val parentMaterial = LocalGlassContainerBackdrop.current
    val glassBackdrop = if (inQueue) parentMaterial else LocalGlassMenuHost.current?.let {
        it.miniPlayerBackdrop ?: it.backdrop
    }
    val controlsBackdrop = rememberLayerBackdrop()
    val miniBodyProgress = remember(inQueue, playerSheetState) {
        { if (inQueue) 0f else playerSheetState.progress }
    }
    val controlMaterial = rememberMiniPlayerControlBackdrop(
        if (useGlass) parentMaterial else null, controlsBackdrop, miniBodyProgress,
    )
    // Keep the raw scene available to other descendants, while controls sample the
    // material-only export so the moving progress remains visible through their seats.
    val controlSource = if (!useGlass) controlMaterial
        else if (glassBackdrop === parentMaterial) LocalGlassMaterialSource.current ?: glassBackdrop
        else glassBackdrop
    val visibleMiniPlayerBackdrop = rememberLayerBackdrop()
    val miniOverlayBackdrop = glassSceneOverlayBackdrop(visibleMiniPlayerBackdrop)
    return MiniLayers(
        glassBackdrop, controlsBackdrop, miniBodyProgress, controlMaterial, controlSource,
        visibleMiniPlayerBackdrop, miniOverlayBackdrop,
    )
}

internal fun Modifier.miniSwipeMargin(foldProgress: () -> Float, elevated: Boolean, shape: Shape): Modifier =
    this.layout { measurable, constraints ->
        val margin = (16.dp * (1f - foldProgress())).roundToPx()
        val child = measurable.measure(constraints.offset(horizontal = -2 * margin))
        layout(constraints.constrainWidth(child.width + 2 * margin), child.height) {
            child.placeRelative(margin, 0)
        }
    }
    .shadow(elevation = if (elevated) 8.dp else 0.dp, shape = shape)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MiniBody(
    fold: MiniFold,
    layers: MiniLayers,
    shape: Shape,
    glass: GlassSettings,
    colorPaletteName: ColorPaletteName,
    isFloating: Boolean,
    showLine: Boolean,
    progressFraction: () -> Float,
    controlsColorTextState: State<Color>,
    onLongClick: () -> Unit,
    showPlayer: () -> Unit,
    content: @Composable RowScope.(() -> Boolean, () -> Boolean) -> Unit,
) {
    val foldProgress = fold.progress
    val density = LocalDensity.current
    var measuredWidth by remember { mutableIntStateOf(Int.MAX_VALUE) }
    val showArtwork by remember(foldProgress, density) {
        derivedStateOf { foldProgress() <= .01f || with(density) { measuredWidth >= 156.dp.roundToPx() } }
    }
    val showSongInfo by remember(foldProgress, density) {
        derivedStateOf { foldProgress() <= .01f || with(density) { measuredWidth > 96.dp.roundToPx() } }
    }
    val visibleMiniPlayerBackdrop = layers.visibleMiniPlayerBackdrop
    val miniOverlayBackdrop = layers.miniOverlayBackdrop
    Box(
        modifier = Modifier
            .then(
                if (miniOverlayBackdrop === visibleMiniPlayerBackdrop) Modifier.layerBackdrop(visibleMiniPlayerBackdrop)
                else Modifier,
            )
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = shapedPressIndication(shape),
                onLongClick = onLongClick,
                onClick = showPlayer
            )
            .fillMaxWidth()
            .onSizeChanged { measuredWidth = it.width }
            .testTag("mini.player.body")
    ) {
        MiniBodyBackground(
            layers, shape, glass, colorPaletteName, isFloating, fold.folding,
            if (showLine) ::noMiniProgress else progressFraction,
        )
        Row(
            horizontalArrangement = fold.bodySpacing,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(fold.bodyPadding),
        ) {
            // Export only the rendered body, never the cover or the controls.
            CompositionLocalProvider(
                LocalGlassBackdrop provides layers.controlMaterial,
                LocalGlassContainerBackdrop provides layers.controlMaterial,
                LocalGlassMaterialSource provides layers.controlSource,
                LocalGlassOverlayBackdrop provides miniOverlayBackdrop,
            ) {
                content({ showArtwork }, { showSongInfo })
            }
        }
        if (showLine) {
            Spacer(
                Modifier.matchParentSize()
                    .clip(shape)
                    .glassMiniPlayerBodyVisibility(glass, layers.miniBodyProgress)
                    .miniPlayerProgressLine(progressFraction) { controlsColorTextState.value }
            )
        }
    }
}

@Composable
private fun BoxScope.MiniBodyBackground(
    layers: MiniLayers,
    shape: Shape,
    glass: GlassSettings,
    colorPaletteName: ColorPaletteName,
    isFloating: Boolean,
    folding: () -> Boolean,
    progressFraction: () -> Float,
) {
    val colorPalette = colorPalette()
    val nativeBackground = surfaceColor(colorPalette.background2)
    val miniPlayerBlack = LocalNativeSurfaceMix.current?.miniPlayerBlack
        ?: if (colorPaletteName == ColorPaletteName.PureBlack || colorPaletteName == ColorPaletteName.ModernBlack) 1f else 0f
    Box(Modifier.matchParentSize()
        .clip(shape)
        .glassMiniPlayerBodyVisibility(glass, layers.miniBodyProgress)
        .glassMiniPlayerBackground(
            glass, shape, layers.glassBackdrop,
            lerp(nativeBackground, Color.Black, miniPlayerBlack),
            exportedBackdrop = layers.controlsBackdrop,
            foldInProgress = folding.takeIf { isFloating || NavigationBarPosition.Bottom.isCurrent() },
            progressColor = colorPalette.favoritesOverlay,
            progressFraction = progressFraction,
        )
    )
}
