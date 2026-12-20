package app.n_zik.android.components.dialog.common.confirmation

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.frame.ButtonRow
import app.n_zik.android.components.dialog.common.frame.DialogButton
import app.n_zik.android.components.dialog.common.frame.DialogFrame
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.typography

/**
 * Simple confirm/cancel dialog on the shared [DialogFrame].
 */
@Composable
fun ConfirmationDialog(
    text: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    cancelText: String = stringResource(R.string.common_action_cancel),
    confirmText: String,
    onCancel: () -> Unit = onDismiss,
    title: String,
    dismissOnConfirm: Boolean = true,
    confirmEnabled: Boolean = true,
    bodyModifier: Modifier = Modifier,
) {
    DialogFrame(
        onDismiss = onDismiss,
        title = title,
        modifier = modifier,
        bodyPadding = PaddingValues(0.dp),
        footer = {
            ButtonRow(
                buttons = listOf(
                    DialogButton(
                        text = cancelText,
                        onClick = onCancel,
                        danger = true
                    ),
                    DialogButton(
                        text = confirmText,
                        onClick = {
                            onConfirm()
                            if (dismissOnConfirm) onDismiss()
                        },
                        primary = true,
                        enabled = confirmEnabled,
                    )
                )
            )
        }
    ) {
        BasicText(
            text = text,
            style = typography().s.copy(
                color = colorPalette().text
            ),
            modifier = bodyModifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()).padding(24.dp)
        )
    }
}
