package app.n_zik.android.design.swipe

import kotlin.math.abs
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.n_zik.android.design.glass.backdrop.Backdrop
import app.n_zik.android.design.glass.material.backgrounds.glassSwipeActionBackground
import app.n_zik.android.design.glass.material.backgrounds.rememberSwipeDirection
import app.n_zik.android.design.glass.material.backgrounds.swipeRevealOpacity
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.feature.player.components.gestures.WithDoubledTouchSlop
import app.n_zik.android.design.feedback.HorizontallyInsetShape
import app.n_zik.android.design.feedback.PressFeedbackHorizontalInset
import app.n_zik.android.data.settings.isSwipeToActionEnabledKey
import app.n_zik.android.data.settings.rememberPreference

internal fun exposedSwipeWidth(offset: Float, inset: Int, width: Float): Float =
    if (offset.isFinite()) (abs(offset) - inset).coerceIn(0f, width) else 0f

internal fun swipeActionThreshold(width: Float): Float = width * .25f

/** Hosts supply the action. Only the exposed strip may show the glyph. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NzikSwipeActionBox(
    state: SwipeToDismissBoxState,
    shape: Shape,
    color: Color,
    restingColor: Color,
    modifier: Modifier = Modifier,
    revealModifier: Modifier = Modifier,
    insetRow: Boolean = false,
    settings: GlassSettings = rememberGlassSettings(),
    area: GlassArea = GlassArea.ActionButtons,
    backdrop: Backdrop? = null,
    gesturesEnabled: Boolean = true,
    enableDismissFromStartToEnd: Boolean = true,
    enableDismissFromEndToStart: Boolean = true,
    active: Boolean = true,
    onDismiss: (SwipeToDismissBoxValue) -> Unit = {},
    icon: @Composable (direction: Int) -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    val enabled = rememberPreference(isSwipeToActionEnabledKey, true).value
    WithDoubledTouchSlop {
        SwipeToDismissBox(
            state = state,
            modifier = modifier,
            gesturesEnabled = enabled && gesturesEnabled,
            enableDismissFromStartToEnd = enableDismissFromStartToEnd,
            enableDismissFromEndToStart = enableDismissFromEndToStart,
            onDismiss = onDismiss,
            backgroundContent = {
                val offset = try { state.requireOffset() } catch (_: IllegalStateException) { 0f }
                val opacity = swipeRevealOpacity(active && offset.isFinite() && offset != 0f)
                val direction = rememberSwipeDirection(offset, opacity)
                val optical = opacity > 0f && settings.usesGlassMaterial(area)
                val inset = if (insetRow && optical) PressFeedbackHorizontalInset else 0.dp
                val outline = if (insetRow && !optical) remember(shape) { HorizontallyInsetShape(shape) } else shape
                Row(
                    modifier = Modifier.fillMaxSize().then(revealModifier)
                        .padding(horizontal = inset)
                        .clip(shape)
                        .glassSwipeActionBackground(
                            originalColor = color, shape = outline, isRevealed = opacity > 0f,
                            settings = settings, area = area, backdrop = backdrop,
                            baseColor = restingColor, revealOpacity = opacity,
                        )
                        .clipSwipeReveal(direction, offset, inset)
                        .padding(horizontal = 16.dp - inset),
                    horizontalArrangement = if (direction > 0) Arrangement.Start else Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (direction != 0) icon(direction)
                }
            },
            content = content,
        )
    }
}

private fun Modifier.clipSwipeReveal(direction: Int, offset: Float, inset: Dp): Modifier = drawWithContent {
    if (direction == 0) return@drawWithContent
    val exposed = exposedSwipeWidth(offset, inset.roundToPx(), size.width)
    val revealStart = direction > 0
    val left = revealStart == (layoutDirection == LayoutDirection.Ltr)
    val start = if (left) 0f else size.width - exposed
    clipRect(left = start, right = start + exposed) { this@drawWithContent.drawContent() }
}
