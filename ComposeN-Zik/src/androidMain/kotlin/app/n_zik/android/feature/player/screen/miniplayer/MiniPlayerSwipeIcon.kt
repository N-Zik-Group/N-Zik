package app.n_zik.android.feature.player.screen.miniplayer

import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import app.n_zik.android.R
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.feature.player.options.MiniPlayerType

@Composable
internal fun MiniPlayerSwipeIcon(
    direction: Int,
    miniPlayerType: MiniPlayerType,
    likeState: Boolean?,
) {
    val icon = when {
        direction > 0 -> {
            if (miniPlayerType == MiniPlayerType.Modern)
                ImageVector.vectorResource(R.drawable.play_skip_back)
            else when (likeState) {
                false -> ImageVector.vectorResource(R.drawable.heart_dislike)
                null -> ImageVector.vectorResource(R.drawable.heart_outline)
                else -> ImageVector.vectorResource(R.drawable.heart)
            }
        }
        direction < 0 -> ImageVector.vectorResource(R.drawable.play_skip_forward)
        else -> null
    }
    if (icon != null)
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colorPalette().iconButtonPlayer,
        )
}
