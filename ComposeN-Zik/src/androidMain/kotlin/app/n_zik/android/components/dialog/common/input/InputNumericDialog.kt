package app.n_zik.android.components.dialog.common.input

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.frame.ButtonRow
import app.n_zik.android.components.dialog.common.frame.DefaultDialog
import app.n_zik.android.components.dialog.common.frame.DialogButton
import app.n_zik.android.components.dialog.common.presence.LocalDialogInput
import app.n_zik.android.components.dialog.common.presence.dialogInputEnabled
import app.n_zik.android.components.glass.controls.GlassTextField as TextField
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.typography
import app.n_zik.android.utils.ui.medium

/** Numeric input dialog on the shared [DefaultDialog]: a [TextField] (red container while invalid), the error line and a confirm / cancel [ButtonRow]. */
@Composable
internal fun InputNumericDialog(
    onDismiss: () -> Unit,
    title: String,
    value: String,
    range: IntRange,
    placeholder: String,
    setValue: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colorPalette = colorPalette()
    val txtFieldError = remember { mutableStateOf("") }
    val txtField = remember { mutableStateOf(value) }
    val emptyError = stringResource(R.string.common_validation_empty_value)
    val invalidError = stringResource(R.string.common_validation_invalid_input)
    val minimumError = stringResource(R.string.common_validation_minimum_value_format, range.first)
    val maximumError = stringResource(R.string.common_validation_maximum_value_format, range.last)

    fun submit() {
        val input = txtField.value.trim()
        val number = input.toIntOrNull()
        when {
            input.isEmpty() -> txtFieldError.value = emptyError
            number == null -> txtFieldError.value = invalidError
            number < range.first -> txtFieldError.value = minimumError
            number > range.last -> txtFieldError.value = maximumError
            else -> setValue(number)
        }
    }

    DefaultDialog(
        title = title,
        onDismiss = onDismiss,
        horizontalAlignment = Alignment.Start,
        modifier = modifier,
        footer = {
            ButtonRow(
                buttons = listOf(
                    DialogButton(
                        text = stringResource(R.string.common_action_cancel),
                        onClick = onDismiss,
                        danger = true
                    ),
                    DialogButton(
                        text = stringResource(R.string.common_action_apply),
                        primary = true,
                        onClick = ::submit
                    )
                )
            )
        }
    ) {
        val presentation = LocalDialogInput.current
        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier
                .fillMaxWidth()
        ) {
            TextField(
                modifier = Modifier
                    .fillMaxWidth(),
                colors = TextFieldDefaults.colors(
                    focusedPlaceholderColor = colorPalette.textDisabled,
                    unfocusedPlaceholderColor = colorPalette.textDisabled,
                    cursorColor = colorPalette.text,
                    focusedTextColor = colorPalette.text,
                    unfocusedTextColor = colorPalette.text,
                    focusedContainerColor = if (txtFieldError.value.isEmpty()) colorPalette.background1 else colorPalette.red,
                    unfocusedContainerColor = if (txtFieldError.value.isEmpty()) colorPalette.background1 else colorPalette.red,
                    focusedIndicatorColor = colorPalette.accent,
                    unfocusedIndicatorColor = colorPalette.textDisabled
                ),
                placeholder = { Text(text = placeholder) },
                value = txtField.value,
                enabled = dialogInputEnabled,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    if (presentation?.interactive != false) submit()
                }),
                onValueChange = {
                    txtField.value = it
                    txtFieldError.value = ""
                })
        }

        if (txtFieldError.value.isNotEmpty()) {
            BasicText(
                text = txtFieldError.value,
                style = typography().xs.medium,
                modifier = Modifier
                    .padding(vertical = 8.dp)
            )
        }
    }
}
