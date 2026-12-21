package app.n_zik.android.feature.maintenance.logs.dialog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.frame.ContentFramedDialog

/** Single-log viewer opened from Maintenance and hosted in the persistent header. */
object DebugLogDialog : ContentFramedDialog {
    override val dialogTitle: String
        @Composable get() = stringResource(R.string.maintenance_debug_logs)

    override var isActive: Boolean by mutableStateOf(false)

    @Composable
    override fun DialogBody() = LogExportDialogBody(dialogTitle, 0, ::hideDialog)
}
