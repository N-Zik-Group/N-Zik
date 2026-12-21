package app.n_zik.android.feature.integrations.components

import androidx.compose.foundation.layout.Column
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
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.frame.DialogFrame
import app.n_zik.android.design.loading.ShimmerSlot
import app.n_zik.android.design.loading.ItemTextPlaceholder
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography

/** Shows module version and catalog details. */
@Composable
fun ModuleInfoDialog(
    title: String,
    content: String?,
    onDismiss: () -> Unit,
    loadingText: String? = null,
) {
    DialogFrame(onDismiss = onDismiss, title = title,
        bodyPadding = PaddingValues(0.dp),
        footer = {
            ButtonRow(
                buttons = listOf(
                    DialogButton(
                        text = stringResource(R.string.common_action_close),
                        onClick = onDismiss,
                        danger = true,
                    ),
                ),
            )
        }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Scrollable content so the banner never pushes the button row out
            // of the frame (CrashLogDialog pattern)
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()).padding(24.dp),
            ) {
                ShimmerSlot(content == null, placeholder = {
                    ItemTextPlaceholder(
                        text = loadingText,
                        style = typography().xs,
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = Int.MAX_VALUE,
                    )
                }) {
                    BasicText(
                        text = requireNotNull(content),
                        style = typography().xs.copy(color = colorPalette().textSecondary),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
