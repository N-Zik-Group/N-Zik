package app.n_zik.android.components.settings.common

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.n_zik.android.colorPalette
import app.n_zik.android.components.dialog.common.ColorPreviewSwatch
import app.n_zik.android.components.dialog.common.DialogColorPicker
import app.n_zik.android.components.dialog.common.DialogPresence
import app.n_zik.android.components.dialog.common.StringListDialog
import app.n_zik.android.components.dialog.common.ValueSelectorDialog
import app.n_zik.android.components.dialog.settings.SettingsInputDialog
import app.n_zik.android.components.ui.horizontalLayoutOutset
import app.n_zik.android.components.ui.iconBadgeBackground
import app.n_zik.android.components.ui.toggles.Switch
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.enums.ValidationType
import app.n_zik.android.R
import app.n_zik.android.typography
import app.n_zik.android.uiRoundnessShape
import app.n_zik.android.utils.secondary
import app.n_zik.android.utils.semiBold

/** Entry row that opens a dialog to add/remove items of a string list. */
@Composable
inline fun StringListValueSelectorSettingsEntry(
    title: String,
    text: String,
    addTitle: String,
    addPlaceholder: String,
    conflictTitle: String,
    removeTitle: String,
    context: Context,
    list: List<String>,
    crossinline add: (String) -> Unit,
    crossinline remove: (String) -> Unit
) {
    var showStringListDialog by remember {
        mutableStateOf(false)
    }


    DialogPresence(visible = showStringListDialog) {
        StringListDialog(
            title = title,
            addTitle = addTitle,
            addPlaceholder = addPlaceholder,
            removeTitle = removeTitle,
            conflictTitle = conflictTitle,
            list = list,
            add = add,
            remove = remove,
            onDismiss = { showStringListDialog = false },
        )
    }
    SettingsEntry(
        title = title,
        text = text,
        onClick = {
            showStringListDialog = true
        }
    )
}

/** Generic value selector entry bound to an enum. */
@Composable
inline fun <reified T : Enum<T>> EnumValueSelectorSettingsEntry(
    title: String,
    titleSecondary: String? = null,
    text: String? = null,
    selectedValue: T,
    noinline onValueSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    isEnabled: Boolean = true,
    noinline valueText: @Composable (T) -> String  = { it.name },
    noinline trailingContent: (@Composable () -> Unit) = {}
) {
    ValueSelectorSettingsEntry(
        title = title,
        titleSecondary = titleSecondary,
        text = text,
        selectedValue = selectedValue,
        values = enumValues<T>().toList(),
        onValueSelected = onValueSelected,
        modifier = modifier,
        isEnabled = isEnabled,
        valueText = valueText,
        trailingContent = trailingContent,
    )
}

/** Entry row that opens a value selector dialog over an arbitrary list. */
@Composable
fun <T> ValueSelectorSettingsEntry(
    title: String,
    titleSecondary: String? = null,
    text: String? = null,
    selectedValue: T,
    values: List<T>,
    onValueSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    isEnabled: Boolean = true,
    valueText: @Composable (T) -> String = { it.toString() },
    trailingContent: (@Composable () -> Unit) = {}
) {
    var isShowingDialog by remember {
        mutableStateOf(false)
    }

    DialogPresence(visible = isShowingDialog) {
        ValueSelectorDialog(
            onDismiss = { isShowingDialog = false },
            title = title,
            selectedValue = selectedValue,
            values = values,
            onValueSelected = onValueSelected,
            valueText = valueText
        )
    }

    val selectedValueLabel = valueText(selectedValue)
    SettingsEntry(
        title = title,
        titleSecondary = titleSecondary,
        text = selectorDescription(text, selectedValueLabel),
        selectedValueText = selectedValueLabel,
        modifier = modifier,
        isEnabled = isEnabled,
        onClick = { isShowingDialog = true },
        trailingContent = trailingContent
    )
}

/** Removes only the selected value suffix used by existing description/value callers. */
@PublishedApi
internal fun selectorDescription(text: String?, selectedValueText: String): String {
    val description = text.orEmpty().trimEnd()
    if (selectedValueText.isEmpty()) return description
    if (description == selectedValueText) return ""
    return description.removeSuffix("\n$selectedValueText").trimEnd()
}

@Composable
internal fun SelectedSettingValue(text: String?) {
    if (!text.isNullOrEmpty()) {
        Spacer(modifier = Modifier.height(8.dp))
        BasicText(
            text = stringResource(R.string.settings_current_value, text),
            style = typography().xs.copy(color = colorPalette().text, fontWeight = FontWeight.Bold)
        )
    }
}

/** Icon entry row with a themed toggle switch. */
@Composable
fun OtherSwitchSettingEntry(
    title: String,
    text: String,
    isChecked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
    icon: Int,
    modifier: Modifier = Modifier,
    iconTint: Color = colorPalette().accent,
) {
    val outset = LocalSettingsCardRowOutset.current
    Surface(
        modifier = Modifier.horizontalLayoutOutset(outset).then(modifier)
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(uiRoundnessShape())
            .toggleable(isChecked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange),
        color = Color.Transparent
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .alpha(if (enabled) 1f else 0.5f)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = settingsCardRowHorizontalPadding(outset), vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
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
                        tint = iconTint,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    BasicText(
                        text = title,
                        style = typography().s.semiBold.copy(
                            color = colorPalette().text
                        )
                    )
                    if (text.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        BasicText(
                            text = text,
                            style = typography().xs.copy(
                                color = colorPalette().textSecondary
                            )
                        )
                    }
                }

                // The thumb keeps its drag gesture; the labeled row owns accessibility.
                Box(Modifier.clearAndSetSemantics { hideFromAccessibility() }) {
                    Switch(
                        checked = isChecked,
                        onCheckedChange = onCheckedChange,
                        enabled = enabled,
                        checkedThumbColor = colorPalette().textSecondary,
                        checkedTrackColor = colorPalette().accent.copy(alpha = 0.3f),
                        uncheckedThumbColor = colorPalette().textSecondary,
                        uncheckedTrackColor = colorPalette().textSecondary.copy(alpha = 0.3f),
                    )
                }

            }
        }
    }
}

/** Plain entry row with a themed toggle switch as trailing content. */
@Composable
fun SwitchSettingEntry(
    title: String,
    text: String,
    isChecked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    isEnabled: Boolean = true
) {
    SettingsEntry(
        title = title,
        text = text,
        isEnabled = isEnabled,
        onClick = { onCheckedChange(!isChecked) },
        checked = isChecked,
        trailingContent = { Switch(checked = isChecked, onCheckedChange = null) },
        modifier = modifier
    )
}

/** Clickable settings row with a title, optional description and trailing content. */
@Composable
fun SettingsEntry(
    title: String,
    titleSecondary: String? = null,
    text: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    isEnabled: Boolean = true,
    selectedValueText: String? = null,
    checked: Boolean? = null,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    val action = if (checked == null) {
        Modifier.clickable(enabled = isEnabled, onClick = onClick)
    } else {
        Modifier.toggleable(checked, enabled = isEnabled, role = Role.Switch, onValueChange = { onClick() })
    }
    val outset = LocalSettingsCardRowOutset.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.horizontalLayoutOutset(outset).then(modifier)
            .clip(uiRoundnessShape())
            .then(action)
            .alpha(if (isEnabled) 1f else 0.5f)
            .padding(horizontal = settingsCardRowHorizontalPadding(outset), vertical = 12.dp)
            .fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
        ) {
            BasicText(
                text = title,
                style = typography().xs.semiBold.copy(color = colorPalette().text),
                modifier = Modifier
                    .padding(bottom = 4.dp)
            )
            if (text != "")
                BasicText(
                    text = text,
                    style = typography().xs.semiBold.copy(color = colorPalette().textSecondary),
                )
            SelectedSettingValue(selectedValueText)
        }

        trailingContent?.invoke()

        if (titleSecondary != null) {
            BasicText(
                text = titleSecondary,
                style = typography().xxs.secondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Entry row that opens a text input dialog. */
@Composable
fun TextDialogSettingEntry(
    title: String,
    text: String,
    currentText: String,
    onTextSave: (String) -> Unit,
    modifier: Modifier = Modifier,
    isEnabled: Boolean = true,
    validationType: ValidationType = ValidationType.None
) {
    var showDialog by remember { mutableStateOf(false) }

    DialogPresence(visible = showDialog) {
        SettingsInputDialog(
            title = title,
            initialValue = currentText,
            placeholder = title,
            onDismiss = { showDialog = false },
            onSetValue = {
                onTextSave(it)
            }
        ).apply {
            showDialog()
            Render()
        }
    }
    SettingsEntry(
        title = title,
        text = text,
        isEnabled = isEnabled,
        onClick = { showDialog = true },
        trailingContent = { },
        modifier = modifier
    )
}

/** Entry row that opens a color picker; shows a color swatch. */
@Composable
fun ColorSettingEntry(
    title: String,
    text: String,
    color: Color,
    onColorSelected: (Color) -> Unit,
    modifier: Modifier = Modifier,
    isEnabled: Boolean = true
) {
    var showColorPicker by remember { mutableStateOf(false) }
    OtherSettingsEntry(
        title = title,
        text = text,
        icon = R.drawable.color_palette,
        isEnabled = isEnabled,
        onClick = { showColorPicker = true },
        trailingContent = { ColorPreviewSwatch(color, Modifier.size(20.dp)) },
        modifier = modifier,
    )

    DialogPresence(visible = showColorPicker) {
        DialogColorPicker(onDismiss = { showColorPicker = false }, initialColor = color) {
            onColorSelected(it)
            showColorPicker = false
            Toaster.n( R.string.settings_theme_color_applied_format, title )
        }
    }

}

/** Entry row with an icon as trailing content instead of an arrow. */
@Composable
fun ButtonBarSettingEntry(
    title: String,
    text: String,
    icon: Int,
    iconSize: Dp = 24.dp,
    iconColor: Color? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isEnabled: Boolean = true
) {
    SettingsEntry(
        title = title,
        text = text,
        isEnabled = isEnabled,
        onClick = onClick,
        trailingContent = {
            Image(
                painter = painterResource(icon),
                colorFilter = ColorFilter.tint(iconColor ?: colorPalette().text),
                modifier = Modifier.size(iconSize),
                contentDescription = null,
                contentScale = ContentScale.Fit
            )
        },
        modifier = modifier
    )

}
