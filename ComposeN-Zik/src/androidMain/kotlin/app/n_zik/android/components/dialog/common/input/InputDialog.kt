package app.n_zik.android.components.dialog.common.input

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.frame.ButtonRow
import app.n_zik.android.components.dialog.common.frame.DialogButton
import app.n_zik.android.components.dialog.common.frame.InteractiveDialog
import app.n_zik.android.components.dialog.common.presence.dialogInputEnabled
import app.n_zik.android.components.glass.controls.GlassTextField as TextField
import app.n_zik.android.components.glass.controls.withInputPalette
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.surfaceColor

interface InputDialog: InteractiveDialog {

    companion object {
        @Composable
        @JvmStatic
        fun defaultTextFieldColors(): TextFieldColors =
            TextFieldDefaults.colors(
                focusedContainerColor = surfaceColor(colorPalette().background1),
                unfocusedContainerColor = colorPalette().background0,
            ).withInputPalette(colorPalette())
    }

    val submitText: String
        @Composable get() = stringResource(R.string.common_action_save)

    val keyboardOption: KeyboardOptions

    var value: TextFieldValue

    fun onValueChanged( newValue: String ): Boolean

    fun onSet( newValue: String )

    /** Shows a placeholder when [value] is empty without contributing a value. */
    @Composable
    fun TextPlaceholder() {}

    @Composable
    fun LeadingIcon() {}

    @Composable
    fun TrailingIcon() {}

    @Composable
    override fun Buttons() = ButtonRow(
        buttons = listOf(
            DialogButton(
                text = stringResource(R.string.common_action_cancel),
                onClick = ::hideDialog,
                danger = true
            ),
            DialogButton(
                text = submitText,
                onClick = { onSet( value.text ) },
                primary = true
            )
        )
    )

    @Composable
    override fun DialogBody() {
        TextField(
            enabled = dialogInputEnabled,
            value = value,
            onValueChange = {
                if( onValueChanged( it.text ) )
                    value = it
            },
            placeholder = { TextPlaceholder() },
            maxLines = 1,
            keyboardOptions = keyboardOption,
            leadingIcon = { LeadingIcon() },
            trailingIcon = { TrailingIcon() },
            modifier = Modifier.fillMaxWidth(),
            colors = defaultTextFieldColors()
        )
    }
}
