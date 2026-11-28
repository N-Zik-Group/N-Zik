package app.n_zik.android.components.dialog.export

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.android.BuildConfig
import app.n_zik.android.R
import app.n_zik.android.core.rescue.RescueFiles
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.core.utils.Toaster
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Profiles export — the profile state (the list + the base64 face of every profile that has
 * one) as a single .txt file. The suggested name carries the auto-backup-style timestamp, so
 * the cross-profile tag stays parseable on import.
 */
class ExportProfileStateDialog private constructor(
    private val context: Context,
    private val stateLauncher: ManagedActivityResultLauncher<String, Uri?>
) {
    companion object {
        @Composable
        operator fun invoke(context: Context, onFinished: (Boolean) -> Unit = {}): ExportProfileStateDialog {
            val finish by rememberUpdatedState(onFinished)
            return ExportProfileStateDialog(
                context,
                rememberLauncherForActivityResult(
                    ActivityResultContracts.CreateDocument("text/plain")
                ) { uri ->
                    if (uri == null) {
                        finish(false)
                        return@rememberLauncherForActivityResult
                    }
                    NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
                        val app = context.applicationContext
                        val result = RescueFiles.exportProfileState(app, uri)
                        if (result.isFailure) {
                            runCatching { DocumentsContract.deleteDocument(app.contentResolver, uri) }
                        }
                        withContext(NzikDispatchers.UI) {
                            if (result.isSuccess) {
                                Timber.tag("ExportProfileStateDialog").d("Profile state exported")
                            } else {
                                Timber.tag("ExportProfileStateDialog").e(
                                    result.exceptionOrNull(),
                                    "Profile state export failed"
                                )
                                Toaster.e(context.getString(R.string.backup_export_profile_state_failed))
                            }
                            finish(result.isSuccess)
                        }
                    }
                }
            )
        }

        /** Suggested name for the profile state export (profile-tagged, timestamped). */
        private fun suggestedName(profile: String): String =
            "${BuildConfig.APP_NAME}_${profile}_${fullDate()}_Profiles_Export.txt"

        private fun fullDate(): String =
            LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss"))
    }

    /** Launches the single-step archive export. */
    fun export(profile: String = getActiveProfile(context)) {
        stateLauncher.launch(suggestedName(profile))
    }
}
