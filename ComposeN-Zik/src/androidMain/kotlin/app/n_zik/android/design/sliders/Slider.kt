package app.n_zik.android.design.sliders

import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.Alignment
import androidx.compose.material3.ExperimentalMaterial3Api
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.exactUiRoundnessShape
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.roundToInt
import androidx.compose.animation.core.Spring
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.Canvas
import androidx.compose.material3.Slider

/** Shared linear slider. Step snapping is independent of the visual default marker. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Slider(
    isEnabled: Boolean = true,
    state: Float,
    setState: (Float) -> Unit,
    onSlideComplete: () -> Unit = {},
    range: ClosedFloatingPointRange<Float> = 0f..100f,
    stepSize: Float = 0f,
    defaultValue: Float? = null,
    drawValuePoints: Boolean = defaultValue != null,
    modifier: Modifier = Modifier,
    snapToSteps: Boolean = false,
    snapToDefault: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isDragged by interactionSource.collectIsDraggedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val isInteracting = isDragged || isPressed

    val thumbWidth by animateDpAsState(
        targetValue = if (isInteracting) 12.dp else 4.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        )
    )

    val thumbHeight by animateDpAsState(
        targetValue = if (isInteracting) 24.dp else 32.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        )
    )

    val stepCount = if (stepSize > 0f) {
        ((range.endInclusive - range.start) / stepSize).roundToInt() - 1
    } else 0
    val actualSteps = if (stepCount > 0) stepCount else 0

    val rangeSize = range.endInclusive - range.start
    val magneticThreshold = if (actualSteps > 0) {
        minOf(rangeSize * 0.02f, stepSize * 0.15f)
    } else 0f

    val animatedValue by animateFloatAsState(
        targetValue = state,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        )
    )

    fun normalize(value: Float): Float {
        if (stepSize <= 0f) return value.coerceIn(range.start, range.endInclusive)
        val fraction = (value - range.start) / stepSize
        return (range.start + round(fraction) * stepSize)
            .coerceIn(range.start, range.endInclusive)
    }

    Slider(
        enabled = isEnabled,
        state = rememberControlledSliderState(animatedValue, range, steps = if (snapToSteps) actualSteps else 0),
        onValueChange = { newValue ->
            val normalized = normalize(newValue)
            var finalValue = if (abs(newValue - normalized) <= magneticThreshold) normalized else newValue

            if (snapToDefault && defaultValue != null) {
                val defaultThreshold = rangeSize * 0.02f
                if (abs(newValue - defaultValue) <= defaultThreshold) {
                    finalValue = defaultValue
                }
            }
            // Material emits this for pointer, keyboard and accessibility actions alike.
            // Requiring a pressed pointer silently drops keyboard and SetProgress changes.
            setState(finalValue)
        },
        onValueChangeFinished = {
            onSlideComplete()
        },
        modifier = modifier,
        interactionSource = interactionSource,
        thumb = {
            Box(
                modifier = Modifier
                    .size(width = thumbWidth, height = thumbHeight)
                    .background(
                        color = if (isEnabled) colorPalette().onAccent else colorPalette().text.copy(alpha = 0.4f),
                        shape = exactUiRoundnessShape()
                    )
            )
        },
        track = {
            Box(contentAlignment = Alignment.CenterStart) {
                val fraction = if (range.endInclusive > range.start) {
                    ((state - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
                } else 0f

                // Track Container
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                        .clip(exactUiRoundnessShape())
                        .background(if (isEnabled) colorPalette().text.copy(alpha = 0.2f) else colorPalette().text.copy(alpha = 0.1f)),
                    contentAlignment = Alignment.CenterStart
                ) {
                    // Active Track
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(24.dp)
                            .clip(exactUiRoundnessShape())
                            .background(if (isEnabled) colorPalette().accent else colorPalette().text.copy(alpha = 0.4f))
                    )

                    if (drawValuePoints && defaultValue != null && defaultValue in range && rangeSize > 0f) {
                        val defaultFraction = (defaultValue - range.start) / rangeSize
                        val markerColor = if (defaultFraction <= fraction || !isEnabled) {
                            colorPalette().text.copy(alpha = 0.5f)
                        } else colorPalette().accent
                        Canvas(modifier = Modifier.fillMaxWidth().height(24.dp)) {
                            val markerFraction = if (layoutDirection == LayoutDirection.Rtl) {
                                1f - defaultFraction
                            } else defaultFraction
                            // Keep the whole dot inside the thin track at either endpoint.
                            val radius = minOf(3.dp.toPx(), size.height / 2f, size.width / 2f)
                            val x = (markerFraction * size.width).coerceIn(radius, size.width - radius)
                            drawCircle(
                                color = markerColor,
                                radius = radius,
                                center = Offset(x, center.y),
                            )
                        }
                    }
                }
            }
        }
    )
}

@Composable
internal fun rememberControlledSliderState(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
): SliderState {
    val sliderState = remember(range, steps) {
        SliderState(value = value, steps = steps, trackRange = range)
    }
    // The parent owns the animated value; keep Material's state in sync on recomposition.
    sliderState.value = value
    return sliderState
}
