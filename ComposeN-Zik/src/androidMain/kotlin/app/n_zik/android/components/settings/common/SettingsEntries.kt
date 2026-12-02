package app.n_zik.android.components.settings.common

import app.n_zik.android.components.ui.horizontalLayoutOutset
import androidx.compose.ui.draw.rotate
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

import app.n_zik.android.enums.ValidationType
import app.n_zik.android.ui.components.themed.HeaderIconButton
import app.n_zik.android.ui.components.themed.IDialog
import app.n_zik.android.utils.secondary
import app.n_zik.android.utils.semiBold
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.R
import app.n_zik.android.colorPalette
import app.n_zik.android.components.dialog.common.DialogColorPicker
import app.n_zik.android.components.dialog.common.ColorPreviewSwatch
import app.n_zik.android.components.dialog.common.DialogPresence
import app.n_zik.android.components.dialog.common.StringListDialog
import app.n_zik.android.components.dialog.common.ValueSelectorDialog
import app.n_zik.android.components.dialog.settings.SettingsInputDialog
import app.n_zik.android.components.ui.iconBadgeBackground
import app.n_zik.android.components.ui.sliders.Slider
import app.n_zik.android.components.ui.toggles.Switch
import app.n_zik.android.typography
import app.n_zik.android.ui.components.themed.ItemTextPlaceholder
import app.n_zik.android.ui.components.themed.MeasuredMetadataPlaceholder
import app.n_zik.android.uiRoundnessShape
import app.n_zik.android.utils.shimmerEffect
import java.text.NumberFormat
import java.text.ParsePosition
import java.util.Locale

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
private fun SelectedSettingValue(text: String?) {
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

/** Slider entry with a manual value entry dialog. */
@Composable
fun SliderSettingsEntry(
    title: String,
    text: String,
    state: Float,
    range: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    onSlide: (Float) -> Unit = { },
    onSlideComplete: () -> Unit = { },
    toDisplay: @Composable (Float) -> String = { it.toInt().toString() },
    stepSize: Float = 0.1f,
    defaultValue: Float? = null,
    drawValuePoints: Boolean = defaultValue != null,
    isEnabled: Boolean = true,
    usePadding: Boolean = true,
    icon: Int? = null,
    isIntegerOnly: Boolean = false,
    inputValueText: ((Float) -> String)? = null,
    inputScale: Float = 1f,
    inputFractionDigits: Int = 1,
    snapToSteps: Boolean = false,
    snapToDefault: Boolean = true,
    trailingContent: (@Composable () -> Unit)? = null,
) = Column(modifier = modifier) {

    val inputLocale = LocalConfiguration.current.locales[0]
    val manualEnterDialog = object: IDialog {
        override val keyboardType = sliderInputKeyboardType(range, isIntegerOnly)

        override fun isValidInput(value: String): Boolean = parseSliderSettingValue(value, inputLocale, inputScale, range, isIntegerOnly) != null

        var valueFloat: Float by remember( state ) { mutableFloatStateOf( state ) }

        override val dialogTitle: String
            @Composable
            get() = stringResource( R.string.common_value_input_hint )

        override var isActive: Boolean by rememberSaveable { mutableStateOf(false) }
        override var value: String by remember(valueFloat, inputLocale, inputScale, inputFractionDigits) {
            val displayValue = valueFloat * inputScale
            val isInteger = isIntegerOnly || kotlin.math.abs(displayValue - kotlin.math.round(displayValue)) < 0.001f
            val formatted = inputValueText?.invoke(displayValue)
                ?: NumberFormat.getNumberInstance(inputLocale).apply {
                    isGroupingUsed = false
                    maximumFractionDigits = if (isInteger) 0 else inputFractionDigits
                }.format(displayValue.toDouble())
            mutableStateOf(formatted)
        }

        override fun onSet(newValue: String) {
            if (newValue == value) {
                onDismiss()
                return
            }
            valueFloat = parseSliderSettingValue(newValue, inputLocale, inputScale, range, isIntegerOnly) ?: return
            onSlide( this.valueFloat )
            onSlideComplete()

            onDismiss()
        }
    }
    manualEnterDialog.Render()

    if (icon != null) {
        OtherSettingsEntry(
            title = title,
            text = "$text (${toDisplay(state)})",
            icon = icon,
            onClick = manualEnterDialog::onShortClick,
            trailingContent = trailingContent,
            isEnabled = isEnabled,
        )
    } else {
        SettingsEntry(
            title = title,
            text = "$text (${toDisplay(state)})",
            onClick = manualEnterDialog::onShortClick,
            isEnabled = isEnabled,
            trailingContent = trailingContent
        )
    }

    Slider(
        isEnabled = isEnabled,
        state = state,
        setState = { value: Float ->
            manualEnterDialog.valueFloat = value
            onSlide(value)
        },
        onSlideComplete = onSlideComplete,
        range = range,
        stepSize = stepSize,
        defaultValue = defaultValue,
        drawValuePoints = drawValuePoints,
        snapToSteps = snapToSteps,
        snapToDefault = snapToDefault,
        modifier = Modifier
            .height(36.dp)
            .let { if (usePadding) it.padding(horizontal = 16.dp) else it }
            .padding(vertical = 16.dp)
            .fillMaxWidth()
    )
}

/** Icon entry row with a chevron arrow, for navigation-style settings. */
@Composable
fun OtherSettingsEntry(
    title: String,
    text: String,
    icon: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isEnabled: Boolean = true,
    selectedValueText: String? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    shimmer: Boolean = false,
    titlePrefix: (@Composable () -> Unit)? = null,
    shimmerText: Boolean = false,
    selectedValueLoading: Boolean = false,
    descriptionLoading: Boolean = false,
) {
    val clickable = isEnabled && !shimmer && !selectedValueLoading
    val outset = LocalSettingsCardRowOutset.current
    Surface(
        modifier = Modifier.horizontalLayoutOutset(outset).then(modifier)
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(uiRoundnessShape())
            .alpha(if (isEnabled || shimmer) 1f else 0.5f)
            .semantics { if (!clickable) this[SemanticsProperties.Disabled] = Unit }
            .clickable(enabled = clickable, onClick = onClick),
        color = Color.Transparent
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = settingsCardRowHorizontalPadding(outset), vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (shimmer) {
                    Spacer(Modifier.size(32.dp).clip(uiRoundnessShape()).shimmerEffect())
                } else Box(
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
                        tint = colorPalette().accent,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    if (shimmer || shimmerText) {
                        MeasuredMetadataPlaceholder(title, typography().s.semiBold)
                    } else if (titlePrefix == null) {
                        BasicText(text = title, style = typography().s.semiBold.copy(color = colorPalette().text))
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            titlePrefix()
                            BasicText(text = title, style = typography().s.semiBold.copy(color = colorPalette().text))
                        }
                    }
                    if (descriptionLoading) {
                        Spacer(Modifier.height(2.dp))
                        ItemTextPlaceholder(null, typography().xs, width = 0.48f)
                    } else if (text.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        if (shimmer || shimmerText) MeasuredMetadataPlaceholder(text, typography().xs)
                        else BasicText(
                            text = text,
                            style = typography().xs.copy(
                                color = colorPalette().textSecondary
                            )
                        )
                    }
                    if (selectedValueLoading) {
                        Spacer(modifier = Modifier.height(8.dp))
                        ItemTextPlaceholder(null, typography().xs.copy(fontWeight = FontWeight.Bold), width = 0.48f)
                    } else if (!shimmer) {
                        SelectedSettingValue(selectedValueText)
                    }
                }

                if (trailingContent != null) {
                    trailingContent()
                }

                if (shimmer) {
                    Spacer(Modifier.size(16.dp).clip(uiRoundnessShape()).shimmerEffect())
                } else Icon(
                    painter = painterResource(R.drawable.chevron_forward),
                    tint = colorPalette().textSecondary,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/** Icon entry row that opens an enum value selector dialog. */
@Composable
inline fun <reified T : Enum<T>> OtherEnumValueSelectorSettingsEntry(
    title: String,
    icon: Int,
    text: String? = null,
    selectedValue: T,
    noinline onValueSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    noinline trailingContent: (@Composable () -> Unit)? = null,
    values: List<T> = enumValues<T>().toList(),
    noinline valueText: @Composable (T) -> String  = { it.name }
) = OtherValueSelectorSettingsEntry(title, icon, text, selectedValue, onValueSelected, modifier, trailingContent, values, valueText)

/** Icon entry row that opens a selector over the supplied values. */
@Composable
fun <T> OtherValueSelectorSettingsEntry(
    title: String,
    icon: Int,
    text: String? = null,
    selectedValue: T,
    onValueSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    trailingContent: (@Composable () -> Unit)? = null,
    values: List<T>,
    valueText: @Composable (T) -> String,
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
            onValueSelected = {
                onValueSelected(it)
                isShowingDialog = false
            },
            valueText = valueText
        )
    }

    val selectedValueLabel = valueText(selectedValue)
    OtherSettingsEntry(
        title = title,
        text = selectorDescription(text, selectedValueLabel),
        selectedValueText = selectedValueLabel,
        icon = icon,
        modifier = modifier,
        trailingContent = trailingContent,
        onClick = { isShowingDialog = true }
    )
}

/** Icon entry row for display-only (non-clickable) information. */
@Composable
fun OtherInfoSettingsEntry(
    title: String,
    text: String,
    icon: Int,
    modifier: Modifier = Modifier,
    selectedValueText: String? = null,
    shimmerText: Boolean = false,
) {
    val outset = LocalSettingsCardRowOutset.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(uiRoundnessShape()),
        color = Color.Transparent
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = settingsCardRowHorizontalPadding(outset) - outset, vertical = 12.dp),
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
                        tint = colorPalette().accent,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    if (shimmerText) MeasuredMetadataPlaceholder(title, typography().s.semiBold)
                    else BasicText(
                        text = title,
                        style = typography().s.semiBold.copy(
                            color = colorPalette().text
                        )
                    )
                    if (text.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        if (shimmerText) MeasuredMetadataPlaceholder(text, typography().xs)
                        else BasicText(
                            text = text,
                            style = typography().xs.copy(
                                color = colorPalette().textSecondary
                            )
                        )
                    }
                    SelectedSettingValue(selectedValueText)
                }
            }
        }
    }
}

/** Icon entry row with a trash action and a chevron arrow. */
@Composable
fun CacheSettingsEntry(
    title: String,
    text: String,
    icon: Int,
    onClick: () -> Unit,
    onTrashClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectedValueText: String? = null
) {
    val outset = LocalSettingsCardRowOutset.current
    Surface(
        modifier = Modifier.horizontalLayoutOutset(outset).then(modifier)
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(uiRoundnessShape())
            .clickable(onClick = onClick),
        color = Color.Transparent
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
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
                        tint = colorPalette().accent,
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
                    SelectedSettingValue(selectedValueText)
                }

                HeaderIconButton(
                    icon = R.drawable.trash,
                    enabled = true,
                    color = colorPalette().text,
                    onClick = onTrashClick
                )

                Icon(
                    painter = painterResource(R.drawable.chevron_forward),
                    tint = colorPalette().textSecondary,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/** Compact icon entry row with title, text and a chevron arrow. */
@Composable
fun ModernSettingsEntry(
    title: String,
    text: String,
    icon: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    expanded: Boolean? = null,
) {

    val chevronRotation = if (expanded == null) {
        0f
    } else {
        animateFloatAsState(
            targetValue = if (expanded) 90f else 0f,
            animationSpec = tween(300),
            label = "settingsChevronRotation"
        ).value
    }

    val outset = LocalSettingsCardRowOutset.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.horizontalLayoutOutset(outset).then(modifier)
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(uiRoundnessShape())
            .clickable(onClick = onClick)
            .padding(horizontal = settingsCardRowHorizontalPadding(outset), vertical = 12.dp)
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
                        tint = colorPalette().accent,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    BasicText(
                        text = title,
                        style = typography().xs.semiBold.copy(color = colorPalette().text),
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                    if (text.isNotEmpty()) {
                        BasicText(
                            text = text,
                            style = typography().xxs.secondary.copy(color = colorPalette().textSecondary),
                        )
                    }
                }

                Icon(
                    painter = painterResource(R.drawable.chevron_forward),
                    tint = colorPalette().textSecondary,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp).rotate(chevronRotation)
                )
    }
}

/** Parses a complete localized number, while still accepting an ASCII decimal from pasted input. */
internal fun parseSliderInput(text: String, locale: Locale): Float? {
    val input = text.trim()
    val position = ParsePosition(0)
    val localized = NumberFormat.getNumberInstance(locale).apply { isGroupingUsed = false }
        .parse(input, position)
    val value = if (localized != null && position.index == input.length) {
        localized.toFloat()
    } else {
        input.replace(',', '.').toFloatOrNull()
    }
    return value?.takeIf(Float::isFinite)
}

internal fun sliderInputKeyboardType(range: ClosedFloatingPointRange<Float>, integerOnly: Boolean): KeyboardType = when {
    range.start < 0f -> if (integerOnly) KeyboardType.NumberSigned else KeyboardType.DecimalSigned
    integerOnly -> KeyboardType.Number
    else -> KeyboardType.Decimal
}

internal fun parseSliderSettingValue(
    text: String,
    locale: Locale,
    inputScale: Float,
    range: ClosedFloatingPointRange<Float>,
    integerOnly: Boolean = false,
): Float? {
    val input = parseSliderInput(text, locale) ?: return null
    val value = input / inputScale
    if (integerOnly) return value.takeIf { input % 1f == 0f && it in range }
    return value.coerceIn(range.start, range.endInclusive)
}
