package app.n_zik.android.components.navigation.header

import kotlin.math.roundToInt

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints

import app.n_zik.android.components.glass.policy.isGlassMotionAllowed

/** Owned above NavHost so simultaneous page rails share one navigation transition. */
internal val LocalSideHeaderSearchProgress = staticCompositionLocalOf<State<Float>?> { null }

/** Full-size glyph slides beneath the following profile; only its layout slot retracts. */
@Composable
internal fun HorizontalHeaderSearchVisibility(progress: State<Float>, fade: Boolean = false, content: @Composable () -> Unit) =
    SharedHeaderSearchVisibility(progress, vertical = false, fade, content)

@Composable
internal fun VerticalHeaderSearchVisibility(progress: State<Float>, fade: Boolean = false, content: @Composable () -> Unit) =
    SharedHeaderSearchVisibility(progress, vertical = true, fade, content)

@Composable
private fun SharedHeaderSearchVisibility(progress: State<Float>, vertical: Boolean, fade: Boolean, content: @Composable () -> Unit) {
    Box(Modifier.then(if (progress.value < 1f) Modifier.clipToBounds() else Modifier).layout { measurable, constraints ->
        val fraction = progress.value.coerceIn(0f, 1f)
        val cell = measurable.measure(if (vertical) constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)
            else constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
        val width = if (vertical) cell.width else (cell.width * fraction).roundToInt()
        val height = if (vertical) (cell.height * fraction).roundToInt() else cell.height
        layout(width, height) {
            // The shrinking slot moves the full child toward the following anchored profile.
            cell.placeRelativeWithLayer(0, 0) { alpha = if (fade) fraction else 1f }
        }
    }) { content() }
}

@Composable
internal fun headerSearchJoinProgress(visible: Boolean, motionAllowed: Boolean = isGlassMotionAllowed()): State<Float> = animateFloatAsState(
    targetValue = if (visible) 1f else 0f,
    animationSpec = tween(if (motionAllowed) 200 else 0),
    label = "headerSearchJoin",
)
