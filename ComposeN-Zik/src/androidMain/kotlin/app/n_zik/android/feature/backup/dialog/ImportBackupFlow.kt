package app.n_zik.android.feature.backup.dialog

import java.util.UUID
import android.content.Context
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.remember
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.withContext
import app.n_zik.android.BuildConfig
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.feature.backup.importing.components.ImportChainRunner
import app.n_zik.android.feature.backup.importing.components.ImportDatabase
import app.n_zik.android.feature.backup.importing.components.ImportProfileState
import app.n_zik.android.feature.backup.importing.components.ImportSettings
import app.n_zik.android.feature.backup.importing.components.buildProfileTargetOptions
import app.n_zik.android.feature.settings.components.appearance.preview.archive.ThemeCollectionBackupState
import app.n_zik.android.feature.settings.components.appearance.preview.archive.ThemeCollectionImport
import app.n_zik.android.feature.settings.components.appearance.preview.archive.rememberThemeCollectionBackup
import app.n_zik.android.core.rescue.files.RescueFiles
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.profileDisplayName
import app.n_zik.android.data.profiles.preferences.resolveProfileDisplayName

@Stable
internal class ImportBackupControls(
    val selectedOptions: Int,
    val selectOptions: (Int) -> Unit,
    val themeBackup: ThemeCollectionBackupState,
    val inProgress: Boolean,
    val applying: Boolean,
    val submit: () -> Unit,
    val clear: () -> Unit,
    val dialogs: @Composable () -> Unit,
) {
    val includeThemes get() = BackupContent.Themes.isSelected(selectedOptions)
    val canSubmit get() = !inProgress && selectedOptions != 0 && (!includeThemes || themeBackup.canSubmit)
}

@Composable
internal fun ImportBackupFlow(
    initialOptions: Int,
    onComplete: () -> Unit,
    onProfilesImported: () -> Unit = onComplete,
    content: @Composable (ImportBackupControls) -> Unit,
) {
    val context = LocalContext.current
    var selectedOptions by rememberSaveable { mutableIntStateOf(initialOptions) }
    var regularOptions by rememberSaveable { mutableIntStateOf(0) }
    val picks = rememberImportPicks(context)
    val operation by ImportChainRunner.operation.collectAsStateWithLifecycle()
    val complete by rememberUpdatedState(onComplete)
    val completeProfiles by rememberUpdatedState(onProfilesImported)
    LaunchedEffect(picks.operationId, operation) {
        picks.deliverCompletion(complete, completeProfiles)
    }
    picks.RestoreTargetDialog()

    // Profiles-only import restores the shared list and faces without a target-profile
    // question (the state is shared by every profile) and no restart on its own.
    val importProfileState = ImportProfileState(
        context,
        onCancelled = picks::abortChain,
        onFilePicked = { uri ->
            picks.pendingState = uri
            picks.confirmProfileStateOrImport(picks.profileTagOf(uri), getActiveProfile(context))
        },
    ) { _, _ -> }

    // A combined import captures the profile state file for the selected target.
    // ImportChainRunner writes it after confirmation.
    val importProfileStateDeferred = ImportProfileState(
        context,
        onFilePicked = { uri ->
            picks.pendingState = uri
            picks.choosingTarget = true
        },
        onCancelled = {
            // The state pick was skipped: nothing was written, the chain restarts.
            picks.abortChain()
        }
    ) { _, _ -> }

    val importSettings = ImportSettings(context, onCancelled = picks::abortChain, onFilePicked = { uri ->
        picks.pendingSettings = uri
        if (BackupContent.Profiles.isSelected(regularOptions)) {
            importProfileStateDeferred.onShortClick()
        } else {
            picks.choosingTarget = true
        }
    })

    val importDatabase = ImportDatabase(context, onCancelled = picks::abortChain, onFilePicked = { uri ->
        picks.pendingDb = uri
        when {
            BackupContent.Settings.isSelected(regularOptions) -> importSettings.onShortClick()
            BackupContent.Profiles.isSelected(regularOptions) -> importProfileStateDeferred.onShortClick()
            else -> picks.choosingTarget = true
        }
    })

    val startRegularImport = {
        picks.startRegularImport(
            regularOptions, importDatabase, importSettings, importProfileState, importProfileStateDeferred, complete,
        )
    }

    val includeThemes = BackupContent.Themes.isSelected(selectedOptions)
    val themeBackup = rememberThemeCollectionBackup(
        export = false,
        selected = includeThemes,
        onComplete = onComplete,
        onImportPrepared = if (selectedOptions and BackupContent.Themes.flag.inv() != 0) {
            { restore ->
                picks.pendingThemeRestore = restore
                startRegularImport()
            }
        } else null,
    )
    fun isApplyingImport(): Boolean = picks.operationId != null ||
        operation?.let { it.succeeded == null } == true || themeBackup.inProgress
    fun isImportInProgress(): Boolean = picks.choosingTarget || isApplyingImport()

    content(
        ImportBackupControls(
            selectedOptions = selectedOptions,
            selectOptions = { options ->
                if (!isImportInProgress()) {
                    if (!BackupContent.Themes.isSelected(options)) picks.pendingThemeRestore = null
                    selectedOptions = options
                }
            },
            themeBackup = themeBackup,
            inProgress = isImportInProgress(),
            applying = isApplyingImport(),
            submit = {
                if (!isImportInProgress()) {
                    picks.abortChain()
                    regularOptions = selectedOptions and BackupContent.Themes.flag.inv()
                    if (includeThemes) themeBackup.submit() else startRegularImport()
                }
            },
            clear = {
                if (!isImportInProgress()) {
                    picks.abortChain()
                    selectedOptions = 0
                }
            },
        ) {
            ImportTargetProfileDialog.Render()
            DialogPresence(target = picks.mixedProfilesPending) { tags ->
                val (databaseTag, settingsTag, target, stateTag) = tags
                ConfirmationDialog(
                    title = stringResource(R.string.backup_action_import),
                    modifier = Modifier.testTag("backup.restore.mixed-profile-tags"),
                    text = stringResource(
                        R.string.backup_restore_mixed_profile_tags,
                        databaseTag, settingsTag,
                        resolveProfileDisplayName(
                            target, context.profileDisplayName(target), stringResource(R.string.profile_base_name),
                        ),
                    ),
                    confirmText = stringResource(R.string.common_action_import),
                    onDismiss = picks::abortChain,
                    onConfirm = {
                        picks.mixedProfilesPending = null
                        picks.confirmProfileStateOrImport(stateTag.takeUnless(String::isBlank), target)
                    },
                    dismissOnConfirm = false,
                )
            }
            DialogPresence(target = picks.crossProfilePending) { (tag, targetId) ->
                ConfirmCrossProfileImport(
                    tag = tag,
                    targetId = targetId,
                    onDismiss = {
                        picks.crossProfilePending = null
                        picks.abortChain()
                    },
                    onConfirm = {
                        picks.crossProfilePending = null
                        picks.startImportChain(targetId)
                    },
                )
            }
        }
    )
}

@Composable
private fun rememberImportPicks(context: Context): ImportPicks {
    val pendingThemeRestore = rememberSaveable(stateSaver = ThemeCollectionImport.Saver) {
        mutableStateOf<ThemeCollectionImport?>(null)
    }

    // Retain the pending consent and picked files across recreation.
    val crossProfilePending = rememberSaveable { mutableStateOf<Pair<String, String>?>(null) }
    val mixedProfilesPending = rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }

    // Deferred per-profile chain: the picked files wait for the target-profile
    // choice before anything is written (ImportChainRunner).
    val choosingTarget = rememberSaveable { mutableStateOf(false) }
    val targetSelection = rememberSaveable { mutableStateOf<String?>(null) }
    val pendingDb = rememberSaveable { mutableStateOf<Uri?>(null) }
    val pendingSettings = rememberSaveable { mutableStateOf<Uri?>(null) }
    val pendingState = rememberSaveable { mutableStateOf<Uri?>(null) }
    val operationId = rememberSaveable { mutableStateOf<String?>(null) }
    val profilesOnlyOperation = rememberSaveable { mutableStateOf(false) }
    return remember(context) {
        ImportPicks(
            context, pendingThemeRestore, crossProfilePending, mixedProfilesPending, choosingTarget,
            targetSelection, pendingDb, pendingSettings, pendingState, operationId, profilesOnlyOperation,
        )
    }
}

@Stable
private class ImportPicks(
    private val context: Context,
    pendingThemeRestoreState: MutableState<ThemeCollectionImport?>,
    crossProfilePendingState: MutableState<Pair<String, String>?>,
    mixedProfilesPendingState: MutableState<ArrayList<String>?>,
    choosingTargetState: MutableState<Boolean>,
    targetSelectionState: MutableState<String?>,
    pendingDbState: MutableState<Uri?>,
    pendingSettingsState: MutableState<Uri?>,
    pendingStateState: MutableState<Uri?>,
    operationIdState: MutableState<String?>,
    profilesOnlyOperationState: MutableState<Boolean>,
) {
    var pendingThemeRestore by pendingThemeRestoreState
    var crossProfilePending by crossProfilePendingState
    var mixedProfilesPending by mixedProfilesPendingState
    var choosingTarget by choosingTargetState
    var targetSelection by targetSelectionState
    var pendingDb by pendingDbState
    var pendingSettings by pendingSettingsState
    var pendingState by pendingStateState
    var operationId by operationIdState
    var profilesOnlyOperation by profilesOnlyOperationState

    fun deliverCompletion(complete: () -> Unit, completeProfiles: () -> Unit) {
        val id = operationId ?: return
        val result = ImportChainRunner.operation.value
        if (result == null || result.id != id) {
            operationId = null
        } else {
            val succeeded = result.succeeded ?: return
            operationId = null
            if (succeeded) {
                if (profilesOnlyOperation) completeProfiles() else complete()
            }
        }
    }

    // The profile tag carried by a picked file name (null when untagged / unreadable).
    fun profileTagOf(uri: Uri): String? =
        RescueFiles.documentDisplayName(context, uri)
            ?.let { RescueFiles.backupProfileTagOf(it, BuildConfig.APP_NAME) }

    fun abortChain() {
        // Nothing was written yet: drop every pick so the flow can start over.
        pendingDb = null
        pendingSettings = null
        pendingState = null
        pendingThemeRestore = null
        crossProfilePending = null
        mixedProfilesPending = null
        choosingTarget = false
        targetSelection = null
    }

    fun startImportChain(target: String) {
        if (operationId != null) return
        val themes = pendingThemeRestore
        val db = pendingDb
        val settings = pendingSettings
        val state = pendingState
        abortChain()
        val id = UUID.randomUUID().toString()
        profilesOnlyOperation = state != null && db == null && settings == null && themes == null
        operationId = id
        ImportChainRunner.start(
            context = context,
            target = target,
            databaseUri = db,
            settingsUri = settings,
            stateUri = state,
            operationId = id,
            themes = themes,
        )
    }

    fun confirmProfileStateOrImport(stateTag: String?, target: String) {
        if (stateTag != null && stateTag != target) crossProfilePending = stateTag to target
        else startImportChain(target)
    }

    private fun showTargetDialog(
        databaseTag: String?,
        settingsTag: String?,
        stateTag: String?,
        imported: List<Pair<String, String>>,
    ) {
        ImportTargetProfileDialog.show(
            options = buildProfileTargetOptions(
                context,
                imported,
                context.getString(R.string.profile_base_name)
            ),
            preselectedId = targetSelection ?: databaseTag ?: settingsTag,
            onSelectionChanged = { targetSelection = it },
            onTarget = { target ->
                choosingTarget = false
                targetSelection = null
                if (databaseTag != null && settingsTag != null && databaseTag != settingsTag) {
                    mixedProfilesPending = arrayListOf(databaseTag, settingsTag, target, stateTag.orEmpty())
                } else {
                    confirmProfileStateOrImport(stateTag, target)
                }
            },
            onDismiss = { abortChain() }
        )
    }

    @Composable
    fun RestoreTargetDialog() {
        // Rebuild the target dialog from the saved picks after recreation.
        DisposableEffect(Unit) {
            onDispose { ImportTargetProfileDialog.clear() }
        }
        LaunchedEffect(choosingTarget) {
            if (!choosingTarget) return@LaunchedEffect
            val stateUri = pendingState
            val databaseUri = pendingDb
            val settingsUri = pendingSettings
            val (tags, imported) = withContext(NzikDispatchers.DATA) {
                Triple(databaseUri?.let(::profileTagOf), settingsUri?.let(::profileTagOf), stateUri?.let(::profileTagOf)) to
                    stateUri?.let { RescueFiles.readProfileStateEntries(context, it) }.orEmpty()
            }
            val (databaseTag, settingsTag, stateTag) = tags
            val preselect = databaseTag ?: settingsTag
            val withTag = if (preselect != null && imported.none { it.first == preselect }) {
                listOf(preselect to preselect) + imported
            } else {
                imported
            }
            showTargetDialog(databaseTag, settingsTag, stateTag, withTag)
        }
    }
}

@Composable
private fun ConfirmCrossProfileImport(
    tag: String,
    targetId: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val context = LocalContext.current
    ConfirmationDialog(
        title = stringResource(R.string.backup_action_import),
        text = stringResource(
            R.string.recovery_cross_profile_confirm,
            tag,
            resolveProfileDisplayName(
                targetId,
                context.profileDisplayName(targetId),
                stringResource(R.string.profile_base_name),
            ),
        ),
        confirmText = stringResource(R.string.common_action_import),
        onDismiss = onDismiss,
        onConfirm = onConfirm,
        dismissOnConfirm = false,
    )
}

private fun ImportPicks.startRegularImport(
    regularOptions: Int,
    importDatabase: ImportDatabase,
    importSettings: ImportSettings,
    importProfileState: ImportProfileState,
    importProfileStateDeferred: ImportProfileState,
    complete: () -> Unit,
) {
    when {
        BackupContent.Database.isSelected(regularOptions) -> importDatabase.onShortClick()
        BackupContent.Settings.isSelected(regularOptions) -> importSettings.onShortClick()
        BackupContent.Profiles.isSelected(regularOptions) -> {
            if (pendingThemeRestore != null) importProfileStateDeferred.onShortClick()
            else importProfileState.onShortClick()
        }
        else -> complete()
    }
}
