package app.n_zik.android.components.settings.common.controls

import java.text.NumberFormat
import java.text.ParsePosition
import java.util.Locale

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

import app.n_zik.android.components.ui.sliders.Slider
import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.actions.IDialog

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
