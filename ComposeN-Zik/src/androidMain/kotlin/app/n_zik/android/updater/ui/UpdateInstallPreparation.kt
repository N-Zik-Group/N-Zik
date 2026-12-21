package app.n_zik.android.updater.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.components.dialog.common.frame.ButtonRow
import app.n_zik.android.components.dialog.common.frame.DialogButton
import app.n_zik.android.components.dialog.common.frame.DialogFrame
import app.n_zik.android.components.dialog.common.presence.DialogPresence
import app.n_zik.android.core.backup.BackupManager
import app.n_zik.android.utils.toast.Toaster
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.typography
import app.n_zik.android.updater.services.UpdateDownloadManager
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.core.settings.rememberPreference

@Composable
internal fun rememberUpdateInstallPreparation(): UpdateInstallPreparation {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val autoBackupEnabled = BackupManager.isEnabled(context.preferences)
    val preInstallBackupEnabled by rememberPreference(BackupManager.PREF_PRE_INSTALL, false)
    val backupRequired by rememberUpdatedState(autoBackupEnabled && preInstallBackupEnabled)
    val preparation = remember(context, scope) {
        UpdateInstallPreparation(
            scope = scope,
            backupRequired = { backupRequired },
            backup = {
                withContext(NzikDispatchers.DATA) { BackupManager.executePreInstallBackup(context) }
            },
            install = { apkPath -> UpdateDownloadManager.installApk(context, apkPath) },
            onBackupFailure = { Toaster.e(R.string.backup_before_update_failed) },
            onBackupCancelled = { Toaster.w(R.string.downloads_cancelled) },
        )
    }
    DisposableEffect(preparation) {
        onDispose { preparation.dispose() }
    }
    return preparation
}

@Stable
internal class UpdateInstallPreparation(
    private val scope: CoroutineScope,
    private val backupRequired: () -> Boolean,
    private val backup: suspend () -> Boolean,
    private val install: (String) -> Unit,
    private val onBackupFailure: () -> Unit,
    private val onBackupCancelled: () -> Unit,
) {
    @Immutable
    class Confirmation(val apkPath: String)

    var confirmation by mutableStateOf<Confirmation?>(null)
        private set
    var isBackupRunning by mutableStateOf(false)
        private set
    private var backupJob: Job? = null
    private var disposed = false

    fun request(apkPath: String) {
        if (disposed || !scope.isActive || backupJob?.isCompleted == false) return
        if (!backupRequired()) {
            confirmation = Confirmation(apkPath)
            return
        }

        confirmation = null
        isBackupRunning = true
        // Publish the job before the backup can run on the composition dispatcher.
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val success = backup()
                ensureActive()
                if (success) install(apkPath) else onBackupFailure()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                ensureActive()
                Timber.tag("UpdateScreen").e(e, "Pre-install backup failed with exception")
                onBackupFailure()
            } finally {
                isBackupRunning = false
            }
        }
        backupJob = job
        job.start()
    }

    fun confirm(request: Confirmation) {
        if (disposed || !scope.isActive || confirmation !== request) return
        confirmation = null
        install(request.apkPath)
    }

    fun dismiss(request: Confirmation) {
        if (confirmation === request) confirmation = null
    }

    fun cancelBackup() {
        if (!isBackupRunning) return
        isBackupRunning = false
        backupJob?.cancel()
        onBackupCancelled()
    }

    fun dispose() {
        disposed = true
        confirmation = null
        backupJob?.cancel()
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun UpdateInstallPreparationDialogs(preparation: UpdateInstallPreparation) {
    DialogPresence(target = preparation.confirmation) { request ->
        ConfirmationDialog(
            title = stringResource(R.string.updates_install_dialog_title),
            text = stringResource(R.string.updates_install_confirmation_message),
            onDismiss = { preparation.dismiss(request) },
            onConfirm = { preparation.confirm(request) },
            confirmText = stringResource(R.string.updates_install_confirm),
            cancelText = stringResource(R.string.updates_install_cancel_for_backup)
        )
    }

    DialogPresence(visible = preparation.isBackupRunning) {
        DialogFrame(
            onDismiss = preparation::cancelBackup,
            title = stringResource(R.string.backup_before_update_running_title),
            footer = {
                ButtonRow(listOf(DialogButton(
                    text = stringResource(R.string.common_action_cancel),
                    onClick = preparation::cancelBackup,
                    danger = true,
                )))
            },
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularWavyProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    color = colorPalette().accent,
                )
                BasicText(
                    text = stringResource(R.string.backup_before_update_running_message),
                    style = typography().s.copy(color = colorPalette().textSecondary)
                )
            }
        }
    }
}
