package app.n_zik.android.design.text

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import app.n_zik.android.design.loading.rememberShimmerTransition
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.layout.modifiers.shimmerEffect

/** From Innertune; https://stackoverflow.com/a/69780826. */
@Composable
fun AutoResizeText(
    text: String,
    fontSizeRange: FontSizeRange,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    style: TextStyle = LocalTextStyle.current,
    shimmer: Boolean = false,
    marquee: Boolean = false,
) {
    var fontSizeValue by remember(text, fontSizeRange, marquee) { mutableStateOf(fontSizeRange.max.value) }
    var readyToDraw by remember(text, fontSizeRange, marquee) { mutableStateOf(false) }

    val transition = rememberShimmerTransition(shimmer)
    val bounds = if (shimmer && text.isBlank()) modifier.fillMaxWidth() else modifier
    Box(bounds, propagateMinConstraints = true) {
        Text(
            text = text,
            color = color,
            maxLines = maxLines,
            fontStyle = fontStyle,
            fontWeight = fontWeight,
            fontFamily = fontFamily,
            letterSpacing = letterSpacing,
            textDecoration = textDecoration,
            textAlign = textAlign,
            lineHeight = lineHeight,
            overflow = if (marquee) TextOverflow.Clip else overflow,
            softWrap = softWrap,
            style = style,
            fontSize = fontSizeValue.sp,
            onTextLayout = {
                if (it.didOverflowHeight && !readyToDraw) {
                    val nextFontSizeValue = fontSizeValue - fontSizeRange.step.value
                    if (nextFontSizeValue <= fontSizeRange.min.value) {
                        fontSizeValue = fontSizeRange.min.value
                        readyToDraw = true
                    } else {
                        fontSizeValue = nextFontSizeValue
                    }
                } else {
                    readyToDraw = true
                }
            },
            modifier = if (shimmer) {
                Modifier.clearAndSetSemantics {}.drawWithContent {}
            } else {
                val fitted = if (marquee && readyToDraw) Modifier.basicMarquee(iterations = Int.MAX_VALUE)
                    else Modifier
                fitted.then(transition.contentModifier()).drawWithContent { if (readyToDraw) drawContent() }
            }
        )
        transition.Placeholder(Modifier.matchParentSize()) {
            Spacer(Modifier.fillMaxSize().clip(uiRoundnessShape()).shimmerEffect())
        }
    }
}

data class FontSizeRange(
    val min: TextUnit,
    val max: TextUnit,
    val step: TextUnit = DEFAULT_TEXT_STEP,
) {
    init {
        require(min < max) { "min should be less than max, $this" }
        require(step.value > 0) { "step should be greater than 0, $this" }
    }

    companion object {
        private val DEFAULT_TEXT_STEP = 1.sp
    }
}
