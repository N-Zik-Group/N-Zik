package app.n_zik.android.ui.screens.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.colorPalette
import app.n_zik.android.components.glass.GlassArea
import app.n_zik.android.components.glass.GlassSettings
import app.n_zik.android.components.glass.backdrop.Backdrop
import app.n_zik.android.components.glass.glassSwipeActionBackground
import app.n_zik.android.components.glass.miniPlayerSwipeBackgroundColor
import app.n_zik.android.enums.MiniPlayerType
import app.n_zik.android.surfaceColor

@Composable
internal fun MiniPlayerSwipeBackground(
    offset: Float,
    miniPlayerType: MiniPlayerType,
    likeState: Boolean?,
    settings: GlassSettings,
    shape: Shape,
    backdrop: Backdrop?,
) {
    val isSwipeRevealed = offset.isFinite() && offset != 0f
    Row(
        modifier = Modifier
            .fillMaxSize()
            .clip(shape)
            .glassSwipeActionBackground(
                originalColor = miniPlayerSwipeBackgroundColor(settings, isSwipeRevealed,
                    surfaceColor(colorPalette().background1)),
                shape = shape,
                isRevealed = isSwipeRevealed,
                settings = settings,
                area = GlassArea.MiniPlayer,
                backdrop = backdrop,
            )
            .padding(horizontal = 16.dp),
        horizontalArrangement = when {
            offset > 0 -> Arrangement.Start
            offset < 0 -> Arrangement.End
            else -> Arrangement.Center
        },
        verticalAlignment = Alignment.CenterVertically
    ) {
        val icon = when {
            offset > 0 -> {
                if (miniPlayerType == MiniPlayerType.Modern)
                    ImageVector.vectorResource(R.drawable.play_skip_back)
                else when (likeState) {
                    false -> ImageVector.vectorResource(R.drawable.heart_dislike)
                    null -> ImageVector.vectorResource(R.drawable.heart_outline)
                    else -> ImageVector.vectorResource(R.drawable.heart)
                }
            }
            offset < 0 -> ImageVector.vectorResource(R.drawable.play_skip_forward)
            else -> null
        }
        if (icon != null)
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colorPalette().iconButtonPlayer,
            )
    }
}
