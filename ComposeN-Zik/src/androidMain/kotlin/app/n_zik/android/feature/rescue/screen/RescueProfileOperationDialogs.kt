package app.n_zik.android.feature.rescue.screen

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.n_zik.android.R
import app.n_zik.android.core.rescue.files.RescueFiles
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import es.dmoral.toasty.Toasty
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Stable
internal class RescueProfileSelections {
    var deleteProfilesDialog by mutableStateOf(false)
    var deleteSelection by mutableStateOf<Set<String>>(emptySet())
    var resetProfilesDialog by mutableStateOf(false)
    var resetSelection by mutableStateOf<Set<String>>(emptySet())
    var restoreProfilesDialog by mutableStateOf(false)
    var restoreSelection by mutableStateOf<Set<String>>(emptySet())
}

@Composable
internal fun RescueProfileOperationDialogs(
    selections: RescueProfileSelections,
    context: Context,
    scope: CoroutineScope,
    profileOptions: () -> List<ProfileOption>,
    baseProfileOption: () -> ProfileOption,
    hasBackup: (String) -> Boolean,
    guardWrite: (() -> Unit) -> Unit,
    onConfirmAction: (ConfirmAction) -> Unit,
    showResult: (Result<*>, String?) -> Unit,
    restoreAndExit: ((() -> Unit) -> Result<Int>, (Int) -> String?) -> Unit,
) = with(selections) {
    RescueDeleteProfilesDialog(
        visible = deleteProfilesDialog,
        profileOptions = profileOptions,
        selectedProfileIds = { deleteSelection },
        onDismiss = { deleteProfilesDialog = false },
        onProfileCheckedChange = { id, checked ->
            deleteSelection = if (checked) deleteSelection + id else deleteSelection - id
        },
        onNext = {
            val selected = deleteSelection
            deleteProfilesDialog = false
            deleteSelection = emptySet()
            guardWrite {
                onConfirmAction(ConfirmAction(R.string.recovery_confirm_delete_profiles) {
                    scope.launch {
                        val activeId = getActiveProfile(context)
                        val result = withContext(NzikDispatchers.DATA) {
                            RescueFiles.deleteProfiles(context, selected.toList())
                        }
                        showResult(
                            result,
                            result.getOrNull()?.let {
                                context.resources.getQuantityString(R.plurals.recovery_profile_deleted_count, it, it)
                            }
                        )
                        // Relaunch to load the base profile when deleting the active profile.
                        if (result.isSuccess && activeId in selected &&
                            activeId != DEFAULT_PROFILE_ID
                        ) {
                            Toasty.warning(
                                context,
                                context.getString(R.string.recovery_profiles_deleted_active_restart),
                                Toast.LENGTH_LONG,
                                true
                            ).show()
                        }
                    }
                })
            }
        },
    )

    RescueResetProfilesDialog(
        visible = resetProfilesDialog,
        profileOptions = profileOptions,
        baseProfileOption = baseProfileOption,
        selectedProfileIds = { resetSelection },
        onDismiss = { resetProfilesDialog = false },
        onProfileCheckedChange = { id, checked ->
            resetSelection = if (checked) resetSelection + id else resetSelection - id
        },
        onNext = {
            val selected = resetSelection
            resetProfilesDialog = false
            resetSelection = emptySet()
            guardWrite {
                onConfirmAction(ConfirmAction(R.string.recovery_confirm_reset_profiles) {
                    scope.launch {
                        val result = withContext(NzikDispatchers.DATA) {
                            RescueFiles.resetProfiles(context, selected.toList())
                        }
                        showResult(
                            result,
                            result.getOrNull()?.let {
                                context.resources.getQuantityString(R.plurals.recovery_profile_reset_count, it, it)
                            }
                        )
                    }
                })
            }
        },
    )

    RescueRestoreProfilesDialog(
        visible = restoreProfilesDialog,
        profileOptions = profileOptions,
        baseProfileOption = baseProfileOption,
        hasBackup = hasBackup,
        selectedProfileIds = { restoreSelection },
        onDismiss = { restoreProfilesDialog = false },
        onProfileCheckedChange = { id, checked ->
            restoreSelection = if (checked) restoreSelection + id else restoreSelection - id
        },
        onNext = {
            val selected = restoreSelection
            restoreProfilesDialog = false
            restoreSelection = emptySet()
            guardWrite {
                onConfirmAction(ConfirmAction(R.string.recovery_confirm_restore_profiles) {
                    restoreAndExit(
                        { RescueFiles.restoreProfiles(context, selected.toList(), it) },
                        {
                            context.resources.getQuantityString(R.plurals.recovery_profile_restored_count, it, it)
                        },
                    )
                })
            }
        },
    )
}
