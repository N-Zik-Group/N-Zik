package app.n_zik.android.feature.library.songs.dialog.library

import android.content.Context
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.input.InputDialogConstraints
import app.n_zik.android.design.dialog.common.input.TextInputDialog
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.profiles.storage.boundProcessStorageIdentity
import app.n_zik.android.app.runtime.appTextResources
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.core.coroutines.NzikDispatchers

abstract class RenameDialog(
    activeState: MutableState<Boolean>,
    valueState: MutableState<TextFieldValue>
): TextInputDialog(InputDialogConstraints.ALL), MenuIcon, Descriptive {

    override var isActive: Boolean by activeState
    override var value: TextFieldValue by valueState

    override fun onShortClick() = showDialog()

    @Composable
    override fun LeadingIcon() = Icon(
        painter = icon,
        tint = colorPalette().text,
        contentDescription = stringResource(R.string.accessibility_rename_dialog_text_box_icon),
        modifier = Modifier.size( 20.dp )
    )
}

/** Keeps the draft open until the serialized database write commits. */
abstract class StoredRenameDialog(
    active: MutableState<Boolean>,
    input: MutableState<TextFieldValue>,
    private val scope: CoroutineScope,
    private val context: Context,
) : RenameDialog(active, input) {
    private var openingOwner: ProfileStorageIdentity? = null
    private var saving by mutableStateOf(false)
    override val inputEnabled: Boolean get() = !saving

    protected abstract fun loadDraft()

    final override fun showDialog() {
        if (isActive) return
        loadDraft()
        errorMessage = ""
        openingOwner = boundProcessStorageIdentity() ?: ProfileWorkOwner.capture(context)
        super.showDialog()
    }

    override fun hideDialog() {
        if (!saving) super.hideDialog()
    }

    @Composable
    override fun Buttons() = ButtonRow(listOf(
        DialogButton(stringResource(R.string.common_action_cancel), ::hideDialog, danger = true, enabled = !saving),
        DialogButton(submitText, { onSet(value.text) }, primary = true, enabled = !saving),
    ))

    protected fun saveRename(showSuccess: Boolean = true, write: suspend Database.() -> Unit) {
        if (!isActive || saving) return
        val owner = openingOwner
        saving = true
        scope.launch(NzikDispatchers.UI) {
            try {
                Database.awaitWriteBatch {
                    transaction {
                        check(owner != null && ProfileWorkOwner.isBound(context, owner)) { "Rename profile changed" }
                        write()
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("RenameDialog").e(error, "Could not save metadata")
                errorMessage = appTextResources().getString(R.string.metadata_rename_failed)
                return@launch
            } finally {
                saving = false
            }
            hideDialog()
            if (showSuccess) Toaster.done()
        }
    }
}
