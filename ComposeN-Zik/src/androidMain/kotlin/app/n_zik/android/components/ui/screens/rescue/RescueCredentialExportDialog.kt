package app.n_zik.android.components.ui.screens.rescue

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.frame.ButtonRow
import app.n_zik.android.components.dialog.common.frame.DialogButton
import app.n_zik.android.components.dialog.common.frame.DialogFrame
import app.n_zik.android.components.ui.toggles.NzikCheckbox
import app.n_zik.android.ui.styling.colorPalette

@Composable
internal fun RescueCredentialExportDialog(
    includeYtb: MutableState<Boolean>,
    includeDiscord: MutableState<Boolean>,
    includeLastfm: MutableState<Boolean>,
    includeGitHub: MutableState<Boolean>,
    includeProxy: MutableState<Boolean>,
    onDismiss: () -> Unit,
    onExport: () -> Unit,
) {
    DialogFrame(
        onDismiss = onDismiss,
        title = stringResource(R.string.recovery_export_settings),
        footer = {
            ButtonRow(
                buttons = listOf(
                    DialogButton(
                        text = stringResource(android.R.string.cancel),
                        onClick = onDismiss,
                        danger = true
                    ),
                    DialogButton(
                        text = stringResource(R.string.common_action_export),
                        primary = true,
                        onClick = onExport
                    )
                )
            )
        }
    ) {
        val palette = colorPalette()
        Row(verticalAlignment = Alignment.CenterVertically) {
            NzikCheckbox(checked = includeYtb.value, onCheckedChange = { includeYtb.value = it })
            Text(stringResource(R.string.recovery_include_youtube_credentials), color = palette.text)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            NzikCheckbox(checked = includeDiscord.value, onCheckedChange = { includeDiscord.value = it })
            Text(stringResource(R.string.recovery_include_discord_credentials), color = palette.text)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            NzikCheckbox(checked = includeLastfm.value, onCheckedChange = { includeLastfm.value = it })
            Text(stringResource(R.string.recovery_include_lastfm_credentials), color = palette.text)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            NzikCheckbox(checked = includeGitHub.value, onCheckedChange = { includeGitHub.value = it })
            Text(stringResource(R.string.backup_include_github_identity_credentials), color = palette.text)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            NzikCheckbox(checked = includeProxy.value, onCheckedChange = { includeProxy.value = it })
            Text(stringResource(R.string.backup_include_proxy_password), color = palette.text)
        }
    }
}
