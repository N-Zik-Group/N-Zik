package app.n_zik.android.components.dialog.settings.shared

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.input.InputDialogConstraints
import app.n_zik.android.components.dialog.common.input.TextInputDialog
import app.n_zik.android.core.runtime.appTextResources

class SettingsInputDialog private constructor(
    activeState: MutableState<Boolean>,
    valueState: MutableState<TextFieldValue>,
    private val titleStr: String,
    private val placeholderStr: String,
    constraint: String,
    override val allowEmpty: Boolean,
    private val isPassword: Boolean,
    keyboardType: KeyboardType,
    private val validationError: (String) -> String?,
    private val onDismiss: () -> Unit,
    private val dismissOnSubmit: Boolean,
    private val submitting: Boolean,
    private val onSetValue: (String) -> Unit
): TextInputDialog(constraint) {

    companion object {
        @Composable
        operator fun invoke(
            title: String,
            initialValue: String = "",
            placeholder: String = "",
            constraint: String = InputDialogConstraints.ALL,
            allowEmpty: Boolean = false,
            isPassword: Boolean = false,
            keyboardType: KeyboardType = KeyboardType.Text,
            isValid: (String) -> Boolean = { true },
            invalidMessage: String? = null,
            validationError: (String) -> String? = {
                if (isValid(it)) null else invalidMessage ?: appTextResources().getString(R.string.common_validation_invalid_input)
            },
            onDismiss: () -> Unit,
            dismissOnSubmit: Boolean = true,
            submitting: Boolean = false,
            onSetValue: (String) -> Unit
        ): SettingsInputDialog {
            val instance = SettingsInputDialog(
                remember { mutableStateOf(true) },
                remember(initialValue) { mutableStateOf(TextFieldValue(initialValue)) },
                title,
                placeholder,
                constraint,
                allowEmpty,
                isPassword,
                keyboardType,
                validationError,
                onDismiss,
                dismissOnSubmit,
                submitting,
                onSetValue
            )
            return instance
        }
    }

    override val keyboardOption: KeyboardOptions = if (isPassword) {
        KeyboardOptions(keyboardType = KeyboardType.Password)
    } else {
        KeyboardOptions(keyboardType = keyboardType)
    }

    override val visualTransformation: VisualTransformation = if (isPassword) {
        PasswordVisualTransformation()
    } else {
        VisualTransformation.None
    }

    override val dialogTitle: String
        @Composable
        get() = titleStr

    @Composable
    override fun TextPlaceholder() {
        if (placeholderStr.isNotEmpty()) Text(placeholderStr)
    }

    override val inputEnabled: Boolean get() = !submitting

    override var value: TextFieldValue by valueState
    override var isActive: Boolean by activeState

    override fun hideDialog() {
        if (!isActive || submitting) return
        isActive = false
        onDismiss()
    }

    override fun onSet(newValue: String) {
        if (!isActive || submitting) return
        super.onSet(newValue)
        if (errorMessage.isNotEmpty()) return
        validationError(newValue)?.let {
            errorMessage = it
            return
        }
        onSetValue(newValue)
        if (dismissOnSubmit) hideDialog()
    }
}
