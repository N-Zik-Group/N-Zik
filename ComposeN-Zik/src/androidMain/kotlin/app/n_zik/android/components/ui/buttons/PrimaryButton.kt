package app.n_zik.android.components.ui.buttons

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.components.glass.actions.GlassFloatingActionIcon
import app.n_zik.android.components.glass.actions.glassNativeActionContour
import app.n_zik.android.ui.styling.surfaceColor
import app.n_zik.android.ui.styling.uiRoundnessShape

@Composable
fun PrimaryButton(
    onClick: () -> Unit,
    @DrawableRes iconId: Int,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String? = null,
) {
    if (GlassFloatingActionIcon(
            icon = painterResource(iconId), onClick = onClick,
            modifier = modifier, enabled = enabled,
            movable = true,
            contentDescription = contentDescription,
            filmColor = surfaceColor(colorPalette().background2),
        )) return
    Box(
        modifier = modifier
            .glassNativeActionContour()
            .clip(uiRoundnessShape())
            .clip(uiRoundnessShape()).clickable(enabled = enabled, onClick = onClick)
            .background(surfaceColor(colorPalette().background2))
            .size(62.dp)
    ) {
        Image(
            painter = painterResource(iconId),
            contentDescription = contentDescription,
            colorFilter = ColorFilter.tint(colorPalette().text),
            modifier = Modifier
                .align(Alignment.Center)
                .size(20.dp)
        )
    }
}






