package app.n_zik.android.components.extensions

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
import app.n_zik.android.components.dialog.common.ButtonRow
import app.n_zik.android.components.dialog.common.DialogButton
import app.n_zik.android.components.dialog.common.DialogFrame
import app.n_zik.android.components.ui.loading.ShimmerSlot
import app.n_zik.android.ui.components.themed.ItemTextPlaceholder
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.typography

/**
 * Module info dialog (spec-ffmpeg-extension-module): title + version/catalog
 * text block + a single OK pill on the shared [DialogFrame].
 */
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
