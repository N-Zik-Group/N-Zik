package app.n_zik.android.components.menu.entries

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.components.menu.GridMenu
import app.n_zik.android.components.menu.ListMenu
import app.n_zik.android.components.tab.toolbar.Menu
import app.n_zik.android.components.ui.icons.iconBadgeBackground
import app.n_zik.android.components.ui.icons.iconBadgeGlyphColor
import app.n_zik.android.components.ui.toggles.Switch
import app.n_zik.android.enums.appearance.MenuStyle
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.uiRoundnessShape

@Composable
internal fun SettingIcon(icon: Int) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .iconBadgeBackground(
                color = colorPalette().accent.copy(alpha = 0.1f),
                shape = uiRoundnessShape()
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(icon),
            tint = iconBadgeGlyphColor(colorPalette().accent),
            contentDescription = null,
            modifier = Modifier.size(18.dp)
        )
    }
}


@Composable
internal fun Menu.ToggleSettingEntry(
    title: String,
    icon: Int,
    isChecked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null
) {
    val toggle = menuToggleClick(title, isChecked, onCheckedChange)
    if (menuStyle == MenuStyle.List) {
        ListMenu.Entry(
            text = title,
            icon = { SettingIcon(icon) },
            subtitle = subtitle,
            modifier = Modifier.menuToggleSemantics(isChecked),
            onClick = toggle,
            trailingContent = {
                Switch(
                    checked = isChecked,
                    onCheckedChange = null,
                    modifier = Modifier.scale(0.8f),
                    checkedThumbColor = colorPalette().textSecondary,
                    checkedTrackColor = colorPalette().accent.copy(alpha = 0.3f),
                    uncheckedThumbColor = colorPalette().textSecondary,
                    uncheckedTrackColor = colorPalette().textSecondary.copy(alpha = 0.3f)
                )
            }
        )
    } else {
        GridMenu.Entry(
            text = title,
            icon = { SettingIcon(icon) },
            iconHasOwnBackground = true,
            subtitle = subtitle,
            modifier = Modifier.menuToggleSemantics(isChecked),
            onClick = toggle,
            trailingContent = {
                Switch(
                    checked = isChecked,
                    onCheckedChange = null,
                    modifier = Modifier.scale(0.8f),
                    checkedThumbColor = colorPalette().textSecondary,
                    checkedTrackColor = colorPalette().accent.copy(alpha = 0.3f),
                    uncheckedThumbColor = colorPalette().textSecondary,
                    uncheckedTrackColor = colorPalette().textSecondary.copy(alpha = 0.3f)
                )
            }
        )
    }
}

@Composable
internal fun Menu.ActionSettingEntry(
    title: String,
    icon: Int,
    enabled: Boolean = true,
    subtitle: String? = null,
    onClick: (() -> Unit)?
) {
    val trailingContent: @Composable () -> Unit = {
        if (onClick != null) {
            Icon(
                painter = painterResource(R.drawable.chevron_forward),
                tint = colorPalette().textSecondary,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
        }
    }
    if (menuStyle == MenuStyle.List) {
        ListMenu.Entry(
            text = title,
            icon = { SettingIcon(icon) },
            enabled = enabled,
            subtitle = subtitle,
            onClick = onClick,
            trailingContent = trailingContent,
        )
    } else {
        GridMenu.Entry(
            text = title,
            icon = { SettingIcon(icon) },
            iconHasOwnBackground = true,
            enabled = enabled,
            subtitle = subtitle,
            onClick = onClick,
            trailingContent = trailingContent,
        )
    }
}
