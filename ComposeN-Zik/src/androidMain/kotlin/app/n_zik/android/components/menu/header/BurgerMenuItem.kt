package app.n_zik.android.components.menu.header

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.components.menu.dropdown.DropdownMenuRowFeedback
import app.n_zik.android.components.ui.header.clampedLabelMaxWidth
import app.n_zik.android.components.ui.icons.LeadingIconBadge
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.utils.ui.conditional
import app.n_zik.android.core.settings.disableScrollingTextKey
import app.n_zik.android.core.settings.rememberPreference

// Two outer insets, the leading icon and its gap are outside the marquee viewport.
@Composable
internal fun Modifier.burgerMenuWidth(): Modifier = width(
    12.dp + 24.dp + 12.dp +
        clampedLabelMaxWidth(stringResource(R.string.recovery_center), MaterialTheme.typography.labelLarge) + 12.dp
)

/** Hamburger entry with short-tap action and long-press settings navigation. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BurgerMenuItem(
    iconRes: Int,
    label: String,
    onShortTap: () -> Unit,
    onLongTap: () -> Unit,
    modifier: Modifier = Modifier,
    onConsume: () -> Unit = {}
) {
    val isScrollingTextDisabled by rememberPreference(disableScrollingTextKey, false)
    // The "Rescue Center" label is the width reference of the burger menu: this
    // label is clamped to its rendered width and scrolls in a marquee when longer.
    val labelStyle = MaterialTheme.typography.labelLarge
    val labelMaxWidth = clampedLabelMaxWidth(stringResource(R.string.recovery_center), labelStyle)

    DropdownMenuRowFeedback(
        modifier = modifier.fillMaxWidth(),
        onClick = {
            onShortTap()
            onConsume()
        },
        onLongClickLabel = stringResource(R.string.settings_title),
        onLongClick = onLongTap,
    ) { rowModifier ->
        Row(
            modifier = rowModifier
                .sizeIn(minHeight = 48.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LeadingIconBadge(
                iconRes = iconRes,
                contentDescription = null,
                modifier = Modifier.size(24.dp),
            )
            Text(
                text = label,
                style = labelStyle,
                color = colorPalette().textSecondary,
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
                modifier = Modifier
                    .padding(start = 12.dp)
                    .widthIn(max = labelMaxWidth)
                    .conditional(!isScrollingTextDisabled) {
                        basicMarquee(iterations = Int.MAX_VALUE)
                    }
            )
        }
    }
}
