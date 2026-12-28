package app.n_zik.android.components.dialog.updater

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.BuildConfig
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.frame.DialogFrame
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.design.styling.typography

/** Shows the installed version in the major update warning. */
object MajorUpdateWarningDialog {
    var isActive: Boolean by mutableStateOf(false)

    @Composable
    fun Render(onConfirm: () -> Unit) {
        DialogPresence(visible = isActive, inherit = true) {
            UpdateWarningFrame(
                title = stringResource(R.string.updates_major_warning_title, BuildConfig.VERSION_NAME),
                messageRes = R.string.updates_major_warning_message,
                iconTint = { colorPalette().red },
            ) {
                isActive = false
                onConfirm()
            }
        }
    }
}

@Composable
internal fun UpdateWarningFrame(
    title: String,
    @StringRes messageRes: Int,
    iconTint: @Composable () -> Color,
    onAcknowledge: () -> Unit,
) {
    DialogFrame(
        title = title,
        onDismiss = onAcknowledge,
        bodyPadding = PaddingValues(0.dp),
        footer = {
            ButtonRow(
                buttons = listOf(
                    DialogButton(
                        text = stringResource(R.string.updates_warning_acknowledge),
                        icon = R.drawable.checkmark,
                        onClick = onAcknowledge,
                        primary = true
                    )
                )
            )
        }
    ) {
        Column(
            modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                painter = painterResource(R.drawable.alert),
                contentDescription = null,
                tint = iconTint(),
                modifier = Modifier.size(32.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            BasicText(
                text = stringResource(messageRes),
                style = typography().s.semiBold.copy(color = colorPalette().text),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
