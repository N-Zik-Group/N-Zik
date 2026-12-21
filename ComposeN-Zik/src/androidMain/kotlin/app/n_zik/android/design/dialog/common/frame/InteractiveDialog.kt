package app.n_zik.android.design.dialog.common.frame

import androidx.compose.runtime.Composable

interface InteractiveDialog: Dialog {

    /** Supplies the [ButtonRow] below the body in [Dialog.Render]. */
    @Composable
    fun Buttons()
}
