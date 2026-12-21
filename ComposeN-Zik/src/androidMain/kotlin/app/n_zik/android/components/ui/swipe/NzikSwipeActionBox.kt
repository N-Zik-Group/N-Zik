package app.n_zik.android.components.ui.swipe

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
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.n_zik.android.components.glass.backdrop.Backdrop
import app.n_zik.android.components.glass.material.glassSwipeActionBackground
import app.n_zik.android.components.glass.material.rememberSwipeDirection
import app.n_zik.android.components.glass.material.swipeRevealOpacity
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.policy.rememberGlassSettings
import app.n_zik.android.components.glass.policy.usesGlassMaterial
import app.n_zik.android.components.player.gestures.WithDoubledTouchSlop
import app.n_zik.android.components.ui.feedback.HorizontallyInsetShape
import app.n_zik.android.components.ui.feedback.PressFeedbackHorizontalInset
import app.n_zik.android.core.settings.isSwipeToActionEnabledKey
import app.n_zik.android.core.settings.rememberPreference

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
                        .drawWithContent {
                            if (direction == 0) return@drawWithContent
                            val exposed = exposedSwipeWidth(offset, inset.roundToPx(), size.width)
                            val left = (direction > 0) == (layoutDirection == LayoutDirection.Ltr)
                            val start = if (left) 0f else size.width - exposed
                            clipRect(left = start, right = start + exposed) { this@drawWithContent.drawContent() }
                        }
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
