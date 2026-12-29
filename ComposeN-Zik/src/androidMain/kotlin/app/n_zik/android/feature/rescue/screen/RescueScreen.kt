package app.n_zik.android.feature.rescue.screen

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Process
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import es.dmoral.toasty.Toasty
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.BuildConfig
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.data.backup.archive.ProfileStateArchive
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.preferences.ProtectedProfileHistory
import app.n_zik.android.core.rescue.files.RescueFiles
import app.n_zik.android.core.rescue.process.RescueProcess
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.profileDisplayName
import app.n_zik.android.data.profiles.preferences.readProfileIds
import app.n_zik.android.data.profiles.preferences.resolveProfileDisplayName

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

    val profileSelections = remember { RescueProfileSelections() }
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
        observeRescueProcess(context) { mainProcessRunning = it }
    }

    // Helper to show result
    fun showResult(result: Result<*>, successMsg: String? = null) {
        fileStateVersion++
        showRescueResult(context, result, successMsg)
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
        restoreThenExit(context, restore, successMessage, ::showResult)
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

    RescueLegacyArchiveDialogs(
        selectionTarget = legacyRecoveryTarget,
        recovery = legacyRecovery,
        archives = fileState.protectedHistoryArchives,
        targetLabel = { target -> profileOptions.firstOrNull { it.id == target.id }?.label ?: target.id },
        onSelect = { archive, target ->
            legacyRecoveryTarget = null
            legacyRecovery = archive to target
        },
        onDismissSelection = { legacyRecoveryTarget = null },
        onConfirmRecovery = { archive, target ->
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
        onDismissRecovery = { legacyRecovery = null },
    )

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
    RescuePendingDialogs(
        confirmation = confirmAction,
        crossProfile = crossProfilePending,
        profiles = profileOptions,
        targetProfile = targetProfile,
        dismissConfirmation = { confirmAction = null },
        dismissCrossProfile = { crossProfilePending = null },
        consumeConfirmation = { confirmAction.also { confirmAction = null } },
        consumeCrossProfile = { crossProfilePending.also { crossProfilePending = null } },
    )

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

    RescueProfileOperationDialogs(
        selections = profileSelections,
        context = context,
        scope = scope,
        profileOptions = { profileOptions },
        baseProfileOption = ::baseProfileOption,
        hasBackup = { fileState.profileBackups.contains(it) },
        guardWrite = ::guardWrite,
        onConfirmAction = { confirmAction = it },
        showResult = ::showResult,
        restoreAndExit = { restore, successMessage -> restoreAndExit(restore, successMessage) },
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

            RescueProcessStatus(mainProcessRunning)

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
                RescuePerProfileActions(
                    context = context,
                    scope = scope,
                    profileOptions = profileOptions,
                    targetProfile = { targetProfile },
                    onSelectProfile = ::selectTargetProfile,
                    guardWrite = ::guardWrite,
                    fileState = { fileState },
                    documents = documents,
                    onLegacyRecoveryTarget = { legacyRecoveryTarget = it },
                    onConfirm = { confirmAction = it },
                    onExportSettings = { showCredentialToggles = true },
                    onRestoreSettings = { profile ->
                        restoreAndExit(restore = { RescueFiles.restoreSettings(context, profile, it) })
                    },
                    showResult = { showResult(it) },
                )
            }

            AnimatedVisibility(
                visible = rescueCategory == RescueCategory.ALL,
                enter = rescueCategoryEnter,
                exit = rescueCategoryExit,
                label = "All category"
            ) {
                RescueGlobalActions(
                    context = context,
                    scope = scope,
                    date = date,
                    fullDate = fullDate,
                    targetProfile = { targetProfile },
                    fileState = fileState,
                    profileOptions = profileOptions,
                    documents = documents,
                    profileSelections = profileSelections,
                    guardWrite = ::guardWrite,
                    onConfirm = { confirmAction = it },
                    mainProcessRunning = mainProcessRunning,
                    onKillRequested = { killRequestGeneration++ },
                    showResult = { showResult(it) },
                )
            }

            // Fake bottom padding: the nav-buttons room (the 16dp bottom margin comes from the
            // column padding), so the last card settles above the transparent buttons.
            Spacer(modifier = Modifier.height(navBarBottom + 8.dp))
        }
    }
}

private suspend fun observeRescueProcess(context: Context, report: (Boolean) -> Unit) {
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
                    report(true)
                } else {
                    // The kill request was consumed: the kill landed - nothing left to stop.
                    report(false)
                    break
                }
            }
            else -> {
                // Discard the request so it cannot kill the next healthy launch.
                runCatching {
                    withContext(NzikDispatchers.DATA) { RescueProcess.cancelKillRequest(context) }
                }
                report(false)
                break
            }
        }
        delay(1_000L)
    }
}

private fun showRescueResult(context: Context, result: Result<*>, successMsg: String?) {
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

private fun <T> restoreThenExit(
    context: Context,
    restore: (() -> Unit) -> Result<T>,
    successMessage: (T) -> String?,
    showResult: (Result<*>, String?) -> Unit,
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

@Composable
private fun RescuePendingDialogs(
    confirmation: ConfirmAction?,
    crossProfile: CrossProfilePending?,
    profiles: List<ProfileOption>,
    targetProfile: String,
    dismissConfirmation: () -> Unit,
    dismissCrossProfile: () -> Unit,
    consumeConfirmation: () -> ConfirmAction?,
    consumeCrossProfile: () -> CrossProfilePending?,
) {
    DialogPresence(target = confirmation) { pending ->
        RescueConfirmationDialog(
            title = stringResource(pending.titleRes),
            confirmText = stringResource(pending.titleRes),
            text = stringResource(pending.messageRes),
            onDismiss = dismissConfirmation,
            onConfirm = {
                val action = consumeConfirmation()
                if (!restoreExitPending) action?.onConfirm?.invoke()
            }
        )
    }

    // Cross-profile warning: the picked file was created under a different profile
    DialogPresence(target = crossProfile) { pending ->
        RescueConfirmationDialog(
            title = stringResource(R.string.backup_action_import),
            confirmText = stringResource(R.string.common_action_import),
            text = stringResource(
                R.string.recovery_cross_profile_confirm,
                pending.tag,
                profiles.firstOrNull { it.id == targetProfile }?.label ?: targetProfile
            ),
            onDismiss = dismissCrossProfile,
            onConfirm = {
                val action = consumeCrossProfile()
                if (!restoreExitPending) action?.onConfirm?.invoke()
            }
        )
    }
}

/** A picked file whose name carries the tag of another profile: confirm before importing it. */
private data class CrossProfilePending(
    val tag: String,
    val onConfirm: () -> Unit
)
