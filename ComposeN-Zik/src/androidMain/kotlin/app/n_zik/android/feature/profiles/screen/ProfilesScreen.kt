package app.n_zik.android.feature.profiles.screen

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import app.n_zik.android.R
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.app.navigation.scaffold.Skeleton
import app.n_zik.android.data.profiles.ProfileRegistry
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.preferences.FACE_SOURCE_DISCORD
import app.n_zik.android.data.profiles.preferences.FACE_SOURCE_LASTFM
import app.n_zik.android.data.profiles.preferences.FACE_SOURCE_YOUTUBE
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.profileDisplayName
import app.n_zik.android.data.profiles.preferences.resolveProfileDisplayName
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.design.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DefaultDialog
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.center
import app.n_zik.android.design.styling.medium
import app.n_zik.android.design.styling.typography
import app.n_zik.android.feature.backup.exporting.dialog.ExportProfileStateDialog
import app.n_zik.android.feature.backup.importing.components.ImportProfileState
import app.n_zik.android.feature.settings.components.common.navigation.SettingsPageDescription
import app.n_zik.android.feature.settings.components.common.navigation.SettingsPageTitle
import app.n_zik.android.feature.settings.dialog.shared.SettingsInputDialog

@Composable
fun ProfileScreen(
    navController: NavController) {
    val context = LocalContext.current
    val app = context.applicationContext
    val scrollState = rememberLazyListState()
    val defaultName = stringResource(R.string.profile_base_name)

    val actions = remember(app) { ProfilePageActions(app) }

    var showAddPopup by remember { mutableStateOf(false) }
    var showChangePopup by remember { mutableStateOf(false) }
    var removingProfile by remember { mutableStateOf<ProfileRow?>(null) }
    var profileToSwitch by remember { mutableStateOf<ProfileStorageIdentity?>(null) }
    var profileToRename by remember { mutableStateOf<ProfileRow?>(null) }

    // The archive shares its format with Backup and Rescue.
    val exportProfileState = ExportProfileStateDialog(context)
    var showImportConfirm by remember { mutableStateOf(false) }
    var crossProfilePending by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    val importProfileState = ImportProfileState(
        context,
        onImportComplete = {
            actions.invalidate()
        },
    ) { tag, proceed ->
        crossProfilePending = tag to proceed
    }

    LaunchedEffect(actions, actions.refresh) {
        actions.load(context, defaultName)
    }

    Skeleton(
        navController,
        topInsetHandledByContent = true,
        navBarContent = { item ->
            item(0, stringResource(R.string.profile_title), R.drawable.person)

        }
    ) {
        val page = actions.page
        LazyColumn(
            state = scrollState,
            contentPadding = rememberPageChromeContentPadding(PaddingValues(bottom = Dimensions.bottomSpacer))
        ) {
            item(key = "header", contentType = 0) {
                SettingsPageTitle(stringResource(R.string.profile_title), R.drawable.person)
                SettingsPageDescription(stringResource(R.string.profile_description))
            }
            if (page != null) {
                items(
                    items = page.rows,
                    // Namespaced so an ID cannot collide with the fixed "header" / "add" keys.
                    key = { "profile_${it.id}" },
                    contentType = { 1 }
                ) { row ->
                    ProfileRowCard(
                        row, page.activeId, actions.canUseProfileRows(),
                        onSwitch = {
                            profileToSwitch = row.owner
                            showChangePopup = true
                        },
                        onRename = { profileToRename = row },
                        onDelete = { removingProfile = row },
                    )
                }
            } else if (!actions.readFailed) {
                item(key = "profile_loading", contentType = 1) {
                    ProfileCard(
                        face = null,
                        lastUsed = null,
                        dbSizeBytes = null,
                        settingsSizeBytes = null,
                        imagesSizeBytes = null,
                        songCacheSizeBytes = null,
                        downloadsSizeBytes = null,
                        isActive = false,
                        onSwitch = null,
                        onRename = null,
                        onDelete = null,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
            }
            if (actions.readFailed) {
                item(key = "retry_profiles", contentType = 2) {
                    ProfileStateActionCard(
                        icon = R.drawable.refresh,
                        title = stringResource(R.string.common_action_retry),
                        description = stringResource(R.string.common_load_failed),
                    onClick = actions::invalidate,
                    )
                }
            }
            item(key = "add", contentType = 2) {
                ProfileStateActionCard(
                    icon = R.drawable.add,
                    title = stringResource(R.string.profile_action_add),
                    description = stringResource(R.string.profile_add_description),
                    enabled = page != null && actions.canUseProfileRows(),
                    onClick = { showAddPopup = true },
                )
            }
            item(key = "export_state", contentType = 3) {
                ProfileStateActionCard(
                    icon = R.drawable.export_outline,
                    title = stringResource(R.string.profile_action_export),
                    description = exportDescription(page, actions.readFailed),
                    enabled = page?.hasState == true,
                    onClick = { exportProfileState.export() },
                )
            }
            item(key = "import_state", contentType = 4) {
                ProfileStateActionCard(
                    icon = R.drawable.import_outline,
                    title = stringResource(R.string.profile_action_import),
                    description = stringResource(R.string.backup_import_accounts_description),
                    enabled = page != null,
                    onClick = { showImportConfirm = true },
                )
            }
        }

    }

    DialogPresence(visible = showAddPopup) {
        SettingsInputDialog(
            title = stringResource(R.string.profile_action_add),
            initialValue = "",
            placeholder = stringResource(R.string.profile_name_input_hint),
            onDismiss = { showAddPopup = false },
            dismissOnSubmit = false,
            submitting = actions.rowActionInProgress,
            onSetValue = { name ->
                actions.changeProfileName(operation = { ProfileRegistry.add(app, name, defaultName) }, created = true) {
                    showAddPopup = false
                }
            },
        ).apply {
            showDialog()
            Render()
        }
    }

    DialogPresence(target = profileToRename) { renameRow ->
        SettingsInputDialog(
            title = stringResource(R.string.profile_rename),
            initialValue = renameRow.displayName,
            placeholder = stringResource(R.string.profile_name_input_hint),
            onDismiss = { profileToRename = null },
            dismissOnSubmit = false,
            submitting = actions.rowActionInProgress,
            onSetValue = { name ->
                actions.changeProfileName(operation = { ProfileRegistry.rename(app, renameRow.owner, name, defaultName) }) {
                    profileToRename = null
                }
            },
        ).apply {
            showDialog()
            Render()
        }
    }

    DialogPresence(target = removingProfile) { profile ->
        ConfirmationDialog(
            title = stringResource(R.string.profile_action_remove),
            confirmText = stringResource(R.string.common_action_remove),
            text = if (profile.displayName.isBlank()) stringResource(R.string.profile_remove_confirmation)
                else stringResource(R.string.profile_remove_named_confirmation, profile.displayName),
            onDismiss = { removingProfile = null },
            onConfirm = { actions.delete(profile) },
        )
    }

    ProfileNameError(actions.showErrorPopup) { actions.showErrorPopup = false }
    DialogPresence(visible = showChangePopup) {
        ConfirmationDialog(
            title = stringResource(R.string.profile_switch_dialog_title),
            confirmText = stringResource(R.string.profile_switch_dialog_title),
            text = stringResource(R.string.profile_restart_required),
            onDismiss = { showChangePopup = false },
            onConfirm = { actions.switchTo(context, profileToSwitch) },
        )

    }

    DialogPresence(visible = showImportConfirm) {
        ConfirmationDialog(
            title = stringResource(R.string.profile_action_import),
            confirmText = stringResource(R.string.common_action_import),
            text = stringResource(R.string.recovery_confirm_import_accounts),
            onDismiss = { showImportConfirm = false },
            onConfirm = {
                showImportConfirm = false
                importProfileState.onShortClick()
            }
        )
    }

    // A picked file tagged with a different profile: confirm before importing it.
    DialogPresence(target = crossProfilePending) { (tag, proceed) ->
        ConfirmationDialog(
            title = stringResource(R.string.backup_action_import),
            confirmText = stringResource(R.string.common_action_import),
            text = context.getString(
                R.string.recovery_cross_profile_confirm,
                tag,
                resolveProfileDisplayName(
                    getActiveProfile(context),
                    context.profileDisplayName(getActiveProfile(context)),
                    defaultName
                )
            ),
            onDismiss = { crossProfilePending = null },
            onConfirm = {
                crossProfilePending = null
                proceed()
            }
        )
    }
}

@Composable
private fun exportDescription(page: ProfilePageState?, readFailed: Boolean): String? =
    when {
        page == null && !readFailed -> null
        page == null -> stringResource(R.string.common_load_failed)
        page.hasState -> stringResource(R.string.backup_export_accounts_description)
        else -> stringResource(R.string.recovery_no_profile_state)
    }

@Composable
private fun ProfileRowCard(
    row: ProfileRow,
    activeId: String,
    enabled: Boolean,
    onSwitch: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val active = row.id == activeId
    ProfileCard(
        face = row.face,
        lastUsed = row.lastUsed,
        dbSizeBytes = row.dbSizeBytes,
        settingsSizeBytes = row.settingsSizeBytes,
        imagesSizeBytes = row.imagesSizeBytes,
        songCacheSizeBytes = row.songCacheSizeBytes,
        downloadsSizeBytes = row.downloadsSizeBytes,
        sharedItems = row.sharedItems,
        isActive = active,
        onSwitch = onSwitch.takeIf { enabled && !active },
        onRename = onRename.takeIf { enabled },
        onDelete = onDelete.takeIf { enabled && !active && row.id != DEFAULT_PROFILE_ID },
        modifier = Modifier.padding(vertical = 8.dp),
    )
}

@Composable
internal fun ProfileNameError(visible: Boolean, onClose: () -> Unit) {
    DialogPresence(visible = visible) {
        DefaultDialog(
            title = stringResource(R.string.profile_error_dialog_title),
            onDismiss = onClose,
            modifier = Modifier,
            footer = {
                ButtonRow(
                    buttons = listOf(
                        DialogButton(
                            text = stringResource(R.string.common_action_close),
                            danger = true,
                            onClick = onClose
                        )
                    )
                )
            }
        ) {
            BasicText(
                text = stringResource(R.string.profile_name_invalid_or_taken),
                style = typography().xs.medium.center,
            )
        }
    }
}

internal fun lockedProfileSources(account: AccountLoginState?) = buildSet {
    if (account?.youtube != true) add(FACE_SOURCE_YOUTUBE)
    if (account?.discord != true) add(FACE_SOURCE_DISCORD)
    if (account?.lastfm != true) add(FACE_SOURCE_LASTFM)
}
