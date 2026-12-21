package app.n_zik.android.ui.screens.player.stats

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow

import app.n_zik.android.components.ui.loading.MeasuredMetadataPlaceholder

@Composable
internal fun MediaFormatStatText(
    text: String,
    loading: Boolean,
    maxLines: Int,
    modifier: Modifier,
    overflow: TextOverflow,
    style: TextStyle,
) {
    if (!loading) {
        BasicText(
            text = text,
            maxLines = maxLines,
            modifier = modifier,
            overflow = overflow,
            style = style,
        )
    } else {
        MeasuredMetadataPlaceholder(text, style, maxLines = maxLines)
    }
}
