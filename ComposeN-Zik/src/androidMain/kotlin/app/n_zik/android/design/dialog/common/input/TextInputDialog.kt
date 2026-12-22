package app.n_zik.android.design.dialog.common.input

import androidx.annotation.CallSuper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandIn
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.password
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import org.intellij.lang.annotations.MagicConstant
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.frame.Dialog
import app.n_zik.android.design.dialog.common.presence.LocalDialogInput
import app.n_zik.android.design.dialog.common.presence.dialogInputEnabled
import app.n_zik.android.design.glass.controls.GlassTextField as TextField
import app.n_zik.android.app.runtime.appTextResources
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.layout.modifiers.conditional

abstract class TextInputDialog(
    @MagicConstant(valuesFromClass = InputDialogConstraints::class)
    constraint: String,
    private val focusOnOpen: Boolean = false,
): InputDialog {

    private val constraintRegex: Regex = Regex( constraint )

    /** Whether the [value] is allow to be empty when [onSet] is called. */
    open val allowEmpty: Boolean = false

    /** Use a password transformation for sensitive input. */
    open val visualTransformation: VisualTransformation = VisualTransformation.None

    protected open val inputEnabled: Boolean get() = true

    var errorMessage: String by mutableStateOf("")

    override fun onValueChanged(newValue: String): Boolean {
        val result = newValue.matches( constraintRegex )
        if( !result )
            errorMessage = appTextResources().getString( R.string.common_validation_invalid_input )
        else
            errorMessage = ""

        return result
    }

    @CallSuper
    override fun onSet( newValue: String ) {
        errorMessage = if (!allowEmpty && newValue.isBlank()) {
            appTextResources().getString(R.string.common_validation_empty_value)
        } else ""
    }

    @Composable
    override fun DialogBody() {
        val presentation = LocalDialogInput.current
        val focusModifier = if (focusOnOpen) {
            val requester = remember { FocusRequester() }
            LaunchedEffect(isActive) {
                if (isActive) requester.requestFocus()
            }
            Modifier.focusRequester(requester)
        } else Modifier

        Column {
            TextField(
                enabled = dialogInputEnabled && inputEnabled,
                value = value,
                onValueChange = {
                    if( onValueChanged( it.text ) )
                        value = it
                },
                placeholder = { TextPlaceholder() },
                singleLine = true,
                keyboardOptions = if (keyboardOption.imeAction == ImeAction.Default || keyboardOption.imeAction == ImeAction.Unspecified) {
                    keyboardOption.copy(imeAction = ImeAction.Done)
                } else keyboardOption,
                keyboardActions = KeyboardActions(onDone = {
                    if (presentation?.interactive != false && inputEnabled && isActive) onSet(value.text)
                }),
                visualTransformation = visualTransformation,
                leadingIcon = { LeadingIcon() },
                trailingIcon = { TrailingIcon() },
                modifier = focusModifier.fillMaxWidth()
                .conditional( keyboardOption.keyboardType == KeyboardType.Password
                        || keyboardOption.keyboardType == KeyboardType.NumberPassword
                ) {
                    semantics { password() }
                },
                colors = InputDialog.defaultTextFieldColors()
                                    .copy(
                                        errorTextColor = colorPalette().text,
                                        errorContainerColor = colorPalette().background1,
                                        errorIndicatorColor = Color.Red
                                    ),
                isError = errorMessage.isNotEmpty()
            )

            AnimatedVisibility(
                visible = errorMessage.isNotEmpty(),
                enter = fadeIn() + slideInHorizontally() + expandIn(),
            ) {
                BasicText(
                    text = errorMessage,
                    style = typography().xs.copy( color = Color(android.graphics.Color.RED) ),
                    modifier = Modifier.fillMaxWidth( .7f )
                                        .padding( top = Dialog.VERTICAL_PADDING.dp )
                )
            }
        }
    }
}
