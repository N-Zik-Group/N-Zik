package app.n_zik.android.components.dialog.common.actions

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.input.KeyboardType
import app.n_zik.android.components.dialog.common.presence.DialogPresence
import app.n_zik.android.components.dialog.settings.shared.SettingsInputDialog
import app.n_zik.android.components.tab.toolbar.Dialog

interface IDialog: Dialog {

    var value: String
    val keyboardType: KeyboardType get() = KeyboardType.Text
    fun isValidInput(value: String): Boolean = true
    val placeholder: String
        @Composable
        get() = ""

    /**
     * What happens when user hits "Confirm" button
     */
    fun onSet( newValue: String )

    /** Handles back presses and outside taps. */
    fun onDismiss() { isActive = false }

    @Composable
    override fun Render() {
        DialogPresence(visible = isActive, inherit = true) {

        SettingsInputDialog(
            title = dialogTitle,
            initialValue = value,
            placeholder = placeholder,
            keyboardType = keyboardType,
            isValid = ::isValidInput,
            onDismiss = ::onDismiss,
            onSetValue = ::onSet
        ).apply {
            showDialog()
            Render()
        }
        }
    }
}
