package app.n_zik.android.design.header

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.n_zik.android.design.glass.controls.GlassCustomChip
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.icons.iconBadgeBackground
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.styling.bold
import app.n_zik.android.design.layout.modifiers.conditional
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.rememberPreference

/** Reference title used to measure the width cap for every header badge. */
internal const val HEADER_BADGE_REF_TITLE = "DEBUG"

private const val HEADER_BADGE_H_PADDING = 4
private const val HEADER_BADGE_V_PADDING = 1

/** Stops the badge marquee after three passes. */
private const val HEADER_BADGE_MARQUEE_ITERATIONS = 3

/** Matches the Rescue Center menu label size. */
@Composable
private fun headerBadgeStyle(): TextStyle = typography().xs.bold

/** Measures the label cap at the current style and font. */
@Composable
internal fun clampedLabelMaxWidth(reference: String, style: TextStyle): Dp {
    val textMeasurer = rememberTextMeasurer()
    return with(LocalDensity.current) {
        textMeasurer.measure(reference, style = style).size.width.toDp()
    }
}

/** Caps badge labels at the DEBUG width, with a marquee or ellipsis for overflow. */
@Composable
internal fun HeaderBadgeBox(
    text: String,
    color: Color,
    onToggle: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    glassSettings: GlassSettings = rememberGlassSettings(),
) {
    val isScrollingTextDisabled by rememberPreference(disableScrollingTextKey, false)
    val style = headerBadgeStyle().copy(color = color)
    val maxWidth = clampedLabelMaxWidth(HEADER_BADGE_REF_TITLE, style)
    val shape = uiRoundnessShape()
    val fill = color.copy(alpha = 0.2f)
    val label: @Composable (Modifier) -> Unit = { badgeModifier ->
        Box(badgeModifier.padding(
                horizontal = HEADER_BADGE_H_PADDING.dp,
                vertical = HEADER_BADGE_V_PADDING.dp
        )) {
            BasicText(
                text = text,
                style = style,
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
                modifier = Modifier
                    .widthIn(max = maxWidth)
                    .conditional(!isScrollingTextDisabled) {
                        basicMarquee(iterations = HEADER_BADGE_MARQUEE_ITERATIONS)
                    }
            )
        }
    }
    if (onToggle != null) {
        GlassCustomChip(fill, onToggle, modifier, shape = shape, settings = glassSettings, content = label)
    } else {
        label(modifier.iconBadgeBackground(fill, shape, glassSettings).clip(shape))
    }
}
