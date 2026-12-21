package app.n_zik.android.feature.player.screen.artwork

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

@Composable
internal fun Modifier.playerArtworkGestures(
    onClick: () -> Unit,
    onDoubleClick: () -> Unit,
    onLongClick: () -> Unit,
): Modifier = combinedClickable(
    interactionSource = remember { MutableInteractionSource() },
    indication = null,
    onClick = onClick,
    onDoubleClick = onDoubleClick,
    onLongClick = onLongClick,
)

@Composable
internal fun Modifier.playerBlurredControlGestures(
    veilEnd: Color,
    gradientStartY: Float,
    veilBase: Color,
    onClick: () -> Unit,
    onDoubleClick: () -> Unit,
    onLongClick: () -> Unit,
): Modifier = this
    .background(
        Brush.verticalGradient(
            0.0f to Color.Transparent,
            1.0f to veilEnd,
            startY = gradientStartY,
            endY = Float.POSITIVE_INFINITY,
        )
    )
    .background(veilBase)
    .playerArtworkGestures(onClick, onDoubleClick, onLongClick)
