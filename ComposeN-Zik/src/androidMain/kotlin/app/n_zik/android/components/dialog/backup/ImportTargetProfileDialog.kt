package app.n_zik.android.components.dialog.backup

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.n_zik.android.utils.medium
import app.n_zik.android.R
import app.n_zik.android.colorPalette
import app.n_zik.android.components.dialog.common.ButtonRow
import app.n_zik.android.components.dialog.common.DialogButton
import app.n_zik.android.components.dialog.common.InteractiveDialog
import app.n_zik.android.components.import.ProfileTargetOption
import app.n_zik.android.typography
import app.n_zik.android.uiRoundnessShape
import app.n_zik.android.utils.semiBold

/**
 * The "Import into which profile?" dialog (NZik dialog frame, like [ImportBackupDialog]):
 * a radio list of the local profiles (the active one marked) plus the file-tag row
 * when it is unknown. The import button stays disabled until a profile is picked, so
 * an import can never run without an explicit target; the outside tap cancels and
 * reports back to the host, which aborts the pending chain (nothing was written yet).
 */
object ImportTargetProfileDialog : InteractiveDialog {

    override val bodyPadding: PaddingValues get() = PaddingValues(0.dp)

    override val dialogTitle: String
        @Composable
        get() = stringResource(R.string.backup_import_target_profile_title)

    override var isActive: Boolean by mutableStateOf(false)

    private var options: List<ProfileTargetOption> by mutableStateOf(emptyList())
    private var selectedId: String? by mutableStateOf(null)
    private var onTarget: ((String) -> Unit)? by mutableStateOf(null)
    private var onSelectionChanged: ((String) -> Unit)? = null
    private var onDismiss: (() -> Unit)? by mutableStateOf(null)

    /** Shows the dialog. [onDismiss] fires when it is cancelled (outside tap). */
    fun show(
        options: List<ProfileTargetOption>,
        preselectedId: String?,
        onSelectionChanged: (String) -> Unit,
        onTarget: (String) -> Unit,
        onDismiss: () -> Unit,
    ) {
        this.options = options
        selectedId = preselectedId
        this.onSelectionChanged = onSelectionChanged
        this.onTarget = onTarget
        this.onDismiss = onDismiss
        isActive = true
    }

    // The framework calls hideDialog() on the outside tap — report the cancel so the
    // host can abort the pending chain.
    override fun hideDialog() {
        val action = onDismiss
        clear()
        action?.invoke()
    }

    fun clear() {
        isActive = false
        onTarget = null
        onDismiss = null
        onSelectionChanged = null
    }

    private fun select(id: String) {
        selectedId = id
        onSelectionChanged?.invoke(id)
    }

    @Composable
    override fun DialogBody() {
        DisposableEffect(Unit) {
            onDispose {
                if (!isActive) {
                    options = emptyList()
                    selectedId = null
                }
            }
        }
        val activeLabel = stringResource(R.string.profile_active)
        Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(24.dp).selectableGroup()) {
            options.forEach { option ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(uiRoundnessShape())
                        .selectable(
                            selected = selectedId == option.id,
                            enabled = isActive,
                            role = Role.RadioButton,
                            onClick = { select(option.id) },
                        )
                        .padding(vertical = 8.dp, horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = selectedId == option.id,
                        onClick = null,
                        colors = RadioButtonDefaults.colors(
                            selectedColor = colorPalette().text,
                            unselectedColor = colorPalette().textSecondary
                        ),
                        modifier = Modifier.size(20.dp)
                    )

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = buildString {
                                append(option.displayName)
                                if (option.isActive) {
                                    append("  (")
                                    append(activeLabel)
                                    append(")")
                                }
                            },
                            style = typography().xs.semiBold,
                            color = colorPalette().text
                        )
                        if (option.fromFileTag) {
                            Text(
                                text = stringResource(R.string.backup_import_target_from_file),
                                style = typography().xxs,
                                color = colorPalette().textSecondary
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    override fun Buttons() = ButtonRow(
        buttons = listOf(
            DialogButton(
                text = stringResource(R.string.common_action_import),
                onClick = {
                    val id = selectedId
                    if (isActive && id != null) {
                        val action = onTarget
                        clear()
                        action?.invoke(id)
                    }
                },
                enabled = isActive && selectedId != null,
                primary = true
            )
        )
    )
}
