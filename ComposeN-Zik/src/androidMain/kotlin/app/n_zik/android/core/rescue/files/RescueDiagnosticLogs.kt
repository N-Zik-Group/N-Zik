package app.n_zik.android.core.rescue.files

import java.io.File
import android.content.Context
import android.net.Uri
import timber.log.Timber
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.core.rescue.snapshot.ProfileResetSnapshot
import app.n_zik.android.core.debug.DEBUG_CRASH_LOG_FILE_NAME
import app.n_zik.android.core.debug.DEBUG_LOG_FILE_NAME
import app.n_zik.android.core.debug.profileDiagnosticsDir

internal object RescueDiagnosticLogs {
    private const val TAG = "RescueFiles"
    private const val LOGS_DIR = "logs"

    fun export(context: Context, uri: Uri, profile: String): Boolean {
        val logsDir = readDirectory(context, profile, includeHistorical = true)
        val crashLog = File(logsDir, DEBUG_CRASH_LOG_FILE_NAME)
        val debugLog = File(logsDir, DEBUG_LOG_FILE_NAME)

        if (!crashLog.exists() && !debugLog.exists()) {
            Timber.tag(TAG).i("No log files found")
            return false
        }

        context.contentResolver.openOutputStream(uri)?.use { outStream ->
            outStream.bufferedWriter().use { writer ->
                if (crashLog.exists()) {
                    writer.write("=== CRASH LOG ===\n")
                    crashLog.bufferedReader().use { it.copyTo(writer) }
                    writer.write("\n\n")
                }
                if (debugLog.exists()) {
                    writer.write("=== DEBUG LOG ===\n")
                    debugLog.bufferedReader().use { it.copyTo(writer) }
                }
            }
            Timber.tag(TAG).i("Logs exported successfully")
        } ?: error("Failed to open output stream for log export")

        return true
    }

    fun hasLogs(context: Context, profile: String, includeHistorical: Boolean): Boolean {
        val directory = readDirectory(context, profile, includeHistorical)
        return directory.resolve(DEBUG_CRASH_LOG_FILE_NAME).isFile || directory.resolve(DEBUG_LOG_FILE_NAME).isFile
    }

    private fun readDirectory(context: Context, profile: String, includeHistorical: Boolean): File {
        val profileLogs = profileDiagnosticsDir(context, profile)
        return if (includeHistorical && !profileLogs.isDirectory) File(context.filesDir, LOGS_DIR) else profileLogs
    }

    fun delete(context: Context, profile: String) {
        val target = checkNotNull(profileStorageIdentity(context, profile))
        val logsDir = context.filesDir.canonicalFile.resolve("profiles/${target.id}/diagnostics")
        val crashLog = File(logsDir, DEBUG_CRASH_LOG_FILE_NAME)
        val debugLog = File(logsDir, DEBUG_LOG_FILE_NAME)

        listOf(crashLog, debugLog).forEach { file ->
            check(!file.exists() || file.isFile) { "Unexpected diagnostic log file" }
            ProfileResetSnapshot.deleteVerifiedTree(file)
        }
        Timber.tag(TAG).i("Logs deleted successfully")
    }
}
