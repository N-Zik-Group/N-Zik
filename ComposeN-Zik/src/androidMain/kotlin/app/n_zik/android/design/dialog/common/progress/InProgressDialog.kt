package app.n_zik.android.design.dialog.common.progress

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DefaultDialog
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.semiBold

/** Shows matching or loading progress with optional dismissal and cancellation actions. */
@Composable
fun InProgressDialog(
    total: Int,
    done: Int,
    text: String,
    onDismiss: (() -> Unit)? = null,
    message: String? = null,
    progressLabel: String? = null,
    onCancel: (() -> Unit)? = onDismiss,
) {
    DefaultDialog(
        onDismiss = { if (onDismiss != null) { onDismiss() } },
        title = text,
        footer = if (onCancel != null) {
            {
                ButtonRow(
                    buttons = listOf(
                        DialogButton(
                            text = stringResource(R.string.common_action_cancel),
                            onClick = onCancel,
                            danger = true
                        )
                    )
                )
            }
        } else null
    ) {
        InProgressDialogContent(total, done, message, progressLabel)
    }
}

@Composable
internal fun ColumnScope.InProgressDialogContent(
    total: Int,
    done: Int,
    message: String? = null,
    progressLabel: String? = null,
) {
    val palette = colorPalette()
    message?.let {
        BasicText(text = it, style = typography().s.copy(color = palette.text))
        Spacer(Modifier.height(16.dp))
    }
    val indicator = Modifier.size(48.dp).align(Alignment.CenterHorizontally)
    if (total > 0) {
        val progress = (done.toFloat() / total).coerceIn(0f, 1f)
        CircularWavyProgressIndicator(
            progress = { progress },
            modifier = indicator,
            color = palette.accent,
            trackColor = palette.background2,
        )
        BasicText(
            text = progressLabel ?: "$done / $total",
            modifier = Modifier.align(Alignment.CenterHorizontally),
            style = TextStyle(
                textAlign = TextAlign.Center,
                fontStyle = typography().xs.semiBold.fontStyle,
                color = palette.text,
            ),
            overflow = TextOverflow.Ellipsis,
        )
    } else {
        CircularWavyProgressIndicator(
            modifier = indicator,
            color = palette.accent,
            trackColor = palette.background2,
        )
    }
}
