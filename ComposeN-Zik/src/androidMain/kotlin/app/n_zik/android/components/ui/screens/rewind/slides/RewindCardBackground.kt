package app.n_zik.android.components.ui.screens.rewind.slides

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import app.n_zik.android.components.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.components.glass.material.capture.LocalGlassMaterialSource
import app.n_zik.android.components.glass.material.capture.rememberInlineGlassBackdrop
import app.n_zik.android.components.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.components.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.components.glass.backdrop.backdrops.rememberCombinedBackdrop
import app.n_zik.android.components.glass.backdrop.drawPlainBackdrop
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.material.glassAreaContour
import app.n_zik.android.components.glass.controls.glassChipBackground
import app.n_zik.android.components.glass.material.glassMoodCardBackground
import app.n_zik.android.components.glass.policy.rememberGlassSettings
import app.n_zik.android.components.glass.policy.usesGlassMaterial
import app.n_zik.android.components.glass.policy.usesGlassContour
import app.n_zik.android.components.glass.controls.PageButtonFeedback
import app.n_zik.android.components.ui.screens.profiles.ProfileAvatarFrame
import app.n_zik.android.components.ui.screens.rewind.rewindCaptureMode
import app.n_zik.android.components.ui.screens.rewind.rewindShareCaptureActive
import app.n_zik.android.ui.styling.uiRoundnessShape

/** Live actions follow UI roundness; exported story frames retain their authored shape. */
@Composable
internal fun rewindActionShape(captureShape: Shape): Shape =
    if (rewindCaptureMode.value || rewindShareCaptureActive.value) captureShape else uiRoundnessShape()

/** Uses the shared card material live and the original solid fill in exported frames. */
@Composable
internal fun Modifier.rewindCardBackground(
    color: Color, shape: Shape, settings: GlassSettings = rememberGlassSettings(),
): Modifier =
    if (rewindCaptureMode.value || rewindShareCaptureActive.value) background(color, shape)
    else glassMoodCardBackground(rewindColors.value.ink, color, shape, settings)

/** A parent card exports only its surface; nested cards never sample their own foreground. */
@Composable
internal fun RewindCardSurface(
    color: Color,
    shape: Shape,
    settings: GlassSettings = rememberGlassSettings(),
    content: @Composable (Modifier) -> Unit,
) {
    val parent = rememberInlineGlassBackdrop(rewindColors.value.ink)
    val exported = rememberLayerBackdrop()
    val liveMaterial = !rewindCaptureMode.value && !rewindShareCaptureActive.value &&
        settings.usesGlassMaterial(GlassArea.MoodCards)
    // Build this before the child provider so the parent keeps its original input.
    val surface = if (liveMaterial) Modifier.glassMoodCardBackground(
        rewindColors.value.ink, color, shape, settings, exportedBackdrop = exported)
    else {
        val empty = rememberCanvasBackdrop {}
        Modifier.drawPlainBackdrop(empty, { shape }, {}, exportedBackdrop = exported,
            onDrawSurface = { drawRect(color) }).then(
            if (rewindCaptureMode.value || rewindShareCaptureActive.value) Modifier
            else Modifier.glassAreaContour(settings, GlassArea.MoodCards, shape))
    }
    val visible = rememberCombinedBackdrop(parent, exported)
    CompositionLocalProvider(LocalGlassContainerBackdrop provides visible,
        LocalGlassMaterialSource provides visible) { content(surface) }
}

/** Applies the shared action material without changing capture colours or bounds. */
@Composable
internal fun Modifier.rewindActionBackground(
    color: Color, shape: Shape, settings: GlassSettings = rememberGlassSettings(),
): Modifier =
    if (rewindCaptureMode.value || rewindShareCaptureActive.value) background(color, shape)
    else glassChipBackground(color, shape, settings)

/** Preserves the outlined pill's native appearance and all capture pixels. */
@Composable
internal fun Modifier.rewindOutlinedActionBackground(
    color: Color, border: Color, shape: Shape, settings: GlassSettings = rememberGlassSettings(),
): Modifier =
    if (rewindCaptureMode.value || rewindShareCaptureActive.value ||
        (!settings.usesGlassMaterial(GlassArea.ActionButtons) &&
            !settings.usesGlassContour(GlassArea.ActionButtons))) background(color, shape).border(1.dp, border, shape)
    else glassChipBackground(color, shape, settings)

/** Keeps collage photographs edge-to-edge beneath their material contour. */
@Composable
internal fun Modifier.rewindCollageFrame(
    color: Color, shape: Shape, settings: GlassSettings = rememberGlassSettings(),
): Modifier =
    if (rewindCaptureMode.value || rewindShareCaptureActive.value) this
    // A border draws after the photographs; a material behind their opaque pixels is invisible.
    // Keep the collage sharp instead of layering another tinted surface over the artwork.
    else glassAreaContour(settings, GlassArea.MoodCards, shape)

/** Live controls share the same pane motion; exported frames retain their original pixels. */
@Composable
internal fun RewindActionFeedback(
    shape: Shape,
    area: GlassArea = GlassArea.ActionButtons,
    settings: GlassSettings = rememberGlassSettings(),
    nativeIndicationEnabled: Boolean = true,
    content: @Composable (Modifier, MutableInteractionSource?) -> Unit,
) {
    val material = settings.usesGlassMaterial(area)
    if (rewindCaptureMode.value || rewindShareCaptureActive.value || (!material && !nativeIndicationEnabled)) {
        content(Modifier, null)
    } else PageButtonFeedback(material, true, shape, null, content = content)
}

/** Shares the profile edge treatment while leaving exported avatars untouched. */
@Composable
internal fun RewindProfileAvatarFrame(size: Dp, content: @Composable () -> Unit) {
    if (rewindCaptureMode.value || rewindShareCaptureActive.value) content()
    else ProfileAvatarFrame(size = size, area = GlassArea.MoodCards, content = content)
}
