package app.n_zik.android.feature.rescue.screen

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID

@Composable
internal fun RescueDeleteProfilesDialog(
    visible: Boolean,
    profileOptions: () -> List<ProfileOption>,
    selectedProfileIds: () -> Set<String>,
    onDismiss: () -> Unit,
    onProfileCheckedChange: (String, Boolean) -> Unit,
    onNext: () -> Unit,
) {
    DialogPresence(visible = visible) {
        val userProfiles = profileOptions().filter { it.id != DEFAULT_PROFILE_ID }
        RescueProfileSelectionDialog(
            title = stringResource(R.string.recovery_profiles_to_delete),
            profiles = userProfiles,
            selectedProfileIds = selectedProfileIds(),
            onDismiss = onDismiss,
            onProfileCheckedChange = onProfileCheckedChange,
            onNext = onNext,
        )
    }
}

@Composable
internal fun RescueResetProfilesDialog(
    visible: Boolean,
    profileOptions: () -> List<ProfileOption>,
    baseProfileOption: () -> ProfileOption,
    selectedProfileIds: () -> Set<String>,
    onDismiss: () -> Unit,
    onProfileCheckedChange: (String, Boolean) -> Unit,
    onNext: () -> Unit,
) {
    DialogPresence(visible = visible) {
        val resettableProfiles = listOf(baseProfileOption()) +
            profileOptions().filter { it.id != DEFAULT_PROFILE_ID }
        RescueProfileSelectionDialog(
            title = stringResource(R.string.recovery_profiles_to_reset),
            profiles = resettableProfiles,
            selectedProfileIds = selectedProfileIds(),
            onDismiss = onDismiss,
            onProfileCheckedChange = onProfileCheckedChange,
            checkboxTagPrefix = "resetProfilesCheckbox_",
            onNext = onNext,
        )
    }
}

@Composable
internal fun RescueRestoreProfilesDialog(
    visible: Boolean,
    profileOptions: () -> List<ProfileOption>,
    baseProfileOption: () -> ProfileOption,
    hasBackup: (String) -> Boolean,
    selectedProfileIds: () -> Set<String>,
    onDismiss: () -> Unit,
    onProfileCheckedChange: (String, Boolean) -> Unit,
    onNext: () -> Unit,
) {
    DialogPresence(visible = visible) {
        val restorableProfiles = (
            if (hasBackup(DEFAULT_PROFILE_ID)) listOf(baseProfileOption()) else emptyList()
        ) + profileOptions().filter { it.id != DEFAULT_PROFILE_ID && hasBackup(it.id) }
        RescueProfileSelectionDialog(
            title = stringResource(R.string.recovery_profiles_to_restore),
            profiles = restorableProfiles,
            selectedProfileIds = selectedProfileIds(),
            onDismiss = onDismiss,
            onProfileCheckedChange = onProfileCheckedChange,
            onNext = onNext,
        )
    }
}
