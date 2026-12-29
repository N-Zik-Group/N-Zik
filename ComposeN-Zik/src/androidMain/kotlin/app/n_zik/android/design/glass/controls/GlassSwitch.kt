package app.n_zik.android.design.glass.controls

import kotlin.math.abs

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.flow.first

import app.n_zik.android.design.glass.backdrop.Backdrop
import app.n_zik.android.design.glass.backdrop.backdrops.LayerBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.layerBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberCombinedBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.design.glass.feedback.LocalGlassGroupElevation
import app.n_zik.android.design.glass.feedback.glassButtonFeedback
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassMaterialSource
import app.n_zik.android.design.glass.material.capture.RenderedMaterialBackdrop
import app.n_zik.android.design.glass.material.glassMaterial
import app.n_zik.android.design.glass.material.surfaces.glassAreaContour
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.interactionPolicy
import app.n_zik.android.design.glass.policy.isGlassMotionAllowed
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.exactUiRoundnessShape
import app.n_zik.android.design.toggles.rememberSwitchGestureState
import app.n_zik.android.design.toggles.switchInput

// Geometry adapted from Kyant LiquidToggle (Apache-2.0), modified for shared NZik material and gestures.
// https://github.com/Kyant0/AndroidLiquidGlass/blob/kmp/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/components/LiquidToggle.kt
/** Controlled liquid toggle; passive decorations leave all input and semantics to their row. */
@Composable
internal fun GlassSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier,
    enabled: Boolean,
    settings: GlassSettings,
) {
    val motion = isGlassMotionAllowed()
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val gesture = rememberSwitchGestureState(checked, enabled)
    val policy = settings.interactionPolicy()
    val jelly = if (motion) policy.jellyIntensity else 0f
    val target = when {
        gesture.dragging -> gesture.position
        checked -> 1f
        else -> 0f
    }
    val position = rememberSwitchPosition(checked, target, motion)
    val held = pressed || gesture.dragging
    val press = rememberSwitchPress(position, target, held, motion)
    val pressProgress by press.progress
    val thumbScaleX by press.scaleX
    val thumbScaleY by press.scaleY
    val velocity by animateFloatAsState(if (gesture.dragging) position.velocity / 50f else 0f,
        spring(.5f, 300f, .01f), label = "glassSwitchVelocity")
    val palette = colorPalette()
    val track = lerp(palette.red, palette.accent, position.value)
    val expanded = pressProgress > 0f && jelly > 0f
    SwitchElevation(expanded)
    val material = settings.usesGlassMaterial(GlassArea.Switches)
    val layers = rememberSwitchLayers(material)
    val input = Modifier.switchInput(checked, onCheckedChange, enabled, interactions, gesture, position.value, 20.dp)
    Box(modifier.then(input).zIndex(if (expanded) 3f else 0f), contentAlignment = Alignment.Center) {
        Box(Modifier.size(64.dp, 28.dp).alpha(if (enabled) 1f else .38f)) {
            Box(Modifier.matchParentSize().switchTrack(
                layers, interactions, enabled && onCheckedChange != null, settings, material, track,
            ))
            Box(Modifier.align(Alignment.CenterStart)
                .offset(x = (2f + 20f * position.value).dp)
                .size(40.dp, 24.dp)
                .graphicsLayer {
                    this.scaleX = (1f + (thumbScaleX - 1f) * jelly) / (1f - (velocity * .75f).coerceIn(-.2f, .2f) * jelly)
                    this.scaleY = (1f + (thumbScaleY - 1f) * jelly) * (1f - (velocity * .25f).coerceIn(-.2f, .2f) * jelly)
                }
                .switchSurface(settings, material, layers.thumb, Color.White)
                .background(Color.White.copy(alpha = if (material)
                    1f - pressProgress * maxOf(policy.rippleIntensity, jelly) else 1f), CircleShape))
        }
    }
}

@Composable
private fun Modifier.switchTrack(
    layers: SwitchLayers,
    interactions: MutableInteractionSource,
    feedbackEnabled: Boolean,
    settings: GlassSettings,
    material: Boolean,
    color: Color,
): Modifier = then(if (layers.track != null) Modifier.layerBackdrop(layers.track) else Modifier)
    .glassButtonFeedback(interactions, exactUiRoundnessShape(), enabled = feedbackEnabled,
        animateMotion = false, settings = settings)
    .background(color, CircleShape)
    .switchSurface(settings, material, layers.base, color)

@Composable
private fun Modifier.switchSurface(
    settings: GlassSettings,
    material: Boolean,
    backdrop: Backdrop?,
    color: Color,
): Modifier = then(
    if (material) Modifier.glassMaterial(settings, CircleShape,
        ownBackdrop = backdrop, filmColor = color, drawShadow = false)
    else Modifier.glassAreaContour(settings, GlassArea.Switches, CircleShape),
)

@Composable
private fun rememberSwitchPress(
    position: Animatable<Float, AnimationVector1D>,
    target: Float,
    held: Boolean,
    motion: Boolean,
): SwitchPress {
    var enlarged by remember { mutableStateOf(false) }
    // DampedDragAnimation.press / release: external transitions press too; release
    // waits one frame and keeps the lens enlarged until within 2.5% of its target.
    LaunchedEffect(target, held, motion) {
        if (!motion) { enlarged = false; return@LaunchedEffect }
        if (held || abs(position.value - target) > .001f) enlarged = true
        if (!held) {
            withFrameNanos { }
            snapshotFlow { abs(position.value - position.targetValue) }.first { it < .025f }
            enlarged = false
        }
    }
    val pressProgress = animateFloatAsState(if (enlarged) 1f else 0f,
        if (motion) spring(1f, 1000f, .001f) else snap(), label = "glassSwitchPress")
    val thumbScaleX = animateFloatAsState(if (enlarged) 1.5f else 1f,
        spring(.6f, 250f, .001f), label = "glassSwitchScaleX")
    val thumbScaleY = animateFloatAsState(if (enlarged) 1.5f else 1f,
        spring(.7f, 250f, .001f), label = "glassSwitchScaleY")
    return SwitchPress(pressProgress, thumbScaleX, thumbScaleY)
}

private class SwitchPress(val progress: State<Float>, val scaleX: State<Float>, val scaleY: State<Float>)

private class SwitchLayers(val base: Backdrop?, val track: LayerBackdrop?, val thumb: Backdrop?)

@Composable
private fun rememberSwitchLayers(material: Boolean): SwitchLayers {
    val background = colorPalette().background0
    val drawBackground: DrawScope.() -> Unit = remember(background) { { drawRect(background) } }
    // Only an exported container or an independent canvas is safe from self-sampling.
    val container = LocalGlassContainerBackdrop.current
    val backdrop = if (material) when {
        container is RenderedMaterialBackdrop -> container
        container != null -> LocalGlassMaterialSource.current ?: container
        else -> rememberCanvasBackdrop(drawBackground)
    } else null
    val trackBackdrop = if (material) rememberLayerBackdrop() else null
    val thumbBackdrop = if (backdrop != null && trackBackdrop != null)
        rememberCombinedBackdrop(backdrop, trackBackdrop) else null
    return SwitchLayers(backdrop, trackBackdrop, thumbBackdrop)
}

@Composable
private fun SwitchElevation(expanded: Boolean) {
    val elevation = LocalGlassGroupElevation.current
    val owner = remember { Any() }
    DisposableEffect(elevation, expanded) {
        if (expanded) elevation?.acquire(owner)
        onDispose { elevation?.release(owner) }
    }
}

@Composable
private fun rememberSwitchPosition(
    checked: Boolean,
    target: Float,
    motion: Boolean,
): Animatable<Float, AnimationVector1D> {
    val position = remember { Animatable(if (checked) 1f else 0f, .001f) }
    LaunchedEffect(target, motion) {
        if (motion) position.animateTo(target, spring(1f, 1000f, .001f)) else position.snapTo(target)
    }
    return position
}
