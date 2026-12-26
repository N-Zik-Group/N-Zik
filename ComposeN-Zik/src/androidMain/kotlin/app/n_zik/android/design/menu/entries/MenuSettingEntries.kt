package app.n_zik.android.design.menu.entries

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.dialog.common.selection.ValueSelectorDialog
import app.n_zik.android.design.toast.Toaster
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.menu.GridMenu
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.app.navigation.tabs.toolbar.Menu
import app.n_zik.android.design.icons.iconBadgeBackground
import app.n_zik.android.design.icons.iconBadgeGlyphColor
import app.n_zik.android.design.toggles.Switch
import app.n_zik.android.design.theme.options.MenuStyle
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.uiRoundnessShape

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
    subtitle: String? = null,
    leadingIcon: @Composable (Int) -> Unit = { SettingIcon(it) }
) {
    val toggle = menuToggleClick(title, isChecked, onCheckedChange)
    val trailingContent: @Composable () -> Unit = {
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
    if (menuStyle == MenuStyle.List) {
        ListMenu.Entry(
            text = title,
            icon = { leadingIcon(icon) },
            subtitle = subtitle,
            modifier = Modifier.menuToggleSemantics(isChecked),
            onClick = toggle,
            trailingContent = trailingContent
        )
    } else {
        GridMenu.Entry(
            text = title,
            icon = { leadingIcon(icon) },
            iconHasOwnBackground = true,
            subtitle = subtitle,
            modifier = Modifier.menuToggleSemantics(isChecked),
            onClick = toggle,
            trailingContent = trailingContent
        )
    }
}

@Composable
internal fun <T : Enum<T>> Menu.EnumSettingEntry(
    title: String,
    icon: Int,
    selectedValue: T,
    values: List<T>,
    valueText: @Composable (T) -> String,
    onValueSelected: (T) -> Unit,
    leadingIcon: @Composable (Int) -> Unit = { SettingIcon(it) },
    trailingContent: @Composable () -> Unit = {
        Icon(
            painter = painterResource(R.drawable.chevron_forward),
            tint = colorPalette().textSecondary,
            contentDescription = null,
            modifier = Modifier.size(16.dp)
        )
    }
) {
    var isShowingDialog by remember { mutableStateOf(false) }

    DialogPresence(visible = isShowingDialog) {
        ValueSelectorDialog(
            onDismiss = { isShowingDialog = false },
            title = title,
            selectedValue = selectedValue,
            values = values,
            onValueSelected = {
                onValueSelected(it)
                if (it != selectedValue) Toaster.done()
                isShowingDialog = false
            },
            valueText = valueText
        )
    }

    if (menuStyle == MenuStyle.List) {
        ListMenu.Entry(
            text = title,
            icon = { leadingIcon(icon) },
            subtitle = valueText(selectedValue),
            onClick = { isShowingDialog = true },
            trailingContent = trailingContent
        )
    } else {
        GridMenu.Entry(
            text = title,
            icon = { leadingIcon(icon) },
            iconHasOwnBackground = true,
            subtitle = valueText(selectedValue),
            onClick = { isShowingDialog = true },
            trailingContent = trailingContent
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
