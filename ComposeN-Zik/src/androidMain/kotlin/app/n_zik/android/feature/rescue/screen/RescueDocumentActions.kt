package app.n_zik.android.feature.rescue.screen

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import es.dmoral.toasty.Toasty
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import app.n_zik.android.R
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.rescue.files.RescueFiles
import app.n_zik.android.data.backup.database.DatabaseBackup
import app.n_zik.android.data.profiles.preferences.profileSecurePrefs
import app.n_zik.android.feature.backup.exporting.dialog.rememberDatabaseExport

/** Keep the settings picker independent of the main process import UI. */
private val IMPORT_SETTINGS_MIMES: Array<String> = arrayOf(
    "text/csv",
    "text/comma-separated-values",
    "application/vnd.ms-excel",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
)

/** MIME types accepted by the Rescue "Import accounts" (profile state) picker. */
private val IMPORT_PROFILE_STATE_MIMES: Array<String> = arrayOf(
    "text/plain",
    "application/octet-stream"
)

@Stable
internal class RescueDocumentActions(
    val databaseExporting: Boolean,
    val exportDatabase: () -> Unit,
    val importDatabase: () -> Unit,
    val exportSettings: (String) -> Unit,
    val importSettings: () -> Unit,
    val exportProfileState: (String) -> Unit,
    val importProfileState: () -> Unit,
    val exportLogs: (String) -> Unit,
)

/** Registers Rescue's document actions before any conditional section is composed. */
@Composable
internal fun rememberRescueDocumentActions(
    context: Context,
    scope: CoroutineScope,
    targetProfile: () -> String,
    restoreExitPending: () -> Boolean,
    withCrossProfileGuard: (Uri, () -> Unit) -> Unit,
    guardWrite: (() -> Unit) -> Unit,
    showResult: (Result<*>, String?) -> Unit,
    showSettingsResult: (Result<RescueFiles.SettingsOutcome>) -> Unit,
    includeYtb: State<Boolean>,
    includeDiscord: State<Boolean>,
    includeLastfm: State<Boolean>,
    includeGitHub: State<Boolean>,
    includeProxy: State<Boolean>,
): RescueDocumentActions {
    val exportDatabase = rememberDatabaseExport(
        prepare = { RescueFiles.prepareDatabaseExport(context) },
        context = context,
        onResult = { showResult(it, null) },
    )

    val importDbLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        withCrossProfileGuard(uri) {
            guardWrite {
                scope.launch {
                    val result = withContext(NzikDispatchers.DATA) { RescueFiles.importDatabase(context, uri) }
                    showResult(result, null)
                }
            }
        }
    }

    val exportSettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri: Uri? ->
        if (uri == null || restoreExitPending()) return@rememberLauncherForActivityResult
        val profile = targetProfile()
        val exportYouTube = includeYtb.value
        val exportDiscord = includeDiscord.value
        val exportLastFm = includeLastfm.value
        val exportProxy = includeProxy.value
        val exportGitHub = includeGitHub.value
        scope.launch {
            val result = withContext(NzikDispatchers.DATA) {
                val wantsCredentials = exportYouTube || exportDiscord || exportLastFm || exportProxy || exportGitHub
                RescueFiles.exportSettings(
                    context, uri,
                    if (wantsCredentials) runCatching { profileSecurePrefs(context, profile) } else null,
                    exportYouTube, exportDiscord, exportLastFm, exportProxy, exportGitHub, profile = profile
                )
            }
            showSettingsResult(result)
        }
    }

    val importSettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        val profile = targetProfile()
        withCrossProfileGuard(uri) {
            guardWrite {
                scope.launch {
                    val result = withContext(NzikDispatchers.DATA) {
                        RescueFiles.importSettings(context, uri, profile = profile) {
                            runCatching { profileSecurePrefs(context, profile) }
                        }
                    }
                    showSettingsResult(result)
                }
            }
        }
    }

    // Profile state (list + faces) - the archive the auto backup writes
    val exportProfileStateLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(NzikDispatchers.DATA) { RescueFiles.exportProfileState(context, uri) }
            showResult(result, context.getString(R.string.recovery_accounts_exported))
        }
    }

    val importProfileStateLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        withCrossProfileGuard(uri) {
            guardWrite {
                scope.launch {
                    val result = withContext(NzikDispatchers.DATA) { RescueFiles.importProfileState(context, uri) }
                    showResult(
                        result,
                        result.getOrNull()?.let { applied ->
                            when {
                                applied.profiles > 0 ->
                                    context.getString(R.string.recovery_accounts_imported_count, applied.profiles)
                                // A base-only archive restores the base face and/or name, not a profile count.
                                applied.faces > 0 || applied.names > 0 ->
                                    context.getString(R.string.backup_import_profile_state_complete_base)
                                else ->
                                    context.getString(R.string.recovery_accounts_imported_count, 0)
                            }
                        }
                    )
                }
            }
        }
    }

    val exportLogsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(NzikDispatchers.DATA) { RescueFiles.exportCrashLogs(context, uri) }
            result.onSuccess { found ->
                if (found == true) {
                    showResult(Result.success(Unit), null)
                } else {
                    Toasty.warning(context, context.getString(R.string.recovery_no_logs), Toast.LENGTH_SHORT, true).show()
                }
            }.onFailure { e ->
                showResult(Result.failure<Unit>(e), null)
            }
        }
    }

    return RescueDocumentActions(
        databaseExporting = exportDatabase.inProgress,
        exportDatabase = exportDatabase.launch,
        importDatabase = { importDbLauncher.launch(DatabaseBackup.importMimes) },
        exportSettings = { exportSettingsLauncher.launch(it) },
        importSettings = { importSettingsLauncher.launch(IMPORT_SETTINGS_MIMES) },
        exportProfileState = { exportProfileStateLauncher.launch(it) },
        importProfileState = { importProfileStateLauncher.launch(IMPORT_PROFILE_STATE_MIMES) },
        exportLogs = { exportLogsLauncher.launch(it) },
    )
}
