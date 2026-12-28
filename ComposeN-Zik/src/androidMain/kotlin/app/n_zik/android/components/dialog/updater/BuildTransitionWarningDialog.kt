package app.n_zik.android.components.dialog.updater

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.updater.models.UpdaterConstants

/** Retains the build channel transition while its warning fades out. */
object BuildTransitionWarningDialog {
    var isActive: Boolean by mutableStateOf(false)
    var transitionType: String? by mutableStateOf(null)

    @Composable
    fun Render(onConfirm: () -> Unit) {
        DialogPresence(target = transitionType.takeIf { isActive }) { transition ->
            val toBeta = transition == "${UpdaterConstants.TYPE_STABLE}-to-${UpdaterConstants.TYPE_BETA}"
            UpdateWarningFrame(
                title = stringResource(
                    if (toBeta) R.string.updates_stable_to_beta_warning_title
                    else R.string.updates_beta_to_stable_warning_title
                ),
                messageRes = if (toBeta) R.string.updates_stable_to_beta_warning_message
                    else R.string.updates_beta_to_stable_warning_message,
                iconTint = { colorPalette().accent },
            ) {
                isActive = false
                onConfirm()
            }
        }
    }
}
