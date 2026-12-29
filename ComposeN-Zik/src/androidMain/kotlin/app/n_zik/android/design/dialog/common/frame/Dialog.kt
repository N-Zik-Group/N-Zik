package app.n_zik.android.design.dialog.common.frame

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.feature.settings.components.common.search.SettingsDialogSearchScope

interface Dialog {

    companion object {
        /**
         * Space between top and bottom line of dialog.
         */
        const val VERTICAL_PADDING = 15

        /** Limits portrait width to keep the dialog accessible. */
        const val MAX_WIDTH_PORTRAIT = .95f

        /** Limits landscape width to keep the dialog accessible. */
        const val MAX_WIDTH_LANDSCAPE = .6f

        /** Limits portrait height to keep the dialog accessible. */
        const val MAX_HEIGHT_PORTRAIT = .8f

        /** Limits landscape height to keep the dialog accessible. */
        const val MAX_HEIGHT_LANDSCAPE = .8f
    }

    val bodyPadding: PaddingValues get() = PaddingValues(24.dp)

    @get:Composable
    val dialogTitle: String

    /** Use [showDialog] and [hideDialog] to change visibility. */
    var isActive: Boolean

    fun showDialog() { isActive = true }

    fun hideDialog() { isActive = false }

    fun requestDismiss() = hideDialog()

    @Composable
    fun DialogBody()

    @Composable
    fun Render() {
        SettingsDialogSearchScope(this) {
            DialogPresence(visible = isActive, inherit = true) {
                DialogFrame(
                    onDismiss = ::requestDismiss,
                    title = dialogTitle,
                    bodyPadding = bodyPadding,
                    footer = if (this@Dialog is InteractiveDialog) { { Buttons() } } else null
                ) {
                    Box(modifier = Modifier.weight(1f, fill = false)) {
                        DialogBody()
                    }
                }
            }
        }
    }
}
