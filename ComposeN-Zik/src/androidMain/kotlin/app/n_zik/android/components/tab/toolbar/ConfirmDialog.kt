package app.n_zik.android.components.tab.toolbar

import androidx.compose.runtime.Composable
import app.n_zik.android.components.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.components.dialog.common.presence.DialogPresence

interface ConfirmDialog: Dialog {

    /** Short action heading; [dialogTitle] remains the confirmation question. */
    @get:Composable
    val confirmationTitle: String

    @get:Composable
    val confirmationAction: String

    val dismissOnConfirm: Boolean get() = true


    /**
     * What happens when user hits "Confirm" button.
     */
    fun onConfirm()

    /** Handles back presses and outside taps. */
    fun onDismiss() { isActive = false }

    @Composable
    override fun Render() {
        DialogPresence(visible = isActive, inherit = true) {

        ConfirmationDialog(
            title = confirmationTitle,
            confirmText = confirmationAction,
            text = dialogTitle,
            onDismiss = ::onDismiss,
            onConfirm = ::onConfirm,
            dismissOnConfirm = dismissOnConfirm,
        )
        }
    }
}
