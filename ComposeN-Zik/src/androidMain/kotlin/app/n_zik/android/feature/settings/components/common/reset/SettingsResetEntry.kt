package app.n_zik.android.feature.settings.components.common.reset

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner

@Composable
internal fun SettingsResetEntry(
    @StringRes scopeLabel: Int,
    description: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onReset: () -> Unit,
) {
    val context = LocalContext.current
    var pendingProfile by rememberSaveable(scopeLabel) { mutableStateOf<Pair<String, String>?>(null) }
    OtherSettingsEntry(
        title = stringResource(R.string.settings_reset),
        text = description,
        icon = R.drawable.refresh,
        modifier = modifier,
        isEnabled = enabled,
        onClick = { pendingProfile = ProfileWorkOwner.capture(context)?.let { it.id to it.generation } },
    )
    DialogPresence(target = pendingProfile) { profile ->
        ConfirmationDialog(
            title = stringResource(R.string.settings_reset),
            text = stringResource(R.string.settings_reset_scope_confirmation, stringResource(scopeLabel)) +
                "\n\n" + description,
            modifier = Modifier.testTag("settings.reset.scope.confirmation"),
            confirmText = stringResource(R.string.common_action_reset),
            confirmEnabled = enabled,
            onDismiss = { pendingProfile = null },
            onConfirm = {
                if (enabled && profile == pendingProfile &&
                    ProfileWorkOwner.isBound(context, ProfileStorageIdentity(profile.first, profile.second))
                ) onReset()
            },
        )
    }
}
