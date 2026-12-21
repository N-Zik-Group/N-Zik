package app.n_zik.android.feature.backup.exporting.dialog

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.TextFieldValue
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.input.InputDialogConstraints
import app.n_zik.android.design.dialog.common.input.TextInputDialog
import app.n_zik.android.design.helpers.toast.Toaster

abstract class ExportToFileDialog(
    valueState: MutableState<TextFieldValue>,
    activeState: MutableState<Boolean>,
    private val launcher: ManagedActivityResultLauncher<String, Uri?>
): TextInputDialog(InputDialogConstraints.ALL) {

    abstract val extension: String
    override val keyboardOption: KeyboardOptions = KeyboardOptions.Default
    override val allowEmpty: Boolean = true

    override var value: TextFieldValue by valueState
    override var isActive: Boolean by activeState

    /**
     * Called when input field is left empty.
     */
    abstract fun defaultFileName(): String

    protected open fun onDocumentPickerLaunch() = Unit

    override fun onSet( newValue: String ) {
        super.onSet( newValue )
        if( errorMessage.isNotEmpty() ) return

        /** Create another reference so any changes applied to this variable instead of [newValue]. So that [newValue] remains immutable */
        val fileName = newValue.ifBlank( ::defaultFileName )

        try {
            onDocumentPickerLaunch()
            launcher.launch( "$fileName.$extension" )
        } catch ( _: ActivityNotFoundException) {
            Toaster.e( R.string.common_error_no_document_handler )
        } finally { hideDialog() }
    }
}
