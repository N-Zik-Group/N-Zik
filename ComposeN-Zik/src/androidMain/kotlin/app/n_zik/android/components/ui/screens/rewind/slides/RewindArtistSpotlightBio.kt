package app.n_zik.android.components.ui.screens.rewind.slides

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.n_zik.android.components.glass.feedback.glassGlobalIndication

// Reserve room for the action and its spacer when the bio overflows.
internal const val BIO_SEE_MORE_RESERVED_DP = 28f

internal const val BIO_PREVIEW_LINES = 3

/** Calculates the number of lines that fit after reserving space for the action. */
internal fun rewindBioMaxLines(areaHeightDp: Dp, lineHeightDp: Dp, reservedDp: Dp): Int =
    ((areaHeightDp - reservedDp).coerceAtLeast(0.dp) / lineHeightDp).toInt().coerceAtLeast(1)

@Composable
internal fun RewindSeeMorePill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = rewindActionShape(RoundedCornerShape(100.dp))
    RewindActionFeedback(shape, nativeIndicationEnabled = false) { feedback, source ->
        Row(
            modifier = modifier.then(feedback)
                .rewindOutlinedActionBackground(
                    rewindColors.value.cream.copy(alpha = 0.10f),
                    rewindColors.value.cream.copy(alpha = 0.45f),
                    shape
                )
                .clickable(
                    onClick = onClick,
                    indication = if (source == null) glassGlobalIndication(null) else null,
                    interactionSource = source
                )
                .padding(horizontal = 14.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = text,
                color = rewindColors.value.cream,
                fontSize = 8.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.7.sp,
                maxLines = 1
            )
        }
    }
}
