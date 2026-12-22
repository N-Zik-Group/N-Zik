package app.n_zik.android.design.loading

import kotlin.math.roundToInt
import kotlin.random.Random
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.layout.modifiers.shimmerEffect

@Composable
fun TextPlaceholder(modifier: Modifier = Modifier) {
    Spacer(
        modifier = modifier
            .padding(vertical = 4.dp)
            .fillMaxWidth(remember { 0.25f + Random.nextFloat() * 0.5f })
            .height(16.dp)
            .clip(uiRoundnessShape())
            .shimmerEffect()
    )
}

@Composable
internal fun MeasuredMetadataPlaceholder(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(modifier) {
        val bounds = constraints
        val layout = remember(text, style, bounds, maxLines, overflow, measurer) {
            measurer.measure(text, style = style, maxLines = maxLines, overflow = overflow, constraints = bounds)
        }
        with(density) {
            Box(Modifier.width(layout.size.width.toDp()).height(layout.size.height.toDp())) {
                repeat(layout.lineCount) { line ->
                    val left = layout.getLineLeft(line)
                    val top = layout.getLineTop(line)
                    Spacer(
                        Modifier.absoluteOffset { IntOffset(left.roundToInt(), top.roundToInt()) }
                            .width((layout.getLineRight(line) - left).coerceAtLeast(0f).toDp())
                            .height((layout.getLineBottom(line) - top).toDp())
                            .padding(vertical = 2.dp)
                            .clip(uiRoundnessShape())
                            .shimmerEffect()
                    )
                }
            }
        }
    }
}

/** A skeleton line with the same text metrics as its loaded card. */
@Composable
internal fun ItemTextPlaceholder(
    text: String?,
    style: TextStyle,
    modifier: Modifier = Modifier,
    width: Float = 0.6f,
    maxLines: Int = 1,
) {
    if (text.isNullOrBlank()) {
        BasicText(
            text = "",
            style = style,
            maxLines = 1,
            modifier = modifier.fillMaxWidth(width).clip(uiRoundnessShape()).shimmerEffect(),
        )
    } else {
        MeasuredMetadataPlaceholder(text, style, modifier, maxLines = maxLines)
    }
}
