package app.n_zik.android.ui.items

import app.n_zik.android.components.ui.buttons.IconButton
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.components.glass.controls.GlassExplicitBadge
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.policy.rememberGlassSettings
import app.n_zik.android.components.glass.policy.usesGlassContour
import app.n_zik.android.components.glass.policy.usesGlassMaterial
import app.n_zik.android.ui.styling.uiRoundnessShape

/** Common explicit indicator. The caller owns placement, size and native tint. */
@Composable
fun ExplicitBadge(
    color: Color,
    modifier: Modifier = Modifier,
    settings: GlassSettings = rememberGlassSettings(),
    passive: Boolean = false,
    useColorInGlass: Boolean = false,
) {
    val description = if (passive) stringResource(R.string.common_content_explicit_label) else null
    if (settings.usesGlassMaterial(GlassArea.ActionButtons) || settings.usesGlassContour(GlassArea.ActionButtons)) {
        GlassExplicitBadge(modifier, settings, passive, description, tint = if (useColorInGlass) color else null)
    } else if (passive) {
        Image(
            painter = painterResource(R.drawable.explicit),
            contentDescription = description,
            colorFilter = ColorFilter.tint(color),
            modifier = modifier.clip(uiRoundnessShape()),
        )
    } else {
        IconButton(
            icon = R.drawable.explicit, color = color, onClick = {}, modifier = modifier,
        )
    }
}
