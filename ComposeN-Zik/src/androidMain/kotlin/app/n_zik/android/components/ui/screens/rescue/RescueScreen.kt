package app.n_zik.android.components.ui.screens.rescue

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

import android.app.Activity
import android.net.Uri
import android.os.Build
import android.os.Process
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import es.dmoral.toasty.Toasty
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.BuildConfig
import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.ConfirmationDialog
import app.n_zik.android.components.dialog.common.DialogPresence
import app.n_zik.android.components.dialog.common.ValueSelectorDialog
import app.n_zik.android.components.ui.screens.profiles.profileSecurePrefs
import app.n_zik.android.core.backup.ProfileStateArchive
import app.n_zik.android.core.coil.rememberImageLoadingPainter
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import app.n_zik.android.core.profiles.ProtectedProfileHistory
import app.n_zik.android.core.profiles.profileStorageIdentity
import app.n_zik.android.core.rescue.RescueFiles
import app.n_zik.android.core.rescue.RescueProcess
import app.n_zik.android.utils.DEFAULT_PROFILE_ID
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.android.utils.profileDisplayName
import app.n_zik.android.utils.readProfileIds
import app.n_zik.android.utils.resolveProfileDisplayName

/** Time left to read the confirmation toast before the `:rescue` process is ended. */
private const val PROCESS_EXIT_DELAY_MS = 1_500L
// Block further writes while this process holds pre-restore preferences.
private var restoreExitPending = false

/** Presents recovery actions in the isolated Rescue process. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RescueScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val date = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))
    // Full timestamp for the profile-state export names (same shape as the auto
    // backup names, so the cross-profile tag stays parseable on import).
    val fullDate = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss"))
    val defaultName = stringResource(R.string.profile_base_name)

    RescueFiles.initialize(context)

    // Rescue can target another profile without switching the app's active profile.
    var targetProfile by remember { mutableStateOf(RescueFiles.rescueTargetProfile()) }
    var profileOptions by remember { mutableStateOf<List<ProfileOption>>(emptyList()) }

    // State for confirmation dialogs
    var confirmAction by remember { mutableStateOf<ConfirmAction?>(null) }

    // A picked file tagged with a different profile: confirm before importing it.
    var crossProfilePending by remember { mutableStateOf<CrossProfilePending?>(null) }

    // State for credential toggles (export settings)
    val includeYtb = remember { mutableStateOf(false) }
    val includeDiscord = remember { mutableStateOf(false) }
    val includeLastfm = remember { mutableStateOf(false) }
    val includeGitHub = remember { mutableStateOf(false) }
    val includeProxy = remember { mutableStateOf(false) }
    var showCredentialToggles by remember { mutableStateOf(false) }

    // Delete profiles: the selection dialog (a checkbox per user profile - the base is
    // never listed, it has its own reset action) and the checked IDs.
    var deleteProfilesDialog by remember { mutableStateOf(false) }
    var deleteSelection by remember { mutableStateOf<Set<String>>(emptySet()) }

    // Reset profiles: the same selection pattern as delete, but the chosen profiles are
    // factory-reset (kept in the list) instead of removed.
    var resetProfilesDialog by remember { mutableStateOf(false) }
    var resetSelection by remember { mutableStateOf<Set<String>>(emptySet()) }

    // Restore profiles: the same selection pattern, but the candidates are only the
    // profiles that carry a reset backup (the data a reset set aside before wiping).
    var restoreProfilesDialog by remember { mutableStateOf(false) }
    var restoreSelection by remember { mutableStateOf<Set<String>>(emptySet()) }
    var legacyRecoveryTarget by remember { mutableStateOf<ProfileStorageIdentity?>(null) }
    var legacyRecovery by remember {
        mutableStateOf<Pair<ProtectedProfileHistory.Archive, ProfileStorageIdentity>?>(null)
    }

    // Category filter: which scope of actions is shown - per-profile (with the profile
    // target as subcategory) or the entire app. All is the default.
    var rescueCategory by remember { mutableStateOf(RescueCategory.ALL) }

    // Which actions are available depends on files on disk (logs, backups). Read off the main
    // thread and re-read after every action so the cards never stay stale.
    var fileStateVersion by remember { mutableIntStateOf(0) }
    var fileState by remember { mutableStateOf(RescueFileState()) }
    LaunchedEffect(fileStateVersion) {
        fileState = withContext(NzikDispatchers.DATA) {
            RescueFileState(
                hasLogs = RescueFiles.hasLogs(context),
                hasDeletableLogs = RescueFiles.hasLogs(context, includeHistorical = false),
                hasDatabaseBackup = RescueFiles.hasBackup(context),
                hasSettingsBackup = RescueFiles.hasSettingsBackup(context),
                hasProfileState = ProfileStateArchive.hasState(context),
                profileBackups = RescueFiles.profileBackupIds(context),
                protectedHistoryArchives = ProtectedProfileHistory.archives(context),
            )
        }
        // The selector options: the active profile first, then the user profiles -
        // labels resolved against the stored display names.
        profileOptions = withContext(NzikDispatchers.DATA) {
            val activeId = getActiveProfile(context)
            (listOf(activeId) + context.readProfileIds()).distinct().map { id ->
                ProfileOption(
                    id = id,
                    label = resolveProfileDisplayName(id, context.profileDisplayName(id), defaultName),
                    isActive = id == activeId
                )
            }
        }
    }

    /** Points the rescue at [id] (in-memory target; the active profile is not switched). */
    fun selectTargetProfile(id: String) {
        if (id == targetProfile) return
        targetProfile = id
        RescueFiles.setRescueProfile(id)
        // The rescue backups and the face file are per-profile: re-read availability.
        fileStateVersion++
    }

    // The profile names file omits the base profile, so its row needs a fallback.
    fun baseProfileOption(): ProfileOption =
        profileOptions.firstOrNull { it.id == DEFAULT_PROFILE_ID } ?: ProfileOption(
            id = DEFAULT_PROFILE_ID,
            label = resolveProfileDisplayName(DEFAULT_PROFILE_ID, context.profileDisplayName(DEFAULT_PROFILE_ID), defaultName),
            isActive = false,
        )

    /** Confirms imports whose backup filename names a different profile. */
    fun withCrossProfileGuard(uri: Uri, onProceed: () -> Unit) {
        val tag = RescueFiles.documentDisplayName(context, uri)
            ?.let { RescueFiles.backupProfileTagOf(it, BuildConfig.APP_NAME) }
        if (tag != null && tag != targetProfile) {
            crossProfilePending = CrossProfilePending(tag, onProceed)
        } else {
            onProceed()
        }
    }

    // The kill request and liveness marker can clear at different times on Android 12+.
    var mainProcessRunning by remember { mutableStateOf<Boolean?>(null) }
    var killRequestGeneration by remember { mutableIntStateOf(0) }
    LaunchedEffect(killRequestGeneration) {
        while (true) {
            val likelyAlive = runCatching {
                withContext(NzikDispatchers.DATA) { RescueProcess.isMainProcessLikelyAlive(context) }
            }.getOrNull()
            when {
                // Detection failed: keep the last known state and retry - never cancel on unknown.
                likelyAlive == null -> Unit
                likelyAlive -> {
                    // Android 12+ can retain a fresh marker for 15 seconds after the flag is consumed.
                    val killPending =
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            runCatching {
                                withContext(NzikDispatchers.DATA) { RescueProcess.hasKillRequest(context) }
                            }.getOrDefault(true)
                        } else {
                            true
                        }
                    if (killPending) {
                        mainProcessRunning = true
                    } else {
                        // The kill request was consumed: the kill landed - nothing left to stop.
                        mainProcessRunning = false
                        break
                    }
                }
                else -> {
                    // Discard the request so it cannot kill the next healthy launch.
                    runCatching {
                        withContext(NzikDispatchers.DATA) { RescueProcess.cancelKillRequest(context) }
                    }
                    mainProcessRunning = false
                    break
                }
            }
            delay(1_000L)
        }
    }

    // Helper to show result
    fun showResult(result: Result<*>, successMsg: String? = null) {
        fileStateVersion++
        result.onSuccess {
            val msg = successMsg ?: context.getString(R.string.recovery_success)
            Toasty.success(context, msg, Toast.LENGTH_SHORT, true).show()
        }.onFailure { e ->
            val messageRes = when (e) {
                is RescueFiles.DatabaseBusyException -> R.string.recovery_error_database_busy
                is RescueFiles.ActionUnavailableException -> e.messageRes
                else -> R.string.recovery_action_failed
            }
            Toasty.error(context, context.getString(messageRes), Toast.LENGTH_LONG, true).show()
            Timber.tag("RescueScreen").e(e, "Action failed (%s)", context.resources.getResourceEntryName(messageRes))
        }
    }

    // Same as showResult, plus a warning when encrypted credentials could not be processed
    fun showSettingsResult(result: Result<RescueFiles.SettingsOutcome>) {
        showResult(result)
        if (result.getOrNull()?.encryptedSkipped == true) {
            Toasty.warning(
                context,
                context.getString(R.string.recovery_encrypted_unavailable_warning),
                Toast.LENGTH_LONG,
                true
            ).show()
        }
    }

    fun <T> restoreAndExit(
        restore: (() -> Unit) -> Result<T>,
        successMessage: (T) -> String? = { null },
    ) {
        if (restoreExitPending) return
        restoreExitPending = true
        NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
            var restoreStarted = false
            try {
                val result = withContext(NzikDispatchers.DATA) {
                    restore {
                        RescueFiles.requireSettingsReload()
                        restoreStarted = true
                    }
                }
                showResult(result, result.getOrNull()?.let(successMessage))
            } finally {
                if (restoreStarted) {
                    // SharedPreferences must be reopened even if a restore fails after replacing a file.
                    delay(PROCESS_EXIT_DELAY_MS)
                    try {
                        (context as? Activity)?.finishAndRemoveTask()
                    } finally {
                        Process.killProcess(Process.myPid())
                    }
                } else {
                    restoreExitPending = false
                }
            }
        }
    }

    fun guardWrite(action: () -> Unit) {
        // A write now would commit this process's stale in-memory preferences over the restored files.
        if (restoreExitPending) return
        // Android 12+ limits process queries to the caller. The WAL checkpoint is the final DB guard.
        if (RescueProcess.isMainProcessLikelyAlive(context)) {
            Toasty.warning(context, context.getString(R.string.recovery_main_process_running), Toast.LENGTH_LONG, true).show()
        } else {
            action()
        }
    }

    @Composable
    fun archiveLabel(archive: ProtectedProfileHistory.Archive): String = when (archive.kind) {
        ProtectedProfileHistory.Kind.MEDIA -> stringResource(
            R.string.recovery_legacy_archive_audio, checkNotNull(archive.media).sourceLocation.text,
        )
        ProtectedProfileHistory.Kind.IMAGES -> stringResource(R.string.recovery_legacy_archive_images)
        ProtectedProfileHistory.Kind.WAVEFORMS -> stringResource(R.string.storage_breakdown_waveforms)
    }

    DialogPresence(target = legacyRecoveryTarget) { target ->
        val archives = fileState.protectedHistoryArchives
        val first = archives.firstOrNull() ?: return@DialogPresence
        ValueSelectorDialog(
            title = stringResource(R.string.recovery_legacy_media),
            selectedValue = first,
            values = archives,
            valueText = { archive ->
                stringResource(R.string.recovery_legacy_media_source, archiveLabel(archive), archive.id.take(12))
            },
            onValueSelected = { archive ->
                legacyRecoveryTarget = null
                legacyRecovery = archive to target
            },
            onDismiss = { legacyRecoveryTarget = null },
        )
    }

    DialogPresence(target = legacyRecovery) { (archive, target) ->
        val label = profileOptions.firstOrNull { it.id == target.id }?.label ?: target.id
        ConfirmationDialog(
            title = stringResource(R.string.recovery_legacy_media),
            text = stringResource(R.string.recovery_legacy_media_confirmation, archiveLabel(archive), archive.id.take(12), label),
            confirmText = stringResource(R.string.recovery_legacy_media_action),
            onDismiss = { legacyRecovery = null },
            onConfirm = {
                legacyRecovery = null
                guardWrite {
                    scope.launch {
                        val result = withContext(NzikDispatchers.DATA) {
                            RescueFiles.recoverProtectedProfileHistory(context, archive, target)
                        }
                        showResult(result)
                    }
                }
            },
        )
    }

    val documents = rememberRescueDocumentActions(
        context = context,
        scope = scope,
        targetProfile = { targetProfile },
        restoreExitPending = { restoreExitPending },
        withCrossProfileGuard = ::withCrossProfileGuard,
        guardWrite = ::guardWrite,
        showResult = ::showResult,
        showSettingsResult = ::showSettingsResult,
        includeYtb = includeYtb,
        includeDiscord = includeDiscord,
        includeLastfm = includeLastfm,
        includeGitHub = includeGitHub,
        includeProxy = includeProxy,
    )

    // Confirmation dialog
    DialogPresence(target = confirmAction) { pending ->
        RescueConfirmationDialog(
            title = stringResource(pending.titleRes),
            confirmText = stringResource(pending.titleRes),
            text = stringResource(pending.messageRes),
            onDismiss = { confirmAction = null },
            onConfirm = {
                val action = confirmAction
                confirmAction = null
                if (!restoreExitPending) action?.onConfirm?.invoke()
            }
        )
    }

    // Cross-profile warning: the picked file was created under a different profile
    DialogPresence(target = crossProfilePending) { pending ->
        RescueConfirmationDialog(
            title = stringResource(R.string.backup_action_import),
            confirmText = stringResource(R.string.common_action_import),
            text = stringResource(
                R.string.recovery_cross_profile_confirm,
                pending.tag,
                profileOptions.firstOrNull { it.id == targetProfile }?.label ?: targetProfile
            ),
            onDismiss = { crossProfilePending = null },
            onConfirm = {
                val action = crossProfilePending
                crossProfilePending = null
                if (!restoreExitPending) action?.onConfirm?.invoke()
            }
        )
    }

    // Credential toggles dialog for export settings
    DialogPresence(visible = showCredentialToggles) {
        RescueCredentialExportDialog(
            includeYtb = includeYtb,
            includeDiscord = includeDiscord,
            includeLastfm = includeLastfm,
            includeGitHub = includeGitHub,
            includeProxy = includeProxy,
            onDismiss = { showCredentialToggles = false },
            onExport = {
                showCredentialToggles = false
                documents.exportSettings("${BuildConfig.APP_NAME} $date Settings.csv")
            },
        )
    }

    RescueDeleteProfilesDialog(
        visible = deleteProfilesDialog,
        profileOptions = { profileOptions },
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
                confirmAction = ConfirmAction(R.string.recovery_confirm_delete_profiles) {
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
                }
            }
        },
    )

    RescueResetProfilesDialog(
        visible = resetProfilesDialog,
        profileOptions = { profileOptions },
        baseProfileOption = ::baseProfileOption,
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
                confirmAction = ConfirmAction(R.string.recovery_confirm_reset_profiles) {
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
                }
            }
        },
    )

    RescueRestoreProfilesDialog(
        visible = restoreProfilesDialog,
        profileOptions = { profileOptions },
        baseProfileOption = ::baseProfileOption,
        hasBackup = { fileState.profileBackups.contains(it) },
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
                confirmAction = ConfirmAction(R.string.recovery_confirm_restore_profiles) {
                    restoreAndExit(
                        restore = { RescueFiles.restoreProfiles(context, selected.toList(), it) },
                        successMessage = {
                            context.resources.getQuantityString(R.plurals.recovery_profile_restored_count, it, it)
                        },
                    )
                }
            }
        },
    )

    Scaffold(
        topBar = {
            RescueHeader(title = stringResource(R.string.recovery_center))
        },
        containerColor = MaterialTheme.colorScheme.background,
        // Let content scroll behind the bars; the header owns the top inset.
        contentWindowInsets = WindowInsets(0.dp)
    ) { paddingValues ->
        // Reserve the bottom inset inside the scroll so the last card can clear the nav buttons.
        val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Text(
                stringResource(R.string.recovery_center_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Main process status: "stopping" while the kill request is pending, "stopped"
            // once it landed (the process guard is then released).
            mainProcessRunning?.let { running ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painter = if (running) rememberImageLoadingPainter("rescue-process-stopping")
                            else painterResource(R.drawable.checkmark),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        stringResource(
                            if (running) R.string.recovery_status_main_process_stopping
                            else R.string.recovery_status_main_process_stopped
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            RescueCategorySelector(
                selectedCategory = rescueCategory,
                onSelect = { rescueCategory = it },
            )

            AnimatedVisibility(
                visible = rescueCategory == RescueCategory.PER_PROFILE,
                enter = rescueCategoryEnter,
                exit = rescueCategoryExit,
                label = "Per profile category"
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    RescueTargetProfileSelector(
                        profileOptions = profileOptions,
                        targetProfile = targetProfile,
                        onSelect = ::selectTargetProfile,
                    )

                RescueThemesCard(
                    profiles = profileOptions.filter { it.id == targetProfile }.associate { it.id to it.label },
                    guardWrite = ::guardWrite,
                )

                    RescueProfileDatabaseSection(
                        hasLegacyArchives = fileState.protectedHistoryArchives.isNotEmpty(),
                        exporting = documents.databaseExporting,
                        hasBackup = fileState.hasDatabaseBackup,
                        onRecoverLegacyMedia = {
                            val id = targetProfile
                            guardWrite {
                                scope.launch {
                                    legacyRecoveryTarget = withContext(NzikDispatchers.DATA) {
                                        profileStorageIdentity(context, id)
                                    }
                                }
                            }
                        },
                        onExport = documents.exportDatabase,
                        onImport = {
                            guardWrite {
                                confirmAction = ConfirmAction(R.string.recovery_confirm_import_database) {
                                    documents.importDatabase()
                                }
                            }
                        },
                        onReset = {
                            guardWrite {
                                // A second reset overwrites the only backup: say so before it happens.
                                val message = if (fileState.hasDatabaseBackup) {
                                    R.string.recovery_confirm_reset_database_replace_backup
                                } else {
                                    R.string.recovery_confirm_reset_database
                                }
                                confirmAction = ConfirmAction(message) {
                                    scope.launch {
                                        val result = withContext(NzikDispatchers.DATA) {
                                            RescueFiles.resetDatabase(context)
                                        }
                                        showResult(result)
                                    }
                                }
                            }
                        },
                        onRestore = {
                            guardWrite {
                                confirmAction = ConfirmAction(R.string.recovery_confirm_restore_database) {
                                    scope.launch {
                                        val result = withContext(NzikDispatchers.DATA) {
                                            RescueFiles.restoreDatabase(context)
                                        }
                                        showResult(result)
                                    }
                                }
                            }
                        },
                    )

                    RescueProfileSettingsSection(
                        hasBackup = fileState.hasSettingsBackup,
                        onExport = { showCredentialToggles = true },
                        onImport = {
                            guardWrite {
                                confirmAction = ConfirmAction(R.string.recovery_confirm_import_settings) {
                                    documents.importSettings()
                                }
                            }
                        },
                        onReset = {
                            guardWrite {
                                // A second reset would overwrite the backup with already-cleared settings.
                                val message = if (fileState.hasSettingsBackup) {
                                    R.string.recovery_confirm_reset_settings_replace_backup
                                } else {
                                    R.string.recovery_confirm_reset_settings
                                }
                                val profile = targetProfile
                                confirmAction = ConfirmAction(message) {
                                    scope.launch {
                                        val result = withContext(NzikDispatchers.DATA) {
                                            RescueFiles.resetSettings(context, profile = profile) {
                                                runCatching { profileSecurePrefs(context, profile) }
                                            }
                                        }
                                        showResult(result)
                                    }
                                }
                            }
                        },
                        onRestore = {
                            guardWrite {
                                val profile = targetProfile
                                confirmAction = ConfirmAction(R.string.recovery_confirm_restore_settings) {
                                    restoreAndExit(restore = { RescueFiles.restoreSettings(context, profile, it) })
                                }
                            }
                        },
                    )
                }
            }

            AnimatedVisibility(
                visible = rescueCategory == RescueCategory.ALL,
                enter = rescueCategoryEnter,
                exit = rescueCategoryExit,
                label = "All category"
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    RescueGlobalProfilesSection(
                        hasProfileState = fileState.hasProfileState,
                        hasDeletableProfiles = profileOptions.any { it.id != DEFAULT_PROFILE_ID },
                        hasProfileBackups = fileState.profileBackups.isNotEmpty(),
                        onExport = {
                            documents.exportProfileState(
                                "${BuildConfig.APP_NAME}_${targetProfile}_${fullDate}_Profiles_Export.txt"
                            )
                        },
                        onImport = {
                            guardWrite {
                                confirmAction = ConfirmAction(R.string.recovery_confirm_import_accounts) {
                                    documents.importProfileState()
                                }
                            }
                        },
                        onDelete = {
                            guardWrite {
                                deleteSelection = emptySet()
                                deleteProfilesDialog = true
                            }
                        },
                        onReset = {
                            guardWrite {
                                resetSelection = emptySet()
                                resetProfilesDialog = true
                            }
                        },
                        onRestore = {
                            guardWrite {
                                restoreSelection = emptySet()
                                restoreProfilesDialog = true
                            }
                        },
                    )
                    RescueLogsSection(
                        hasLogs = fileState.hasLogs,
                        hasDeletableLogs = fileState.hasDeletableLogs,
                        onExport = {
                            documents.exportLogs("${BuildConfig.APP_NAME} $date Logs.txt")
                        },
                        onDelete = {
                            guardWrite {
                                confirmAction = ConfirmAction(R.string.recovery_confirm_delete_logs) {
                                    scope.launch {
                                        val result = withContext(NzikDispatchers.DATA) {
                                            RescueFiles.deleteLogs(context)
                                        }
                                        showResult(result)
                                    }
                                }
                            }
                        },
                    )
                    RescueStorageSection(
                        hasBackups = fileState.hasDatabaseBackup ||
                            fileState.hasSettingsBackup ||
                            fileState.profileBackups.isNotEmpty(),
                        onClearCache = {
                            guardWrite {
                                confirmAction = ConfirmAction(R.string.recovery_confirm_clear_cache) {
                                    scope.launch {
                                        val result = withContext(NzikDispatchers.DATA) {
                                            RescueFiles.clearCache(context)
                                        }
                                        showResult(result)
                                    }
                                }
                            }
                        },
                        onDeleteDownloads = {
                            guardWrite {
                                confirmAction = ConfirmAction(R.string.recovery_confirm_delete_downloads) {
                                    scope.launch {
                                        val result = withContext(NzikDispatchers.DATA) {
                                            RescueFiles.deleteDownloads(context)
                                        }
                                        showResult(result)
                                    }
                                }
                            }
                        },
                        onDeleteBackups = {
                            guardWrite {
                                confirmAction = ConfirmAction(R.string.recovery_confirm_delete_backups) {
                                    scope.launch {
                                        val result = withContext(NzikDispatchers.DATA) {
                                            RescueFiles.deleteBackups(context)
                                        }
                                        showResult(result)
                                    }
                                }
                            }
                        },
                    )
                    RescueMainAppSection(
                        canKillApp = mainProcessRunning == true,
                        onKillApp = {
                            confirmAction = ConfirmAction(R.string.recovery_confirm_kill_app) {
                                scope.launch {
                                    withContext(NzikDispatchers.DATA) {
                                        RescueProcess.requestKillMain(context)
                                    }
                                }
                                // Restart the status polling so "stopping" → "stopped" is visible again.
                                killRequestGeneration++
                            }
                        },
                    )
                }
            }

            // Fake bottom padding: the nav-buttons room (the 16dp bottom margin comes from the
            // column padding), so the last card settles above the transparent buttons.
            Spacer(modifier = Modifier.height(navBarBottom + 8.dp))
        }
    }
}

private data class ConfirmAction(
    val messageRes: Int,
    val onConfirm: () -> Unit
) {
    val titleRes: Int
        get() = when (messageRes) {
            R.string.recovery_confirm_delete_profiles -> R.string.recovery_delete_profiles
            R.string.recovery_confirm_reset_profiles -> R.string.recovery_reset_profiles
            R.string.recovery_confirm_restore_profiles -> R.string.recovery_restore_profiles
            R.string.recovery_confirm_import_database -> R.string.recovery_import_database
            R.string.recovery_confirm_reset_database,
            R.string.recovery_confirm_reset_database_replace_backup -> R.string.recovery_reset_database
            R.string.recovery_confirm_restore_database -> R.string.recovery_restore_database
            R.string.recovery_confirm_import_settings -> R.string.recovery_import_settings
            R.string.recovery_confirm_reset_settings,
            R.string.recovery_confirm_reset_settings_replace_backup -> R.string.recovery_reset_settings
            R.string.recovery_confirm_restore_settings -> R.string.recovery_restore_settings
            R.string.recovery_confirm_import_accounts -> R.string.profile_action_import
            R.string.recovery_confirm_delete_logs -> R.string.recovery_delete_logs
            R.string.recovery_confirm_clear_cache -> R.string.recovery_clear_cache
            R.string.recovery_confirm_delete_downloads -> R.string.recovery_delete_downloads
            R.string.recovery_confirm_delete_backups -> R.string.recovery_delete_backups
            R.string.recovery_confirm_kill_app -> R.string.recovery_kill_app
            else -> messageRes
        }
}

/** A picked file whose name carries the tag of another profile: confirm before importing it. */
private data class CrossProfilePending(
    val tag: String,
    val onConfirm: () -> Unit
)

/** Availability of the actions that depend on files present on disk. */
private data class RescueFileState(
    val hasLogs: Boolean = false,
    val hasDeletableLogs: Boolean = false,
    val hasDatabaseBackup: Boolean = false,
    val hasSettingsBackup: Boolean = false,
    val hasProfileState: Boolean = false,
    val profileBackups: Set<String> = emptySet(),
    val protectedHistoryArchives: List<ProtectedProfileHistory.Archive> = emptyList(),
)
