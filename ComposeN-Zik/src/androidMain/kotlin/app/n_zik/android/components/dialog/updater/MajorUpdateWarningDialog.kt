package app.n_zik.android.components.dialog.updater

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
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.helpers.ui.semiBold

/** Major update warning, on the shared [DialogFrame]: alert header, message and a single confirm [ButtonRow] pill. */
object MajorUpdateWarningDialog {
    var isActive: Boolean by mutableStateOf(false)

    @Composable
    fun Render(onConfirm: () -> Unit) {
        DialogPresence(visible = isActive, inherit = true) {

        DialogFrame(
            title = stringResource(R.string.updates_major_warning_title, BuildConfig.VERSION_NAME),
            onDismiss = {
                isActive = false
                onConfirm()
            },
            bodyPadding = PaddingValues(0.dp),
        footer = {
                ButtonRow(
                    buttons = listOf(
                        DialogButton(
                            text = stringResource(R.string.updates_warning_acknowledge),
                            icon = R.drawable.checkmark,
                            onClick = {
                                isActive = false
                                onConfirm()
                            },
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
                    tint = colorPalette().red,
                    modifier = Modifier.size(32.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))


                // Message
                BasicText(
                    text = stringResource(R.string.updates_major_warning_message),
                    style = typography().s.semiBold.copy(color = colorPalette().text),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        }
    }
}
