package app.n_zik.android.design.sliders

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.n_zik.android.design.helpers.ui.center
import app.n_zik.android.design.helpers.ui.semiBold
import app.n_zik.android.design.styling.typography

/**
 * Wrapper around [Slider] that displays the value as an overlay.
 * Uses the same [stepSize] for normalization.
 */
@Composable
fun SliderControl(
    state: Float,
    range: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    onSlide: (Float) -> Unit = { },
    onSlideComplete: () -> Unit = { },
    toDisplay: @Composable (Float) -> String = { it.toInt().toString() },
    stepSize: Float = 0.1f,
    defaultValue: Float? = null,
    drawValuePoints: Boolean = defaultValue != null,
    isEnabled: Boolean = true,
    usePadding: Boolean = true,
    showValue: Boolean = true,
    label: String? = null,
    snapToDefault: Boolean = true,
) = Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = modifier.height(36.dp)
) {

    Box(
        modifier = Modifier
            .fillMaxSize()
    ) {
        Slider(
            isEnabled = isEnabled,
            state = state,
            setState = onSlide,
            onSlideComplete = onSlideComplete,
            range = range,
            stepSize = stepSize,
            defaultValue = defaultValue,
            drawValuePoints = drawValuePoints,
            snapToDefault = snapToDefault,
            modifier = Modifier
                .height(36.dp)
                .alpha(if (isEnabled) 0.6f else 0.5f)
                .let { if (usePadding) it.padding(start = 12.dp) else it }
                .padding(vertical = 16.dp)
                .fillMaxWidth()
                .then(if (label == null) Modifier else Modifier.semantics { contentDescription = label })
        )

        if (showValue)
            BasicText(
                text = toDisplay(state),
                style = TextStyle(
                    textAlign = TextAlign.Center,
                    color = typography().xs.semiBold.color.copy(alpha = if (isEnabled) 1.0f else 0.5f),
                    fontSize = typography().xs.semiBold.center.fontSize,
                    fontWeight = typography().xs.semiBold.center.fontWeight
                ),
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 10.dp)
            )
    }

}
