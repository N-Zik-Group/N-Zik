package app.n_zik.android.ui.screens.player

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.em

import app.n_zik.android.R
import app.n_zik.android.ui.components.themed.MeasuredMetadataPlaceholder
import app.n_zik.android.uiRoundnessShape
import app.n_zik.android.utils.shimmerEffect

@Composable
internal fun MediaFormatStatText(
    text: String,
    loading: Boolean,
    maxLines: Int,
    modifier: Modifier,
    overflow: TextOverflow,
    style: TextStyle,
    label: String? = null,
    @StringRes template: Int = R.string.player_statistics_field_value,
) {
    if (!loading) {
        BasicText(
            text = if (label == null) text else stringResource(template, label, text),
            maxLines = maxLines,
            modifier = modifier,
            overflow = overflow,
            style = style,
        )
    } else if (label == null) {
        MeasuredMetadataPlaceholder(text, style, maxLines = maxLines)
    } else {
        val valueMarker = "\uFFFC"
        val formatted = stringResource(template, label, valueMarker)
        val placeholderId = "format-value"
        BasicText(
            text = buildAnnotatedString {
                append(formatted.substringBefore(valueMarker))
                appendInlineContent(placeholderId, valueMarker)
                append(formatted.substringAfter(valueMarker, ""))
            },
            maxLines = maxLines,
            modifier = modifier,
            overflow = overflow,
            style = style,
            inlineContent = mapOf(
                placeholderId to InlineTextContent(
                    Placeholder(1.8.em, 0.75.em, PlaceholderVerticalAlign.TextCenter)
                ) {
                    Spacer(Modifier.fillMaxSize().clip(uiRoundnessShape()).shimmerEffect())
                }
            ),
        )
    }
}
